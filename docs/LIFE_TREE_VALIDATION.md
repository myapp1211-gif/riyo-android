# Life Tree: build report and validation (0.18.0)

**Scope:** plan phases B–M are implemented, and Phase N (real-device validation) has started; see the bottom of this document.

The design is in `LIFE_TREE_PLAN.md`. Contract amendment **v1.2**: the bottom bar is Home / Spaces / Srio / Life Tree, and Settings moved to the top right.

## What was built (by phase)

| Phase | Delivered | Where |
|---|---|---|
| B | Life day model, completeness, solar calculation, rest window estimate, optional step counter and coarse location (both off by default), Room **v12** (4 additive tables) | `domain/life/LifeModels.kt`, `Solar.kt`, `LifeDayAggregator.kt`, `service/LifeSensors.kt`, `data/local` |
| C | Daily aggregation: days are incremental and final once sessions expire; there is a backfill; snapshots are replayed day by day | `data/repository/LifeRepository.kt` |
| D | Personal baseline: robust median and MAD per signal, separate weekday and weekend, 3/7/14/30/90-day windows | `LifePatterns.kt` (`LifeBaseline`) |
| E | Pattern engine, persistence, associations, confidence engine, evidence registry, health language policy | `LifePatterns.kt`, `Evidence.kt` |
| F | Life state engine: EMA roots and trunk, branches, leaves, mood, season (persistence plus a lock), atmosphere, time returned, and "what did your phone replace" | `LifeStateEngine.kt` |
| G | Render model, deterministic and seeded once per install | `RenderModel.kt` |
| H | Life Tree page, bottom bar change, Settings at the top right (Home, Spaces, Srio, Life Tree) | `ui/life/LifeTreeScreen.kt`, `RiyoApp.kt` |
| I | Slow wind, glow and fireflies. Animation stops with the screen, is absent with reduced motion, and never feeds any number. | `ui/life/LifeTreeCanvas.kt` |
| J | Season palettes, real sun position and shadow, moon and stars, restless night, mist, wind, soft cloud | `LifeTreeCanvas.kt` |
| K | Tap targets (roots, trunk, branch, leaf, sky, season) with explanation sheets; zoom (Day, Week, Month, Year rings, Life path); day replay ending in "What changed today?" | `LifeExplain.kt`, `LifeTreeScreen.kt` |
| L | One optional experiment offered from a persistent pattern. "Try for 7 days" counts as approval; it is measured through the existing Phase 3C engine and grafts a bud on its branch. | `LifeTreeViewModel.kt` |
| M | Recognition as blooms: discovered → practiced → established → embedded, or resting. Personal records compare you with yourself. | `Recognition.kt` |

## Every visual has a data basis (no decorative randomness)

| Visual | Data basis |
|---|---|
| Growth (seed → mature) | Measured days |
| Roots | Rest-window consistency, late-night deviation, rest length (EMA 0.12) |
| Water table | Rest window vs your usual |
| Trunk lean and grain | First-use steadiness, checks, switches (EMA 0.08) |
| Branches | Domain minutes vs your usual over 14 days. Unknown branches are dashed and labelled. |
| Leaves | One per day. Shape follows the day's type; the veins follow that day's 6 × 4-hour rhythm. |
| Fallen leaves and soil | Fragmented or digitally full days, composted |
| Buds | Active experiments |
| Blossoms | Established recognitions |
| Fireflies | Returned minutes ÷ 10 |
| Season | Persistent pattern trends with hysteresis |
| Atmosphere | Persistent patterns: restless night, mist, wind, still, soft cloud |
| Sun, moon and shadow | Real solar position (approximate without location, and labelled so) |

The tree's shape (branch jitter, leaf placement) comes from a per-install seed. The same state always draws the same tree, and that is tested.

## Safety and honesty
- **No fabricated data.**
  - Unknown values stay null and are shown as unknown.
  - Without Usage access, the page is LIMITED: "This view currently reflects notification behaviour, not full phone usage."
  - Day 1 shows a seed and "Your picture is still forming."
