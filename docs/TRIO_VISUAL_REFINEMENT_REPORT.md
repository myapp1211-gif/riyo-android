# Trio visual refinement + simple permission architecture — report

Riyo 0.22.0 · 2026-10-01

**TRIO REFINEMENT STATUS: 🟡 COMPLETE WITH LIMITATIONS.** It's built, tested and inspected in rendered screenshots, but not yet on the phone (that needs "install"). Some time ranges still have data gaps (§15).

## 1. Existing Trio architecture (audited)

- **Screen** — `ui/life/TrioScreen.kt`:
  - header with three round buttons;
  - Day / Week / Month / Year / Life chips;
  - a season chip;
  - the canvas;
  - one sentence;
  - "See what changed" and "Replay today".
- **Canvas** — `ui/life/LifeTreeCanvas.kt`, which draws only from `LifeTreeRenderModel`:
  - real sun, stars, aurora or haze;
  - roots for recovery, trunk for rhythm stability, branches for life areas;
  - one leaf on a strand per measured day; fragmented days fall as compost;
  - fireflies for time returned.
- **Data:**
  - `TrioViewModel` → `LifeRepository` (Srio usage days, cached `LifeState` snapshots) → `LifeStateEngine` (patterns, mood, season, sentence) → `LifeTreeRenderer`.
  - Steps and coarse location are optional.
  - Demo weeks are labelled.
- **Real vs placeholder:** almost everything was already real data. The weak spots were:
  - the faint "potential" silhouette dominated while few days were measured, so stability looked like emptiness;
  - Lio and People data were **not used** at all;
  - Day and Week only dimmed leaves;
  - the sentence ignored the range;
  - Replay had no provenance;
  - the Explore sheet **launched permission dialogs** (steps, location).

## 2. Visual changes (hierarchy)

The order of emphasis is now: **tree → lights → sky → words → controls**.

- **The outline became a tree.** It was a faint glow; now it has a tapering trunk with a flared base, clear main limbs (drawn heavier than twigs), and an open canopy made of leaf clusters (not one cloud blob) that lets the sky through. It sits at 26–32 % opacity, so the measured tree still reads brighter over it.
- **Stable looks alive.** A calm, warm light is held in the crown (`drawMoodGlow`), with a few slow motes.
- **Top buttons sit in the sky.** People, Explore and Settings are all functional, so none were removed. They now have a 34 dp translucent fill, no border and an ink-tinted icon (`SkyButton`), so they no longer look like a floating toolbar.

## 3. Tree changes

- **Trunk:** a soft rim light down one side for roundness, and stronger alpha for unknown data (0.85).
- **Roots:** thicker and clearer; unknown roots at 0.55 instead of 0.35.
- **Canopy:** leaf-cluster silhouette (above).
- **Changing mood:** fresh buds of light at four twigs.

## 4. Animation

These reuse the two existing infinite transitions (11 s wind, 3.2 s glow); no new clocks.

| Mood | Motes | Movement |
|---|---|---|
| Stable | 9 | Slowly circle the crown |
| Changing | 14 | Drift up |
| Scattered | 20 | Flicker gently |
| Settling back | 12 | Rise from the roots |

- **Reduced motion:** everything is still.
- **Off-screen:** animation stops when Trio isn't composed or the app isn't drawing.

## 5. Time-range behaviour (`domain/life/TrioView.kt`)

| Range | Tree | Lights | Words |
|---|---|---|---|
| Day | Today's leaf highlighted | Today's moments | Today's leaf type "so far", first phone use, longest stretch away (observed) |
| Week | The last 7 leaves highlighted | 7 days | Mood title + the engine's evidence sentence |
| Month | Whole tree | 30 days | Same, with "recently" |
| Year | Growth rings (one per measured week, width = steadiness) | — | Weeks seen, current season and its meaning |
| Life | 100-ring life scale (never a countdown) | All kept moments | "N days measured, M moments you kept. Nothing measured against anyone, nothing predicted" |

## 6. Event visualisation (lights)

- **Confirmed moments** glow on the branch of their life area, coloured by kind. They come from:
  - Lio's confirmed memories;
  - People's saved dates that came round inside the range.
- **Lio's open questions** are hollow dashed rings, labelled "Maybe…". They are never shown as fact.
- **Kinds:** connection, family, celebration, work, achievement, learning, health, rest, creativity, exploration, and a meaningful experience.
- **Tapping a light** opens a sheet with what it is, its date and its provenance tag.
- **Placement** is deterministic. It uses the real tree's twigs, or the outline's when the tree is still a seed.

