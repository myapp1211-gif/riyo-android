# DIO prototype — files and ownership

Paths under `app/src/main/java/com/riyo/app/`. **Rule: one owner per file.** The foundation stage has already made the
only edits the shared hot spots need (`ui/RiyoApp.kt`); no stream edits `ui/RiyoApp.kt`, `ui/ViewModels.kt`,
`ui/dio/DioNavGraph.kt`, `ui/dio/DioRoutes.kt` or the foundation files below. If a stream needs a change in a
foundation file, it asks Master; Master routes it to one agent.

## Foundation stage (this commit)

| File | Status | Owner after this commit |
|---|---|---|
| `ui/RiyoApp.kt` | CHANGED (+7/−2): Home route → `PrototypeHomeEntry`; Dio tab → `DioLandingScreen` behind `DioPrototype.LANDING_ENABLED`; `dioPrototypeGraph(nav)` registers every prototype route | frozen (foundation) |
| `ui/dio/DioRoutes.kt` | NEW: `DioPrototype` flag; `DioRoutes` (LANDING, CLASSIC, EXPLORE, AREA + `area(id)`, SITUATIONS, THREADS, CHANGES, ARCHIVE) | frozen (foundation) |
| `ui/dio/DioNavGraph.kt` | NEW: `dioPrototypeGraph` (classic + calls each stream's `dio…Routes`) | frozen (foundation) |
| `ui/dio/DioTokens.kt` | NEW: `DioTheme.colors`, `DioSpace`, `DioShape`, `DioType`, `DioMotion` | frozen (foundation) |
| `ui/dio/DioSurfaces.kt` | NEW: `PrototypeMarker`, `DioSurface`, `DioSectionHeader`, `DioEntryRow`, `DioEntryTile`, `DioEmptyState`, `DioCoverageNotice`, `DioScaffold`, `DioLandingFrame`, `dioStubBody` | frozen (foundation) |
| `ui/dio/DioIcons.kt` | NEW: concept and event glyphs; `AreaNode.dioGlyph()/dioTint()` | frozen (foundation) |
| `ui/dio/DioPrototypeData.kt` | NEW: `DioSource` + `dioSourceFlow(c)` (the one shared read), `dioViewModelFactory`, `DioWorld`/`DioMoving`/`DioWorldModel`, `DioWorldViewModel`, `rememberDioCoverage` | frozen (foundation) |
| `ui/dio/DioWorldMap.kt` | NEW: the digital world visual | frozen (foundation) |
| `ui/dio/DioLandingScreen.kt` | NEW: the landing | foundation (later landing polish only via Master) |
| `test/.../ui/dio/DioPrototypeFoundationTest.kt` | NEW: wording/geometry tests for the foundation | foundation |
| `docs/prototype/README.md`, `DIO_VISUAL_SYSTEM.md`, `DATA_MAP.md`, `FILES.md` | NEW | Master (others append via Master) |
| `docs/prototype/PROTOTYPE_CONFLICTS.md` | NEW | shared, **append-only**, each stream in its own row range |

Stub files below are NEW in this commit and **handed over** to their stream.

## Parallel streams

Each stream: works in its own package; registers its routes inside its own `NavGraphBuilder.dio…Routes()` (already
called by `DioNavGraph`); builds its ViewModel with `dioViewModelFactory { … }` (never the shared factory in
`ui/ViewModels.kt`); reads data with ONE `dioSourceFlow(c)` collection per screen plus its own pure adapter in its own
file (new pure read-models may also go in `domain/engine/dio/<stream>/`); uses only the foundation tokens/surfaces;
adds its tests under `test/.../ui/dio/<stream>/` or `test/.../domain/dio/<stream>/`; appends its rows to
`PROTOTYPE_CONFLICTS.md`. Names in code avoid clashes: `DioChanges…` (not Fio's `ChangeRepository`), `DioExplore…`
(not `Dashboard`), `DioThread…`/`DioSituation…` (not `Threads`/`EventThreads`).

| Stream | Owns (edit freely) | May create | Routes it owns |
|---|---|---|---|
| **S-DASH dashboard inside DIO** | `ui/dio/explore/DioExploreScreen.kt` (stub) | `ui/dio/explore/*`, `domain/engine/dio/explore/*`, tests | `dio/explore` + any `dio/explore/...` |
| **S-AREA areas + detail flow** | `ui/dio/area/DioAreaScreen.kt` (stub) | `ui/dio/area/*`, `domain/engine/dio/area/*`, tests | `dio/area/{id}` + any `dio/area/...` (e.g. `dio/area/{id}/item/{nid}`) |
| **S-CONCEPTS situations / threads / changes / archive** (one agent, or split per package) | `ui/dio/situations/DioSituationsScreen.kt`, `ui/dio/threads/DioThreadsScreen.kt`, `ui/dio/changes/DioChangesScreen.kt`, `ui/dio/archive/DioArchiveScreen.kt` (stubs) | the same four packages, `domain/engine/dio/{situations,threads,changes,archive}/*`, tests | `dio/situations`, `dio/threads`, `dio/changes`, `dio/archive` + sub-routes |
| **S-HOME Home boundary (calm NOW, AM-4)** | `ui/dio/home/PrototypeHome.kt` | `ui/dio/home/*`, tests | none new (Home route already goes through `PrototypeHomeEntry`) |

Shared detail flow: the item detail (`notification/{id}`, `NotificationDetailScreen`) and the communication thread
(`thread/{tid}`, `ThreadScreen`) are existing rev 2.6 screens ("Situation Detail" mapping) and are **not edited** by
any stream; link to them with `nav.notification(id)` / `nav.thread(tid)`. If a new detail surface is needed, S-AREA owns
it under `dio/area/...`, and the others link to it.

Home stream constraints: do not edit `ui/screens/HomeScreen.kt`, `HomeFlow*.kt`, `HomeSurface.kt`, `HomeUiState.kt` or
the Home ViewModel; build the variant in `ui/dio/home/` from `HomeViewModel`'s existing flows (read-only) and switch
inside `PrototypeHomeEntry` on `PrototypeHome.CALM_NOW_ENABLED`. Existing Home tests (`HomeFlowTest`, `HomeV3Test`,
`Od1ObligationTest`, `DueTodayParityTest`, `SharedAttentionCountTest`, `WidgetCountParityTest`, `RiyoUiTest` Home
assertions "NOW" / "Handled") must keep passing: report any that pin the old Home rather than editing them.

Emulator stage: reads this file and `README.md`; captures every route above in light and dark into
`docs/prototype/screenshots/`.
