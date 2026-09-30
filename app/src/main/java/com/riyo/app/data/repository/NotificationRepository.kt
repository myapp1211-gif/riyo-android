package com.riyo.app.data.repository

import androidx.room.withTransaction
import com.riyo.app.data.local.BehaviorEntity
import com.riyo.app.data.local.NotificationEntity
import com.riyo.app.data.local.RiyoDatabase
import com.riyo.app.data.local.RuleEntity
import com.riyo.app.data.prefs.SettingsRepository
import com.riyo.app.domain.engine.AttentionAction
import com.riyo.app.domain.engine.AttentionLifecycle
import com.riyo.app.data.local.CorrectionEntity
import com.riyo.app.data.local.StatsDao
import com.riyo.app.domain.engine.DailyStats
import com.riyo.app.domain.engine.Correction
import com.riyo.app.domain.engine.DemoData
import com.riyo.app.domain.model.RuleOrigin
import com.riyo.app.domain.engine.SpaceResolution
import com.riyo.app.domain.engine.SpaceResolver
import com.riyo.app.domain.model.CategorySource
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
    private val correctionDao = db.corrections()
    private val statsDao = db.stats()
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
        val prefs = settings.current()
        val rules = ruleDao.getAll().map { it.toDomain() }
        // Privacy gate first: nothing is written unless the policy says STORE.
        when (IngestPolicy.decide(raw.packageName, prefs.processingEnabled, rules)) {
            IngestPolicy.Decision.STORE -> Unit
            // A bare count, no package name: lets validation see how much privacy choices hold back.
            IngestPolicy.Decision.SKIP_EXCLUDED_APP -> { count(raw) { incIgnoredByPolicy(it) }; return null }
            else -> return null                                     // paused: store nothing, count nothing
        }

        // Apps re-post the same notification (updates, re-alerts). Same key + same content = same item.
        val hash = (raw.title + "\u0000" + raw.text).hashCode()
        dao.latestByKey(raw.key)?.let {
            if (it.contentHash == hash) {
                if (live) count(raw) { d -> incGrouped(d) }
                return IngestResult(it.id, PriorityLevel.fromName(it.priorityLevel))
            }
        }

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
                category = processed.space.space.name,
                systemCategory = processed.classification.category.name,
                categorySource = processed.space.source.name,
                categoryConfidence = processed.classification.confidence,
                priorityScore = processed.priority.score,
                priorityLevel = processed.priority.level.name,
                scoreReasons = (listOf(categoryLine(processed.space, processed.classification.reason)) + processed.priority.reasons).joinToString("\n"),
                reasonCodes = Reason.store(processed.priority.codes),
                contentHash = hash,
                recentFromSameApp = recent,
                isDemo = raw.isDemo,
            ).withEvent(processed.event)
        )
        if (!raw.isDemo) bumpBehavior(raw.packageName, raw.sender, raw.appName) { copy(posted = posted + 1) }
        count(raw) { incCaptured(it) }
        return IngestResult(id, processed.priority.level)
    }

    /** The listener skipped a notification before it reached Riyo (ongoing, summary, media…). */
    suspend fun countFilteredAtSource(postedAt: Long) {
        if (!settings.current().processingEnabled) return
        val day = dayKey(postedAt)
        statsDao.ensure(day)
        statsDao.incFilteredAtSource(day)
    }

    private suspend fun count(raw: RawNotification, inc: suspend StatsDao.(String) -> Unit) {
        if (raw.isDemo) return
        val day = dayKey(raw.postedAt)
        statsDao.ensure(day)
        statsDao.inc(day)
    }

    fun observeStats(sinceDays: Int = 30): Flow<List<DailyStats>> =
        statsDao.observeSince(dayKey(System.currentTimeMillis() - sinceDays * DAY)).map { list ->
            list.map { DailyStats(it.day, it.captured, it.ignoredByPolicy, it.filteredAtSource, it.grouped) }
        }

    private fun dayKey(ts: Long): String = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate().toString()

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

    /**
     * ✓ The user dealt with it. It leaves Attention and stays in History. Acting on something is
     * a (light) sign it mattered, so it counts towards learning for this app/sender.
     */
    suspend fun markHandled(id: Long) {
        val e = dao.getById(id) ?: return
        if (applyAction(e, AttentionAction.HANDLE) && !e.isDemo) {
            bumpBehavior(e.packageName, e.sender, e.appName) { copy(handled = handled + 1) }
            rescore(dao.getByPackageSince(e.packageName, 0))
        }
    }

    /** Undo ✓ or "Not important". Undoing ✓ also takes back its learning signal. */
    suspend fun reopen(id: Long) {
        val e = dao.getById(id) ?: return
        val wasHandled = AttentionState.fromStored(e.attentionState) == AttentionState.HANDLED
        if (applyAction(e, AttentionAction.REOPEN) && wasHandled && !e.isDemo) {
            bumpBehavior(e.packageName, e.sender, e.appName) { copy(handled = (handled - 1).coerceAtLeast(0)) }
            rescore(dao.getByPackageSince(e.packageName, 0))
        }
    }

    /** Applies a lifecycle action only if [AttentionLifecycle] allows it from the current state. */
    private suspend fun applyAction(e: NotificationEntity, action: AttentionAction): Boolean {
        val next = AttentionLifecycle.transition(AttentionState.fromStored(e.attentionState), action) ?: return false
        dao.setState(e.id, next.name, System.currentTimeMillis())
        return true
    }

    suspend fun delete(id: Long) = dao.delete(id)

    /**
     * Move to Space. Stores a personal override for this notification (the global classifier is
     * never touched). With [always], also adds a Space rule so future notifications from this app
     * (or, with [forSender], this sender) land there too, and re-files the app's other items.
     */
    suspend fun moveToSpace(id: Long, target: Category, always: Boolean = false, forSender: Boolean = false) {
        val e = dao.getById(id) ?: return
        if (always) {
            val sender = e.sender?.takeIf { forSender && it.isNotBlank() }
            setSpaceRule(e.packageName, e.appName, sender, target)      // re-files the app's rows via rescore
        }
        val fresh = dao.getById(id) ?: return
        val rules = ruleDao.getAll().map { it.toDomain() }
        val system = Category.fromName(fresh.systemCategory.ifEmpty { fresh.category })
        val res = SpaceResolver.resolve(system, fresh.packageName, fresh.sender, rules, override = if (always) null else target)
        val moved = fresh.copy(category = res.space.name, categorySource = res.source.name)
        dao.update(if (moved.category == fresh.category) moved else moved.withEvent(processor.extractEvent(fresh.toRaw(), res.space)))
        rescore(listOfNotNull(dao.getById(id)))
        // Learning: remember one-off corrections so repeated ones can become a suggestion.
        if (!always && !e.isDemo && target.name != e.category) {
            val current = correctionDao.get(e.packageName, "", target.name)
                ?: CorrectionEntity(packageName = e.packageName, sender = "", toSpace = target.name, appName = e.appName)
            correctionDao.upsert(current.copy(count = current.count + 1, appName = e.appName, updatedAt = System.currentTimeMillis()))
        }
    }

    fun observeCorrections(packageName: String): Flow<List<Correction>> = correctionDao.observeFor(packageName).map { list ->
        list.map { Correction(it.packageName, it.appName, Category.fromName(it.toSpace), it.count, it.declined) }
    }

    /** The user said yes to "Always put Naukri in Personal?": a rule that remembers it was learned. */
    suspend fun acceptSpaceSuggestion(packageName: String, appName: String, target: Category) =
        setSpaceRule(packageName, appName, null, target, origin = RuleOrigin.LEARNED)

    /** "Not now": don't ask again for this app and Space. */
    suspend fun declineSpaceSuggestion(packageName: String, target: Category) {
        correctionDao.get(packageName, "", target.name)?.let { correctionDao.upsert(it.copy(declined = true)) }
    }

    /** "Always put <app/sender> in <Space>". One Space rule per app or sender; replaces the previous one. */
    suspend fun setSpaceRule(packageName: String, appName: String, sender: String?, target: Category, origin: RuleOrigin = RuleOrigin.USER) {
        val scope = if (sender != null) RuleScope.SENDER else RuleScope.APP
        ruleDao.deleteSpaceRule(scope.name, packageName, sender)
        ruleDao.insert(
            RuleEntity(
                scope = scope.name, action = RuleAction.MOVE_TO_SPACE.name, packageName = packageName, sender = sender,
                category = null, label = sender?.let { "$it ($appName)" } ?: appName,
                createdAt = System.currentTimeMillis(), targetSpace = target.name, origin = origin.name,
            )
        )
        rescore(dao.getByPackage(packageName))
    }

    suspend fun clearSpaceRule(packageName: String, sender: String?) {
        ruleDao.deleteSpaceRule(if (sender != null) RuleScope.SENDER.name else RuleScope.APP.name, packageName, sender)
        rescore(dao.getByPackage(packageName))
    }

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
        // "Don't collect" is a privacy promise: also erase what was already stored about that app.
        if (action == RuleAction.EXCLUDE && packageName != null) {
            dao.deleteByPackage(packageName)
            correctionDao.deleteByPackage(packageName)
        }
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

    suspend fun pruneOld(retentionDays: Int): Int {
        // Counters hold no content; keep 90 days of them for validation trends.
        statsDao.deleteBefore(dayKey(System.currentTimeMillis() - STATS_DAYS * DAY))
        return dao.deleteOlderThan(RetentionPolicy.cutoff(System.currentTimeMillis(), retentionDays))
    }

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
        correctionDao.deleteAll()
        rescoreAll()
    }

    suspend fun resetEverything() {
        db.withTransaction {
            dao.deleteAll()
            ruleDao.deleteAll()
            behaviorDao.deleteAll()
            correctionDao.deleteAll()
            statsDao.deleteAll()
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
        val changed = entities.mapNotNull { original ->
            val raw = original.toRaw()
            val ctx = ScoringContext(
                rules = rules,
                appBehavior = behavior[original.packageName to ""]?.toSnapshot(),
                senderBehavior = original.sender?.let { behavior[original.packageName to it]?.toSnapshot() },
                recentFromSameApp = original.recentFromSameApp,
                hourOfDay = hourOf(original.postedAt),
            )
            // Personal Space layer: rules may have changed. Manual overrides are kept as they are.
            val system = Category.fromName(original.systemCategory.ifEmpty { original.category })
            val override = if (original.categorySource == CategorySource.OVERRIDE.name) Category.fromName(original.category) else null
            val space = SpaceResolver.resolve(system, original.packageName, original.sender, rules, override)
            var e = original.copy(category = space.space.name, categorySource = space.source.name)
            if (e.category != original.category) e = e.withEvent(processor.extractEvent(raw, space.space))   // money parsing depends on Space

            val result = processor.rescore(raw, space.space, ctx)
            val oldCategoryLine = original.scoreReasons.lineSequence().firstOrNull { it.startsWith("Category:") }
            val categoryLine = if (space.source == CategorySource.SYSTEM) oldCategoryLine else categoryLine(space, "")
            val reasons = (listOfNotNull(categoryLine) + result.reasons).joinToString("\n")
            val codes = Reason.store(result.codes)
            if (e == original && result.score == e.priorityScore && result.level.name == e.priorityLevel &&
                reasons == e.scoreReasons && codes == e.reasonCodes) null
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

    /** First line of the technical Details: who decided the Space. */
    private fun categoryLine(space: SpaceResolution, systemReason: String): String = when (space.source) {
        CategorySource.SYSTEM -> "Category: $systemReason"
        CategorySource.RULE -> "Category: ${space.space.label}, by your rule for ${space.rule?.label ?: "this app"}"
        CategorySource.OVERRIDE -> "Category: ${space.space.label}, moved by you"
    }

    companion object {
        const val HOUR = 60 * 60 * 1000L
        const val DAY = 24 * HOUR
        const val STATS_DAYS = 90L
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

private fun BehaviorEntity.toSnapshot() = BehaviorSnapshot(posted, opened, dismissed, useful, notUseful, handled)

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
    systemCategory = Category.fromName(systemCategory.ifEmpty { category }),
    categorySource = CategorySource.fromName(categorySource),
)

fun RuleEntity.toDomain() = Rule(
    id = id,
    scope = runCatching { RuleScope.valueOf(scope) }.getOrDefault(RuleScope.APP),
    action = runCatching { RuleAction.valueOf(action) }.getOrDefault(RuleAction.MUTE),
    packageName = packageName, sender = sender,
    category = category?.let { Category.fromName(it) },
    label = label, createdAt = createdAt,
    targetSpace = targetSpace?.let { Category.fromName(it) },
    origin = RuleOrigin.fromName(origin),
)
