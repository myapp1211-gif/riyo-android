package com.riyo.app.data.repository

import androidx.room.withTransaction
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.domain.people.PersonDeletion
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Riyo Core (RIO contract v2.0 #40, Gate 3): the only code that reads sealed (PENDING_DELETION) people, and only to remove
 * them. Runs at process start and when Riyo comes to the foreground; never as a background job.
 *
 * Each person whose purge time has passed is removed in ONE transaction, each domain removing its own records in the
 * contract's order (Moment links, Intentions and relationship context, remembered dates, person; no derived caches or
 * gestures exist), then verified to leave zero
 * rows that name them; otherwise it rolls back and the person stays sealed. A process death mid-purge leaves either the
 * sealed person or nothing, and the next run tries again (idempotent). Bounded: [PersonDeletion.MAX_ATTEMPTS_PER_START]
 * attempts per person per run, after which Settings offers Retry. No tombstone is kept.
 */
class PersonPurge(
    private val db: RiyoDatabase,
    private val relationships: RelationshipRepository,
    private val log: (String, String) -> Unit = { _, _ -> },
    /** Test seam: called before each step, so a test can make one fail. */
    private val beforeStep: (Step, Long) -> Unit = { _, _ -> },
) {
    enum class Step { MOMENT_LINKS, RELATIONSHIP, PERSON_DATES, PERSON, VERIFY }

    data class Result(val purged: Int, val failed: Int)

    private val dao = db.people()
    /** Start and foreground can both ask at once: one run at a time. */
    private val lock = Mutex()

    suspend fun run(now: Long = System.currentTimeMillis()): Result = lock.withLock {
        var purged = 0
        var failed = 0
        for (id in dao.sealedDue(now)) {
            var done = false
            var tries = 0
            while (!done && tries < PersonDeletion.MAX_ATTEMPTS_PER_START) {
                tries++
                done = runCatching { purgeOne(id) }.isSuccess
                if (!done) runCatching { dao.countPurgeAttempt(id) }
            }
            if (done) purged++ else failed++
        }
        if (purged + failed > 0) log("person_purge", "purged=$purged failed=$failed")
        Result(purged, failed)
    }

    private suspend fun purgeOne(id: Long) = db.withTransaction {
        val uid = dao.sealedUid(id) ?: return@withTransaction          // already gone (another run finished it)
        beforeStep(Step.MOMENT_LINKS, id); db.momentPeople().deleteOfPerson(uid)  // Lio: the Moments you linked them to keep their words
        beforeStep(Step.RELATIONSHIP, id); relationships.purgeFor(uid)       // RIO: their Intentions (shared ones lose them), then context
        beforeStep(Step.PERSON_DATES, id); dao.purgeDatesOf(id)              // Lio: their remembered dates
        beforeStep(Step.PERSON, id); dao.purgePerson(id)                     // Core: the person
        beforeStep(Step.VERIFY, id)
        check(dao.referencesTo(id, uid) == 0) { "references remain" }
    }
}
