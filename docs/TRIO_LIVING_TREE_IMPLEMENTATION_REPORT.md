# Trio — Living Tree implementation report

Riyo 0.24.0 · 2026-10-02 · the reference is the bioluminescent life-tree image supplied by the owner.

**Final status: 🟡 CLOSE — MINOR DIFFERENCES.** It's built, all 744 tests pass, and it was compared against the reference in rendered screenshots (`docs/trio/`). It's not yet checked on the phone; that needs "install". The differences are in §17.

## 1. Existing Trio architecture (before)

- **`TrioScreen`:**
  - day/dusk sky following the real sun;
  - a data tree (`LifeTreeCanvas`) with one leaf on a strand per day;
  - growth rings for Year;
  - a 100-ring life scale for Life.
- **`TrioView`:** mood, lights for Lio and People moments, insight text, changes, replay. All real data.

## 2. Visual implementation

The screen is rebuilt to the reference:

- **Title "Trio"** with three night-glass controls: Settings, How Trio works (lightbulb), Explore.
- **Day / Week / ✓ Month / Year / Life pills,** with the selected one lit teal.
- **A central bioluminescent tree** over a night landscape: stars, a faint moon, violet ridges with distant glowing life, mist, a glowing ground, and the cyan pond at the lower right.
- **A centred insight,** then "See what changed →" | "Replay today →".
- **The app's own bottom navigation** with Trio selected (unchanged).

Everything is code-drawn (Compose `Canvas` via `drawWithCache`); the reference image is not used as a bitmap. The look is an original Riyo design, not copied from any film asset.

## 3. Tree rendering architecture

**`ui/life/LivingTree.kt`.** `buildTree(scene, w, h, seed)` computes all geometry once per size and scene:

- a twisted trunk with five energy strands;
- eight limbs (one per life area) branching four levels inside the crown's dome;
- about 820 foliage leaves batched into six coloured `Path`s;
- per-cluster leaf `Path`s;
- crystal gems;
- roots, ridges, plants, pond and motes.

**Per frame:** only two animated floats are read in the draw phase, so nothing recomposes. The tree's shape comes from a per-install seed, so every user's tree is their own and stable.

## 4. Leaf system (`domain/life/TrioScene.kt`)

- **Leaf clusters = periods:**
  - a day for Day, Week and Month;
  - a week for Year;
  - a month for Life.
- **Colour = what the period was like:** *Normal day* · *Important events* (you kept a moment, or a real-world event finished) · *High attention* (fragmented / digitally full) · *Calm / mindful* (focused / restful) · *Less activity* (little measured). These are descriptive states, tested to never use grading words.
- **Size** = how many areas of life it touched (0.6–1.3).
- **Today** is brighter, with a stronger halo.

## 5. Crystal system

**Sources:**

- Lio's confirmed memories and People's saved dates (**confirmed**), drawn as solid glowing gems;
- finished real-world events from Active Event Intelligence: trips, stays, deliveries, applications, services, returns (**observed**). Routine rides and meals are excluded;
- Lio's open questions (**inferred**), drawn as a dashed outline only.

**Colours:** pink for people, gold for achievement and work, blue for travel, cyan for rest and experiences. At most nine, the most recent.

## 6. Root system

- **Roots:** ten roots arch along the ground, then dive, with finer side roots.
- **Glow:** follows the rhythm's steadiness (dim when unknown), and light travels slowly along three of them.
- **No numbers anywhere.**

## 7. Atmosphere

- **Background:** navy, indigo and violet sky, twinkling stars, a soft moon, three ridge layers with distant glowing points, two waterfall glints, drifting violet mist, and bioluminescent ground plants.
- **The crown's inner light** is stronger when the rhythm is steady.

## 8. Animation

Two infinite transitions: a 16 s cycle and a 4.2 s breath. Together they drive:

- stars that twinkle and drift a little;
- leaves that sway, by cluster;
- crystals that pulse and sway;
- root light that travels;
- pond ripples;
- motes that float up slowly (their number follows the tree's mood);
- breathing glow.

**Reduced motion** makes everything still. Animation stops when Trio isn't composed or the app isn't drawing.

## 9. Data integration

| Element | Source |
|---|---|
| Leaf clusters | Srio days + Trio life states |
| Mood | Life reading |
| Roots | Root steadiness |
| Pond | Rest window against usual |
| Crystals | Lio memories and open questions, People moments, `EventThreads` finished events |

Nothing is added to the database. The demo weeks remain explicitly labelled "Demo", in their own row below the title.

## 10. Time-range behaviour

| Range | Clusters |
|---|---|
| Day | 1 large cluster (today) |
| Week | 7 |
| Month | 30 |
| Year | Up to 53 weeks |
| Life | Months measured |

- **Insight:** each range has its own insight (`TrioView.insight`).
- **Stable:** reads "Your days have been close to your usual. The tree grows as Riyo measures your days — attention, events, balance and rest." (from data, not hardcoded for other states).
- **Life:** not a countdown, not a score.

## 11. Privacy

- **Labels** come only from Lio (experience type + your place name), People (title) and event kind + stage. Never notification text, ids, amounts or numbers (tested).
- **The canvas shows colour only.** Words appear in sheets you open, each tagged observed / inferred / confirmed.

## 12. Permissions

None asked in Trio (existing source-scan and UI tests). "Review Riyo access" appears only when the picture is thin.

## 13. Performance

- **Cached geometry:** `drawWithCache` builds all paths once. A frame draws about 30 cached paths plus about 200 circles, with no allocation of geometry.
- **Recomposition:** the scene is `remember`ed per range and data.
- **Taps** reuse the cached art.
- **Not profiled:** no low-end GPU profiling yet.

## 14. Tests

- **`LivingTreeTest` (6):** clusters per range with today current; leaf states descriptive and nothing invented; empty install draws a bare calm tree; crystals carry provenance and hue without raw text; deterministic geometry and taps (crystal, cluster, pond, roots, sky); mood changes motion, not meaning.
- **Updated:** `TrioViewTest`, `AccessUiTest`, `PeopleUiTest` (People moved into Explore).
- **Opt-in visual QA:** `LifeTreeDemoShots`, `TrioScreenShots`.
- **Result:** 744 tests, 0 failures, 8 opt-in skipped.

## 15. Build result

`assembleDebug` succeeds: 0.24.0, versionCode 31, 36.2 MB, no INTERNET permission.

## 16. Real-device validation

**Pending.** It needs "install". To compare with the reference on the OPPO:

1. Open Trio.
2. Check tree position and scale, crown, roots, pond, pills, typography and nav.
3. Tap a cluster, a crystal (if you have kept Lio moments) and the pond.
4. Try How Trio works.
5. Try Replay today.

## 17. Differences from the reference

- **The reference is a painted illustration.** Code-drawn leaves are simpler, flat shapes, with no painted texture or bark detail.
- **Crystals only appear when real key moments exist.** The reference shows several; a new user's tree has none until they keep moments in Lio or events finish.
- **"Tree = Your month" copy:** "More activity and balance help it become fuller and healthier" is replaced by "It grows as you live your days and fills in as Riyo measures them". Riyo mirrors, it doesn't judge (contract).
- **The control icons are Riyo's own glyphs** (settings, idea, filter), not the reference's exact icons.
- **The crown's top sits close to the pills** on tall phones.
- **The waterfalls and floating cliffs** of the reference are reduced to two faint glints, for calm and performance.

## 18. Remaining limitations

- **Day shows one cluster,** not an hour-by-hour structure.
- **Year and Life use the same tree,** with coarser clusters, not a distinct seasonal rendering.
- **No GPU profiling on low-end phones yet.**
