package com.riyo.app.data.repository

import androidx.room.withTransaction
import com.riyo.app.data.local.BehaviorEntity
import com.riyo.app.data.local.NotificationEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.RuleEntity
import com.riyo.app.data.prefs.SettingsSource
import com.riyo.app.domain.engine.AttentionAction
import com.riyo.app.domain.behaviour.LearningBoundary
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.data.local.CorrectionEntity
import com.riyo.app.data.local.SpaceEntity
import com.riyo.app.domain.model.CustomSpace
import com.riyo.app.domain.model.SpaceAccents
import com.riyo.app.domain.model.SpaceCatalog
import com.riyo.app.domain.model.SpaceIcons
import com.riyo.app.domain.model.SpaceIds
import com.riyo.app.domain.model.SpaceNameCheck
import com.riyo.app.domain.model.SpaceNames
import com.riyo.app.data.local.StatsDao
import com.riyo.app.domain.engine.DailyStats
import com.riyo.app.domain.engine.AppAttention
import com.riyo.app.domain.engine.ModePolicy
import com.riyo.app.domain.engine.ModeTreatment
import com.riyo.app.domain.engine.ModeWhy
import com.riyo.app.domain.model.AttentionMode
import com.riyo.app.domain.engine.AppRules
import com.riyo.app.domain.engine.Correction
import com.riyo.app.domain.engine.DemoData
import com.riyo.app.domain.model.RuleOrigin
import com.riyo.app.domain.engine.SpaceResolution
import com.riyo.app.domain.engine.SpaceResolver
import com.riyo.app.domain.model.CategorySource
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.engine.IngestPolicy
import kotlinx.coroutines.launch
import com.riyo.app.domain.engine.CaptureClass
import com.riyo.app.domain.engine.CaptureClassifier
import com.riyo.app.domain.engine.CaptureIgnoreReason
import com.riyo.app.domain.engine.CaptureInput
import com.riyo.app.domain.engine.CaptureVerdict
import com.riyo.app.domain.engine.CaptureVerdictCache
import com.riyo.app.domain.engine.RetentionPolicy
import com.riyo.app.domain.engine.SourceRemoval
import com.riyo.app.domain.engine.RuleBasedEventExtractor
import com.riyo.app.domain.model.EventType
import com.riyo.app.domain.model.ExtractedEvent
import com.riyo.app.domain.model.ShadeReaction
import com.riyo.app.domain.model.SuggestedAction
import com.riyo.app.domain.engine.NotificationProcessor
import com.riyo.app.domain.engine.ScoringContext
import com.riyo.app.domain.model.BehaviorSnapshot
import com.riyo.app.domain.model.Category
import com.riyo.app.domain.model.PriorityLevel
import com.riyo.app.domain.model.RawNotification
import com.riyo.app.domain.model.Reason
import com.riyo.app.domain.model.RiyoNotification
import com.riyo.app.domain.model.Rule
import com.riyo.app.domain.model.RuleAction
import com.riyo.app.domain.model.RuleScope
import com.riyo.app.domain.engine.LearningRow
import com.riyo.app.domain.engine.NoiseFingerprint
import com.riyo.app.domain.engine.EventThreads
import com.riyo.app.domain.engine.Reminders
import com.riyo.app.domain.model.AttentionLabel
import com.riyo.app.domain.model.Reminder
import com.riyo.app.domain.model.ReminderKind
import com.riyo.app.data.local.ReminderEntity
import com.riyo.app.data.local.RuleLogEntity
import com.riyo.app.domain.engine.PriorityLearning
import com.riyo.app.domain.engine.PrioritySuggestion
import com.riyo.app.domain.model.Conversation
import com.riyo.app.domain.model.conversation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import java.time.Instant
import java.time.ZoneId

data class IngestResult(val id: Long, val level: PriorityLevel)

/** One change to your rules, for "Recent changes" and undo. */
data class RuleChange(val id: Long, val at: Long, val added: Boolean, val rule: Rule, val undone: Boolean)

/** A learned preference as shown on the Learning screen. */
data class LearnedPreference(
    val packageName: String,
    val sender: String?,
    val displayName: String,
    val snapshot: BehaviorSnapshot,
    val adjustment: Int,
)

/**
 * Single source of truth for notification data. Owns the pipeline:
 * capture → (privacy gate) → dedupe → understand/categorize/prioritize → store → learn.
 */
