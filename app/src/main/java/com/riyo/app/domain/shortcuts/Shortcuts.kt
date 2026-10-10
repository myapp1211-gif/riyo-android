package com.riyo.app.domain.shortcuts

/**
 * What Riyo knows about its Quick Settings tile. Android has no query for "is this tile in the panel", so this is
 * only what Android last told Riyo: the result of an add request, or the tile's own added / removed callbacks.
 * It is never shown as more certain than that.
 */
enum class TileKnown {
    /** Android has told Riyo nothing (new install, or a tile added before this was tracked). */
    UNKNOWN,
    /** Android confirmed the tile was added (request result or onTileAdded). */
    CONFIRMED,
    /** Android reported the tile was removed (onTileRemoved). */
    REMOVED,
    /**
     * Android reported "not added": the user refused its prompt, or Android stopped showing the prompt after repeated
     * refusals (the tile may even be present). Never shown as the user's choice. Riyo never asks again on its own.
     */
    DECLINED;

    companion object {
        fun fromName(name: String?): TileKnown = entries.firstOrNull { it.name == name } ?: UNKNOWN
    }
}

/** Outcome of StatusBarManager.requestAddTileService (Android 13+), mapped once from the platform codes. */
enum class TileRequestOutcome {
    ADDED, ALREADY_ADDED, NOT_ADDED, ERROR;

    companion object {
        // StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED = 0, _TILE_ALREADY_ADDED = 1, _TILE_ADDED = 2;
        // every TILE_ADD_REQUEST_ERROR_* (1000–1005) and anything unknown is an error. Pinned by ShortcutsTest.
        fun of(code: Int): TileRequestOutcome = when (code) {
            2 -> ADDED
            1 -> ALREADY_ADDED
            0 -> NOT_ADDED
            else -> ERROR
        }
    }
}

enum class TileStatus { CONFIRMED, REMOVED, UNKNOWN, DECLINED, ERROR }

/**
 * What the Shortcuts card shows for the tile.
 * @param askPrimary the main button asks Android to add the tile (only on a user tap).
 * @param askAgain a secondary "ask again" link, offered after the user said no; never triggered by Riyo.
 * @param manual show the add-it-yourself steps.
 */
data class TileView(val status: TileStatus, val askPrimary: Boolean, val askAgain: Boolean, val manual: Boolean)

enum class WidgetStatus { PLACED, NOT_PLACED, REQUESTED, UNSUPPORTED }

/**
 * What the Shortcuts card shows for the Home screen widget.
 * @param ask show the button that asks the launcher (only on a user tap; after a request it reads "Try again").
 */
data class WidgetView(val status: WidgetStatus, val ask: Boolean, val manual: Boolean)

object Shortcuts {
    /** requestAddTileService exists from Android 13 (API 33). Earlier versions get manual steps only. */
    const val TILE_REQUEST_MIN_SDK = 33

    /** The single API-level rule for Android's add-tile prompt. */
    fun tileRequestSupported(sdk: Int): Boolean = sdk >= TILE_REQUEST_MIN_SDK

    /** Knowledge after a request. An error says nothing about the panel, so the previous knowledge stands. */
    fun afterRequest(previous: TileKnown, outcome: TileRequestOutcome): TileKnown = when (outcome) {
        TileRequestOutcome.ADDED, TileRequestOutcome.ALREADY_ADDED -> TileKnown.CONFIRMED
        TileRequestOutcome.NOT_ADDED -> TileKnown.DECLINED
        TileRequestOutcome.ERROR -> previous
    }

    /**
     * @param lastOutcome the outcome of a request made in this visit to the screen, if any (an error is shown once,
     * it is not stored).
     */
    fun tileView(sdk: Int, known: TileKnown, lastOutcome: TileRequestOutcome? = null): TileView {
        val canAsk = tileRequestSupported(sdk)
        val status = if (lastOutcome == TileRequestOutcome.ERROR && known != TileKnown.CONFIRMED) TileStatus.ERROR
        else when (known) {
            TileKnown.CONFIRMED -> TileStatus.CONFIRMED
            TileKnown.REMOVED -> TileStatus.REMOVED
            TileKnown.DECLINED -> TileStatus.DECLINED
            TileKnown.UNKNOWN -> TileStatus.UNKNOWN
        }
        return when (status) {
            TileStatus.CONFIRMED -> TileView(status, askPrimary = false, askAgain = false, manual = false)
            TileStatus.DECLINED -> TileView(status, askPrimary = false, askAgain = canAsk, manual = true)
            TileStatus.ERROR -> TileView(status, askPrimary = false, askAgain = canAsk, manual = true)
            TileStatus.REMOVED, TileStatus.UNKNOWN -> TileView(status, askPrimary = canAsk, askAgain = false, manual = !canAsk)
        }
    }

    /**
     * Placement is decided only by what the launcher actually holds ([placedCount] from AppWidgetManager), never by a
     * request having been sent. [requested] = Android accepted a pin request in this visit and nothing is placed yet:
     * the user may have cancelled, so a "Try again" button (their tap only) and the manual steps are offered.
     */
    fun widgetView(placedCount: Int, pinSupported: Boolean, requested: Boolean): WidgetView = when {
        placedCount > 0 -> WidgetView(WidgetStatus.PLACED, ask = false, manual = false)
        !pinSupported -> WidgetView(WidgetStatus.UNSUPPORTED, ask = false, manual = true)
        requested -> WidgetView(WidgetStatus.REQUESTED, ask = true, manual = true)
        else -> WidgetView(WidgetStatus.NOT_PLACED, ask = true, manual = false)
    }
}