- **Rest is labelled.** It is always "estimated from phone inactivity", never sleep.
- **Steps are labelled.** They come from the on-device counter only with permission, "counts while you carry your phone".
- **Wording is controlled.** All health-adjacent wording passes `HealthLanguagePolicy`. Its deny-list includes "addicted", "unhealthy", "damage", "years lost", "lifespan", "you have", "depress", "disorder", "wasted", "caused" and "health score".
- **Guidance is gated.** It is shown only from `EvidenceRegistry` entries (CDC/AASM sleep, WHO activity), with medium confidence or better, and labelled as general guidance.
- **Associations are worded as associations.** For example, "They may be related; this doesn't show that one causes the other."
- **The 100-year view is a metaphor.** It has no countdown and no prediction; age is optional.
- **Privacy:**
  - aggregates only and no content;
  - the location is rounded to 0.1° and kept as a single point;
  - "Clear Life Tree history" works, and clearing Behaviour history or erasing everything also clears Life Tree (tested).

## Automated evidence
New test classes:
- `LifeEnginesTest` (15):
  - robust baseline;
  - separate weekday and weekend baselines;
  - one bad night is not a pattern and the roots barely move;
  - repeated late nights shift the night gradually and recovery restores it;
  - a work-heavy week is not judged;
  - the four demo weeks differ;
  - seasons need persistence;
  - confidence caps;
  - no Usage access means nothing is invented;
  - day 1 is a seed;
  - steps and rest are never invented;
  - rest window with night glances;
  - solar times;
  - a usual quiet hour filled;
  - time returned needs a baseline.
- `LifeTreeWordsAndRenderTest` (11):
  - evidence entries are sourced;
  - deny-list behaviour;
  - associations need confidence;
  - **every sentence generated for all four demo weeks passes the policy**;
  - one heavy day gives no warning;
  - messaging time is not distraction;
  - deterministic render;
  - visuals follow their data basis;
  - a seed, not a fake tree;
  - unknown branches are marked;
  - hit-testing;
  - animation doesn't change the data.
- `LifeTreeMigrationTest` (2): v11 → v12 keeps everything, and clearing Life Tree removes its data.

Navigation UI tests were updated: Settings opens from the top-right icon, and Life Tree is a tab.

**Full suite: 626 tests, 0 failures.**

Opt-in visual QA (`-PriyoScreens=true`):
- `LifeTreeDemoShots` renders the four demo weeks by day and by night.
- `ScreenshotTest` renders the Life Tree page, fed by the real pipeline with synthetic usage.
- Both were reviewed. The first renders had branches off-canvas and a missing branch draw call; both are fixed.
- Known test-infrastructure issue: running the light and dark screenshot tests in one JVM can contend for the settings file. Run them one at a time.

## Phase N: real-device validation (7–30 days), not yet complete
This takes days of real life. Only the build is done today. Procedure:
1. Install 0.18.0. Make sure Behaviour measurement (Srio) and Usage access are on.
2. Optional: allow steps and location from Life Tree → Explore.
3. **Day 1:** expect a seed or sapling with "Your picture is still forming." Note the completeness.
4. **Daily**, counts only (no content), check from Diagnostics or a database dump of `life_days` and `life_snapshots`:
   - coverage;
   - rest window start, end and length;
   - completeness;
   - confidence;
   - season and its candidate;
   - atmosphere;
   - growth.
5. **Day 7:** baselines form and patterns may appear. The tree should differ from day 1, and every change should be explainable from its "See why" sheet.
6. **Battery:** keep the page open for 5 minutes, then check that animation stops in the background. The listener batches steps every 10 minutes.
7. Record the results here. No screenshots of private screens.

## 0.18.1: visual redesign (owner feedback: "pale, needs wow")
The redesign keeps the same data basis; only the drawing changed. Unit tests are unchanged, and the full suite still has 626 tests with 0 failures.
- **Full-bleed living world.**
  - Hills and a water pool.
  - Real sun with rays by day.
  - Moon and stars by night.
  - Aurora only on calm nights, which needs steady roots.
  - Violet haze on restless nights.
- **The potential tree.** The full-grown tree is a soft silhouette, drawn as one layer at one alpha. The measured tree grows into it.
- **Days as luminous strands.** Each day hangs from its domain's branch:
  - the leaf's colour follows the day type;
  - the veins follow that day's rhythm.
- **Recursive limbs.** Unknown branches are dashed, with no invented foliage.
- **Organic roots.** They are tapered and glow at night in proportion to rest steadiness.
- **Glows are gradients.** Every glow is a radial gradient, never a solid disc.
- **Review.** The demo weeks (day and night) and the real page were reviewed from `-PriyoScreens=true` renders.
