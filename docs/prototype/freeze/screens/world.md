# DIO design freeze, wave 2 — WORLD stream: dio/w · dio/w/away · dio/w/area/{areaId}

**PROTOTYPE.** Branch `dio-w-world` from `dio-freeze` @ `68084e2`. Package `ui/dio/freeze/screens/world/`; hook
`dioFreezeWorldRoutes` (already registered by DioNavGraph). Conflicts: [`../../conflicts/freeze-world.md`](../../conflicts/freeze-world.md).
Tests: `app/src/test/java/com/riyo/app/ui/dio/freeze/screens/world/DioWorldScreensTest.kt`.

## Files

| File | What |
|---|---|
| `DioWorldRoutes.kt` | the hook: registers `dio/w`, `dio/w/away?since={since}` (plain `dio/w/away` matches too), `dio/w/area/{areaId}` |
| `DioWorldLogic.kt` | pure rules (no Compose): route strings (`DioWorldRoutes`, incl. the other streams' strings), `DioWorldAnchor`, home line (`DioWorldHomeText`), away grouping + coverage verdict (`DioAwayText`, `AwayCoverage`), area partition (`DioAreaText`, `DioAreaView`, `AreaFilter`), `WORLD_BANNED` |
| `DioWorldViewModels.kt` | one ViewModel per screen (`DioWorldHomeViewModel`, `DioAwayViewModel`, `DioAreaWorldViewModel`) over one shared pipeline `dioWorldUiFlow` |
| `DioWorldHomeScreen.kt` | `@Composable fun DioWorldHome(nav: Nav)` (public, for the Dio tab) |
| `DioAwayScreen.kt` | `DioAwayScreen(nav, sinceArg)` |
| `DioAreaScreen.kt` | `DioAreaWorldScreen(nav, areaId)` |
| `DioWorldParts.kt` | small private wrappers (page, 48dp icon button, entry pill, primary action, Visibility notice, situation + story, open app) |

## Data

Each ViewModel: `combine(dioSourceFlow(c), DioLastLooked.of(c.settings).value, c.visibility.observePeriods(now - 31 d),
visibility)` → `DioWorldModel.of(s, s.now, s.zone, lastLooked, DioObservation(visibility, periods))`,
`flowOn(Dispatchers.Default)`, `stateIn(WhileSubscribed(5 s))`. The screen computes Visibility with `rememberDioCoverage`
and pushes it into the ViewModel (until then the model sees null → PARTIAL, never COVERED). Real data only; no demo data
is used anywhere in this package.

lastLooked compared with:
- `dio/w`: the stored value (`DioLastLooked.value`).
- `dio/w/away`: the `since` route argument the home passes (the lastLooked it showed; `none` = it had none); without the
  argument, `DioWorldAnchor.effective(stored)`.
- `dio/w/area/{id}`: `DioWorldAnchor.effective(stored)`.

Why the anchor: the home calls `DioLastLooked.markLeft(now)` on ON_STOP and on dispose (as Home's markSeen), on the app
scope so the write survives the ViewModel. Stepping into an area or the away page stops the home's back-stack entry, so
the stored value becomes "just now"; comparing with it would always show nothing. The anchor (in memory, never stored)
is the lastLooked the home showed while RESUMED. The away page never calls markLeft.

## dio/w — Digital World home (mockup 1)

Header "Dio" / "Your digital world, in flow." + Search and Settings buttons + Prototype marker (the badges are Needs me).
Then: StorageNotices; the Visibility notice when not OBSERVING (existing headline, with Access / Privacy actions); a
CoverageBanner for the latest observation gap touching the last 24 h ("Review coverage" → Access); the `DigitalWorld` tree
(badge = needsMeCount, glow = activityLevel, dim, breath only for HAPPENING; `coverageIncomplete` = a gap in the last 24 h
or any area not COVERED); "Touch an area to step into it."; ONE calm line (glass card; opens the leading area):

| Situation | Line |
|---|---|
| one area has the highest activityLevel | "{Area} is most active today." + detail "{Kinds}." from its open situations (e.g. "Conversations and payments.") |
| two tie | "{A} and {B} are most active today." |
| three or more tie | "{n} areas are equally active today." |
| leader not COVERED | prefixed "In what Riyo could see, …" (+ the area's coverage line) |
| nothing kept, OBSERVING and every area COVERED | "Riyo kept no notifications today." |
| nothing kept otherwise | "Riyo kept no notifications today, and it couldn't observe all of today." |

Then the compact away entry ONLY when lastLooked exists and changesSince is non-empty ("{n} things changed while you
were away." + DioChangeStyle.summary + "See what changed" → `dio/w/away?since=…`), the four entries (Changes, Archive,
Search, Apps → `dio/w/changes`, `dio/w/archive`, `dio/w/search`, `dio/w/apps`), and the footer link to the classic Dio.
Tapping a leaf: `DigitalWorld` records `WorldTransition.Origin`, then `dio/w/area/{id}` (which applies `Modifier.worldEnter()`).

**When the away page shows: never automatically.** No redirect on open (a redirect would hide the world, fight Back and
re-trigger on every return). The home's entry card is the way in, plus links from other streams.

## dio/w/away — While you were away (P0)

Back + Prototype marker; "Good morning/afternoon/evening." (local hour 5–11, 12–16, else evening); then:
- **No lastLooked**: "This is your first look at your digital world here." + how it will work. No changes, no groups.
- Otherwise the headline ("{n} things changed…" / "Nothing changed…" (full coverage only) / "Riyo recorded no changes…"),
  "Since you left Dio at {time}", the Visibility notice when not observing, one CoverageBanner per gap inside
  [lastLooked, now], the limits (beyond retention; not observing when no notice is shown), then the four groups in a
  fixed order — **Needs me** (Prototype), **Progressed**, **Changed**, **Settled** — of ChangeCards (real `changesSince`,
  newest first; tap → `dio/w/situation/{id}`), then "Everything else is quiet." ONLY when `AwayCoverage.full` (no gap in
  the period, OBSERVING, lastLooked within retention) and at least one change.
- Primary "Enter digital world": Back when opened from the home (it passes `since`), else opens `dio/w`.

## dio/w/area/{areaId} — one area (mockups 2, 5, 8)

`Modifier.worldEnter()` page. Back + Search. Hero: the area sign tinted with the area hue, title, summary from real
counts ("1 in Needs me · 2 happening · 1 not sure yet · 3 settled recently", or "No open or recently settled situations
here."), the area's coverage line, a `SituationScene` of the dominant type (most frequent among open situations; ties →
most recent, then type order; none → generic), and, when an open situation has stages, the leading one's title, status
and `SituationLifecycle` (tap → detail). Filter chips with real counts:

| Filter | Content |
|---|---|
| Overview | conversation line ("{n} conversations · None in Needs me", only with open conversations); `NeedsMeSection` (3, View all → Situations); `HappeningSection` (5; empty line only when nothing is open, coverage-gated); UNKNOWN as `UnknownCard` (neutral; "Open source" launches the app; no feedback stored); `SettledSection` (3, View all → Archive); Apps as `SourceBadge` chips → `dio/w/apps/{pkg}` |
| Situations | Needs me (Prototype) + Happening as SituationCard + Riyo's hedged line for conversations (`interpretation`) + lifecycle preview when stages exist; then UNKNOWN cards |
| Changes | `changesSince` in this area as ChangeCards; honest empty line (first visit / covered / not fully observed); "All changes" → `dio/w/changes` |
| Archive | SETTLED as `ArchiveItem`, newest first; "Open the Archive" → `dio/w/archive` |
| Apps | `AppProvenanceRow` per source (situation counts) → `dio/w/apps/{pkg}`; "All apps" → `dio/w/apps` |

Shopping is situations-first (apps are provenance chips, never a launcher). Social/Personal: conversations through the
same grammar with Riyo's hedged lines; never "Awaiting your reply" or "Typing". Travel: bookings and rides with their
lifecycle (hero preview + Situations filter). Partition parity: `DioAreaText.view` counts equal the model's
`needsMeCount` / `happening` / `settledRecentCount` for every area (test).

## Accessibility, motion, performance

Page titles are headings; every control has a click label; leaves and cards keep the components' merged descriptions.
Targets ≥ 48dp (icon buttons, pills, chips; primary 52dp). Lazy lists (sections are bounded by their limits; full lists
are one lazy item per row). No animation in this package: only the tree's own lifecycle-aware entrance/breath and
`worldEnter`. Night/Dawn via `DioFreezeTheme` (follows the app theme); no hard-coded colours. One `dioSourceFlow`
collection per screen; the model runs off the main thread.

## REQUESTS (component owners / Master)

1. `WhileAwayCard`: a compact mode (headline + summary + one "See what changed" action). The home uses a private
   `AwayEntry` wrapper instead.
2. `SituationCard` / grammar sections: an optional footer slot (hedged conversation line, lifecycle preview), so the
   Overview sections can show them; today only the Situations filter does (private `SituationWithStory`).
3. `UnknownCard`: an `onOpen` (to the detail page); today only "Open source" is offered.
4. Public primary-button and icon-button components in `ui/dio/freeze` (private `PrimaryAction`, `GlassIconButton` here).
5. Master: point the Dio tab at the world home — in `RiyoApp.kt:216` replace `com.riyo.app.ui.dio.DioLandingScreen(nav)`
   with `com.riyo.app.ui.dio.freeze.screens.world.DioWorldHome(nav)`. RiyoUiTest's "at a glance" lookup then needs the
   classic screen (FW-10).

## Known gaps

- No screenshots / emulator pass (Master runs it). FLIGHT never occurs (F1-11), so no plane scene appears from real data.
- The area "Changes" filter lists only changes since lastLooked (DioWorld exposes no full in-retention change list); the
  full list is the record stream's `dio/w/changes`.
- The anchor is per process: after a process restart the away/area pages fall back to the stored lastLooked until the
  home has been shown once.

## Resolved in the wave 3 integration (dio-freeze)

The integration commit applied the stream REQUESTS: `DioSituation.sourcePackages` (parallel to `sources`; packages for
icons and opening apps, labels for text, `packageOf` / `packageFor`), `DioAppProvenance.Item.packageName` / `pkg`,
`DioWorld.changes` (every retained change; `changesSince` is its `at > lastLooked` filter), the public
`DioWorldModel.windowCoverage` / `gapsIn` / `coverageGaps`, `WhileAwayCard(compact, headline)`, a `footer` slot on
`SituationCard` and the three grammar sections, `UnknownCard(onOpen)`, public `DioPrimaryButton` / `DioIconButton`,
`SituationLifecycle(orientation = VERTICAL)`, public `ChangeSign`, `AppProvenanceRow(line)`. The private wrappers here
were replaced by those components; the Dio tab shows `DioWorldHome` on devices/emulator (Robolectric keeps the previous
landing for RiyoUiTest). Tests: `domain/dio/world/DioWorldModelIntegrationTest.kt`.
