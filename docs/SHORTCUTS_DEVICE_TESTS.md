# Shortcuts (widget and Quick Settings tile): device test instructions

**Status:** test plan for the Settings → Shortcuts section (branch `shortcuts-ux`). Not run. Every device run needs its
own owner authorisation, phone slot and consent, as for B13. Record observations only; never record notification text.

## What the feature does

- **Add to Home screen** asks the launcher to show its own "add widget" prompt (`requestPinAppWidget`, no callback).
  "On your Home screen" is shown only when `AppWidgetManager.getAppWidgetIds` returns a Riyo widget.
- **Add to Quick Settings** (Android 13+) shows Android's "add tile" prompt (`requestAddTileService`). The stored state
  is what Android last reported: CONFIRMED (added / already added / `onTileAdded`), REMOVED (`onTileRemoved`), DECLINED
  (the user said no) or UNKNOWN. Android 8–12 shows manual steps only.
- Nothing prompts unless the user taps a button.

## Read-only checks (adb, explicit `-s <serial>`)

- Widget placed: `adb -s <serial> shell dumpsys appwidget` lists an id with `provider=…com.riyo.app.service.RiyoWidget`
  and `views=RemoteViews…` under user 0.
- Tile in the panel: `adb -s <serial> shell settings get secure sysui_qs_tiles` contains
  `custom(com.riyo.app/.service.ModeTileService)`. The tile's label ("Riyo: <mode>") is visible in a UI dump while the
  panel is open.

## Cases

| # | Case | Expected |
|---|---|---|
| 1 | Settings → Shortcuts opened, nothing tapped | no system prompt appears |
| 2 | Supported launcher: tap "Add to Home screen", accept | launcher places the widget; back in Settings the status reads "On your Home screen" and the button is gone |
| 3 | Same, but cancel the launcher prompt | status says the phone should have shown where to place it, manual steps shown; no "placed" claim; no second prompt |
| 4 | Launcher without pin support (or pinning disabled) | no button; manual steps |
| 5 | Home screen layout locked (seen on the Motorola) | the launcher may refuse placement; manual steps mention unlocking the layout |
| 6 | Android 13+: tap "Add to Quick Settings", accept | status "Android last reported the tile as added. Riyo can’t see Quick Settings itself, so it goes by what Android tells it."; no button |
| 7 | Same, tile already in the panel | ALREADY_ADDED → confirmed; no button |
| 8 | Same, refuse | "Android hasn’t confirmed that the tile was added. You can add it yourself using the steps below.", manual steps, "Ask again" link only; Riyo never re-prompts by itself |
| 9 | Refuse several times, then "Ask again" | Android may silently stop showing the prompt; result arrives as not-added; manual steps stay |
| 10 | Remove the tile in the Quick Settings editor | `onTileRemoved` → status "Android last reported the tile as removed.", button back |
| 11 | Android 8–12 device or emulator | no tile button; manual steps |
| 12 | Tap the tile **in the editor** | no mode change (expected); tap from the normal panel moves to the next mode |
| 13 | Work profile present (as on the Motorola, user 10) | widget or tile added inside the work profile does not count for Riyo in the personal profile: status stays not placed / unknown |
| 14 | Erase Everything | tile state returns to unknown; widget status follows the launcher |
| 15 | Reboot with the tile in the panel | status unchanged (Android does not call `onTileAdded` on reboot; the stored state stands) |

## Limits to state in any report

- Android gives apps no way to read the Quick Settings panel; the tile status is only what Android last reported.
- A successful pin request is not placement; only the launcher's widget list counts.
- Launchers differ (pin support, layout locks, editor behaviour); record the launcher package with every result.
