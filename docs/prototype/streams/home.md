# Stream S-HOME — Home boundary (calm NOW, AM-4) — PROTOTYPE

Branch `dio-proto-home` from `6927916` (worktree `riyo-dioproto-home-wt`). PROTOTYPE ONLY (OWNER-DIO-PROTOTYPE-1015):
never merged to main, never on the phone. `HomeScreen.kt`, `HomeFlow*.kt`, `HomeSurface.kt`, `HomeUiState.kt`, the Home
ViewModel and the widget are **not edited**; the shipped Home is one toggle away.

Owner direction (audit `riyo-ios/docs/master/DIO_PROTOTYPE_AUDIT_2026-10-15.md`, AM-4): Home = a calm personal surface
with a short, meaningful NOW; the notification dashboard below it (NEXT/LATER bands, events not in NOW, "Coming up" /
"Further ahead", the signal line) moves to Dio behind one gentle entry.

## What was built

| File (under `app/src/main/java/com/riyo/app/`) | What |
|---|---|
| `ui/dio/home/PrototypeHome.kt` | `CALM_NOW_ENABLED = true`; the in-memory switch (`isCalm/setCalm/wasChosen/defaultOn`); `PrototypeHomeEntry` shows the calm Home or the shipped `HomeScreen` |
| `ui/dio/home/CalmHomeModel.kt` | pure read-model `CalmHome.of(bands)` → `CalmHomeModel(now, inDio, routinesLeftOut)`; `CalmHome.target` (same routing as Home's flow); `personalGlimpses`; new copy constants |
| `ui/dio/home/CalmHomeScreen.kt` | the calm Home screen (`CalmHomeScreen`) and its compact NOW line (`CalmLine`) |
| `test/.../ui/dio/home/CalmHomeModelTest.kt` | 9 JVM tests (NOW parity, NEXT/LATER → Dio, Inv 1 guard, cap, empty, routing, glimpses, widget parity, banned words) |
| `test/.../ui/dio/home/PrototypeHomeToggleTest.kt` | 2 Robolectric tests (default OFF under Robolectric / ON on a device; toggles) |

### Screens and how to reach them

| Screen | Route | How to reach |
|---|---|---|
| Calm Home (prototype) | `home` (unchanged route; `RiyoApp.kt:215` → `PrototypeHomeEntry`) | Home tab. **Default on the emulator** (preference unset → ON on any non-Robolectric device) |
| Shipped Home (signed rev 2.6), side by side | `home` | bottom of the calm Home: **"Show the signed Home (rev 2.6)"**. The shipped Home then carries one strip under it: **"Prototype · back to the prototype Home"**. The choice is held in memory only (no new persistent store, so `DataInventory` / cloud-readiness G1 is unchanged); a cold start returns to the default (calm ON) |
| Dio landing (from the calm Home) | `spio` (Dio tab) | "More in Dio" entry on the calm Home (`nav.tab(Routes.SPIO)`) |

Toggle without touching the UI: force-stop and relaunch the app (`adb shell am force-stop com.riyo.app`) — the default is
the calm Home. Requested: a second toggle on the Dio landing footer (see Foundation requests).

## Data mapping (source → UI)

Everything comes from `HomeViewModel` flows already collected by the shipped Home (`ui/ViewModels.kt:157-408`), read
the same way; the bands are built with the **same call and inputs** as `HomeScreen.kt:192-205`.

| UI | Source | Code |
|---|---|---|
| Header (day, date, mode, Riyo glyph + dot) | `vm.state.now/mode`, `vm.inRiyo`, `vm.suggestionCount`; `HomeTop` (internal, reused read-only) | `CalmHomeScreen.kt` item `header` |
| Storage notices | `StorageNotices()` reused | item `storage-notices` |
| Access / reconnect / paused | `rememberNotificationAccess()`, `Visibility.state/headline` (same computation as `HomeScreen.kt:162-165`); shipped texts; `DioCoverageNotice` for the visual | items `access`, `health`, `paused` |
| Experiment line (Fio) | `vm.activeExperiment` | item `experiment` |
| Valley + Home's headline | `AttentionSurface` (internal, reused) with `Horizon.of(...)` computed **exactly** as `HomeScreen.kt:206-211` | item `surface` |
| Gap notice | `vm.gapNotice`, `Visibility.noticeText` (shipped text) | item `gap-{id}` |
| NOW lines | `HomeFlow.of(...)` bands → `CalmHome.of(bands).now` (`CalmHomeModel.kt`); WAITING uses Home's `WaitingObject` (reused); others `CalmLine` (app icon/name, Riyo's title, meta; never message text) | items `now-header`, `now-{key}`, `now-more` |
| More in Dio | `CalmHome.dioEntryLine(model)` (only whether `inDio` is empty; no count) → Dio tab | item `more-in-dio` |
| Life signal (Fio, Lio, Tio) | `vm.glimpses` minus the `SPIO` glimpse (`CalmHome.personalGlimpses`) ; `LifeSignal` reused | item `life-signal` |
| Observation (Fio) | `vm.glimpses.observation`; `ObservationLine` reused | item `observation` |

