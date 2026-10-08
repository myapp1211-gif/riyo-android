package com.riyo.app.domain.model

/**
 * Domain models. This package is pure Kotlin (no Android imports) so the intelligence
 * layer can be unit-tested on the JVM and later swapped for an ML/LLM implementation.
 */

/**
 * A **Space**: an area of life a notification belongs to (v0.2 product language).
 *
 * The enum keeps its v0.1 name and constant names on purpose: they are what is stored in
 * the database, so renaming them would break existing users' history. `Space` is the
 * name the rest of the app should use.
 */
enum class Category(
    val label: String,
    val shortLabel: String,
    val emoji: String,
    val description: String,
) {
    FINANCE("Money", "Money", "💰", "Everything related to your financial life."),
    WORK("Work", "Work", "💼", "Colleagues, clients, meetings and work tools."),
    PERSONAL("Personal", "Personal", "💬", "Messages from the people in your life."),
    SOCIAL("Social", "Social", "📱", "Likes, follows, posts and feeds."),
    SHOPPING("Shopping", "Shopping", "🛒", "Orders, offers and stores."),
    ENTERTAINMENT("Entertainment", "Entertainment", "🎬", "Shows, music, videos and games."),
    TRAVEL_DELIVERY("Travel", "Travel", "🚗", "Trips, rides, food and deliveries."),
    CALENDAR("Calendar", "Calendar", "📅", "Events, reminders and alarms."),
    NEWS("News", "News", "📰", "Headlines and updates."),
    OTHER("Other", "Other", "🔔", "Everything that didn't fit another area.");

    companion object {
        fun fromName(name: String?): Category =
            entries.firstOrNull { it.name == name } ?: OTHER

        /** The nine default Spaces, in display order. OTHER is shown only when it has content. */
        val DEFAULT_SPACES: List<Category> = listOf(
            FINANCE, WORK, PERSONAL, SOCIAL, SHOPPING, ENTERTAINMENT, TRAVEL_DELIVERY, CALENDAR, NEWS,
        )
    }
}

/** Product name for [Category]. */
typealias Space = Category

/**
 * How the original notification left the system shade, as Android reported it (OBSERVED, never a
 * claim that the user read anything). Stored by ordinal: append only.
 *
 * - [OPENED]: tapped in the shade. [DISMISSED]: swiped away on its own. Both are per-item user
 *   signals and feed learning.
 * - [CLEARED_BY_APP]: the source app (or another listener, e.g. a watch) removed it, which is what
 *   chat apps do once you've seen the conversation in the app. Not a learning signal.
 * - [CLEARED_IN_BULK]: "Clear all", or its bundle was cleared. Not a learning signal.
 * - [CLEARED_BY_RIYO]: Riyo tidied it out of the shade (only with the user's switch on). Never read as
 *   the user handling it, never a learning signal, never an event completing.
 */
/** How a notification left the shade, or was seen. Stored by ordinal: only ever append. */
/** Stored by ordinal: append only. RELAY_DISMISSED = Riyo's relay swiped away (Contract v4 Decision 2). */
enum class ShadeReaction { NONE, OPENED, DISMISSED, CLEARED_BY_APP, CLEARED_IN_BULK, CLEARED_BY_RIYO, SEEN_IN_APP, RELAYED_BY_RIYO, RELAY_DISMISSED }

/**
 * Contract v4 Decision 4: the only ways an attention instance ends. HANDLED and NOT_IMPORTANT are the stored state;
 * EXPIRED comes from the clock; SUPERSEDED and EVENT_SETTLED are stored on the row. Passive actions never end one.
 */
enum class InstanceEnd(val label: String) {
    HANDLED("Handled"), NOT_IMPORTANT("Not important"), SUPERSEDED("Replaced by a newer update"), EXPIRED("Expired"), EVENT_SETTLED("Finished");
    companion object { fun of(ordinal: Int?) = ordinal?.let { entries.getOrNull(it) } }
}

/**
 * Where an item is in its attention life. Every stored notification has exactly one state.
 *
 * - [OPEN]: unresolved. It is *in Attention* only while Riyo also rates it as needing attention
 *   (see `AttentionPlanner.isOpen`); a low-value OPEN item simply lives in History.
 * - [HANDLED]: the user dealt with it (✓). Leaves Attention, stays in History.
 * - [DISMISSED]: the user said it doesn't deserve attention ("Not important" / 👎). Teaches Riyo.
 * - [EXPIRED]: its useful time window passed (e.g. a one-time code, a long-gone deadline).
 *   **Computed from time, never stored**, so it can't contradict a user decision and needs no
 *   background job. See `AttentionLifecycle`.
 *   HANDLED has a basis (see `AttentionLifecycle.basis`): CONFIRMED when you marked it (stored), or
 *   INFERRED when its original notification left the phone's shade (opened, swiped, or cleared by
 *   its app after you saw the chat there) and nothing about it outlives the notification; the
 *   inferred one is **computed, never stored**, so your own ✓ and Android's evidence never blur.
 *
 * No state deletes anything. Only retention or an explicit delete removes a notification.
 */