class NotificationRepository(
    private val db: RiyoDatabase,
    private val settings: SettingsSource,
    private val processor: NotificationProcessor = NotificationProcessor(),
    /** Optional contacts lookup (off unless the user turns it on and grants the permission). */
    private val contacts: ContactLookup = ContactLookup { null },
    /** Takes notifications out of the phone's shade (the listener); only ever called with the user's switch on. */
    private val shade: (Collection<String>) -> Unit = {},
    /** Riyo relay: refresh Riyo's own notifications for these apps after something was seen or handled. */
    private val relayRefresh: (Set<String>) -> Unit = {},
    /** Contract v4 Decision 7: false when storage is in its error state (nothing is captured). */
    private val captureAllowed: () -> Boolean = { true },
    /** Where [rescore]'s scoring work runs: never the main thread (0.56.0 ANR). Tests inject their own. */
    private val computeDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.Default,
    /** A19: who the user allowed under Contacts only, answered from memory (never a Contacts query on the relay path). Null = nobody. */
    private val allowed: AllowedLookup? = null,
) {
    private val dao = db.notifications()
    /** Every rules write through here also marks the in-memory "Don't collect" set stale ([rulesChanged]). */
    private val ruleDao: com.riyo.app.data.local.RuleDao = db.rules().let { raw ->
        object : com.riyo.app.data.local.RuleDao by raw {
            override suspend fun insert(rule: RuleEntity): Long = raw.insert(rule).also { rulesChanged() }
            override suspend fun delete(id: Long) { raw.delete(id); rulesChanged() }
            override suspend fun deleteForTarget(scope: String, pkg: String?, sender: String?, category: String?) { raw.deleteForTarget(scope, pkg, sender, category); rulesChanged() }
            override suspend fun deleteForSpace(spaceId: String) { raw.deleteForSpace(spaceId); rulesChanged() }
            override suspend fun deleteSpaceRule(scope: String, pkg: String?, sender: String?) { raw.deleteSpaceRule(scope, pkg, sender); rulesChanged() }
            override suspend fun deleteAll() { raw.deleteAll(); rulesChanged() }
        }
    }
    /** S1: distinct skipped posts and their verdicts, in memory only (never persisted or logged). */
    private val captureCache = CaptureVerdictCache(CaptureClassifier(processor))

    /** A removal that arrived before its post was stored, by key ([recordSourceRemoved], applied in [ingest]). */
    private class EarlyRemoval(val reaction: ShadeReaction, val postTime: Long, val at: Long, val teach: Boolean = true)
    private val earlyRemovals = java.util.concurrent.ConcurrentHashMap<String, EarlyRemoval>()

    /** This key's newest stored row already left the shade (tapped, swiped, cleared): Riyo must not relay it. */
    suspend fun leftShade(key: String): Boolean = dao.latestByKey(key)?.removedFromShade == true
    private val behaviorDao = db.behavior()
    private val correctionDao = db.corrections()
    private val statsDao = db.stats()
    private val spaceDao = db.spaces()
    private val reminderDao = db.reminders()
    private val ruleLogDao = db.ruleLog()
    private val ingestLock = Mutex()

    // ---------------------------------------------------------------- reads

    /** Everything in the retention window (max 30 days); pruning enforces the user's setting. */
    fun observeAll(): Flow<List<RiyoNotification>> =
        dao.observeSince(System.currentTimeMillis() - 30L * DAY).map { list -> list.map { it.toDomain() } }

    fun observeNotification(id: Long): Flow<RiyoNotification?> = dao.observeById(id).map { it?.toDomain() }

    fun observeRules(): Flow<List<Rule>> = ruleDao.observeAll().map { list -> list.toDomainRules() }

    fun observeStoredCount(): Flow<Int> = dao.observeCount()

    /** 0.57.2: a cheap, content-free stamp of the stored inputs of "what needs you" (notifications, rules, reminders). */
    suspend fun inputStamp(now: Long = System.currentTimeMillis()): String = dao.inputStamp() + "|" + ruleDao.inputStamp() + "|" + reminderDao.inputStamp(now)

    /** 0.57.4: just the rows Home's bands can need (see NotificationDao.homeRows), not the whole 30-day table. */
    suspend fun homeRows(now: Long = System.currentTimeMillis()): List<RiyoNotification> =
        dao.homeRows(now - 30L * DAY, now - com.riyo.app.domain.engine.HomeRows.RECENT_MS).map { it.toDomain() }

    suspend fun storedCount(): Int = dao.count()

    fun observeLearned(): Flow<List<LearnedPreference>> = behaviorDao.observeAll().map { list ->
        list.map {
            val snap = it.toSnapshot()
            LearnedPreference(
                packageName = it.packageName,
                sender = it.sender.ifEmpty { null },
                displayName = when {
                    it.sender.isEmpty() -> it.appName
                    it.sender.startsWith(Conversation.BEHAVIOR_PREFIX) -> "${PriorityLearning.nameOf(it.sender)} (group) · ${it.appName}"
                    else -> "${it.sender} · ${it.appName}"
                },
                snapshot = snap,
                adjustment = com.riyo.app.domain.engine.RuleBasedPriorityEngine.behaviorAdjustment(snap),
            )
        }
    }

    // ---------------------------------------------------------------- capture pipeline

    /**
     * @param live true for a newly posted notification; false for the listener's reconnect backfill
     *   of what is already in the shade (not counted as a re-post in validation stats).
     */
    suspend fun ingest(raw: RawNotification, live: Boolean = true): IngestResult? {
        ingestLock.lock()
        try {
            return ingestLocked(raw, live)
        } finally {
            ingestLock.unlock()
        }
    }

    private suspend fun ingestLocked(raw: RawNotification, live: Boolean): IngestResult? {
        // Asked first: while storage can't be opened or read (S3), nothing is read for capture either.
        if (!captureAllowed()) return null
        val prefs = settings.current()
        val rules = ruleDao.getAll().toDomainRules()
        // Privacy gate first: nothing is written unless the policy says STORE.
        when (IngestPolicy.decide(raw.packageName, prefs.processingEnabled && !prefs.captureLocked, rules)) {
            IngestPolicy.Decision.STORE -> Unit
            // A bare count, no package name: lets validation see how much privacy choices hold back.
            IngestPolicy.Decision.SKIP_EXCLUDED_APP -> { count(raw) { incIgnoredByPolicy(it) }; return null }
            else -> return null                                     // paused: store nothing, count nothing
        }

        // Apps re-post the same notification (updates, re-alerts, a resync after you've seen it).
        // Same key + same content = same item: no second row, and an item whose notification was
        // already cleared stays cleared. A chat message's own time is part of the content, so the
        // same words sent again later are a new message. One exception (F-A1): posted after you tapped or
        // swiped the stored one away, it is a new arrival ([userRemovedBefore]).
        val hash = contentHash(raw)
        dao.latestByKeyAndHash(raw.key, hash, raw.postedAt - REPOST_WINDOW)?.takeUnless { userRemovedBefore(it, raw.postedAt) }?.let {
            // Some apps re-alert by taking a notification down and putting it straight back:
            // that one never left the shade.
            if (it.removedFromShade && it.shadeReaction == ShadeReaction.CLEARED_BY_APP.ordinal &&
                System.currentTimeMillis() - (it.reactedAt ?: 0L) <= CHURN_WINDOW) dao.restoreToShade(it.id)
            if (live) count(raw) { d -> incGrouped(d) }
            return IngestResult(it.id, PriorityLevel.fromName(it.priorityLevel))
        }

        // MC-5 rehearsal D4 (diagnostic only, behaviour unchanged): Android's post time is new for every post and update, so
        // the same key AND post time read with different words is one post read two ways (suspected: Android 15 hiding
        // sensitive text on one read and not the other). Content-free: where it was read, nothing else.
        if (runCatching { dao.latestByKey(raw.key)?.let { it.postedAt == raw.postedAt && it.contentHash != hash } }.getOrNull() == true)
            com.riyo.app.service.PilotLog.event("ingest_same_post_new_text", if (live) "live" else "catch_up")
        val recent = dao.countByPackageSince(raw.packageName, raw.postedAt - HOUR)
        val context = contextFor(raw, rules, recent, prefs.userName)
        val processed = processor.process(raw, context)

        val id = dao.insert(
            NotificationEntity(
                sbnKey = raw.key,
                packageName = raw.packageName,
                appName = raw.appName,
                title = raw.title,
                text = raw.text,
                subText = raw.subText,
                sender = raw.sender,
                isGroupConversation = raw.isGroupConversation,
                androidCategory = raw.androidCategory,
                appCategoryHint = raw.appCategoryHint,
                postedAt = raw.postedAt,
                category = processed.space.spaceId,          // effective Space: default name or custom id
                systemCategory = processed.classification.category.name,
                categorySource = processed.space.source.name,
                categoryConfidence = processed.classification.confidence,
                priorityScore = processed.priority.score,
                priorityLevel = processed.priority.level.name,
                scoreReasons = (listOf(categoryLine(processed.space, processed.classification.reason, spaceCatalog())) + processed.priority.reasons).joinToString("\n"),
                reasonCodes = Reason.store(processed.priority.codes),
                contentHash = hash,
                recentFromSameApp = recent,
                isDemo = raw.isDemo,
                modeAtArrival = prefs.mode.mode.name,
            ).withEvent(processed.event)
        )
        // Quiet collection: in a non-Normal mode, remember whether the mode held this back when it
        // arrived. The item is stored either way; only its attention treatment differs.
        if (prefs.mode.mode != AttentionMode.NORMAL) {
            dao.getById(id)?.let { stored ->
                val decision = ModePolicy.decide(stored.toDomain(), prefs.mode, System.currentTimeMillis())
                val held = decision.treatment == ModeTreatment.QUIET || decision.treatment == ModeTreatment.DEFER
                if (held) dao.update(stored.copy(heldByMode = true))
                when {
                    held -> count(raw) { incQuietedByMode(it) }
                    decision.why in PROTECTED_WHY && stored.toDomain().needsAttention -> count(raw) { incSurfacedDespiteMode(it) }
                }
            }
        }
        linkInstance(id)
        if (!raw.isDemo && LearningBoundary.allows(raw.packageName, raw.appName, raw.title, raw.text)) bumpBehavior(raw.packageName, raw.sender, raw.appName, raw.conversation?.takeIf { it.isGroup }?.behaviorKey) { copy(posted = posted + 1) }
        count(raw) { incCaptured(it) }
        // The user already took this very post out of the shade before Riyo stored it: record that now.
        earlyRemovals.remove(raw.key)?.takeIf { it.postTime == raw.postedAt && System.currentTimeMillis() - it.at <= EARLY_REMOVAL_MS }
            ?.let { recordSourceRemoved(raw.key, it.reaction, raw.postedAt, it.teach) }
        // A22: tell the (optional) records hook that a row was stored. It only starts work elsewhere and can never fail ingestion.
        onRowStored?.let { hook -> runCatching { hook(id, raw.postedAt) } }
        return IngestResult(id, processed.priority.level)
    }

    /**
     * Contract v4 Decision 4: put the new row [id] in its attention instance. A new instance, or the same one updated in
     * place; a meaningful transition supersedes the earlier instance; a completion settles the event (History only).
     */
    private suspend fun linkInstance(id: Long) {
        val n = dao.getById(id)?.toDomain() ?: return
        val now = n.postedAt                                    // judged as of the signal itself
        val recent = dao.getSince(n.postedAt - 2 * DAY).map { it.toDomain() }.filter { it.id != id && it.postedAt <= n.postedAt }
        val threads = EventThreads.link(recent + n)
        val thread = recent.filter { com.riyo.app.domain.engine.Instances.sameThread(it, n, threads) }
        val prev = thread.maxByOrNull { it.postedAt }
        fun openMembers(of: Long) = thread.filter { com.riyo.app.domain.engine.Instances.idOf(it) == of && !it.isPinned &&
            com.riyo.app.domain.engine.AttentionLifecycle.endReason(it, now) == null }.map { it.id }
        // DIO V1 (DD-1): does this message make its Communication Thread PERSISTENT? A Decision 4 (f) transition.
        val persistent = com.riyo.app.domain.engine.CommunicationThreads.becomesPersistent(
            conversationRows(n, recent), n, known(n, ruleDao.getAll().toDomainRules()))
        when (com.riyo.app.domain.engine.Instances.decide(prev, n, now, persistent)) {
            com.riyo.app.domain.engine.Transition.NONE -> Unit                                       // a promotion: no instance
            com.riyo.app.domain.engine.Transition.SETTLES -> {
                val open = thread.filter { !it.isPinned && com.riyo.app.domain.engine.AttentionLifecycle.endReason(it, now) == null }.map { it.id }
                dao.setInstanceEnd(open + id, com.riyo.app.domain.model.InstanceEnd.EVENT_SETTLED.ordinal)
                dao.setInstance(id, id)
            }
            com.riyo.app.domain.engine.Transition.MEANINGFUL -> {
                dao.setInstanceEnd(openMembers(com.riyo.app.domain.engine.Instances.idOf(prev!!)), com.riyo.app.domain.model.InstanceEnd.SUPERSEDED.ordinal)
                dao.setInstance(id, id)
            }
            com.riyo.app.domain.engine.Transition.NEW -> dao.setInstance(id, id)
            com.riyo.app.domain.engine.Transition.IN_PLACE -> dao.setInstance(id, com.riyo.app.domain.engine.Instances.idOf(prev!!))
        }
    }

    /** A mode switch happened (counted for diagnostics only; nothing else changes). */
    suspend fun countModeChange() {
        val day = dayKey(System.currentTimeMillis())
        statsDao.ensure(day)
        statsDao.incModeChanges(day)
    }

    /** The user pinned or 👍'd something a mode had held back: a sign the mode was too quiet. */
    private suspend fun countOverrideIfHeld(e: NotificationEntity) {
        if (!e.heldByMode || e.isDemo) return
        val day = dayKey(System.currentTimeMillis())
        statsDao.ensure(day)
        statsDao.incOverridesAfterMode(day)
    }

    /** The listener skipped a notification before it reached Riyo (ongoing, summary, media…). Paused (as at ingest): nothing. */
    suspend fun countFilteredAtSource(postedAt: Long) {
        val prefs = settings.current()
        if (!prefs.processingEnabled || prefs.captureLocked) return
        val day = dayKey(postedAt)
        statsDao.ensure(day)
        statsDao.incFilteredAtSource(day)
    }

    /**
     * S1 (OWNER-S1-APPROVAL-1012, OWNER-S1-DISTINCT-POSTS-1012): one live post the listener skipped. Own and paused:
     * nothing. "Don't collect" (by package, before [input] is read): "Ignored by policy" only. Otherwise "Skipped by the
     * listener" as before (every callback) and, for a distinct post, its class ([CaptureVerdictCache]).
     */
    suspend fun recordSkippedPost(packageName: String, key: String, postedAt: Long, ownPackage: String, input: () -> CaptureInput): CaptureVerdict {
        val prefs = settings.current()
        val paused = CaptureClassifier.isPaused(prefs.processingEnabled, prefs.captureLocked)
        // The rules table is read as ingest reads it (one small query); see the S1 report for a cache proposal.
        val excluded = !paused && packageName != ownPackage && isExcludedApp(packageName, ownPackage)
        val day = dayKey(postedAt)
        CaptureClassifier.gate(packageName, ownPackage, paused, excluded)?.let { v ->
            if (v.ignoreReason == CaptureIgnoreReason.EXCLUDED) { statsDao.ensure(day); statsDao.incIgnoredByPolicy(day) }
            return v
        }
        val out = captureCache.classify(key, input(), ownPackage, day)
        val classes = db.captureClasses()
        db.withTransaction {
            statsDao.ensure(day)
            statsDao.incFilteredAtSource(day)
            when (val ch = out.change) {
                CaptureVerdictCache.TallyChange.None -> Unit
                is CaptureVerdictCache.TallyChange.Add -> { classes.ensure(day); classes.inc(ch.captureClass, day) }
                is CaptureVerdictCache.TallyChange.Move -> { classes.ensure(ch.day); classes.dec(ch.from, ch.day); classes.inc(ch.to, ch.day) }
            }
        }
        return out.verdict
    }

    /**
     * N1: the "Don't collect" packages, in memory, so a skipped post does not read the rules table. Filled from the rules
     * Flow ([watchExclusions], started with the app). Null until the Flow has delivered, and again right after Riyo
     * itself changes a rule: then the table is read directly ([isExcludedApp]), so a post at start-up or just after a
     * rule change is never misclassified. Each Flow emission is refreshed with a read stamped by [exclusionGen]: a
     * refresh that a rule write overtook is dropped, never stored stale. Same meaning as [IngestPolicy.decide].
     */
    @Volatile private var excludedPackages: Set<String>? = null
    private var exclusionGen = 0L
    private val exclusionLock = Any()
    private val exclusionReads = java.util.concurrent.atomic.AtomicInteger()
    /** Tests only: how many skipped posts read the rules table directly. */
    internal val exclusionReadsForTests: Int get() = exclusionReads.get()
    /** Tests only: the in-memory set is in use. */
    internal val exclusionsReadyForTests: Boolean get() = excludedPackages != null

    /** Keep [excludedPackages] current from the rules Flow, for as long as [scope] lives. */
    fun watchExclusions(scope: kotlinx.coroutines.CoroutineScope): kotlinx.coroutines.Job = scope.launch {
        ruleDao.observeAll().collect {
            val gen = synchronized(exclusionLock) { exclusionGen }
            val set = IngestPolicy.excludedPackages(ruleDao.getAll().toDomainRules())
            synchronized(exclusionLock) { if (gen == exclusionGen) excludedPackages = set }
        }
    }

    /** Riyo wrote the rules table: use direct reads until the Flow brings the new rules. */
    private fun rulesChanged() = synchronized(exclusionLock) { exclusionGen++; excludedPackages = null }

    private suspend fun isExcludedApp(packageName: String, ownPackage: String): Boolean {
        excludedPackages?.let { return packageName in it }
        exclusionReads.incrementAndGet()
        return IngestPolicy.decide(packageName, true, ruleDao.getAll().toDomainRules(), ownPackage) == IngestPolicy.Decision.SKIP_EXCLUDED_APP
    }

    /** Android removed this notification: its next post is a new post for the per-class tally. */
    fun forgetCapturePost(key: String) = captureCache.forget(key)

    private suspend fun com.riyo.app.data.local.CaptureClassDao.inc(c: CaptureClass, day: String) = when (c) {
        CaptureClass.KEEP_LIVE -> incKeepLive(day)
        CaptureClass.ONGOING_UNCLASSIFIED -> incOngoingUnclassified(day)
        CaptureClass.GROUP_SUMMARY -> incGroupSummary(day)
        CaptureClass.MEDIA -> incMedia(day)
        CaptureClass.PROGRESS -> incProgress(day)
        CaptureClass.SERVICE_SYSTEM -> incServiceSystem(day)
        CaptureClass.EMPTY -> incEmpty(day)
    }

    private suspend fun com.riyo.app.data.local.CaptureClassDao.dec(c: CaptureClass, day: String) = when (c) {
        CaptureClass.KEEP_LIVE -> decKeepLive(day)
        CaptureClass.ONGOING_UNCLASSIFIED -> decOngoingUnclassified(day)
        CaptureClass.GROUP_SUMMARY -> decGroupSummary(day)
        CaptureClass.MEDIA -> decMedia(day)
        CaptureClass.PROGRESS -> decProgress(day)
        CaptureClass.SERVICE_SYSTEM -> decServiceSystem(day)
        CaptureClass.EMPTY -> decEmpty(day)
    }

    private suspend fun count(raw: RawNotification, inc: suspend StatsDao.(String) -> Unit) {
        if (raw.isDemo) return
        val day = dayKey(raw.postedAt)
        statsDao.ensure(day)
        statsDao.inc(day)
    }

    fun observeStats(sinceDays: Int = 30): Flow<List<DailyStats>> = observeStatsFrom(dayKey(System.currentTimeMillis() - sinceDays * DAY))

    /** The daily counters from [firstDay] (a local date, inclusive) on. Cloud-readiness G3: the UI reads them here, not from the DAO. */
    fun observeStatsSince(firstDay: java.time.LocalDate): Flow<List<DailyStats>> = observeStatsFrom(firstDay.toString())

    private fun observeStatsFrom(day: String): Flow<List<DailyStats>> =
        statsDao.observeSince(day).map { list ->
            list.map {
                DailyStats(it.day, it.captured, it.ignoredByPolicy, it.filteredAtSource, it.grouped,
                    it.modeChanges, it.quietedByMode, it.surfacedDespiteMode, it.overridesAfterMode)
            }
        }

    private fun dayKey(ts: Long): String = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    /**
     * The original notification left the shade, for the reason Android gave ([SourceRemoval.observe]).
     * Every row of it still in the shade gets the disposition (a chat's earlier messages share its key). Contract v4
     * Decision 2: the stored state is never touched, and only a tap teaches (+0.5 relevance, opened +1). [teach] false: a
     * tap on the item's group (OWNER-P0-ANSWERS-2-1012), recorded as opened but never counted as a tap on this item.
     */
    suspend fun recordSourceRemoved(key: String, reaction: ShadeReaction, postTime: Long? = null, teach: Boolean = true) {
        if (reaction == ShadeReaction.NONE) return
        // Session 24 on the OnePlus: an SMS swiped 1.4 s after it arrived reached Riyo before Riyo had stored it, so the
        // swipe was lost and the relay re-delivered it. Such a removal waits for that same post to be stored ([ingest]).
        // A chat reuses one key per conversation, so "not stored yet" means: no row of this key as new as the removed post.
        fun current(e: NotificationEntity?) = e?.takeIf { postTime == null || it.postedAt >= postTime }
        val entity = current(dao.latestByKey(key)) ?: run {
            if (postTime == null) return
            earlyRemovals[key] = EarlyRemoval(reaction, postTime, System.currentTimeMillis(), teach)
            val stored = current(dao.latestByKey(key)) ?: return           // stored meanwhile: apply it here instead
            earlyRemovals.remove(key)
            stored
        }
        val now = System.currentTimeMillis()
        // F1: a bulk clear or Riyo's own tidy never overwrites your app visit (it would bring the item back to Home).
        val changed = if (reaction == ShadeReaction.CLEARED_IN_BULK || reaction == ShadeReaction.CLEARED_BY_RIYO)
            dao.markWeakShadeReactionUpTo(key, reaction.ordinal, now, postTime ?: Long.MAX_VALUE, ShadeReaction.SEEN_IN_APP.ordinal)
        else if (postTime != null) dao.markShadeReactionUpTo(key, reaction.ordinal, now, postTime) else dao.markShadeReaction(key, reaction.ordinal, now)
        if (changed == 0 || entity.isDemo || !teach || !SourceRemoval.teaches(reaction)) return
        if (entity.learnable()) bumpBehavior(entity.packageName, entity.sender, entity.appName, entity.convKey()) {
            copy(opened = opened + 1)
        }
    }

    /**
     * NOTE 2: Riyo tidied [key] out of the shade at [at]: its rows posted up to then are recorded as Riyo's (CLEARED_BY_RIYO),
     * durably, so a later removal callback for them (after the in-memory mark expired, or a restart) changes nothing.
     */
    suspend fun recordRiyoTidied(key: String, at: Long) {
        dao.markWeakShadeReactionUpTo(key, ShadeReaction.CLEARED_BY_RIYO.ordinal, System.currentTimeMillis(), at, ShadeReaction.SEEN_IN_APP.ordinal)
    }

    /**
     * The notifications to take out of the shade now that [id] arrived (only with "Tidy the notification
     * shade" on): itself if Riyo is sure it's done with it, and, when it finished a real-world event,
     * that event's earlier notifications still in the shade. Decided by [ShadeTidy]; protected and
     * uncertain ones always stay.
     */
    /**
     * The stored rows a run of [tidyKeysFor] calls reads, loaded once (device session 9: reloading them per item made the
     * reconnect catch-up take 2 minutes). Valid while nothing new is stored: [covers] says when a call can use it.
     */
    class TidyWindow internal constructor(internal val since: Long, internal val rows: List<RiyoNotification>, internal val maxId: Long) {
        internal fun covers(id: Long, from: Long) = id <= maxId && from >= since
        /** Classifications of [rows], shared by every link over them (identical results, computed once). */
        internal val memo = EventThreads.LinkMemo()
    }

    suspend fun tidyWindow(oldestPostedAt: Long): TidyWindow {
        val since = oldestPostedAt - 7 * DAY
        val rows = dao.getSince(since).map { it.toDomain() }
        return TidyWindow(since, rows, rows.maxOfOrNull { it.id } ?: 0L)
    }

    suspend fun tidyKeysFor(id: Long, androidCategory: String?, window: TidyWindow? = null, timing: LongArray? = null): List<String> {
        var mark = System.nanoTime()
        fun lap(i: Int) { if (timing != null) { val t = System.nanoTime(); timing[i] += t - mark; mark = t } }
        val s = settings.current()
        val e = dao.getById(id) ?: return emptyList()
        // Apps you send straight to Riyo go through the relay (which tells you before it removes anything), not here.
        if (!s.autoClearNoise) return emptyList()
        val from = e.postedAt - 7 * DAY
        // The same rows getSince(from) returns, taken from the window when it covers them.
        val recent = if (window != null && window.covers(id, from)) {
            val fresh = e.toDomain()
            window.rows.filter { it.postedAt >= from }.map { if (it.id == id) fresh else it }   // this item as it is now
        } else dao.getSince(from).map { it.toDomain() }
        lap(0)                                                     // [0] rows: from the window or the database
        val threads = EventThreads.link(recent, window?.takeIf { it.covers(id, from) }?.memo)
        lap(1)                                                     // [1] linking those rows into threads
        val out = ArrayList<String>()
        if (com.riyo.app.domain.engine.ShadeTidy.decide(e.toDomain(), threads[id], true, androidCategory) == com.riyo.app.domain.engine.Disposition.DISMISS) out += e.sbnKey
        threads[id]?.takeIf { it.isSettled }?.items?.filter { it.id != id && it.reaction == ShadeReaction.NONE &&
            com.riyo.app.domain.engine.ShadeTidy.decide(it, threads[it.id], true) == com.riyo.app.domain.engine.Disposition.DISMISS }?.forEach { out += it.key }
        lap(2)                                                     // [2] the decisions
        return out.distinct()
    }

    /** After your ✓: those notifications may leave the shade too (switch on, nothing protected). Handled ≠ the event finished. */
    private suspend fun tidyHandled(ids: List<Long>) {
        if (ids.isEmpty() || !settings.current().autoClearNoise) return
        val keys = ids.mapNotNull { dao.getById(it)?.toDomain() }
            .filter { !it.isDemo && it.reaction == ShadeReaction.NONE && com.riyo.app.domain.engine.ShadeTidy.decide(it, null, true) == com.riyo.app.domain.engine.Disposition.DISMISS }
            .map { it.key }.distinct()
        if (keys.isNotEmpty()) runCatching { shade(keys) }
    }

    /**
     * You opened these in Riyo. With "Clear what you've seen" on, their copies leave the phone's notification
     * shade (Riyo keeps its record, and keeps them in Attention until you handle them). Protected items and
     * anything still needing action stay. Recorded as Riyo's own clearing, never as you handling it.
     */
    suspend fun seenInRiyo(ids: List<Long>) {
        if (ids.isEmpty() || !settings.current().autoClearNoise) return
        val keys = ids.mapNotNull { dao.getById(it)?.toDomain() }
            .filter { !it.isDemo && it.reaction == ShadeReaction.NONE &&
                com.riyo.app.domain.engine.ShadeTidy.decide(it, null, true, seenInRiyo = true) == com.riyo.app.domain.engine.Disposition.DISMISS }
            .map { it.key }.distinct()
        if (keys.isNotEmpty()) runCatching { shade(keys) }
    }

    /**
     * Relayed apps: you spent at least a few seconds in the app after it arrived (Android's usage records). Contract v4
     * Decision 2: APP_VISITED, a fact only: no state or prominence change and no learning. Its BUNDLE relay entries go;
     * ALERTs stay until acted on, tapped, swiped, settled or expired. Returns how many.
     */
    suspend fun reconcileSeenInApp(sessions: List<com.riyo.app.domain.behaviour.UsageSession>, now: Long = System.currentTimeMillis()): Int {
        if (sessions.isEmpty()) return 0
        val s = settings.current()
        val recent = dao.getSince(now - 2 * DAY).map { it.toDomain() }
        // Fix 3 (owner, OWNER-P0-ANSWERS-1012): every app. Opening an app after its item arrived records APP_VISITED, which
        // takes the item out of the Home flow (obligations stay). Not only apps Riyo relays.
        val seen = com.riyo.app.domain.engine.SeenInApp.matches(recent, sessions, recent.map { it.packageName }.toSet())
        val changed = seen.entries.sumOf { (id, at) -> dao.markSeenById(id, ShadeReaction.SEEN_IN_APP.ordinal, at) }
        if (!s.relayActive) return changed
        // The relay: apps whose notifications no longer show on the phone (A14: every app the relay covers) lose their
        // BUNDLE entries; ALERTs stay.
        val relayed = recent.filter { it.id in seen.keys && s.relayCovers(it.packageName) }.map { it.id }
        markRelayRemoved(relayed.mapNotNull { dao.getById(it) }.filter { it.relayState == RELAY_POSTED }.map { it.id })
        if (changed > 0) relayChanged(relayed)
        return changed
    }


    // ── Riyo relay (docs/RIYO_RELAY_ALGORITHM.md). Changes where a notification is shown, never how it ranks. ──

    /** V4 Amendment A14 rev 4 §2.1: after the switch-on every collected app moves; before it, nothing. */
    suspend fun relayCovers(pkg: String): Boolean = settings.current().relayCovers(pkg)

    /**
     * Whether non-ALERT moves are presented only as counts in Riyo's one quiet summary (the Pull dashboard). A14 rev 4 §2.5:
     * always, once relay is switched on (no per-app lines). Before the switch-on nothing moves; copies an older version left
     * showing keep the presentation they had (Pull mode or per-app lines) until they clear.
     */
    suspend fun pullMode(): Boolean = settings.current().let { it.relayOnSince != null || it.pullMode }

    /**
     * OWNER-RELAY-EXPIRY-REFRESH-1015: the first instant after [now] at which an item one of Riyo's copies presents stops
     * being presentable by time alone (it expires, e.g. a bill at due + 1 day under OD-1), or null when nothing a copy carries
     * can expire. The copies are re-evaluated then, quietly.
     */
    suspend fun relayNextExpiry(now: Long = System.currentTimeMillis()): Long? =
        dao.relayPostedPackages().flatMap { dao.relayPosted(it) }.also { relayRowsDecoded.addAndGet(it.size.toLong()) }.map { it.toDomain() }.filter { presentable(it, now) }
            .mapNotNull { AttentionLifecycle.expiresAt(it) }.filter { it >= now }.minOrNull()?.let { it + 1 }

    /** A19-7(c): when Contacts only ends by time (a future instant), for the optional inexact refresh; null when it has no end. */
    suspend fun contactsOnlyEnd(now: Long = System.currentTimeMillis()): Long? =
        settings.current().contactsOnly.let { if (it.enabled && it.untilAt > now) it.untilAt + 1 else null }

    /** Relay rows read (for the relay_represent_ms health line: a number, never content). */
    internal val relayRowsDecoded = java.util.concurrent.atomic.AtomicLong()

    /** Apps with something relayed (the dashboard reads [relayWaiting] for each). */
    suspend fun relayPostedPackages(): List<String> = dao.relayPostedPackages()

    /**
     * What to do with stored item [id] that just arrived. [canNotify] = Riyo can post its own notifications;
     * [limits] gives (alerts this hour, when this chat last alerted). Null when the item is gone.
     */
    suspend fun relayDecision(
        id: Long, androidCategory: String?, ongoing: Boolean, canNotify: Boolean,
        limits: (RiyoNotification) -> Pair<Int, Long?> = { 0 to null },
        now: Long = System.currentTimeMillis(),
        /** A14 §2.2(d): Android's FLAG_NO_CLEAR and FLAG_FOREGROUND_SERVICE on the original. */
        nonClearable: Boolean = false,
        foregroundService: Boolean = false,
        /** A14 §2.2(c): the original's buttons, read now, never stored. */
        actions: List<com.riyo.app.domain.engine.RelayAction> = emptyList(),
        /** A14 §2.2(b) and (d): the locale-independent redaction signal, call style and a full-screen intent. */
        contentHidden: Boolean = false,
        callStyle: Boolean = false,
        fullScreenIntent: Boolean = false,
        /** A14 §2.2(d) (Phase 2 C3): media (session or MediaStyle) and progress/download bars, whatever the category. */
        media: Boolean = false,
        progress: Boolean = false,
    ): Pair<RiyoNotification, com.riyo.app.domain.engine.RelayDecision>? {
        val s = settings.current()
        val e = dao.getById(id) ?: return null
        val n = e.toDomain()
        val covered = s.relayCovers(n.packageName)
        // Cancelling a notification takes every message showing under it: never when one of them stays on the phone (A14
        // §2.2(f): a code, hidden content, a ringing call or alarm).
        val shares = covered && dao.inShadeByKey(e.sbnKey).any { it.id != id &&
            com.riyo.app.domain.engine.RelayPolicy.staysOnPhone(it.toDomain(), it.androidCategory) }
        val rules = if (covered) ruleDao.getAll().toDomainRules() else emptyList()
        val recentRows = if (covered) dao.getSince(n.postedAt - 2 * DAY) else emptyList()
        // DIO V1 (DD-1..DD-3): KNOWN sender, PERSISTENT thread and reach eligibility, computed here, never stored.
        val senderKnown = covered && known(n, rules)
        val persistent = senderKnown && n.id in com.riyo.app.domain.engine.CommunicationThreads.persistentIds(
            conversationRows(n, recentRows.map { it.toDomain() }), { senderKnown })
        val reach = com.riyo.app.domain.engine.AttentionPlanner.reachEligible(n, senderKnown, persistent)
        // ALERT only for what Riyo itself surfaces as NOW: the planner's NOW, open, and not held by the current mode.
        val surfacedNow = com.riyo.app.domain.engine.AttentionPlanner.isOpen(n, now, reach) &&
            com.riyo.app.domain.engine.AttentionPlanner.bucket(n, now, reach = reach) == com.riyo.app.domain.engine.AttentionBucket.NOW &&
            com.riyo.app.domain.engine.ModePolicy.decide(n, s.mode, now).treatment == com.riyo.app.domain.engine.ModeTreatment.SURFACE
        val (alerts, lastForChat) = limits(n)
        // A19: Contacts only is on now (stored switch and end time against the clock). The sender is matched against the in-memory
        // set only; an unresolved set, an unreadable sender or any failure means "not allowed": the message is held, never lost.
        val contactsOnly = covered && s.contactsOnly.isOn(now)
        val senderAllowed = contactsOnly && runCatching {
            allowed?.ensureFresh(s.allowedContacts, s.contactsOnly.includeStarred)
            allowed?.isAllowed(n.sender) == true && com.riyo.app.domain.engine.RelayPolicy.senderReadable(n)
        }.getOrDefault(false)
        val c = com.riyo.app.domain.engine.RelayContext(
            // A14 rev 4 §2.1: no per-app switch, missed calls move, Pull mode is moot (the summary is the presentation).
            relayOff = emptySet(), missedCalls = true, canNotify = canNotify,
            mode = s.mode.mode, rules = rules,
            androidCategory = androidCategory, ongoing = ongoing, sharesWithProtected = shares,
            // Decision 1 + 4: an in-place update of an instance a relay is still presenting is never presented again.
            surfacedNow = surfacedNow, alreadyRelayed = e.relayState != RELAY_NONE || recentRows.any {
                it.id != id && (it.instanceId ?: it.id) == com.riyo.app.domain.engine.Instances.idOf(n) && (it.relayState == RELAY_POSTED || it.relayState == RELAY_ALERT) },
            alertsThisHour = alerts, lastAlertForChatAt = lastForChat, now = now,
            pullMode = false,
            senderKnown = senderKnown,
            nonClearable = nonClearable, foregroundService = foregroundService,
            // A14 §2.3: the stored row's time. A re-post with new content is a new row (new time); an unchanged re-post
            // de-duplicates onto the row Riyo already had, so it keeps its old time.
            postedBeforeRelayOn = s.postedBeforeRelayOn(n.postedAt), actions = actions,
            contentHidden = contentHidden, callStyle = callStyle, fullScreenIntent = fullScreenIntent, media = media, progress = progress,
            chosenOnly = if (s.relayOnSince == null) emptySet() else null,
            contactsOnly = contactsOnly, senderAllowed = senderAllowed,
        )
        return n to com.riyo.app.domain.engine.RelayPolicy.decide(n, c)
    }

    /**
     * Every row still showing under [key] is now presented by Riyo's relay (it is about to leave the shade). Returns the
     * ids, so a post that is not confirmed can put them back ([unmarkRelayed]).
     */
    suspend fun markRelayed(key: String, now: Long = System.currentTimeMillis(), alert: Boolean = false): List<Long> {
        val ids = dao.inShadeByKey(key).filter { it.relayState == RELAY_NONE }.map { it.id }
        if (ids.isNotEmpty()) { dao.markShadeReaction(key, ShadeReaction.RELAYED_BY_RIYO.ordinal, now); dao.setRelayState(ids, if (alert) RELAY_ALERT else RELAY_POSTED) }
        return ids
    }

    /** The stored relay state of row [id] (RELAY_NONE, RELAY_POSTED, RELAY_ALERT, RELAY_REMOVED), or null when the row is gone. */
    suspend fun relayStateOf(id: Long): Int? = dao.getById(id)?.relayState

    /** The relay was not confirmed: the original stays in the shade, as it was. */
    suspend fun unmarkRelayed(ids: List<Long>) { ids.forEach { dao.restoreToShade(it) }; if (ids.isNotEmpty()) dao.setRelayState(ids, RELAY_NONE) }

    /** The relay for these instances is gone (tapped, swiped, dealt with, expired): never re-posted (Decision 1). */
    suspend fun markRelayRemoved(ids: Collection<Long>) { if (ids.isNotEmpty()) dao.setRelayState(ids.toList(), RELAY_REMOVED) }

    /**
     * What Riyo's relay for [pkg] presents: posted and not removed, still OPEN (A14: kept-quiet items too, as quiet lines or,
     * in Pull mode, dashboard counts). Most recent first.
     * Anything posted that no longer qualifies is marked removed, so it can never come back.
     */
    suspend fun relayWaiting(pkg: String, now: Long = System.currentTimeMillis()): List<RiyoNotification> {
        val posted = dao.relayPosted(pkg).also { relayRowsDecoded.addAndGet(it.size.toLong()) }.map { it.toDomain() }
        val (keep, gone) = posted.partition { presentable(it, now) }
        markRelayRemoved(gone.map { it.id })
        return keep.sortedByDescending { it.postedAt }
    }

    /** What a relay may present: still OPEN, unread, not a sample (A14: kept-quiet items are presented too). */
    private fun presentable(n: RiyoNotification, now: Long): Boolean =
        !n.isDemo && !n.isRead && AttentionLifecycle.effectiveState(n, now) == AttentionState.OPEN

    /**
     * MC-1 post-first: what Riyo's copy must carry for [n] before anything is marked. [n] and the other rows still showing
     * under its Android notification (a chat's messages share one; [markRelayed] marks them all once the copy is
     * confirmed), each only if it is presentable and its relay was never removed (V4 D1). Empty = nothing to present, so
     * nothing may be cleared.
     */
    suspend fun relayPending(n: RiyoNotification, now: Long = System.currentTimeMillis()): List<RiyoNotification> {
        val self = dao.getById(n.id)?.takeIf { it.relayState != RELAY_REMOVED }?.toDomain()?.takeIf { presentable(it, now) } ?: return emptyList()
        val siblings = dao.inShadeByKey(self.key).filter { it.id != self.id && it.relayState == RELAY_NONE }.map { it.toDomain() }.filter { presentable(it, now) }
        return listOf(self) + siblings
    }

    /** What [relayInstance] found: ids a relay presents now, and how the instance's relay was removed. */
    data class RelayInstance(val presented: Set<Long>, val removedByYou: Boolean, val removedOtherwise: Boolean)

    /**
     * Contract v4 Decision 4, for an in-place update of an instance Riyo already relayed: the ids of that instance a relay
     * presents now (POSTED or ALERT, [id] included), and how its relay was removed (it is never presented again, V4 D1).
     * B1 (Phase 2 review of d13c3b1): a removal is YOURS only when the stored rows say so: you tapped or swiped Riyo's copy
     * (OPENED, RELAY_DISMISSED) or the original (DISMISSED), you saw it in its app (SEEN_IN_APP), you read it in Riyo, or
     * you set its state (stored state other than OPEN). Any other removal (start-up reconciliation after a reboot, crash or
     * force-stop: RELAYED_BY_RIYO, unread, OPEN) is [removedOtherwise]. Read from existing data only; nothing new is stored.
     */
    suspend fun relayInstance(id: Long): RelayInstance {
        val e = dao.getById(id) ?: return RelayInstance(emptySet(), removedByYou = false, removedOtherwise = false)
        val instance = com.riyo.app.domain.engine.Instances.idOf(e.toDomain())
        val rows = (dao.getSince(e.postedAt - 2 * DAY) + e).distinctBy { it.id }.filter { it.id == id || (it.instanceId ?: it.id) == instance }
        val removed = rows.filter { it.relayState == RELAY_REMOVED }
        val (yours, other) = removed.partition { removedByYou(it) }
        return RelayInstance(rows.filter { it.relayState == RELAY_POSTED || it.relayState == RELAY_ALERT }.map { it.id }.toSet(),
            removedByYou = yours.isNotEmpty(), removedOtherwise = other.isNotEmpty())
    }

    private fun removedByYou(e: NotificationEntity): Boolean =
        e.shadeReaction in USER_REACTIONS || e.isRead || e.attentionState != AttentionState.OPEN.name

    /** Something relayed still waits in Riyo's notifications (the seen-in-app watcher runs only then). */
    suspend fun hasRelayWaiting(now: Long = System.currentTimeMillis()): Boolean =
        dao.countWithReaction(ShadeReaction.RELAYED_BY_RIYO.ordinal, now - 2 * DAY) > 0

    /** When the newest relay copy still waiting was made, or null when none waits (N1: the fast seen-check's window). */
    suspend fun newestRelayWaitingAt(now: Long = System.currentTimeMillis()): Long? =
        dao.newestWithReaction(ShadeReaction.RELAYED_BY_RIYO.ordinal, now - 2 * DAY)

    /**
     * What to do after a restart with originals that were marked relayed: clear these keys (a copy carries them); these rows
     * were restored (original still showing, no copy); these rows became RELAY_REMOVED (original gone, no copy; MC-1).
     */
    data class RelayRecovery(val clear: List<String>, val restored: List<Long>, val removed: List<Long> = emptyList())

    /**
     * Contract v4 Decision 1, after Riyo stopped between marking, posting and confirming a relay: an original Android
     * still shows may be cleared only if a relay that carries that exact item is showing now ([presentedIds], read from
     * Riyo's own active notifications). Otherwise nothing presents it, so it is put back: the original stays.
     * Only marks made before [markedBefore] (the connection) are in question: a relay made since then is this run's own
     * and is confirmed by its own path, so evidence read earlier must not judge it.
     */
    suspend fun relayRecovery(shadeKeys: Collection<String>, presentedIds: Set<Long>, markedBefore: Long = Long.MAX_VALUE): RelayRecovery {
        val clear = ArrayList<String>(); val restored = ArrayList<Long>(); val removed = ArrayList<Long>()
        for (k in shadeKeys) {
            val ids = dao.relayedByKey(k).filter { (it.reactedAt ?: 0L) < markedBefore }.map { it.id }
            if (ids.isEmpty()) continue
            if (ids.any { it in presentedIds }) clear += k
            else { unmarkRelayed(ids); restored += ids }
        }
        // MC-1 start-up reconciliation (OWNER-INTEGRATE-2-1012 (5)): marked relayed by an earlier run, the original is gone
        // and no copy carries it. Nothing presents it and nothing may: RELAY_REMOVED, never re-posted (V4 D1). The item
        // itself stays in Riyo, as it was. The one Riyo summary is a count, not a per-item copy (signed A14 §2.5, which keeps
        // PM-4: it returns if swiped away and recounts; counts are not instances, V4:101): the rows it counts (POSTED) are left
        // as they are and recounted. Per-item ALERT copies follow the rule above.
        val shade = shadeKeys.toSet()
        val pull = pullMode()
        for (p in dao.relayPostedPackages()) for (e in dao.relayPosted(p)) {
            if (e.sbnKey in shade || e.id in presentedIds || (e.reactedAt ?: 0L) >= markedBefore) continue
            if (pull && e.relayState == RELAY_POSTED) continue
            removed += e.id
        }
        markRelayRemoved(removed)
        return RelayRecovery(clear, restored, removed)
    }

    /** Keys Android still shows whose latest row is marked relayed (diagnostics; recovery uses [relayRecovery]). */
    suspend fun relayedStillShowing(keys: Collection<String>): List<String> =
        keys.filter { k -> dao.latestByKey(k)?.let { it.shadeReaction == ShadeReaction.RELAYED_BY_RIYO.ordinal } == true }

    /**
     * You tapped (OPENED) or swiped away (DISMISSED) Riyo's notification carrying [ids]. Contract v4 Decision 2: a tap is
     * SOURCE_OPENED (as tapping the original, and it teaches the same +0.5); a swipe is RELAY_DISMISSED (teaches nothing).
     * Neither changes the attention state. Only what still waited is touched.
     */
    suspend fun reactedToRelay(pkg: String, ids: Collection<Long>, reaction: ShadeReaction, now: Long = System.currentTimeMillis()) {
        val waiting = relayWaiting(pkg, now).map { it.id }.toSet()
        val acted = ids.filter { it in waiting }
        val stored = if (reaction == ShadeReaction.DISMISSED) ShadeReaction.RELAY_DISMISSED else reaction
        acted.forEach { dao.markSeenById(it, stored.ordinal, now) }
        if (stored == ShadeReaction.OPENED) acted.mapNotNull { dao.getById(it) }.filter { !it.isDemo && it.learnable() }
            .distinctBy { it.packageName to it.sender }.forEach { e -> bumpBehavior(e.packageName, e.sender, e.appName, e.convKey()) { copy(opened = opened + 1) } }
        markRelayRemoved(acted)                                   // Decision 1: never re-posted for these instances
        relayRefresh(setOf(pkg))
    }

    /** Something changed for these items (seen, handled, reopened): Riyo's notifications for their apps catch up. */
    private suspend fun relayChanged(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        val s = settings.current()
        if (!s.relayActive) return
        val pkgs = ids.mapNotNull { dao.getById(it) }.filter { it.shadeReaction != ShadeReaction.NONE.ordinal }.map { it.packageName }.toSet()
        if (pkgs.isNotEmpty()) runCatching { relayRefresh(pkgs) }
    }


    /**
     * §8 Priority people and chats: who talked to you in the last 30 days (from Riyo's own notification history; no
     * call log), the ones you open most first, then the busiest. [PriorityCandidate.priority] = a Prioritize rule
     * already exists: the rules ARE the list.
     */
    suspend fun priorityCandidates(now: Long = System.currentTimeMillis()): List<PriorityCandidate> {
        val rules = ruleDao.getAll().toDomainRules()
        return dao.getSince(now - 30 * DAY).map { it.toDomain() }.filter { !it.isDemo && it.conversation != null }
            .groupBy { Triple(it.packageName, it.conversation!!.name, it.conversation!!.isGroup) }
            .map { (k, items) ->
                PriorityCandidate(k.first, items.first().appName, k.second, k.third, items.size,
                    engaged = items.count { it.isRead || it.reaction == ShadeReaction.OPENED || it.reaction == ShadeReaction.SEEN_IN_APP || it.state == AttentionState.HANDLED },
                    priority = com.riyo.app.domain.engine.RelayPolicy.isPriority(items.first(), rules))
            }
            .sortedWith(compareByDescending<PriorityCandidate> { it.priority }.thenBy { it.group }.thenByDescending { it.engaged }.thenByDescending { it.count })
    }

    /** Tick or untick a person (SENDER rule) or a group (CONVERSATION rule) as priority. */
    suspend fun setPriority(c: PriorityCandidate, on: Boolean) =
        setAttentionFor(if (c.group) RuleScope.CONVERSATION else RuleScope.SENDER, c.pkg, c.appName, c.name, if (on) RuleAction.PRIORITIZE else null)

    /** Every app that notified you this week (for "Straight to Riyo"): package, name, how many, busiest first. Never Riyo itself. */
    suspend fun notifyingApps(ownPackage: String, now: Long = System.currentTimeMillis()): List<Triple<String, String, Int>> =
        dao.getSince(now - 7 * DAY).map { it.toDomain() }.filter { !it.isDemo && it.packageName != ownPackage }
            .groupBy { it.packageName }.entries.sortedByDescending { it.value.size }.map { Triple(it.key, it.value.first().appName, it.value.size) }

    /** Apps that brought you conversations this week (candidates for "keep in Riyo only"), busiest first. */
    suspend fun conversationApps(now: Long = System.currentTimeMillis()): List<Pair<String, String>> =
        dao.getSince(now - 7 * DAY).map { it.toDomain() }.filter { !it.isDemo && it.conversation != null }
            .groupBy { it.packageName }.entries.sortedByDescending { it.value.size }.map { it.key to it.value.first().appName }

    /** Implicit feedback from the system shade: the user tapped (opened) or swiped away. */
    suspend fun recordShadeSignal(key: String, wasOpened: Boolean) =
        recordSourceRemoved(key, if (wasOpened) ShadeReaction.OPENED else ShadeReaction.DISMISSED)

    /**
     * F-A1 (owner, OWNER-P0-ANSWERS-1012): you tapped or swiped [stored] away, and this post came after that: the same
     * words posted again are a new arrival, not the item you already dealt with. A bulk clear, the app's own clear and
     * Riyo's relay or tidy are not your tap or swipe, so those re-posts stay merged (an app resync must not resurface).
     */
    private fun userRemovedBefore(stored: NotificationEntity, postedAt: Long): Boolean =
        stored.removedFromShade && stored.reactedAt?.let { postedAt > it } == true &&
            (stored.shadeReaction == ShadeReaction.OPENED.ordinal || stored.shadeReaction == ShadeReaction.DISMISSED.ordinal)

    private fun contentHash(raw: RawNotification): Int =
        (raw.title + "\u0000" + raw.text + (raw.messageAt?.let { "\u0000$it" } ?: "")).hashCode()

    // ---------------------------------------------------------------- user actions

    /**
     * Invariant 8: the evidence behind a learned ranking, in the user's own choices ("You opened 2 and marked 5 not
     * useful."). Null when Riyo has none to show. Person or chat first, then the app.
     */
    suspend fun learningEvidence(id: Long): String? {
        val e = dao.getById(id) ?: return null
        val rows = listOfNotNull(e.convKey()?.let { behaviorDao.get(e.packageName, it) }, e.sender?.let { behaviorDao.get(e.packageName, it) }, behaviorDao.get(e.packageName, ""))
        val b = rows.map { it.toSnapshot() }.firstOrNull { it.opened + it.useful + it.pinned + it.notUseful > 0 } ?: return null
        return com.riyo.app.domain.engine.LearningExplainer.describe(b)
    }

    /** One stored notification (for the listener's Phase 3C hold check). */
    suspend fun get(id: Long): RiyoNotification? = dao.getById(id)?.toDomain()

    suspend fun markOpened(id: Long) {
        val e = dao.getById(id) ?: return
        if (e.isRead) return
        dao.markRead(id)                         // opening it in Riyo teaches nothing (Contract v4 Decision 3)
        relayChanged(listOf(id))
    }

    /** PM-11 "All seen" on the Pull mode dashboard: read in Riyo, like opening each one. Teaches nothing, ends nothing. */
    suspend fun markAllSeen(ids: Collection<Long>) {
        val unread = ids.mapNotNull { dao.getById(it) }.filter { !it.isRead }.map { it.id }
        unread.forEach { dao.markRead(it) }
    }

    /**
     * 👍 / 👎. Updates learning memory and immediately re-ranks that app's notifications.
     * 👎 also dismisses the item (the user said it doesn't deserve attention); taking the 👎
     * back, or switching to 👍, reopens it.
     */
    suspend fun setFeedback(id: Long, value: Int) {
        val e = dao.getById(id) ?: return
        val old = e.feedback
        if (old == value) return
        dao.setFeedback(id, value)
        if (value == 1) countOverrideIfHeld(e)
        val dUseful = (if (value == 1) 1 else 0) - (if (old == 1) 1 else 0)
        val dNot = (if (value == -1) 1 else 0) - (if (old == -1) 1 else 0)
        bumpBehavior(e.packageName, e.sender, e.appName, e.convKey()) {
            copy(useful = (useful + dUseful).coerceAtLeast(0), notUseful = (notUseful + dNot).coerceAtLeast(0))
        }
        when {
            value == -1 -> applyAction(e, AttentionAction.DISMISS)
            old == -1 && AttentionState.fromStored(e.attentionState) == AttentionState.DISMISSED -> applyAction(e, AttentionAction.REOPEN)
        }
        rescore(dao.getByPackageSince(e.packageName, 0))
    }

    /** "Keep in Attention". Pinning something already handled or dismissed brings it back. */
    suspend fun setPinned(id: Long, pinned: Boolean) {
        val before = dao.getById(id) ?: return
        dao.setPinned(id, pinned)
        if (pinned) dao.getById(id)?.let {
            applyAction(it, AttentionAction.REOPEN)
            countOverrideIfHeld(it)
        }
        // Learning: Pin = +2 (Contract v4 Decision 3), its own count; un-pinning takes it back.
        if (before.isPinned != pinned && !before.isDemo) {
            bumpBehavior(before.packageName, before.sender, before.appName, before.convKey()) {
                copy(pinned = (this.pinned + if (pinned) 1 else -1).coerceAtLeast(0))
            }
            rescore(dao.getByPackageSince(before.packageName, 0))
        }
    }

    /** "Mark not important": un-pin, dismiss, and teach Riyo (counts as 👎 for this app/sender). */
    suspend fun markNotImportant(id: Long) {
        val e = dao.getById(id) ?: return
        dao.setPinned(id, false)
        if (e.feedback == -1) applyAction(e, AttentionAction.DISMISS) else setFeedback(id, -1)
        relayChanged(listOf(id))
    }

    /**
     * ✓ The user dealt with this instance: it ends, its relay goes, it stays in History. Contract v4 Decision 3: it
     * teaches nothing. Decision 4: only something Riyo surfaced is an instance; a kept-quiet item cannot be Handled.
     */
    suspend fun markHandled(id: Long) {
        val e = dao.getById(id) ?: return
        if (e.toDomain().keptQuiet()) return
        applyAction(e, AttentionAction.HANDLE)
        tidyHandled(listOf(id))
        relayChanged(listOf(id))
    }

    /**
     * ✓ Handled on a THREAD: every active notification in it becomes HANDLED (the normal lifecycle, no thread state).
     * Contract v4 Decision 3: it teaches nothing.
     */
    suspend fun markThreadHandled(ids: List<Long>) {
        val entities = ids.mapNotNull { dao.getById(it) }
        if (entities.all { it.toDomain().keptQuiet() }) return                   // kept quiet: not an instance (Decision 4)
        val changed = entities.filter { applyAction(it, AttentionAction.HANDLE) }
        tidyHandled(changed.map { it.id })
        relayChanged(ids)
    }

    /** "Not important" on a THREAD: every active notification in it is dismissed; learning counts it once. */
    suspend fun markThreadNotImportant(leadId: Long, ids: List<Long>) {
        ids.forEach { dao.setPinned(it, false) }
        markNotImportant(leadId)                                                  // 👎 once, on the lead
        ids.filter { it != leadId }.mapNotNull { dao.getById(it) }.forEach { applyAction(it, AttentionAction.DISMISS) }
        relayChanged(ids)
    }

    /** Undo a thread action: reopen them all. */
    suspend fun reopenThread(ids: List<Long>) {
        ids.mapNotNull { dao.getById(it) }.forEach { applyAction(it, AttentionAction.REOPEN) }
        relayChanged(ids)
    }

    /** Undo ✓ or "Not important" (✓ taught nothing, so there is nothing to take back). */
    suspend fun reopen(id: Long) {
        val e = dao.getById(id) ?: return
        applyAction(e, AttentionAction.REOPEN)
    }

    /** Applies a lifecycle action only if [AttentionLifecycle] allows it from the current state. */
    private suspend fun applyAction(e: NotificationEntity, action: AttentionAction): Boolean {
        val next = AttentionLifecycle.transition(AttentionState.fromStored(e.attentionState), action) ?: return false
        dao.setState(e.id, next.name, System.currentTimeMillis())
        // Resolved: any reminder or snooze on it has done its job.
        if (next != AttentionState.OPEN) reminderDao.cancelFor(e.id)
        return true
    }

    suspend fun delete(id: Long) = dao.delete(id)

    // ---------------------------------------------------------------- reminders & snooze (pre-Phase-3)

    /** Active reminders and snoozes by notification id (the latest one per item). */
    fun observeReminders(): Flow<Map<Long, Reminder>> = reminderDao.observeActive().map { list ->
        list.sortedBy { it.createdAt }.associate { it.notificationId to it.toDomain() }
    }

    /**
     * "Remind me at …" (REMIND) or "Snooze until …" (SNOOZE). Replaces any earlier one for the item.
     * Returns false when the time has passed or the item is already resolved. Shown inside Riyo when
     * due, and (Phase 5A) a REMIND also becomes one Riyo notification at its time (see ReminderAlerts).
     */
    suspend fun setReminder(id: Long, at: Long, kind: ReminderKind): Boolean {
        val e = dao.getById(id) ?: return false
        val now = System.currentTimeMillis()
        val recent = dao.getSince(e.postedAt - 10 * DAY).map { it.toDomain() }
        val threads = EventThreads.link(recent)
        Reminders.request(e.toDomain(), at, now, threads) ?: return false
        reminderDao.cancelFor(id)
        reminderDao.insert(ReminderEntity(notificationId = id, threadKey = threads[id]?.key, remindAt = at, createdAt = now, kind = kind.name))
        return true
    }

    suspend fun cancelReminder(id: Long) = reminderDao.cancelFor(id)

    // ---------------------------------------------------------------- setup backup (pre-Phase-3)

    /** Rules and custom Spaces for a local backup file (no notification content). */
    suspend fun exportSetup(modeSettings: Set<String>): SetupBackup = SetupBackup(ruleDao.getAll(), spaceDao.getAll(), modeSettings)

    /**
     * Adds what the backup has and this phone doesn't: custom Spaces (by id) and rules (skipping ones
     * already present). Nothing existing is overwritten or removed. Returns how many rules were added.
     */
    suspend fun importSetup(backup: SetupBackup): Int = logged {
        val spaces = spaceDao.getAll().map { it.id }.toSet()
        backup.spaces.filter { it.id !in spaces }.forEach { spaceDao.upsert(it) }
        fun RuleEntity.key() = listOf(scope, action, packageName, sender?.lowercase(), category, targetSpace)
        val existing = ruleDao.getAll().map { it.key() }.toSet()
        // "Don't collect" erases data when added; never apply it silently from a file.
        val added = backup.rules.filter { it.key() !in existing && it.action != "EXCLUDE" }
        added.forEach { ruleDao.insert(it.copy(id = 0)) }
        if (added.isNotEmpty()) rescoreAll()
        added.size
    }

    // ---------------------------------------------------------------- accuracy labels (pre-Phase-3)

    /** Your label for the accuracy check ("this should have been NOW"); null clears it. */
    suspend fun setExpectedLabel(id: Long, label: AttentionLabel?) = dao.setExpectedLabel(id, label?.name)

    // ---------------------------------------------------------------- rule history & undo (pre-Phase-3)

    fun observeRuleChanges(): Flow<List<RuleChange>> = ruleLogDao.observeRecent().map { list -> list.mapNotNull { it.toChange() } }

    /**
     * Undo one change: remove a rule that was added, or put back a rule that was removed. "Don't
     * collect" can be undone as a rule, but the notifications it erased are gone.
     */
    suspend fun undoRuleChange(logId: Long): Boolean {
        val e = ruleLogDao.get(logId) ?: return false
        if (e.undone) return false
        logDepth.incrementAndGet()                      // an undo is not itself a new change to log
        try {
            when (e.change) {
                CHANGE_ADDED -> ruleDao.delete(e.ruleId)
                CHANGE_REMOVED -> ruleDao.insert(
                    RuleEntity(scope = e.scope, action = e.action, packageName = e.packageName, sender = e.sender, category = e.category,
                        label = e.label, createdAt = System.currentTimeMillis(), targetSpace = e.targetSpace, origin = e.origin)
                )
            }
        } finally {
            logDepth.decrementAndGet()
        }
        ruleLogDao.markUndone(logId)
        rescoreAll()
        return true
    }

    private val logDepth = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * Records what a rule operation changed, by comparing the rules before and after it. Every path
     * that changes rules goes through here, so the log can't miss one; nested calls log once.
     */
    private suspend inline fun <T> logged(block: () -> T): T {
        if (logDepth.get() > 0) return block()
        logDepth.incrementAndGet()
        val before = ruleDao.getAll()
        try {
            return block()
        } finally {
            logDepth.decrementAndGet()
            recordRuleChanges(before)
        }
    }

    private suspend fun recordRuleChanges(before: List<RuleEntity>) {
        val old = before.associateBy { it.id }
        val new = ruleDao.getAll().associateBy { it.id }
        val now = System.currentTimeMillis()
        val entries = (new.keys - old.keys).map { new.getValue(it).toLog(CHANGE_ADDED, now) } +
            (old.keys - new.keys).map { old.getValue(it).toLog(CHANGE_REMOVED, now) }
        if (entries.isNotEmpty()) ruleLogDao.insertAll(entries)
    }

    private fun RuleEntity.toLog(change: String, at: Long) = RuleLogEntity(
        at = at, change = change, ruleId = id, scope = scope, action = action, packageName = packageName, sender = sender,
        category = category, label = label, targetSpace = targetSpace, origin = origin,
    )

    private fun RuleLogEntity.toChange(): RuleChange? {
        val rule = RuleEntity(ruleId, scope, action, packageName, sender, category, label, at, targetSpace, origin).toDomainOrNull() ?: return null
        return RuleChange(id = id, at = at, added = change == CHANGE_ADDED, undone = undone, rule = rule)
    }

    /**
     * Move to Space. Stores a personal override for this notification (the global classifier is
     * never touched). With [always], also adds a Space rule so future notifications from this app
     * (or, with [forSender], this sender) land there too, and re-files the app's other items.
     */
    suspend fun moveToSpace(id: Long, target: Category, always: Boolean = false, forSender: Boolean = false) =
        moveToSpace(id, target.name, always, forSender)

    /** Move to a default Space ("WORK") or a custom one ("custom:<uuid>"). */
    suspend fun moveToSpace(id: Long, targetId: String, always: Boolean = false, forSender: Boolean = false) {
        val e = dao.getById(id) ?: return
        if (always) {
            val sender = e.sender?.takeIf { forSender && it.isNotBlank() }
            setSpaceRule(e.packageName, e.appName, sender, targetId)    // re-files the app's rows via rescore
        }
        // Per-item choice is remembered on its own; the effective Space is derived in rescore.
        val fresh = dao.getById(id) ?: return
        dao.update(fresh.copy(overrideSpace = if (always) null else targetId))
        rescore(listOfNotNull(dao.getById(id)))
        // Learning: remember one-off corrections so repeated ones can become a suggestion.
        if (!always && !e.isDemo && targetId != e.category) {
            val current = correctionDao.get(e.packageName, "", targetId)
                ?: CorrectionEntity(packageName = e.packageName, sender = "", toSpace = targetId, appName = e.appName)
            correctionDao.upsert(current.copy(count = current.count + 1, appName = e.appName, updatedAt = System.currentTimeMillis()))
        }
    }

    fun observeAllCorrections(): Flow<List<Correction>> = correctionDao.observeAll().map { list ->
        list.map { Correction(it.packageName, it.appName, it.toSpace, it.count, it.declined) }
    }

    fun observeCorrections(packageName: String): Flow<List<Correction>> = correctionDao.observeFor(packageName).map { list ->
        list.map { Correction(it.packageName, it.appName, it.toSpace, it.count, it.declined) }
    }

    /** The user said yes to "Always put Naukri in Personal?": a rule that remembers it was learned. */
    suspend fun acceptSpaceSuggestion(packageName: String, appName: String, targetId: String) =
        setSpaceRule(packageName, appName, null, targetId, origin = RuleOrigin.LEARNED)

    /** "Not now": don't ask again for this app and Space. */
    suspend fun declineSpaceSuggestion(packageName: String, targetId: String) {
        correctionDao.get(packageName, "", targetId)?.let { correctionDao.upsert(it.copy(declined = true)) }
    }

    suspend fun setSpaceRule(packageName: String, appName: String, sender: String?, target: Category, origin: RuleOrigin = RuleOrigin.USER) =
        setSpaceRule(packageName, appName, sender, target.name, origin)

    /** "Always put <app/sender> in <Space>". One Space rule per app or sender; replaces the previous one. */
    suspend fun setSpaceRule(packageName: String, appName: String, sender: String?, targetId: String, origin: RuleOrigin = RuleOrigin.USER): Unit = logged {
        val scope = if (sender != null) RuleScope.SENDER else RuleScope.APP
        ruleDao.deleteSpaceRule(scope.name, packageName, sender)
        ruleDao.insert(
            RuleEntity(
                scope = scope.name, action = RuleAction.MOVE_TO_SPACE.name, packageName = packageName, sender = sender,
                category = null, label = sender?.let { "$it ($appName)" } ?: appName,
                createdAt = System.currentTimeMillis(), targetSpace = targetId, origin = origin.name,
            )
        )
        rescore(dao.getByPackage(packageName))
    }

    // ---------------------------------------------------------------- custom Spaces

    /** Custom Spaces as stored (enabled and disabled). */
    fun observeCustomSpaces(): Flow<List<CustomSpace>> = spaceDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun spaceCatalog(): SpaceCatalog = SpaceCatalog(spaceDao.getAll().map { it.toDomain() })

    private suspend fun activeCustom(): Set<String> = spaceCatalog().activeCustomIds

    /** Create a Space. Returns the check result; only [SpaceNameCheck.Ok] creates anything. */
    /** @param accent null = pick the next colour from the palette, so Spaces look distinct without asking. */
    suspend fun createSpace(name: String, icon: String = SpaceIcons.DEFAULT, accent: String? = null): Pair<SpaceNameCheck, CustomSpace?> {
        val existing = spaceDao.getAll().map { it.toDomain() }
        val check = SpaceNames.validate(name, existing)
        if (check !is SpaceNameCheck.Ok) return check to null
        val now = System.currentTimeMillis()
        val space = CustomSpace(
            id = SpaceIds.newCustomId(), name = check.name, icon = icon.takeIf { it in SpaceIcons.ALL } ?: SpaceIcons.DEFAULT,
            accent = accent?.takeIf { it in SpaceAccents.ALL } ?: SpaceAccents.ALL[existing.size % SpaceAccents.ALL.size],
            sortOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1, enabled = true, createdAt = now, updatedAt = now,
        )
        spaceDao.upsert(space.toEntity())
        return check to space
    }

    suspend fun renameSpace(id: String, name: String): SpaceNameCheck {
        val current = spaceDao.get(id) ?: return SpaceNameCheck.Blank
        val check = SpaceNames.validate(name, spaceDao.getAll().map { it.toDomain() }, renaming = id)
        if (check is SpaceNameCheck.Ok) spaceDao.upsert(current.copy(name = check.name, updatedAt = System.currentTimeMillis()))
        return check
    }

    suspend fun setSpaceAppearance(id: String, icon: String, accent: String) {
        val current = spaceDao.get(id) ?: return
        spaceDao.upsert(current.copy(
            icon = icon.takeIf { it in SpaceIcons.ALL } ?: current.icon,
            accent = accent.takeIf { it in SpaceAccents.ALL } ?: current.accent,
            updatedAt = System.currentTimeMillis(),
        ))
    }

    /** Move a custom Space one place up (-1) or down (+1) among custom Spaces. */
    suspend fun moveSpace(id: String, delta: Int) {
        val list = spaceDao.getAll().toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        list.add(j, list.removeAt(i))
        val now = System.currentTimeMillis()
        spaceDao.upsertAll(list.mapIndexed { index, s -> if (s.sortOrder == index) s else s.copy(sortOrder = index, updatedAt = now) })
    }

    /**
     * Disable (or re-enable) a Space. Reversible: nothing is deleted. While disabled, its items are
     * re-filed by the next layer (another rule, or Riyo's own choice); re-enabling puts them back.
     */
    suspend fun setSpaceEnabled(id: String, enabled: Boolean) {
        val current = spaceDao.get(id) ?: return
        spaceDao.upsert(current.copy(enabled = enabled, updatedAt = System.currentTimeMillis()))
        rescoreAll()
    }

    /**
     * Delete a custom Space. Notifications and History are never deleted: items in it are re-filed
     * deterministically (sender rule → app rule → Riyo's choice). Rules pointing at it, per-item
     * choices for it and learning about it are removed, because they would point nowhere.
     */
    suspend fun deleteSpace(id: String): Unit = logged {
        if (!SpaceIds.isCustom(id)) return                 // default Spaces can't be deleted
        db.withTransaction {
            spaceDao.delete(id)
            ruleDao.deleteForSpace(id)
            dao.clearOverrideSpace(id)
            correctionDao.deleteForSpace(id)
        }
        rescoreAll()
    }

    /**
     * The App rule sheet in one call: where the app's notifications go, how much attention they
     * get, and whether they are collected. Uses the existing lanes (one Space rule, one
     * priority/privacy rule per app); unchanged parts are left alone so no rule is rewritten needlessly.
     * "Don't collect" also erases what was stored (same privacy promise as before).
     */
    suspend fun applyAppRule(packageName: String, appName: String, spaceId: String?, attention: AppAttention, collect: Boolean): Unit = logged {
        val before = AppRules.stateFor(packageName, ruleDao.getAll().toDomainRules())
        if (spaceId != before.spaceId) {
            if (spaceId == null) clearSpaceRule(packageName, null) else setSpaceRule(packageName, appName, null, spaceId)
        }
        when {
            !collect -> if (before.collect) addRule(RuleScope.APP, RuleAction.EXCLUDE, appName, packageName = packageName)
            attention == AppAttention.NORMAL ->
                if (before.attention != AppAttention.NORMAL || !before.collect) clearRulesFor(RuleScope.APP, packageName = packageName)
            attention != before.attention || !before.collect -> addRule(
                RuleScope.APP, attention.action!!, appName, packageName = packageName,
            )
        }
    }

    /** "Remove rule" on the App rule sheet: the app's Space rule and its priority/privacy rule. */
    suspend fun removeAppRules(packageName: String): Unit = logged {
        ruleDao.deleteSpaceRule(RuleScope.APP.name, packageName, null)
        clearRulesFor(RuleScope.APP, packageName = packageName)        // also re-files and re-scores
    }

    suspend fun clearSpaceRule(packageName: String, sender: String?): Unit = logged {
        ruleDao.deleteSpaceRule(if (sender != null) RuleScope.SENDER.name else RuleScope.APP.name, packageName, sender)
        rescore(dao.getByPackage(packageName))
    }

    suspend fun addRule(
        scope: RuleScope,
        action: RuleAction,
        label: String,
        packageName: String? = null,
        /** A person's name, or for CONVERSATION rules the conversation name. */
        sender: String? = null,
        category: Category? = null,
        /** For Space-scoped rules on any Space (default name or custom id); overrides [category]. */
        spaceId: String? = null,
        origin: RuleOrigin = RuleOrigin.USER,
    ): Unit = logged {
        val key = spaceId ?: category?.name
        ruleDao.deleteForTarget(scope.name, packageName, sender, key)
        ruleDao.insert(
            RuleEntity(
                scope = scope.name, action = action.name, packageName = packageName, sender = sender,
                category = key, label = label, createdAt = System.currentTimeMillis(), origin = origin.name,
            )
        )
        // "Don't collect" is a privacy promise: also erase what was already stored about that app.
        if (action == RuleAction.EXCLUDE && packageName != null) {
            dao.deleteByPackage(packageName)
            correctionDao.deleteByPackage(packageName)
        }
        rescoreAll()
    }

    // ---------------------------------------------------------------- people & conversations (2C V2)

    /**
     * "Treat <person / conversation> as important?", from repeated ✓ and 👍. Suggestions only:
     * nothing becomes a rule until the user says yes.
     */
    fun observePrioritySuggestions(): Flow<List<PrioritySuggestion>> =
        combine(behaviorDao.observeAll(), ruleDao.observeAll()) { rows, rules ->
            PriorityLearning.suggestions(rows.map { it.toLearningRow() }, rules.toDomainRules())
        }

    /** Every learning row with its answer, for Diagnostics counts. */
    fun observeLearningRows(): Flow<List<LearningRow>> = behaviorDao.observeAll().map { rows -> rows.map { it.toLearningRow() } }

    suspend fun acceptPrioritySuggestion(s: PrioritySuggestion) {
        behaviorDao.setSuggestion(s.packageName, s.key, PriorityLearning.ANSWER_ACCEPTED)
        addRule(s.scope, RuleAction.PRIORITIZE, label = "${s.name} (${s.appName})", packageName = s.packageName, sender = s.name,
            origin = RuleOrigin.LEARNED)
    }

    suspend fun declinePrioritySuggestion(s: PrioritySuggestion) =
        behaviorDao.setSuggestion(s.packageName, s.key, PriorityLearning.ANSWER_DECLINED)

    /**
     * Set how Riyo treats one person or one conversation in one app: PRIORITIZE, NORMAL, QUIET or
     * MUTE (Ignore); null removes the setting so broader rules and Riyo's reading apply again.
     */
    suspend fun setAttentionFor(scope: RuleScope, packageName: String, appName: String, who: String, action: RuleAction?) {
        require(scope == RuleScope.SENDER || scope == RuleScope.CONVERSATION)
        if (action == null) clearRulesFor(scope, packageName = packageName, sender = who)
        else addRule(scope, action, label = "$who ($appName)", packageName = packageName, sender = who)
    }

    private fun BehaviorEntity.toLearningRow() = LearningRow(packageName, appName, sender, toSnapshot(), suggestion)

    suspend fun clearRulesFor(scope: RuleScope, packageName: String? = null, sender: String? = null, category: Category? = null, spaceId: String? = null): Unit = logged {
        ruleDao.deleteForTarget(scope.name, packageName, sender, spaceId ?: category?.name)
        rescoreAll()
    }

    /** DIO V1: remove one kind of rule for a sender (e.g. "Not a person") without touching the sender's other rules. */
    suspend fun removeRulesFor(scope: RuleScope, action: RuleAction, packageName: String, sender: String): Unit = logged {
        ruleDao.getAll().filter { it.scope == scope.name && it.action == action.name && it.packageName == packageName && it.sender.equals(sender, ignoreCase = true) }
            .forEach { ruleDao.delete(it.id) }
        rescoreAll()
    }

    suspend fun removeRule(id: Long): Unit = logged {
        ruleDao.delete(id)
        rescoreAll()
    }

    // ---------------------------------------------------------------- privacy & housekeeping

    suspend fun pruneOld(retentionDays: Int): Int {
        // Counters hold no content; keep 90 days of them for validation trends. Capture S4: the per-class counts go with them.
        val statsCutoff = dayKey(System.currentTimeMillis() - STATS_DAYS * DAY)
        statsDao.deleteBefore(statsCutoff)
        db.captureClasses().deleteBefore(statsCutoff)
        val removed = dao.deleteOlderThan(RetentionPolicy.cutoff(System.currentTimeMillis(), retentionDays))
        reminderDao.deleteOrphans()
        ruleLogDao.deleteBefore(System.currentTimeMillis() - STATS_DAYS * DAY)
        return removed
    }

    /**
     * After an upgrade from v0.1 (or an extractor improvement), re-read events for stored
     * rows and re-rank them. Runs on-device at startup; idempotent.
     */
    suspend fun backfillEvents(): Int {
        val stale = dao.needingEventExtraction(RuleBasedEventExtractor.VERSION)
        if (stale.isEmpty()) return 0
        val updated = stale.map { e -> e.withEvent(processor.extractEvent(e.toRaw(), e.scoringCategory())) }
        dao.updateAll(updated)
        rescore(updated)   // events can change the score (e.g. "due in 2 days")
        return stale.size
    }

    /**
     * A22: the retained REAL rows in a time window (for matching a stored payment to the owner's records and for suggestions). Read only.
     * Demo rows are excluded by the query itself, so no caller can forget it.
     */
    suspend fun rowsBetween(from: Long, to: Long): List<RiyoNotification> = dao.getRealBetween(from, to).map { it.toDomain() }

    /** A22: ids of the rows that still exist. */
    suspend fun allRowIds(): List<Long> = dao.allIds()

    /**
     * A22: called after a notification was stored, with its id and time. Set once by the container. It must never delay or fail
     * ingestion: it only starts work on the application scope, inside runCatching.
     */
    @Volatile var onRowStored: ((Long, Long) -> Unit)? = null

    /**
     * Delete history. Signed M4 DH-B (Mio MB-2 E-13, spec S-15): the five deletes run as ONE transaction, so a fault at any step
     * changes nothing; true when it committed, false when it failed (the dialog then says W-80 and nothing is reported deleted).
     * Cancellation is not a failure and is rethrown. The subscription and AutoPay records are not touched (K-012).
     */
    suspend fun deleteAllHistory(): Boolean = try {
        db.withTransaction {
            dao.deleteAll()
            reminderDao.deleteAll()
            // Decision 6: content, identifiers, per-sender rows, the event ledger and Lio candidate evidence. Per-app counts (B) stay.
            db.ledger().clearEvents()
            db.ledger().clearPersonDays()
            db.lio().clearCandidates()
        }
        true
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    /** "Forget this": what Riyo learned about one person or chat in one app (counts only) is gone; it starts again from zero. */
    suspend fun forgetBehavior(pkg: String, key: String) = behaviorDao.delete(pkg, key)

    suspend fun resetLearning() {
        behaviorDao.deleteAll()
        correctionDao.deleteAll()
        db.mioRecurring().deleteAllDismissals()          // A22: only the hashed "not a subscription" keys; records and entries stay
        rescoreAll()
    }

    suspend fun resetEverything() {
        try { db.withTransaction {
            dao.deleteAll()
            ruleDao.deleteAll()
            behaviorDao.deleteAll()
            correctionDao.deleteAll()
            statsDao.deleteAll()
            db.captureClasses().deleteAll()
            spaceDao.deleteAll()
            reminderDao.deleteAll()
            ruleLogDao.deleteAll()
            db.ledger().clearEvents()
            db.ledger().clearSourceDays()
            db.life().clearDays(); db.life().clearSnapshots(); db.life().clearRecognitions(); db.life().clearSteps()
            db.people().clearMoments(); db.people().clearPeople()
            db.lio().clearMemories(); db.lio().clearCandidates()
            db.mioRecurring().deleteAllPayments(); db.mioRecurring().deleteAllRecords(); db.mioRecurring().deleteAllDismissals()   // A22
        } } finally { rulesChanged() }   // after the commit (N1)
    }

    suspend fun loadDemoData() {
        dao.deleteDemo()
        DemoData.generate(System.currentTimeMillis()).forEach { ingest(it) }
    }

    suspend fun clearDemoData() = dao.deleteDemo()

    // ---------------------------------------------------------------- internals

    suspend fun rescoreAll() = rescore(dao.getSince(0))

    private suspend fun rescore(entities: List<NotificationEntity>) {
        if (entities.isEmpty()) return
        kotlinx.coroutines.withContext(computeDispatcher) { rescoreOffMain(entities) }
    }

    private suspend fun rescoreOffMain(entities: List<NotificationEntity>) {
        val rules = ruleDao.getAll().toDomainRules()
        val behavior = behaviorDao.getAll().associateBy { it.packageName to it.sender }
        val catalog = spaceCatalog()
        val profileName = settings.current().userName
        // Each app's recent history, for noise fingerprinting (in memory only).
        val since = (entities.minOf { it.postedAt }) - NoiseFingerprint.WINDOW_MS
        val history = entities.map { it.packageName }.distinct().associateWith { pkg -> NoiseFingerprint.Index(dao.getByPackageSince(pkg, since).map { it.toDomain() }) }
        val changed = entities.mapNotNull { original ->
            val raw = original.toRaw()
            val ctx = ScoringContext(
                rules = rules,
                appBehavior = behavior[original.packageName to ""]?.toSnapshot(),
                senderBehavior = original.sender?.let { behavior[original.packageName to it]?.toSnapshot() },
                conversationBehavior = original.convKey()?.let { behavior[original.packageName to it]?.toSnapshot() },
                recentFromSameApp = original.recentFromSameApp,
                hourOfDay = hourOf(original.postedAt),
                activeCustomSpaces = catalog.activeCustomIds,
                dayOfWeek = dayOf(original.postedAt),
                profileName = profileName,
            ).withPattern(original.title, original.text, original.postedAt, history.getValue(original.packageName), original.id)
                .withContact(original.sender)
            // Personal Space layer, derived every time: the user's per-item choice (kept in
            // overrideSpace), then Space rules, then the classifier. Invalid targets are skipped.
            val system = Category.fromName(original.systemCategory.ifEmpty { original.scoringCategory().name })
            val space = SpaceResolver.resolveId(system, original.packageName, original.sender, rules, original.overrideSpace, catalog.activeCustomIds)
            var e = original.copy(category = space.spaceId, categorySource = space.source.name)
            if (space.space != original.scoringCategory()) e = e.withEvent(processor.extractEvent(raw, space.space))   // money parsing depends on it

            val result = processor.rescore(raw, space.space, ctx, space.spaceId)
            val oldCategoryLine = original.scoreReasons.lineSequence().firstOrNull { it.startsWith("Category:") }
            val categoryLine = if (space.source == CategorySource.SYSTEM) oldCategoryLine else categoryLine(space, "", catalog)
            val reasons = (listOfNotNull(categoryLine) + result.reasons).joinToString("\n")
            val codes = Reason.store(result.codes)
            if (e == original && result.score == e.priorityScore && result.level.name == e.priorityLevel &&
                reasons == e.scoreReasons && codes == e.reasonCodes) null
            else e.copy(priorityScore = result.score, priorityLevel = result.level.name, scoreReasons = reasons, reasonCodes = codes)
        }
        if (changed.isNotEmpty()) dao.updateAll(changed)
    }

    private suspend fun contextFor(raw: RawNotification, rules: List<Rule>, recent: Int, profileName: String? = null) = ScoringContext(
        rules = rules,
        appBehavior = behaviorDao.get(raw.packageName, "")?.toSnapshot(),
        senderBehavior = raw.sender?.let { behaviorDao.get(raw.packageName, it)?.toSnapshot() },
        conversationBehavior = raw.conversation?.takeIf { it.isGroup }?.let { behaviorDao.get(raw.packageName, it.behaviorKey)?.toSnapshot() },
        recentFromSameApp = recent,
        hourOfDay = hourOf(raw.postedAt),
        activeCustomSpaces = activeCustom(),
        dayOfWeek = dayOf(raw.postedAt),
        profileName = profileName,
    ).withPattern(raw.title, raw.text, raw.postedAt,
        kotlinx.coroutines.withContext(computeDispatcher) { NoiseFingerprint.Index(dao.getByPackageSince(raw.packageName, raw.postedAt - NoiseFingerprint.WINDOW_MS).map { it.toDomain() }) })
        .withContact(raw.sender)

    private fun ScoringContext.withPattern(title: String, text: String, postedAt: Long, history: NoiseFingerprint.Index, selfId: Long = -1): ScoringContext {
        val (repeats, engaged) = NoiseFingerprint.repeatsOf(title, text, postedAt, history, selfId)
        return copy(templateRepeats = repeats, templateEngaged = engaged)
    }

    /**
     * The optional contacts check (null when recognition is off). DIO V1 (DD-3): also for the member who wrote in a group,
     * so a mention can be KNOWN; the engine still gives the +8 to direct messages only.
     */
    private fun ScoringContext.withContact(sender: String?): ScoringContext =
        if (sender.isNullOrBlank()) this else copy(senderIsContact = runCatching { contacts.isContact(sender) }.getOrNull())

    /** DIO V1 (DD-3): KNOWN sender, from the stored contact code and the user's rules. Computed, never stored. */
    private fun known(n: RiyoNotification, rules: List<Rule>): Boolean = com.riyo.app.domain.engine.Known.of(n, rules)

    /** DIO V1 (DD-1): the rows of [n]'s own conversation among [rows], oldest first. */
    private fun conversationRows(n: RiyoNotification, rows: List<RiyoNotification>): List<RiyoNotification> {
        val tid = com.riyo.app.domain.engine.ThreadResolver.threadId(n)
        if (!com.riyo.app.domain.engine.ThreadResolver.isConversation(tid)) return emptyList()
        return rows.filter { com.riyo.app.domain.engine.ThreadResolver.threadId(it) == tid }.sortedWith(compareBy<RiyoNotification> { it.postedAt }.thenBy { it.id })
    }

    private fun dayOf(ts: Long) = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).dayOfWeek.value

    /** The group conversation's learning key, or null for direct chats and non-chats. */
    private fun NotificationEntity.convKey(): String? =
        Conversation.of(isGroupConversation, title, sender)?.takeIf { it.isGroup }?.behaviorKey

    /** Updates the app-level, (if known) the sender-level and (for groups) the conversation-level learning rows. */
    private suspend fun bumpBehavior(
        pkg: String, sender: String?, appName: String, conversationKey: String? = null, change: BehaviorEntity.() -> BehaviorEntity,
    ) {
        db.withTransaction {
            val now = System.currentTimeMillis()
            listOfNotNull("", sender?.takeIf { it.isNotBlank() }, conversationKey).forEach { s ->
                val current = behaviorDao.get(pkg, s)?.decayed(now) ?: BehaviorEntity(packageName = pkg, sender = s, appName = appName)
                behaviorDao.upsert(current.change().copy(updatedAt = now, appName = appName))
            }
        }
    }

    private fun hourOf(ts: Long) = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).hour

    /** First line of the technical Details: who decided the Space. */
    private fun categoryLine(space: SpaceResolution, systemReason: String, catalog: SpaceCatalog): String = when (space.source) {
        CategorySource.SYSTEM -> "Category: $systemReason"
        CategorySource.RULE -> "Category: ${catalog.label(space.spaceId)}, by your rule for ${space.rule?.label ?: "this app"}"
        CategorySource.OVERRIDE -> "Category: ${catalog.label(space.spaceId)}, moved by you"
    }

    companion object {
        const val HOUR = 60 * 60 * 1000L
        const val DAY = 24 * HOUR
        /** A re-post with the same key and content within this long is the same item. */
        const val REPOST_WINDOW = 6 * HOUR
        /** How long a removal may wait for its post to be stored. */
        const val EARLY_REMOVAL_MS = 60_000L
        const val RELAY_NONE = 0
        /** B1: shade reactions that are yours (a tap or swipe of the original or of Riyo's copy, seen in its app). */
        private val USER_REACTIONS = setOf(ShadeReaction.OPENED.ordinal, ShadeReaction.DISMISSED.ordinal, ShadeReaction.RELAY_DISMISSED.ordinal, ShadeReaction.SEEN_IN_APP.ordinal)
        const val RELAY_POSTED = 1
        const val RELAY_REMOVED = 2
        /** Presented as an ALERT: an app visit does not clear it (Contract v4 Decision 2). */
        const val RELAY_ALERT = 3
        /** Taken down by its app and put straight back within this long = never really left. */
        const val CHURN_WINDOW = 10_000L
        const val STATS_DAYS = 90L
        /** Surfaced in a non-Normal mode because of safety, your pin, time-sensitivity or your rule. */
        const val CHANGE_ADDED = "ADDED"
        const val CHANGE_REMOVED = "REMOVED"
        private val PROTECTED_WHY = setOf(ModeWhy.SAFETY, ModeWhy.YOUR_PIN, ModeWhy.TIME_SENSITIVE, ModeWhy.YOUR_RULE)
    }
}