Lifecycle: the calm Home makes the same `HomeViewModel` calls the shipped Home makes (`reconcileSeen()` on resume,
`markSeen()` on stop/dispose, `noticeSeen/dismissNotice` for the gap notice, `setMode` for "Back to Normal"). No new
write, table, log, engine or persistent store (the toggle is in memory).

## Every Home element today → calm Home

Line refs: `HomeScreen.kt` at 6927916. Signed lines: MC = `docs/RIYO_MASTER_CONTRACT.md`, ADM = attention decision
model, OD = `CONTRACT_V4_OPEN_DECISIONS.md`, V4 = Contract v4, SPEC = DIO V1 rev 2.6 (citations as in the audit §3).

| # | Element today | Where | Calm Home | Why / signed lines |
|---|---|---|---|---|
| H1 | Header: day, date, mode chip + "Back to Normal", Riyo glyph with "waits" dot | :219-222 | **stays** (reused `HomeTop`) | personal / Centre entry; not notification-derived |
| H2 | Storage notices | :223 | **stays** | Core (storage error states are never silent) |
| H3 | Notification access card | :225 | **stays** (same text) | V4 D9 coverage on Home |
| H4 | Reconnect card (DISCONNECTED) | :226-228 | **stays** (shipped headline text, Dio visual) | V4 D9 |
| H5 | Paused card | :229-237 | **stays** (same words, split title/body; action to Privacy) | V4 D9 |
| H6 | Experiment line | :238-244 | **stays** | Fio, personal, opt-in |
| H7 | Valley sky, path, pulse, boats; Home headline ("N things need you" / "Nothing needs you." / coverage headline) | :251-263 | **stays unchanged** (same `Horizon.of` inputs) | MC #25 (MC:116-118, Valley approved); Inv 1 gating V4:369; AC-A3 SPEC:508 (headline count = widget count) |
| H8 | Gap notice | :265-271 | **stays** | V4 D9 gap ladder (V4:262-276) |
| H9 | Quiet state: Valley "Nothing needs you." + signal line | :273-277 | **Valley stays; signal line → Dio** (the "More in Dio" entry takes its place) | quiet copy is the shipped Horizon text, only when `Visibility.allClear` (V4 D9, RiyoUiTest :205-243 semantics) |
| H10a | NOW band (urgent threads incl. safety floor, events in motion, people waiting, OD-1 T-0/overdue dues, invitations), cap 3 + "+N more", label "Needs you now"/"Now" | :279-326, `HomeFlow.kt:96-114,117-131` | **stays**: same objects, same order, same cap, same label rule, as compact lines; tap opens detail/thread (Handled / Not important live there) | MC #48 (MC:329-331) / ADM:241 NOW is on Home; ATP:38 safety floor NOW on Home; OD:36, OD:60-62 T-0/overdue NOW; V4:65 obligations not removed by passive action; V4:101 attention instance = Home band |
| H10a′ | NOW objects' inline actions (Open app, Handled, Not important, ⋯ menu); Life Moment card actions (Call/Message/Plan/Later); Lio prompt card actions | :279-326, :348-370 | **simplified**: one tap → the existing detail / thread / Rio / Lio screen, where the same actions are | AM-4 "compact name-only lines"; no action is removed from the product (all reachable one tap away) |
| H10b | Any object Home counts as needing you that `HomeFlow` places outside NOW (e.g. overdue dated item without an OD-1 window → NEXT) | `HomeFlow.kt:121-128` | **stays on Home** (appended to NOW) | Inv 1: `HomeFlow.needsYou` (the one definition) must match what Home shows; V4:340 / SPEC:510 AC-A5 (Dio never shows needs-you) |
| H10c | NEXT band "Coming up": OD-1 T-3…T-1 dues, dated items today/tomorrow, approaching events (booked ride, parcel in transit, booking), open requests ("Open request"), waiting-not-urgent threads | `HomeFlow.kt:117-145` | **→ Dio** (landing "In progress" today; Dio › Situations when that stream lands) | AM-4; never labelled "needs you" in Dio (V4:340, SPEC:457 "NOW in Dio" REJECT stays respected); OD:76-77 snoozes/"Same bill?" honoured because Dio reads the same `AttentionInputs` path |
| H10d | LATER band "Further ahead": dues before T-3, dated threads after tomorrow | `HomeFlow.kt:124-145` | **→ Dio** (Situations) | AM-4 |
| H10e | LATER "Riyo noticed" weekly routines (Fio habit predictions) | `HomeFlow.kt:151-165` | **dropped from Home** (not moved to Dio: not notification-derived; still in Fio / What Riyo learned) | Inv 8 predictions stay Fio's; Dio is the digital-world lens |
| H11 | Signal line "N notifications · M surfaced · K kept out of your way" → Dio | :327 | **→ Dio** (replaced by "More in Dio") | MC:1138-1150 Home is not a notification dashboard; W-01 / O-1 counts need coverage context in Dio |
| H12 | Life signal strip: Dio · Fio · Lio · Tio glimpses | :328-337 | **Fio, Lio, Tio stay; the Dio glimpse (notification count) → Dio** | the Dio glimpse is the notification count (`HomeGlimpses.kt:50-51`) |
| H13 | Observation line ("Riyo noticed", Fio) | :338 | **stays** | personal, at most one |
| H14 | Snackbars (mode changed) | — | **stays** | — |
| — | Widget, calm summary, relay | `service/Outside.kt:40-68` | **unchanged** (not edited) | AC-A3 (SPEC:508), AD-16 (ADM:442): one plan; the calm Home reads the same plan, so the widget count = Home's headline count = needs-you threads on the calm Home (tested) |

