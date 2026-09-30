package com.riyo.app.domain.model

/**
 * App → sender → **conversation** → message.
 *
 * Derived from what Android already exposed and Riyo already stores (the listener puts a group's
 * conversation title in `title` and the message's person in `sender`), so it needs no extra
 * storage. Apps expose this differently; when there is no conversation information, there is
 * simply no conversation (never a guess).
 */
enum class ConversationKind { DIRECT, GROUP, WORK_GROUP }

data class Conversation(val name: String, val kind: ConversationKind) {
    val isGroup: Boolean get() = kind != ConversationKind.DIRECT
    val isWork: Boolean get() = kind == ConversationKind.WORK_GROUP

    /** Learning key in the behavior table (sender column); person rows use the plain name. */
    val behaviorKey: String get() = BEHAVIOR_PREFIX + name

    companion object {
        const val BEHAVIOR_PREFIX = "conv:"
        private val opts = setOf(RegexOption.IGNORE_CASE)
        private val MESSAGE_COUNT = Regex("""\s*\(\d+\s+(new\s+)?messages?\)""", opts)

        /**
         * A group's name suggests work. This is a *default* reading, never a suppression rule:
         * groups are not low priority, and the user's own rules always win.
         */
        private val WORK_NAME = Regex(
            """\b(team|teams|sales|office|project|projects|work|client|clients|dev|devs|engineering|ops|marketing|hr|""" +
                """standup|squad|dept|department|official|business|leads|support|staff|colleagues|management|product|design|board)\b""",
            opts,
        )

        /** "Sales Team (3 messages)" → "Sales Team". */
        fun clean(title: String): String = title.replace(MESSAGE_COUNT, "").trim().trimEnd(':').trim()

        fun of(isGroup: Boolean, title: String, sender: String?): Conversation? = when {
            isGroup -> clean(title).takeIf { it.isNotBlank() }?.let {
                Conversation(it, if (WORK_NAME.containsMatchIn(it)) ConversationKind.WORK_GROUP else ConversationKind.GROUP)
            }
            !sender.isNullOrBlank() -> Conversation(sender.trim(), ConversationKind.DIRECT)
            else -> null
        }
    }
}

val RawNotification.conversation: Conversation? get() = Conversation.of(isGroupConversation, title, sender)