enum class AttentionState(val label: String) {
    OPEN("Open"),
    HANDLED("Handled"),
    DISMISSED("Not important"),
    EXPIRED("Expired");

    companion object {
        /** Stored values are OPEN, HANDLED or DISMISSED; anything else reads as OPEN. */
        fun fromStored(name: String?): AttentionState = when (name) {
            HANDLED.name -> HANDLED
            DISMISSED.name -> DISMISSED
            else -> OPEN
        }
    }
}

/** Ordered from most to least urgent. `ordinal` is used for sorting. */
enum class PriorityLevel(val label: String) {
    CRITICAL("Critical"),
    IMPORTANT("Important"),
    NORMAL("Useful"),
    LOW("Low"),
    NOISE("Filtered");

    val needsAttention: Boolean get() = this == CRITICAL || this == IMPORTANT
    val isFiltered: Boolean get() = this == LOW || this == NOISE

    companion object {
        fun fromScore(score: Int): PriorityLevel = when {
            score >= 80 -> CRITICAL
            score >= 60 -> IMPORTANT
            score >= 40 -> NORMAL
            score >= 20 -> LOW
            else -> NOISE
        }

        fun fromName(name: String?): PriorityLevel =
            entries.firstOrNull { it.name == name } ?: NORMAL
    }
}

/**
 * A notification as captured from Android, before any intelligence is applied.
 * Built by the listener service (or the demo generator) and fed into the pipeline.
 */
data class RawNotification(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val subText: String? = null,
    /** Person who sent a message (MessagingStyle), if Android exposed one. */
    val sender: String? = null,
    val isGroupConversation: Boolean = false,
    /** Notification.category string ("msg", "email", "event"...), if the app set one. */
    val androidCategory: String? = null,
    /** ApplicationInfo.category int hint (-1 if unknown). */
    val appCategoryHint: Int = -1,
    val postedAt: Long,
    val isDemo: Boolean = false,
    /**
     * When the latest chat message was sent (MessagingStyle), if Android exposed it. Tells a re-post
     * of the same message apart from a genuinely new message with the same words.
     */
    val messageAt: Long? = null,
)

/** A processed notification as shown by the UI. */
data class RiyoNotification(
    val id: Long,
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val sender: String?,
    val postedAt: Long,
    val category: Category,
    val score: Int,
    val level: PriorityLevel,
    val reasons: List<String>,
    val isRead: Boolean,
    val isPinned: Boolean,
    /** 1 = useful, -1 = not useful, 0 = no feedback. */
    val feedback: Int,
    val isDemo: Boolean,
    /** What Riyo understood this notification to be about (null = just a notification). */
    val event: ExtractedEvent? = null,
    val reaction: ShadeReaction = ShadeReaction.NONE,
    val reactedAt: Long? = null,
    /** Stored lifecycle state: OPEN, HANDLED or DISMISSED. EXPIRED is derived from time. */
    val state: AttentionState = AttentionState.OPEN,
    val stateChangedAt: Long? = null,
    /** Structured reasons behind [score]; the user-facing "why" is generated from these. */
    val reasonCodes: Set<Reason> = emptySet(),
    /** What the global classifier said. Never changed by the user; [category] is the effective Space. */
    val systemCategory: Category = category,
    /** Which layer decided [category]: the system, a personal rule, or a manual move. */
    val categorySource: CategorySource = CategorySource.SYSTEM,
    /**
     * Set when the effective Space is a custom Space ("custom:<uuid>"). Then [category] is Riyo's
     * understanding used for scoring (the system classification), and this says where it lives.
     */
    val customSpaceId: String? = null,
    /** The attention mode in effect when it arrived. */
    val modeAtArrival: AttentionMode = AttentionMode.NORMAL,
    /** That mode kept it quiet or for later when it arrived (it is still stored and in History). */
    val heldByMode: Boolean = false,
    /** Android marked it as a group conversation (MessagingStyle). */
    val isGroupConversation: Boolean = false,
    /** v7: your label for the accuracy check (where it should have gone), or null. */
    val expectedLabel: AttentionLabel? = null,
    /** Contract v4 Decision 4: the attention instance (id of its first row); null = its own row. */
    val instanceId: Long? = null,
    /** SUPERSEDED or EVENT_SETTLED when its instance ended by itself; null otherwise. */
    val instanceEnd: InstanceEnd? = null,
) {
    val space: Space get() = category

    /** Where the item lives: a custom Space id, or the default Space's canonical name. */
    val spaceId: String get() = customSpaceId ?: category.name

    /** Pinned items always count as needing attention, regardless of score. */
    val needsAttention: Boolean get() = isPinned || level.needsAttention

    /** The chat this came from, when Android exposed one (see [Conversation]). */
    val conversation: Conversation? get() = Conversation.of(isGroupConversation, title, sender)
}

/** Which layer decided a notification's effective Space (see `SpaceResolver`). */
enum class CategorySource { SYSTEM, RULE, OVERRIDE;
    companion object { fun fromName(name: String?) = entries.firstOrNull { it.name == name } ?: SYSTEM }
}