### Why AM-4 keeps NOW on Home (and not AM-4′)

NOW is defined as "in NOW on Home now" (MC #48, MC:329-331; ADM:241) and the safety floor is "NOW on Home" (ATP:38);
OD-1 places T-0/overdue in NOW (OD:36, OD:60-62); obligations are never removed from Home by a passive action (V4:65);
an attention instance exists only on a Home band, a relay or Centre (V4:101); Dio may never show "needs you"/NOW
(V4:340, SPEC:457, SPEC:510 AC-A5). Moving NOW (or waiting-on-you / overdue) to Dio would need amendments to all of
those plus widget parity (AC-A3 SPEC:508, OD:76-77) — that is AM-4′, not recommended. AM-4 only moves NEXT/LATER and
the signal off Home, which touches MC #3 (MC:15-18 Home order) and the OD:60-62 placement note, not #48.

### Count parity (AC-A3)

`CalmHomeScreen` calls `HomeFlow.of` and `Horizon.of` with the same arguments as `HomeScreen`; `CalmHome.of` never drops
a `needsYou` object (H10b). `CalmHomeModelTest.widgetCountEqualsTheCalmHomesNeedsYouThreads` builds the plan through
`Dashboard.build` → `HomeUiModel.build` and checks `GlanceSummary.needYou` (the widget's and calm summary's count) equals
the needs-you threads on the calm Home. `HomeFlowTest`, `HomeV3Test`, `Od1ObligationTest`, `DueTodayParityTest`,
`SharedAttentionCountTest`, `WidgetCountParityTest` are untouched and still pass.

## Empty and coverage states

- Not loaded: Home's skeleton.
- Observing, nothing in any band: Valley "Nothing needs you." (shipped Horizon text, only when `Visibility.allClear`),
  then "More in Dio" only (sparse, like the shipped quiet Home).
- Not observing / unknown / paused / gap: the Valley shows the shipped coverage headline (`Visibility.headline` /
  `Visibility.recovered`) or "Riyo can't confirm what needs you"; access / reconnect / paused notices above it. Never an
  all-clear.
- NOW empty but NEXT/LATER present: no NOW section; the Valley says "Nothing needs you." with Home's sub-line
  ("N coming up next. Nothing urgent.", shipped), and "More in Dio" says "What's coming up and what's in progress is in Dio."

## Tests and gating

- RiyoUiTest reaches Home through `PrototypeHomeEntry`. Under Robolectric the preference is unset and `defaultOn()` is
  false (`Build.FINGERPRINT == "robolectric"`), so it renders the shipped `HomeScreen` byte-for-byte: "NOW", "Handled",
  "Nothing needs you." gating, quiet-Home sparseness all unchanged. No BuildConfig field, no test edited.
- The calm screen itself has no Compose UI test yet (known gap); its logic is in the pure model, which is tested.

## Known gaps

- Dio does not yet list every moved object: the landing's "In progress" shows live events + coming up; open requests,
  waiting-not-urgent threads and "Further ahead" need Dio › Situations (concepts stream). Until it lands, those objects
  are reachable on Dio only partially (and in full on the signed Home via the toggle).
- The Valley path still draws NEXT/LATER lights and the shipped sub-line "N coming up next" (kept unchanged to keep
  Home's approved visual and headline wording); the owner may want the Valley to reflect NOW only (design + M-b).
- "People waiting on you" stays in NOW because HomeFlow puts it there and it counts toward `HomeFlow.needsYou`; the owner
  direction lists waiting-on-you among things moving to Dio, but Dio cannot carry "waiting on you" (#49 / AD-15) or a
  needs-you object (V4:340). Open owner decision (AM-4 vs AM-4′).
- Inline NOW actions are one tap deeper (detail/thread screens).
- No Compose UI test for the calm screen; emulator pass by Master.

## Foundation requests (to Master)

- R-H1 (`DioLandingScreen.kt` footer): add a second toggle next to "Open the current Dio (signed rev 2.6)", e.g.
  "Home: prototype / signed", calling `com.riyo.app.ui.dio.home.PrototypeHome.setCalm(on)` (in-memory; Home reads it
  the next time the Home route composes).
- R-H2 (`docs/prototype/README.md` navigation table): Home row → "calm Home by default on the emulator; signed Home via
  the toggle at the bottom of Home".
- R-H3 (concepts stream): Dio › Situations should list the objects the calm Home sends to Dio (`CalmHomeModel.inDio`:
  NEXT/LATER dues, open requests, approaching events, waiting-not-urgent threads), never labelled "needs you".

## Verification

`assembleDebug` OK; `testDebugUnitTest` (full suite, under the gate lock) 1651 testcases, 0 failures, 0 errors,
23 skipped (summed per testcase from the JUnit XML). Home-pinning suites all green: HomeFlowTest 7, HomeV3Test 9,
Od1ObligationTest 13, DueTodayParityTest 4, SharedAttentionCountTest 6, WidgetCountParityTest 2, RiyoUiTest 14,
DataInventoryTest 7; new CalmHomeModelTest 9, PrototypeHomeToggleTest 2.