// ---------------------------------------------------------------- mappers

private fun NotificationEntity.withEvent(event: ExtractedEvent?) = copy(
    eventType = event?.type?.name,
    eventTitle = event?.title,
    eventAmount = event?.amount,
    eventDueAt = event?.dueAt,
    eventCounterparty = event?.counterparty,
    eventAction = event?.action?.name,
    eventVersion = RuleBasedEventExtractor.VERSION,
)

private fun NotificationEntity.toEvent(): ExtractedEvent? {
    val type = EventType.fromName(eventType) ?: return null
    return ExtractedEvent(
        type = type, title = eventTitle ?: type.label, amount = eventAmount, dueAt = eventDueAt,
        counterparty = eventCounterparty, action = SuggestedAction.fromName(eventAction),
    )
}

/** Inside the privacy learning boundary (docs/RIYO_PRIVACY_LEARNING_BOUNDARY.md): implicit signals may teach Riyo. */
private fun NotificationEntity.learnable() = LearningBoundary.allows(packageName, appName, title, text)

private fun BehaviorEntity.toSnapshot() = BehaviorSnapshot(posted, opened, dismissed, useful, notUseful, handled, pinned)

private fun NotificationEntity.toRaw() = RawNotification(
    key = sbnKey, packageName = packageName, appName = appName, title = title, text = text,
    subText = subText, sender = sender, isGroupConversation = isGroupConversation,
    androidCategory = androidCategory, appCategoryHint = appCategoryHint, postedAt = postedAt, isDemo = isDemo,
)

