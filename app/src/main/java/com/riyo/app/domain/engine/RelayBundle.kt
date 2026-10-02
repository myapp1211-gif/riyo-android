package com.riyo.app.domain.engine

import com.riyo.app.domain.model.RiyoNotification

/*
 * One app's waiting notifications as ONE Riyo notification (docs/RIYO_RELAY_ALGORITHM.md §3):
 * "WhatsApp · Asha, Ravi and 4 others · 10 messages", up to five lines, and a lock-screen version with
 * counts only. Pure. Built only from what is still waiting (not seen, not handled).
 */
data class RelayBundleView(
    val pkg: String,
    val appName: String,
    val title: String,
    val text: String,
    /** "Asha · 3", "Family group · 12" (most recent first). */
    val lines: List<String>,
    /** Lock screen: no names. */
    val publicText: String,
    val count: Int,
)

object RelayBundle {
    const val MAX_LINES = 5

    /** Who or what a waiting item is from: the chat, the sender, or its title. */
    /** Groups a waiting item with its chat or sender (in memory only; never shown). */
    fun source(n: RiyoNotification): String = n.conversation?.name ?: n.sender ?: n.title.ifBlank { n.appName }

    /** What may be shown for it: the privacy-safe identity (a name or masked number, never text; Decision 10). */
    fun label(n: RiyoNotification): String = PrivacyPresentationPolicy.identity(n, hide = false)

    fun of(pkg: String, waiting: List<RiyoNotification>): RelayBundleView? {
        val mine = waiting.filter { it.packageName == pkg }.sortedByDescending { it.postedAt }
        if (mine.isEmpty()) return null
        val appName = mine.first().appName
        val bySource = mine.groupBy(::source).entries.sortedByDescending { e -> e.value.maxOf { it.postedAt } }
        val chats = mine.any { it.conversation != null || it.sender != null }
        val noun = if (chats) (if (mine.size == 1) "message" else "messages") else (if (mine.size == 1) "update" else "updates")
        val names = bySource.map { label(it.value.first()) }
        val who = when (names.size) {
            1 -> names[0]
            2 -> "${names[0]} and ${names[1]}"
            else -> "${names[0]}, ${names[1]} and ${names.size - 2} ${if (names.size - 2 == 1) "other" else "others"}"
        }
        return RelayBundleView(
            pkg = pkg, appName = appName, title = appName,
            text = "$who · ${mine.size} $noun",
            lines = bySource.take(MAX_LINES).map { (_, items) -> label(items.first()).let { s -> if (items.size == 1) s else "$s · ${items.size}" } },
            publicText = "${mine.size} $noun waiting in Riyo",
            count = mine.size,
        )
    }
}