## 7. Insight logic

- **Visual mood:** `TrioView.mood` maps the engine's `LifeMood` to Forming, Steady, Changing, Scattered or Settling back. It is a visual state, never a judgement.
- **Wording:** for the old message "Your days have been close to your usual" + "The soft outline…", the screen now says **"Your rhythm has been steady."** + **"Riyo hasn't noticed a major shift in your recent pattern."**
- **Other moods** pair "Something changed this week." (or "Your rhythm is settling back.") with the evidence sentence.
- **When access is thin** (only notifications are known), it says "Your recent rhythm is still taking shape.", explains why, and offers **"Review Riyo access"**.
- **Language policy:** every generated text passes `HealthLanguagePolicy`, and a test forbids score, %, rating and grade.

## 8. Replay

- **The animation:** the sky sweeps 5 AM → now, and a caption shows the hour, the stretch and its provenance ("2 PM · Phone in use · observed").
- **The sheet afterwards — "Today, as Riyo saw it",** grouped Night / Morning / Afternoon / Evening:
  - the estimated rest window (**inferred**);
  - phone-in-use and phone-mostly-quiet stretches (**observed**);
  - moments you kept (**confirmed**);
  - Lio questions (**inferred**).
- **Legend:** observed / inferred / confirmed. Nothing is filled in between.
- **Without data or with reduced motion,** the sheet opens directly ("Riyo doesn't have enough of today yet…").
- **"See what changed"** lists each pattern as **What · When · Why it stands out · Evidence** ("Seen on 5 of 7 days · medium confidence"). If there are none: "Nothing significant changed in your recent rhythm."

## 9. Permission audit

