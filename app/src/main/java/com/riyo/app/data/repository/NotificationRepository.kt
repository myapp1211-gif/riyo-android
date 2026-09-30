package com.riyo.app.data.repository

import androidx.room.withTransaction
import com.riyo.app.data.local.BehaviorEntity
import com.riyo.app.data.local.NotificationEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.RuleEntity
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.domain.engine.AttentionAction
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.domain.engine.DemoData
import com.riyo.app.domain.model.AttentionState
import com.riyo.app.domain.engine.IngestPolicy
import com.riyo.app.domain.engine.RetentionPolicy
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import java.time.Instant
import java.time.ZoneId

data class IngestResult(val id: Long, val level: PriorityLevel)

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
    private val settings: SettingsRepository,
    private val processor: NotificationProcessor = NotificationProcessor(),
) {
    private val dao = db.notifications()
    private val ruleDao = db.rules()
    private val behaviorDao = db.behavior()
    private val ingestLock = Mutex()

    // ---------------------------------------------------------------- reads

    /** Everything in the retention window (max 30 days); pruning enforces the user's setting. */
    fun observeAll(): Flow<List<RiyoNotification>> =
        dao.observeSince(System.currentTimeMillis() - 30L * DAY).map { list -> list.map { it.toDomain() } }

    fun observeNotification(id: Long): Flow<RiyoNotification?> = dao.observeById(id).map { it?.toDomain() }

    fun observeRules(): Flow<List<Rule>> = ruleDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeStoredCount(): Flow<Int> = dao.observeCount()

    fun observeLearned(): Flow<List<LearnedPreference>> = behaviorDao.observeAll().map { list ->
        list.map {
            val snap = it.toSnapshot()
            LearnedPreference(
                packageName = it.packageName,
                sender = it.sender.ifEmpty { null },
                displayName = if (it.sender.isEmpty()) it.appName else "${it.sender} · ${it.appName}",
                snapshot = snap,
                adjustment = com.riyo.app.domain.engine.RuleBasedPriorityEngine.behaviorAdjustment(snap),
            )
        }
    }

    // ---------------------------------------------------------------- capture pipeline

    suspend fun ingest(raw: RawNotification): IngestResult? {
        ingestLock.lock()
        try {
            return ingestLocked(raw)
        } finally {
            ingestLock.unlock()
        }
    }

    private suspend fun ingestLocked(raw: RawNotification): IngestResult? {
        val prefs = settings.current()
        val rules = ruleDao.getAll().map { it.toDomain() }
        // Privacy gate first: nothing is written unless the policy says STORE.
        if (IngestPolicy.decide(raw.packageName, prefs.processingEnabled, rules) != IngestPolicy.Decision.STORE) return null

        // Apps re-post the same notification (updates, re-alerts). Same key + same content = same item.
        val hash = (raw.title + "\u0000" + raw.text).hashCode()
        dao.latestByKey(raw.key)?.let { if (it.contentHash == hash) return IngestResult(it.id, PriorityLevel.fromName(it.priorityLevel)) }

        val recent = dao.countByPackageSince(raw.packageName, raw.postedAt - HOUR)
        val context = contextFor(raw, rules, recent)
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
                category = processed.classification.category.name,
                categoryConfidence = processed.classification.confidence,
                priorityScore = processed.priority.score,
                priorityLevel = processed.priority.level.name,
                scoreReasons = (listOf("Category: ${processed.classification.reason}") + processed.priority.reasons).joinToString("\n"),
                reasonCodes = Reason.store(processed.priority.codes),
                contentHash = hash,
                recentFromSameApp = recent,
                isDemo = raw.isDemo,
            ).withEvent(processed.event)
        )
        if (!raw.isDemo) bumpBehavior(raw.packageName, raw.sender, raw.appName) { copy(posted = posted + 1) }
        return IngestResult(id, processed.priority.level)
    }

    /** Implicit feedback from the system shade: the user tapped (opened) or swiped away. */
    suspend fun recordShadeSignal(key: String, wasOpened: Boolean) {
        val entity = dao.latestByKey(key) ?: return
        val reaction = if (wasOpened) ShadeReaction.OPENED else ShadeReaction.DISMISSED
        dao.markShadeReaction(key, reaction.ordinal, System.currentTimeMillis())
        bumpBehavior(entity.packageName, entity.sender, entity.appName) {
            if (wasOpened) copy(opened = opened + 1) else copy(dismissed = dismissed + 1)
        }
    }

    // ---------------------------------------------------------------- user actions

    suspend fun markOpened(id: Long) {
        val e = dao.getById(id) ?: return
        if (e.isRead) return
        dao.markRead(id)
        if (!e.isDemo) bumpBehavior(e.packageName, e.sender, e.appName) { copy(opened = opened + 1) }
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
        val dUseful = (if (value == 1) 1 else 0) - (if (old == 1) 1 else 0)
        val dNot = (if (value == -1) 1 else 0) - (if (old == -1) 1 else 0)
        bumpBehavior(e.packageName, e.sender, e.appName) {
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
        dao.setPinned(id, pinned)
        if (pinned) dao.getById(id)?.let { applyAction(it, AttentionAction.REOPEN) }
    }

    /** "Mark not important": un-pin, dismiss, and teach Riyo (counts as 👎 for this app/sender). */
    suspend fun markNotImportant(id: Long) {
        val e = dao.getById(id) ?: return
        dao.setPinned(id, false)
        if (e.feedback == -1) applyAction(e, AttentionAction.DISMISS) else setFeedback(id, -1)
    }

    /** ✓ The user dealt with it. It leaves Attention and stays in History. */
    suspend fun markHandled(id: Long) { dao.getById(id)?.let { applyAction(it, AttentionAction.HANDLE) } }

    /** Undo ✓ or "Not important". */
    suspend fun reopen(id: Long) { dao.getById(id)?.let { applyAction(it, AttentionAction.REOPEN) } }

    /** Applies a lifecycle action only if [AttentionLifecycle] allows it from the current state. */
    private suspend fun applyAction(e: NotificationEntity, action: AttentionAction): Boolean {
        val next = AttentionLifecycle.transition(AttentionState.fromStored(e.attentionState), action) ?: return false
        dao.setState(e.id, next.name, System.currentTimeMillis())
        return true
    }

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun addRule(
        scope: RuleScope,
        action: RuleAction,
        label: String,
        packageName: String? = null,
        sender: String? = null,
        category: Category? = null,
    ) {
        ruleDao.deleteForTarget(scope.name, packageName, sender, category?.name)
        ruleDao.insert(
            RuleEntity(
                scope = scope.name, action = action.name, packageName = packageName, sender = sender,
                category = category?.name, label = label, createdAt = System.currentTimeMillis(),
            )
        )
        // "Don't collect" is a privacy promise: also erase what was already stored.
        if (action == RuleAction.EXCLUDE && packageName != null) dao.deleteByPackage(packageName)
        rescoreAll()
    }

    suspend fun clearRulesFor(scope: RuleScope, packageName: String? = null, sender: String? = null, category: Category? = null) {
        ruleDao.deleteForTarget(scope.name, packageName, sender, category?.name)
        rescoreAll()
    }

    suspend fun removeRule(id: Long) {
        ruleDao.delete(id)
        rescoreAll()
    }

    // ---------------------------------------------------------------- privacy & housekeeping

    suspend fun pruneOld(retentionDays: Int): Int =
        dao.deleteOlderThan(RetentionPolicy.cutoff(System.currentTimeMillis(), retentionDays))

    /**
     * After an upgrade from v0.1 (or an extractor improvement), re-read events for stored
     * rows and re-rank them. Runs on-device at startup; idempotent.
     */
    suspend fun backfillEvents(): Int {
        val stale = dao.needingEventExtraction(RuleBasedEventExtractor.VERSION)
        if (stale.isEmpty()) return 0
        val updated = stale.map { e -> e.withEvent(processor.extractEvent(e.toRaw(), Category.fromName(e.category))) }
        dao.updateAll(updated)
        rescore(updated)   // events can change the score (e.g. "due in 2 days")
        return stale.size
    }

    suspend fun deleteAllHistory() = dao.deleteAll()

    suspend fun resetLearning() {
        behaviorDao.deleteAll()
        rescoreAll()
    }

    suspend fun resetEverything() {
        db.withTransaction {
            dao.deleteAll()
            ruleDao.deleteAll()
            behaviorDao.deleteAll()
        }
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
        val rules = ruleDao.getAll().map { it.toDomain() }
        val behavior = behaviorDao.getAll().associateBy { it.packageName to it.sender }
        val changed = entities.mapNotNull { e ->
            val raw = e.toRaw()
            val ctx = ScoringContext(
                rules = rules,
                appBehavior = behavior[e.packageName to ""]?.toSnapshot(),
                senderBehavior = e.sender?.let { behavior[e.packageName to it]?.toSnapshot() },
                recentFromSameApp = e.recentFromSameApp,
                hourOfDay = hourOf(e.postedAt),
            )
            val category = Category.fromName(e.category)
            val result = processor.rescore(raw, category, ctx)
            val categoryLine = e.scoreReasons.lineSequence().firstOrNull { it.startsWith("Category:") }
            val reasons = (listOfNotNull(categoryLine) + result.reasons).joinToString("\n")
            val codes = Reason.store(result.codes)
            if (result.score == e.priorityScore && result.level.name == e.priorityLevel && reasons == e.scoreReasons &&
                codes == e.reasonCodes) null
            else e.copy(priorityScore = result.score, priorityLevel = result.level.name, scoreReasons = reasons, reasonCodes = codes)
        }
        if (changed.isNotEmpty()) dao.updateAll(changed)
    }

    private suspend fun contextFor(raw: RawNotification, rules: List<Rule>, recent: Int) = ScoringContext(
        rules = rules,
        appBehavior = behaviorDao.get(raw.packageName, "")?.toSnapshot(),
        senderBehavior = raw.sender?.let { behaviorDao.get(raw.packageName, it)?.toSnapshot() },
        recentFromSameApp = recent,
        hourOfDay = hourOf(raw.postedAt),
    )

    /** Updates both the app-level and (if known) the sender-level learning rows. */
    private suspend fun bumpBehavior(pkg: String, sender: String?, appName: String, change: BehaviorEntity.() -> BehaviorEntity) {
        db.withTransaction {
            val now = System.currentTimeMillis()
            listOfNotNull("", sender?.takeIf { it.isNotBlank() }).forEach { s ->
                val current = behaviorDao.get(pkg, s) ?: BehaviorEntity(packageName = pkg, sender = s, appName = appName)
                behaviorDao.upsert(current.change().copy(updatedAt = now, appName = appName))
            }
        }
    }

    private fun hourOf(ts: Long) = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).hour

    companion object {
        const val HOUR = 60 * 60 * 1000L
        const val DAY = 24 * HOUR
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

private fun BehaviorEntity.toSnapshot() = BehaviorSnapshot(posted, opened, dismissed, useful, notUseful)

private fun NotificationEntity.toRaw() = RawNotification(
    key = sbnKey, packageName = packageName, appName = appName, title = title, text = text,
    subText = subText, sender = sender, isGroupConversation = isGroupConversation,
    androidCategory = androidCategory, appCategoryHint = appCategoryHint, postedAt = postedAt, isDemo = isDemo,
)

fun NotificationEntity.toDomain() = RiyoNotification(
    id = id, key = sbnKey, packageName = packageName, appName = appName, title = title, text = text,
    sender = sender, postedAt = postedAt, category = Category.fromName(category), score = priorityScore,
    level = PriorityLevel.fromName(priorityLevel), reasons = scoreReasons.lines().filter { it.isNotBlank() },
    isRead = isRead, isPinned = isPinned, feedback = feedback, isDemo = isDemo,
    event = toEvent(),
    reaction = ShadeReaction.entries.getOrElse(shadeReaction) { ShadeReaction.NONE },
    reactedAt = reactedAt,
    state = AttentionState.fromStored(attentionState),
    stateChangedAt = stateChangedAt,
    reasonCodes = Reason.parse(reasonCodes),
)

fun RuleEntity.toDomain() = Rule(
    id = id,
    scope = runCatching { RuleScope.valueOf(scope) }.getOrDefault(RuleScope.APP),
    action = runCatching { RuleAction.valueOf(action) }.getOrDefault(RuleAction.MUTE),
    packageName = packageName, sender = sender,
    category = category?.let { Category.fromName(it) },
    label = label, createdAt = createdAt,
)