/**
 * What Riyo understands the item to be (for scoring and parsing): the effective Space when it is a
 * default Space, otherwise the system classification (custom Spaces are organisation, not meaning).
 */
internal fun NotificationEntity.scoringCategory(): Category =
    if (SpaceIds.isCustom(category)) Category.fromName(systemCategory.ifEmpty { Category.OTHER.name }) else Category.fromName(category)

private fun SpaceEntity.toDomain() = CustomSpace(id, name, icon, accent, sortOrder, enabled, createdAt, updatedAt)
private fun CustomSpace.toEntity() = SpaceEntity(id, name, icon, accent, sortOrder, enabled, createdAt, updatedAt)

fun NotificationEntity.toDomain() = RiyoNotification(
    id = id, key = sbnKey, packageName = packageName, appName = appName, title = title, text = text,
    sender = sender, postedAt = postedAt, category = scoringCategory(), score = priorityScore,
    level = PriorityLevel.fromName(priorityLevel), reasons = scoreReasons.lines().filter { it.isNotBlank() },
    isRead = isRead, isPinned = isPinned, feedback = feedback, isDemo = isDemo,
    event = toEvent(),
    reaction = ShadeReaction.entries.getOrElse(shadeReaction) { ShadeReaction.NONE },
    reactedAt = reactedAt,
    state = AttentionState.fromStored(attentionState),
    stateChangedAt = stateChangedAt,
    reasonCodes = Reason.parse(reasonCodes),
    systemCategory = Category.fromName(systemCategory.ifEmpty { scoringCategory().name }),
    categorySource = CategorySource.fromName(categorySource),
    customSpaceId = category.takeIf { SpaceIds.isCustom(it) },
    modeAtArrival = AttentionMode.fromName(modeAtArrival),
    heldByMode = heldByMode,
    isGroupConversation = isGroupConversation,
    expectedLabel = com.riyo.app.domain.model.AttentionLabel.fromName(expectedLabel),
    instanceId = instanceId,
    instanceEnd = com.riyo.app.domain.model.InstanceEnd.of(instanceEnd),
)

