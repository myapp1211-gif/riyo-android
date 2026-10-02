package com.riyo.app.domain.engine

/*
 * GROUP SUMMARIES — chat apps bundle their notifications under a summary ("3 new messages"). Riyo never
 * stores a summary (it carries no message of its own), and Android doesn't remove it when a listener
 * clears the children. So when Riyo takes an app's messages out of the shade, the summary is left alone
 * on screen. A summary with no child left in its group is an orphan: it goes too.
 */
object GroupSummaries {
    /** One notification as the shade has it: identity only, never content. */
    data class Shade(val key: String, val pkg: String, val groupKey: String?, val isSummary: Boolean)

    /**
     * Summaries of [pkgs] with no remaining child once [removing] is gone. A child is any non-summary in
     * the same group (its own key not being removed). Summaries of other apps are never touched.
     */
    fun orphans(active: List<Shade>, removing: Set<String>, pkgs: Set<String>): List<String> =
        active.filter { it.isSummary && it.pkg in pkgs && it.key !in removing }.filter { s ->
            active.none { c -> !c.isSummary && c.pkg == s.pkg && c.groupKey == s.groupKey && c.key !in removing }
        }.map { it.key }

    /** The package inside a status-bar key ("0|com.whatsapp.w4b|1|null|10367"). */
    fun pkgOf(key: String): String? = key.split('|').getOrNull(1)
}
