# Trio: what shapes the tree, growing from the roots, Health Connect, app colours

Riyo 0.25.0 · 2026-10-02

**Status: 🟡 BUILT AND TESTED, NOT YET ON THE PHONE.** 753 tests pass. It's not installed until "install", and Health Connect needs checking on the OPPO.

## 1. What shapes the tree (weights, shown to the user)

| Area | Weight | On the tree | Basis |
|---|---|---|---|
| Rest and sleep | 25% | Pond, root glow | Health Connect sleep (measured), otherwise phone-inactivity estimate |
| Rhythm | 20% | Roots, trunk | When days start (Srio), sleep times |
| Movement | 15% | Body branch, leaf size | Health Connect steps and exercise, or the phone's step counter |
| Attention | 15% | Leaf colour | Late-night use, checks (Srio) |
| Connection | 15% | Relationships branch, pink crystals | Messaging time (Srio), moments with people (Lio), People |
| Moments | 10% | Crystals | Lio (you told Riyo), finished events (observed) |

- **Importance, never a score.** Nothing is added up or graded, and you're only compared with your own usual (`domain/life/TrioAreas.kt`).
- **Used for two things:** how strongly an area moves the tree, and what Trio says first (`TrioAreas.lead`: weight × confidence × change).
- **Confidence:** measured 1.0, estimated 0.6.
- **Missing data:** a missing area says so ("not measured" plus "Review access"), and its share goes to the areas Riyo can see (`TrioAreas.shares`).

**Shown to the user** in the **Read your tree** sheet (under the insight). It contains:

- one plain line per area, most important first;
- "shapes 25% of your tree";
- what the line is based on, and where it shows on the tree (tap an area to light it up);
- a "What shapes your tree" explanation, including "these are not scores".
- **The insight under the tree** now leads with the biggest change in the heaviest area Riyo can see (Week, Month, Year).

## 2. Growing from the roots

**Growth** = days Riyo has some measurement for (Srio, Health Connect or steps) ÷ 90.

| Stage | When |
|---|---|
| Roots and a sprout | Day 0 |
| A sprout with three limbs | Under 10% |
| A sapling with five limbs | Under 30% |
| A young tree | Later |
| The full crown | About 90 days |

- **Trunk height and width, crown size, branching depth, foliage and root reach** all scale with growth.
- **Leaves grow only for periods that were measured,** plus today's.
- **Growth never shrinks.** A hard week shows in colour and motion, never in size (tested).
- **Screenshots:** `docs/trio/trio_growth_0/5/20/50/100.png`.

## 3. Health Connect

- **Optional, and turned on only from Riyo access** (never inside Trio). It opens Health Connect's own permission screen once; after that, "Manage" opens Health Connect's settings.
- **Reads three types only:** sleep sessions (minus awake or out-of-bed time, counted for the morning they end), steps (daily total, all sources), and exercise minutes. It never writes, and never reads heart rate or other health data (tested against the manifest).
- **Merged into Trio's days** (`HealthMerge`):
  - a real sleep record of an hour or more replaces the inactivity estimate and is marked *measured*;
  - Health Connect steps win over the phone counter.
  - It covers the last 30 days, the limit Android allows an app to read back.
- **Storage:** Room v15 (`MIGRATION_14_15`) adds `restMeasured` and `exerciseMin` to `life_days`. Migration-tested, and kept with Trio's retention.
- **The privacy explanation** Health Connect requires (`HealthRationaleActivity`) is in-app, since Riyo has no website or internet.
- **Library:** `connect-client 1.1.0-alpha12`. 1.1.0 stable needs compileSdk 36 and AGP 8.9.1; this project is on 35 and 8.7.2, so a toolchain upgrade is a separate task.

## 4. Trio in the app's own colours

- **All colours come from the app's theme tokens** (`TrioPalette.of(RiyoColors)`):
  - **Light theme:** a calm day in cream, aqua, sage and teal, with the sun on the left.
  - **Dark theme:** the app's deep-teal night, with softened glow.
- **Leaf states use the app's accents:** teal normal, sun important, coral high attention, aqua or deep teal calm, mist less activity.
- **Controls are the app's own:**
  - `RiyoIconButton` buttons;
  - `RiyoChip` period chips (scrolling row);
  - theme text colours and surfaces for the insight, sheets and the "How Trio works" cards.

## 5. Permissions

New: `android.permission.health.READ_SLEEP`, `READ_STEPS` and `READ_EXERCISE`. They're asked only in Riyo access. Still no INTERNET (build guard), no heart rate and no write access.

## 6. Tests

New tests (all 753 pass):

- **`TrioAreasTest` (7):** weights sum to 100; readings compare with your own usual and pass the language policy; the biggest weighted change leads; measured sleep counts fully, while missing areas are said and their share moves; moments; growth (grows with days, and a hard week doesn't shrink it); the Health Connect merge.
- **`HealthMigrationTest`:** v14 to v15 keeps every day.

Updated:

- **`AccessTest` and `NotificationLifecycleTest`:** permission lists, with Health Connect exactly as declared.
- **`LivingTreeTest`:** day one is roots and a seed.

## 7. Known limitations

- **Health Connect hasn't been tried on the OPPO yet.** ColorOS's Health Connect app or settings may differ.
- **Only the last 30 days** of Health Connect history are read, a limit Android sets.
- **Rhythm needs at least 3 measured days.**
- **On the seed stage,** crystals aren't drawn until the tree has limbs.
- **Light and dark screenshot tests** must run in separate test runs (a Robolectric cross-test leak).
