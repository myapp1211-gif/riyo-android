package com.riyo.app.domain.zone

import java.time.Instant

enum class BlockKind { BLOCK, MUTE }

/**
 * A block or mute acts on the alias as it is at that time (draft 10.4): after the person resets their identity the alias is new and
 * is not covered. It is a phone-side list; nothing in it identifies a person.
 */
data class BlockEntry(val alias: ZoneAlias, val kind: BlockKind, val since: Instant)

class BlockList private constructor(private val byAlias: Map<ZoneAlias, BlockEntry>) {
    val entries: List<BlockEntry> get() = byAlias.values.toList()

    fun with(entry: BlockEntry) = BlockList(byAlias + (entry.alias to entry))
    fun without(alias: ZoneAlias) = BlockList(byAlias - alias)
    fun hides(alias: ZoneAlias) = alias in byAlias
    fun entry(alias: ZoneAlias): BlockEntry? = byAlias[alias]

    /** The reader's own filter: Moments by a blocked or muted alias are left out, and so are Echoes by one. */
    fun visible(views: List<ZoneMomentView>): List<ZoneMomentView> =
        views.filter { !hides(it.alias) }.map { v -> v.copy(echoes = v.echoes.filter { !hides(it.alias) }) }

    companion object {
        fun empty() = BlockList(emptyMap())
    }
}