/** Default Spaces are stored by name; custom Spaces by "custom:<uuid>" in the same TEXT columns. */
/**
 * DIO V1 P2, rollback safety (owner OWNER-P2-P5-AUTH, 2026-10-09; M-a hazard H1). A stored action this build does not know
 * (written by a newer build, read after a rollback) has no effect: the row is skipped on read and left in storage as it is.
 * It is never read as MUTE, which would silently mute a sender the user never muted.
 */
fun RuleEntity.toDomainOrNull(): Rule? {
    val known = runCatching { RuleAction.valueOf(action) }.getOrNull() ?: return null
    return Rule(
        id = id,
        scope = runCatching { RuleScope.valueOf(scope) }.getOrDefault(RuleScope.APP),
        action = known,
        packageName = packageName, sender = sender,
        category = category?.takeUnless { SpaceIds.isCustom(it) }?.let { Category.fromName(it) },
        label = label, createdAt = createdAt,
        targetSpace = targetSpace?.takeUnless { SpaceIds.isCustom(it) }?.let { Category.fromName(it) },
        origin = RuleOrigin.fromName(origin),
        customSpaceId = targetSpace?.takeIf { SpaceIds.isCustom(it) } ?: category?.takeIf { SpaceIds.isCustom(it) },
    )
}