/**
 * CONVERSATION (2C V2): one chat in one app ("Sales Team" in WhatsApp). Stored in the rules table
 * with the conversation name in the `sender` column; the scope says how to read it.
 */
enum class RuleScope { APP, SENDER, CATEGORY, APP_CATEGORY, CONVERSATION }

/** USER: made directly. LEARNED: the user accepted Riyo's "you keep doing this" suggestion. */
enum class RuleOrigin { USER, LEARNED;
    companion object { fun fromName(name: String?) = entries.firstOrNull { it.name == name } ?: USER }
}

enum class RuleAction {
    /** Always surface: floor the score at IMPORTANT. */
    PRIORITIZE,
    /** Always filter: force NOISE. */
    MUTE,
    /** Privacy control: never store notifications from this app at all. */
    EXCLUDE,
    /**
     * Personal Space: always show this app's (or sender's) notifications in [Rule.targetSpace].
     * Orthogonal to priority: it never replaces or hides a Mute/Prioritize rule for the same app.
     */
    MOVE_TO_SPACE,
    /**
     * 2C V2, soft default: routine items stay Low, but anything carrying a real event (a driver
     * arriving, a meeting change, a deadline) still comes through on its own merit.
     */
    QUIET,
    /** 2C V2, neutral: "treat as usual". Lets a narrower scope cancel a broader rule. */
    NORMAL,
    /**
     * DIO V1 (owner, 2026-10-08): the user's correction that this sender is a business or service, not a person.
     * Sender scope only. It changes the entity kind (`Senders.kind`), never the score or the Space.
     */
    NOT_A_PERSON;

    /** Rules that change ranking, as opposed to where things live or whether they are stored. */
    val affectsPriority: Boolean get() = this == PRIORITIZE || this == MUTE || this == QUIET || this == NORMAL
}

data class Rule(
    val id: Long = 0,
    val scope: RuleScope,
    val action: RuleAction,
    val packageName: String? = null,
    val sender: String? = null,
    val category: Category? = null,
    val label: String = "",
    val createdAt: Long = 0,
    /** Destination for MOVE_TO_SPACE rules (default Space). */
    val targetSpace: Category? = null,
    val origin: RuleOrigin = RuleOrigin.USER,
    /**
     * A custom Space this rule refers to: the MOVE_TO_SPACE destination, or the Space matched by a
     * CATEGORY / APP_CATEGORY rule ("Mute Clients"). Null for default Spaces.
     */
    val customSpaceId: String? = null,
) {
    /** MOVE_TO_SPACE destination as a Space id. */
    val targetSpaceId: String? get() = if (action == RuleAction.MOVE_TO_SPACE) customSpaceId ?: targetSpace?.name else null

    /** The Space a CATEGORY / APP_CATEGORY rule applies to, as a Space id. */
    val spaceKey: String? get() = customSpaceId ?: category?.name

    /** For Space rules: matches by where the notification came from (app, or app + sender). */
    fun matchesSource(packageName: String, sender: String?): Boolean = when (scope) {
        RuleScope.APP -> this.packageName == packageName
        RuleScope.SENDER -> this.packageName == packageName && sender != null && this.sender.equals(sender, ignoreCase = true)
        else -> false
    }

    /** For CONVERSATION rules: the conversation name. */
    val conversation: String? get() = if (scope == RuleScope.CONVERSATION) sender else null

    /** More specific rules win over broader ones. */
    val specificity: Int
        get() = when (scope) {
            RuleScope.CONVERSATION -> 5
            RuleScope.SENDER -> 4
            RuleScope.APP_CATEGORY -> 3
            RuleScope.APP -> 2
            RuleScope.CATEGORY -> 1
        }

    /**
     * Space-scoped rules match the item's **effective** Space ([spaceId]): "Mute Shopping" does not
     * touch an Amazon item the user moved into a custom "Deals" Space.
     */
    fun matches(
        packageName: String, sender: String?, category: Category, spaceId: String = category.name, conversation: String? = null,
    ): Boolean = when (scope) {
        RuleScope.APP -> this.packageName == packageName
        RuleScope.SENDER -> this.packageName == packageName && sender != null &&
            this.sender.equals(sender, ignoreCase = true)
        RuleScope.CATEGORY -> spaceKey == spaceId
        RuleScope.APP_CATEGORY -> this.packageName == packageName && spaceKey == spaceId
        RuleScope.CONVERSATION -> this.packageName == packageName && conversation != null &&
            this.sender.equals(conversation, ignoreCase = true)
    }
}

/** How the user has historically behaved towards an app or a sender. */
data class BehaviorSnapshot(
    val posted: Int = 0,
    val opened: Int = 0,
    val dismissed: Int = 0,
    val useful: Int = 0,
    val notUseful: Int = 0,
    /** Items marked ✓ Handled. Contract v4 Decision 3: a count only, never learning. */
    val handled: Int = 0,
    /** Items pinned (Pin = +2). */
    val pinned: Int = 0,
)