| Permission | Purpose | Feature | Required now? | Requested where (before → now) | Repeat risk (before) | Action |
|---|---|---|---|---|---|---|
| Notification listener (special) | What deserves attention | Home, Spio, History | Core | Onboarding + Home card → **Riyo access** (onboarding's last page is the same list) | Low | KEEP |
| PACKAGE_USAGE_STATS (special) | Phone rhythm | Srio, Trio, Lio idle | Optional | Srio setup, Behaviour settings → **Riyo access** | Medium | KEEP |
| POST_NOTIFICATIONS (13+) | Riyo's own reminders, summary, birthdays | Reminders, digest, People | Optional | **Every** reminder set, focus plan, digest toggle (dialog each time) → **Riyo access only** | **High** | KEEP, centralised |
| READ_CALENDAR | Calendar overlap | Lio | Optional | Lio calendar switch → **Riyo access** | Medium | KEEP |
| READ_CONTACTS | Birthdays, saved contacts | People, Settings | Optional | People "Look in Contacts", Settings switch → **Riyo access** | Medium | KEEP |
| ACTIVITY_RECOGNITION | Steps | Trio Body branch | Optional | **Trio Explore** → **Riyo access** | Medium | KEEP |
| ACCESS_COARSE_LOCATION | Real sun | Trio sky | Optional | **Trio Explore** → **Riyo access** | Medium | KEEP |
| Battery optimisation (special) | Keep listening | All | Optional | Settings → **Riyo access** | Low | KEEP |
| INTERNET, FINE / BACKGROUND location, Health Connect, Accessibility | — | — | — | Never declared | — | not added (DEFER until a feature exists) |

## 10. Permissions removed / deferred / kept

- **Kept:** all eight, because each serves a feature that exists today.
- **Removed:** none (nothing unused was found).
- **Deferred:** nothing new was declared.
- **Lint/manifest guard:** the declared runtime permissions must equal `AccessKind`'s set (test).

## 11. Centralised permission flow

- **Domain** (`domain/access/Access.kt`):
  - `AccessKind` gives each kind a purpose title and line, plus What / Why / Where / Privacy, with the Android name only as detail.
  - `AccessStatus` is On / Not set up / Off / Off in Android settings / Not needed on this phone.
  - `AccessPolicy` holds the status, the step and the calm "missing" line.
- **Android side** (`service/AccessReader.kt`): reads the live state, re-read on every resume, and opens the right system screen.
- **UI** (`ui/screens/RiyoAccess.kt`):
  - **Settings → Riyo access**, and onboarding's last page, show the same list.
  - Allowing a permission switches on its one feature (steps on, real sun, Lio calendar, contact recognition), so nothing else needs setting up.
- **The sequence:** install → intro → "Choose what Riyo can use" → Home → quiet operation.

## 12. Permission request locations

Android's permission dialog has exactly **one** call site: `RiyoAccessList`. Special-access screens open only from `AccessReader`, plus onboarding's "Turn on notifications". Both are enforced by a source-scanning test.

## 13. Repeat-prompt prevention

- **Asked once is remembered.** Riyo records that it asked (`access:asked:*`), so it can tell "refused" (Off) from "blocked" (Off in Android settings).
- **Blocked is never re-asked.** The row opens Android's app page instead.
- **Features never ask.** Without access they show a calm line plus "Review access":
  - Trio: "Review Riyo access", and the Explore switches point there;
  - Lio's calendar switch;
  - People: "Allow in Riyo access";
  - Srio setup: "Allow in Riyo access";
  - Settings: contacts, battery;
  - Privacy center;
  - digest: "Calm summary on. Allow Riyo's reminders in Riyo access to receive it";
  - reminders: no prompt at all; they still show inside Riyo.
- **Micro-prompts** (Lio questions) never touch permissions.

## 14. Privacy handling

- **Light labels** come only from Lio (experience type + your place label) and People (title or kind). There's no notification text, no amounts, no numbers.
- **Detail stays in sheets.** The canvas shows colour only; labels appear only in the sheet you open.
- **Nothing new is stored.** No internet.

## 15. Real vs placeholder data (TRIO DATA GAPS)

- **Real:** everything drawn.
- **No placeholders were added.** The demo weeks are still explicitly labelled "Demo".
- **TRIO DATA GAP — no event history before Lio/People existed.** Lights start empty for most users until they confirm moments.
- **TRIO DATA GAP — no per-hour location.** Replay has no "real-world experience" stretches unless Lio confirmed one (by design: Lio doesn't use location).
- **TRIO DATA GAP — Year/Life lights:** Lio memories are kept as long as the user keeps them, but Srio days are limited by retention, so Year rings show only measured weeks.
- **Tree states vs spec:** the visual states are the four in the spec plus "Taking shape" for thin data, which is truthful rather than a fifth judgement.

## 16. Tests

All 726 pass, with 7 opt-in tests skipped. The new ones:

- **`TrioViewTest` (10):** moods; lights by range with provenance; refused questions leave no light; saved dates only once they've happened; lights placed deterministically and tappable; steady wording; every range reads differently and passes the language policy, with no score words; a thin picture → review access; changes as what/when/why/evidence; replay only from signals, with phases and nothing after now; no notification text in lights.
- **`AccessTest` (6):** fresh install → Not set up / Allow; granted, denied and blocked told apart, blocked → Android settings; special access; purpose-first, never-pressuring wording; only permissions for existing features (manifest-checked, no INTERNET, no fine location); **no feature asks for permission itself** (source scan).
- **`AccessUiTest` (2, Robolectric, real app):** Settings → Riyo access lists every purpose and requests nothing. Opening Trio and its Explore sheet requests nothing and shows no score.
- **Still passing:** the existing life-tree words/render/hit-test tests, migration tests and navigation tests.
- **Not covered by automated tests:** rotation and background/foreground are covered structurally (state is `rememberSaveable` for the range; animations stop with composition), not by a dedicated test. Frame-time profiling was not done.

## 17. Build result

`:app:assembleDebug` succeeds: 0.22.0, versionCode 29, 36.2 MB. There's no INTERNET permission (`verifyNoInternet` guard).

## 18. Known limitations

- **Not yet seen on a real phone.** The rendering was checked in Robolectric native-graphics screenshots.
- **Week and Month can share a title** when the mood is the same. Their trees, highlights and lights differ.
- **Year and Life are the existing rings and life-scale views** with new words, not new tree renderings.
- **The "Changing" buds are visual mood, not specific events.** They're placed at twigs, not tied to dates.
- **Performance:** the canvas recomputes the layout each frame (as before) plus one outline layout. It's fine on the OPPO class of device; there's no low-end profiling yet.
- **Access on the phone:** POST_NOTIFICATIONS was denied on the owner's phone (friend-beta audit). It now shows "Off" in Riyo access instead of being asked again.

## 19. Screenshots (synthetic data)

These are rendered by `LifeTreeDemoShots` (`-PriyoScreens=true`), and copies are in `docs/trio/`:

- `tree_early_steady_day.png` / `tree_early_steady_night.png`: few days measured, close to usual, four kept moments. It now reads as a calm, living tree.
- `tree_restorative_night.png`, `tree_fragmented_night.png`: fuller trees with lights and mood motion.

The final test: Trio still reads as a place, not a dashboard. There are no cards, numbers or charts on the tree, and the words are one observation.
