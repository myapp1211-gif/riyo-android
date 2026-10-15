# DIO freeze wave 2: apps stream (`dio-w-apps`)

Branch `dio-w-apps` from `dio-freeze` @ 68084e2. PROTOTYPE; owner review gate before any merge. Package
`ui/dio/freeze/screens/apps` (hook `dioFreezeAppsSettingsRoutes`, already registered in DioNavGraph).

## Screens and routes

| Route | Screen | Reached from |
|---|---|---|
| `dio/w/apps` | Apps as provenance (mockup 8): "Apps" / "All your apps, in context.", coverage, FilterChips All / Active / Quiet (with counts), one glass row per app (`AppProvenanceRow` + the app's situations in context), then the SUPPORTING section "Who sent the most" (Today / Last 7 days, top 5, share as a fine rule) and a link to `dio/busy` | the world stream (shared string `dio/w/apps`); header action "Dio settings" opens `dio/w/settings` |
| `dio/w/apps/{pkg}` | One app: context line, `NeedsMeSection` / `HappeningSection` / `UnknownCard`s / `SettledSection` with all of the app's situations, "What this app sent" (Today and Last 7 days from DioBusyApps), links to the existing per-app item view per area (`dio/area/{id}/item/app:<pkg>`) and to Apps & notifications (`apps`, Don't collect) | an app row or a busy row |
| `dio/w/settings` | Dio settings (mockup 12): seven rows, each opening an EXISTING route only (list in conflicts FA-7) | the header action on `dio/w/apps` |

Situations open `dio/w/situation/{Uri.encode(id)}` (detail stream).

## Data mapping

- One ViewModel per screen (`dioViewModelFactory`): `dioSourceFlow(c)` + `DioLastLooked.of(c.settings).value` +
  `c.visibility.observePeriods(now - 30 d)` + the visibility state the screen observes (`rememberDioCoverage`, pushed
  into the VM) → `DioObservation` → `DioWorldModel.of(...)`, `flowOn(Dispatchers.Default)` (`DioAppsScreens.kt`,
  `dioAppsWorld`). Settings has no ViewModel (static links).
- `DioAppsModel.of(source, world)` (`DioAppsModel.kt`): one row per package Riyo keeps notifications from (minus Don't
  collect, filtered again); label = the latest `appName`; a situation belongs to the app when one of its `sources` equals
  the package or the label. Counts equal `DioAppProvenance.of(world.situations)` for that label (tested).
- Order: Needs me desc, Happening desc, all situations desc, latest situation desc, label, package. Never by kept volume
  (tested: the app that sent the most is first in Busiest apps and not first in the primary list).
- Active = has NEEDS_ME or HAPPENING; Quiet = the rest (UNKNOWN-only and SETTLED-only apps included).
- Context line from the app's NEEDS_ME + HAPPENING situations: one gives "1 {type noun} · {model statusLine}", several
  give up to two type counts; UNKNOWN as "{n} not sure yet"; none gives "Nothing in progress" (+ "{n} settled").
- Busiest apps: `DioBusyApps.of(source, period, ..., max = 5)` and `DioBusyWords` (busy stream), unchanged.

## Empty / UNKNOWN / coverage

- Not observing: the Visibility headline card with the existing fix (access / privacy), and every "Quiet" becomes
  "Nothing in progress" / "...that Riyo saw"; the empty list says it may be incomplete.
- Latest observation gap (still open or ended within 24 h): `CoverageBanner`, "Review coverage" opens `access`.
- UNKNOWN situations: neutral `UnknownCard`s on the app page, never counted as Active or Needs me.
- App not found (retention ended / Don't collect): an honest card plus a link to Apps & notifications.

## Known gaps

- The model's `DioSituation.sources` are app LABELS, while the components (`AppProvenanceRow`, `SourceBadge`,
  `SituationCard`, `UnknownCard`) treat a source as a package for the icon (REQUEST in the stream report). These screens
  pass the package to `AppProvenanceRow` and a label resolver to the sections, so text renders correctly either way; the
  small source icons inside situation cards fall back to the generic icon until the model or components change.
- Two packages sharing one display name both carry the situation (documented, rare).
- "Areas & categories" opens the classic Dio screen (`dio/classic`), where areas are listed and added; there is no
  separate areas-editor route.

## Resolved in the wave 3 integration (dio-freeze)

The integration commit applied the stream REQUESTS: `DioSituation.sourcePackages` (parallel to `sources`; packages for
icons and opening apps, labels for text, `packageOf` / `packageFor`), `DioAppProvenance.Item.packageName` / `pkg`,
`DioWorld.changes` (every retained change; `changesSince` is its `at > lastLooked` filter), the public
`DioWorldModel.windowCoverage` / `gapsIn` / `coverageGaps`, `WhileAwayCard(compact, headline)`, a `footer` slot on
`SituationCard` and the three grammar sections, `UnknownCard(onOpen)`, public `DioPrimaryButton` / `DioIconButton`,
`SituationLifecycle(orientation = VERTICAL)`, public `ChangeSign`, `AppProvenanceRow(line)`. The private wrappers here
were replaced by those components; the Dio tab shows `DioWorldHome` on devices/emulator (Robolectric keeps the previous
landing for RiyoUiTest). Tests: `domain/dio/world/DioWorldModelIntegrationTest.kt`.