/** The rules this build can apply; rows with an unknown action are skipped (P2). */
fun List<RuleEntity>.toDomainRules(): List<Rule> = mapNotNull { it.toDomainOrNull() }

private fun ReminderEntity.toDomain() = Reminder(id, notificationId, threadKey, remindAt, ReminderKind.fromName(kind))

/** A person or chat you might mark as priority (Settings → Notifications → Priority people & chats). */
data class PriorityCandidate(
    val pkg: String,
    val appName: String,
    val name: String,
    val group: Boolean,
    /** Messages in the last 30 days, and how many of them you opened, saw or handled. */
    val count: Int,
    val engaged: Int,
    val priority: Boolean,
)

/**
 * DECAY (docs/RIYO_PERSONAL_INTELLIGENCE_ARCHITECTURE.md §4): what you did with someone's notifications fades with a
 * 30-day half-life, so a pattern you've left behind stops steering Riyo. Applied when the row is next touched, after a
 * week of quiet. Your explicit 👍 / 👎 never fade: they are your words, not Riyo's inference.
 */
internal fun BehaviorEntity.decayed(now: Long): BehaviorEntity {
    val age = now - updatedAt
    if (updatedAt <= 0 || age < 7 * 86_400_000L) return this
    val f = Math.pow(0.5, age / (30 * 86_400_000.0))
    fun Int.fade() = (this * f).toInt()
    return copy(posted = posted.fade(), opened = opened.fade(), dismissed = dismissed.fade(), handled = handled.fade())
}

/** Contract v4 Decision 4: held quietly (low or filtered, not pinned) is not an attention instance and cannot be Handled. */
private fun RiyoNotification.keptQuiet(): Boolean = level.isFiltered && !isPinned
