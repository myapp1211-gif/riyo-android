# Phase 3D — UI / UX / Brand audit

Audit of Riyo 0.12.0 (commit `989e5ba`) against the two attached references: the approved logo
(`1.webp`, 1536×1024) and the UI / design-system board (`2.webp`, 1536×1024). **No UI code has
been changed.** This document ends with the decisions and assets needed before implementation.

---

## 1. Current UI architecture

- **Single activity, Jetpack Compose + Material 3** (BOM 2024.10.01 → M3 1.3).
- Navigation-compose `NavHost` in `ui/RiyoApp.kt`: 20 routes, default fade transitions
  (220 / 160 ms).
- **UI is already separated from logic.** Screens read `StateFlow`s from ViewModels
  (`ui/ViewModels.kt`, `ui/SrioViewModels.kt`). All intelligence lives in `domain/` and `data/`,
  and privacy is decided in `domain/engine/Privacy.kt` (`PrivacyPresentationPolicy`) and
  `ThreadSummary`.
- **The redesign can therefore stay in `ui/`.** No domain, data, Room or test code needs to change,
  apart from a few label strings that are shown to users (§7).

## 2. Screens currently implemented (20 routes, about 5,900 lines of UI)

| Route | Screen | Lines | Notes |
|---|---|---|---|
| onboarding, access | `OnboardingScreen` (4-page pager + access explainer) | 273 | Plain text pager, no illustration |
| home | `HomeScreen` | 572 | Focus hero, mode chips, NOW / TODAY / LATER thread cards (content-free), Spaces preview |
| spaces | `SpacesScreen` (overview) | 439 | Stats-first Space cards |
| space/{key} | `SpaceDetailScreen` (same file) | — | Overview + thread groups; filter chips; search |
| thread/{tid} | `ThreadScreen` | 112 | Counts first; "Show messages" reveal |
| notification/{id} | `NotificationDetailScreen` | 468 | Full detail, "Why Riyo surfaced this", rules |
| history | `HistoryScreen` | 106 | Safe rows (`SafeRow`) |
| srio | `SrioScreen` + `SrioChange` | 907 + 459 | Today / Patterns / Experiments / Progress, lanes, insight sheet, approval dialogs |
| settings | `SettingsScreen` | 213 | A flat list of `NavRow`s |
| behaviour | `BehaviourSettingsScreen` | 182 | Toggles, experiment preferences |
| privacy | `PrivacyCenterScreen` | 246 | Retention, clear, `ToggleRow` |
| modes | `ModesScreen` | 139 | |
| apps | `AppRulesScreen` | 242 | |
| learning | `LearningScreen` | 185 | |
| profile | `ProfileScreen` | 112 | Notification attention profile (Phase 2) |
| insights | `InsightsScreen` | 196 | |
| diagnostics | `DiagnosticsScreen` | 164 | Developer counts (contains 👍 / 👎 labels) |
| sheets | `MoveToSpace`, `SpaceEditor` | 151 + 107 | |

## 3. Existing reusable components

`ui/components/Components.kt` (440 lines) and `ui/screens/Common.kt`:

| Component | Keep? |
|---|---|
| `RiyoScaffold` (large collapsing top bar + LazyColumn + snackbar + header slot) | **Rebuild** as `RiyoScreen` / `RiyoTopBar` on the same API, so every screen follows at once |
| `RiyoCard` (99 call sites) | **Restyle in place** (tokens), then gradually replace with purpose-built components |
| `SectionLabel` | Restyle as `RiyoSectionHeader` |
| `AppIcon` (real app icons from PackageManager) | Keep: third-party app icons are data, not Riyo icons |
| `CategoryBadge` / `SpaceBadge` / `spaceIcon` / `spaceAccent` | Replace their icons with the Riyo icon family |
| `PriorityDot`, `LevelChip` | Replace with `RiyoAttentionBadge` |
| `NotificationRow` (safe) | Restyle; keep its privacy logic |
| `EmptyState` | Replace with `RiyoEmptyState` + illustration |
| `formatTime`, `dayLabel`, `dueLabel`, `stateLabel` | Keep (logic) |
| `ToggleRow`, `NavRow` (in Privacy / Settings files) | Restyle as `RiyoToggleRow`, `RiyoSettingsRow` |

Srio-local (private) composables: tiles, lanes, the hour chart, sections, the insight sheet, the
approval dialogs. Their logic is kept and their styling moves to shared components.

## 4. Existing theme (`ui/theme/Theme.kt`)

- **Colours:** 7 private light colours (paper `#F6F5F1`, teal `#1E4E48`, amber `#E6A24C`…) and a
  generic near-black dark scheme (`#0F1211` with mint `#8FD0C3`), plus `RiyoExtraColors` for
  priority levels. `Category.tint()` hard-codes 10 unrelated hues (blue, purple, pink…) that don't
  belong to Sand + Aqua. There are **8 more hex colours inside screen code.**
- **Typography:** `FontFamily.SansSerif` (Roboto), with Material scale overrides only.
- **Shapes:** 10 / 18 / 26 dp.
- **Spacing:** none. Values used across the UI: 4 (169×), 8 (107×), 12 (57×), 10 (48×), 6 (46×),
  2, 14, 16, 3, 5, 7, 18, 20…
- **Elevation / motion / opacity tokens:** none.

## 5. Existing icon system

- **102 references to 63 distinct generic Material Icons** (Outlined / AutoMirrored), including
  the navigation bar, Spaces, actions and settings. No custom icons.
- The Quick Settings tile uses `ic_tile_mode.xml` (a vector) — keep; Android requires a
  monochrome glyph.

## 6. Existing logo

- **There are no brand assets in the repo** (no PNG, WebP, SVG or font files).
- The launcher icon `ic_launcher_foreground.xml` is a placeholder vector (a ring and an amber dot)
  on `#1E3F3B`. It is **not** the approved emblem.
- The tagline string is `"Less noise. More meaning."`; the approved tagline is **"Less noise.
  More life."**.
- The wordmark isn't used anywhere in the UI; screens show "Riyo" as plain text in the top bar.

## 7. What must be replaced

1. The theme: colours, typography, shapes, and new spacing / elevation / motion tokens.
2. All user-visible Material Icons, the `Category.tint()` hues and the 8 inline hex colours.
3. The launcher icon, the window background, the tagline string, and a splash screen (there is
   none).
4. The bottom navigation (default `NavigationBar`) and the top bar (default `LargeTopAppBar`).
5. Onboarding, the empty states and the permission explainer (text only today).
6. The Settings structure: 9 flat rows → Attention / Behaviour / Privacy / Appearance / System.
7. Emoji in the UI (👍 / 👎 in Diagnostics and the detail feedback) → custom icons.
8. Language shown to users, where the spec asks: "Alerts" / "Filtered" / "Diagnostics
   (developer)" … → "Needs attention" / "Kept quiet" / hidden unless it's a debug build.

## 8. What can be reused (unchanged logic)

- Every ViewModel, `SrioState`, `HomeState`, `SpaceOverview`, `AttentionThread` /
  `ThreadSummary`, `SafeRow`, `PrivacyPresentationPolicy`, `InsightEngine` / `PatternEngine`
  output, and the experiments.
- Screen structure (what data each screen shows) mostly stays. Presentation changes.
- Actions (Handled, Not important, Undo, Move to Space, rules, experiments) are called exactly as
  today.
- All 528 tests: none of them touch Compose.

---

## 9. The reference translated into tokens

### 9.1 Colours sampled from the attached board

Values are 5×5-pixel averages read in the browser from the attached WebP (so about ±3 per channel
from compression). Where the board differs from the written spec, **the board wins**, as
instructed.

| Token | Board sample | Written spec | Proposed value | Note |
|---|---|---|---|---|
| sand | `#F2DBC0` | `#EBC9A6` | **`#F2DBC0`** | the board is lighter and warmer |
| cream | `#FDF6EB` | `#FFF8F1` | **`#FDF6EB`** | |
| aqua | `#74D0CC` | `#7FDCD3` | **`#74D0CC`** | |
| teal | `#379997` (primary button `#2E9A98`) | `#2E9E8F` | **`#2E9A98`** | |
| deepTeal | `#185C5E` (selected nav `#116F74`) | `#0F5555` | **`#185C5E`**, nav-selected **`#116F74`** | |
| olive | `#80956B` | `#8BA471` | **`#80956B`** | |
| terracotta | `#CC7956` | `#D07F58` | **`#CC7956`** | |
| brown | `#6B5742` | `#684F38` | **`#6B5742`** | |
| mist | `#DBE2DB` | `#E6ECE8` | **`#DBE2DB`** | |
| white (warm) | `#FFFBF5` | `#FFFFFF` | **`#FFFBF5`** | the board has no pure white |
| black | `#101010` | `#111111` | **`#111111`** | wordmark `#0C0C0C` |
| sun (logo) | `#FEAD51` | — | **`#F5A451`** accent | used sparingly (the sun, one highlight) |

Surfaces sampled from the phone screens on the board:

| Role | Sample | Proposed |
|---|---|---|
| background (screen) | `#F9F3E9` | `background = #F9F3E9` |
| backgroundSecondary (board / nav bar) | `#FBF2E7` / `#F4F3EA` | `#F4EDE2` |
| surface (cards) | `#FCF9F4` / `#FCF6EE` | `surface = #FCF8F2` |
| surfaceElevated (insight card) | `#FCFBF5` | `#FFFBF5` |
| surfaceMuted (settings rows / chip) | `#E7E2DA` / `#E3E5E5` | `#EDE6DB` |
| tertiary button | `#FAE8D5` | `sandContainer = #FAE8D5` |
| segmented track | `#F6ECDF` | `#F3E9DB` |
| unselected nav icon | `#C9C0B5` | (too light for 3:1: see §9.2) |

### 9.2 Accessibility adjustments (the board versus WCAG)

The board's secondary text (`≈#ACAFAE` on `#F9F3E9`, about 2 : 1) and teal buttons with white
labels (`#2E9A98`, about 3.4 : 1) **fail WCAG AA for body text**. I propose keeping the board's
look while meeting AA:

| Token | Value | Contrast on `#F9F3E9` |
|---|---|---|
| textPrimary | `#1B2628` (teal-tinted near-black, as board headings) | ≈ 14 : 1 |
| textSecondary | `#535E5F` | ≈ 6 : 1 |
| textMuted | `#677070` | ≈ 4.6 : 1 (AA) |
| primary (buttons with white text) | `#1F7F7D` (a deeper board teal) | white on it ≈ 4.8 : 1 |
| teal `#2E9A98` / aqua | charts, selected fills, large numerals only | ≥ 3 : 1 for large or non-text elements |
| nav unselected icon | `#8E877D` (warm grey) | ≈ 3.4 : 1 (non-text UI ≥ 3 : 1) |

Semantic colours (from the palette, no new hues):
- **attention** = terracotta `#CC7956` (text uses `#A85A3A`);
- **important** = deep teal;
- **safety** = `#B4533A` (a deeper terracotta);
- **success** = olive `#6F8A58`;
- **warning** = sand-brown `#9A6B2E`;
- **error** = `#B4533A`.

### 9.3 Dark theme (deliberate, not inverted)

| Token | Value |
|---|---|
| background | `#0E1B1C` (deep teal near-black) |
| backgroundSecondary | `#122324` |
| surface | `#16292A` |
| surfaceElevated | `#1C3233` |
| surfaceMuted | `#223A3B` |
| textPrimary | `#F3EBDD` (cream) |
| textSecondary | `#BFC8C3` |
| textMuted | `#94A09C` |
| primary | `#74D0CC` (muted aqua) on `#0E1B1C` |
| accents | sand `#E3C9A8`, terracotta `#D9906E`, sun `#F2A860` |

**The logo on dark** is a brand-rule conflict (see Blockers).

### 9.4 Typography decision

The board labels its typeface **"Riyo Sans"**, which doesn't exist as a font file. The board's
letterforms are a geometric, rounded, humanist sans with tall x-height and strong tabular numerals
("5h 47m", "74 · 19 · 23"). Closest open-licence (SIL OFL) options:

1. **Manrope** (recommended): geometric-humanist, distinctive, excellent numerals; weights
   400 / 500 / 600 / 700.
2. Plus Jakarta Sans: slightly more rounded and friendly; good numerals.
3. Nunito: fully rounded terminals; softer, less premium at small sizes.

**Scale** (from the board's hierarchy):

| Style | Size | Weight / notes |
|---|---|---|
| display (hero number) | 40 / 46 | SemiBold, tabular figures |
| stat | 22 / 26 | SemiBold |
| headline | 28 / 36 | SemiBold (board "Heading 1") |
| title | 22 / 28 | Medium (board "Heading 2") |
| body | 16 / 24 | |
| bodyMedium | 14 / 20 | |
| label | 13 / 18 | Medium |
| caption | 12 / 16 (board "14/20" at hdpi) | |

**Font files:** none are in the repo, and your spec forbids downloading random fonts, so I need
your OK on the font and its source (see Blockers).

### 9.5 Shape, spacing, elevation, motion

| Token group | Values |
|---|---|
| **Radius** | small 10, medium 16, large 24, hero 28 (board cards ≈ 16–20 dp, phone-screen panels ≈ 28) |
| **Spacing** | 4, 8, 12, 16, 20, 24, 32, 40, 48. Screen gutter 20; card padding 16 / 20; section gap 24 |
| **Elevation** | the board uses almost none. `surfaceElevated` + a 1 dp shadow at 4 % warm-brown alpha for floating elements only; no borders except a hairline divider `#EBE2D6` |
| **Motion** | short 150 ms, medium 250 ms, long 400 ms; `FastOutSlowIn`; fade + 8 dp rise for screens; respects Android "remove animations" (animator scale 0 → instant) |
| **Icon sizes** | nav 26, inline 20, space 32, hero 56 |

## 10. Icon architecture

The board's icons are **soft, slightly dimensional two-tone glyphs**: a rounded base shape in
aqua, teal or terracotta with a lighter top highlight and a cream inner detail, on a rounded warm
tile.

- **Format:** Android **vector drawables** (`res/drawable/ric_*.xml`), exposed through a `RiyoIcons`
  object. They're built with layered paths (base, highlight, detail), so they scale and theme (dark
  variants swap the highlight / detail colours). No rasters, no emoji, no Material Icons shown to
  users.
- **Grammar:** 24-unit grid, 2-unit corner rounding, one base colour plus one highlight per icon, no
  outlines, 1.5-unit detail strokes only where needed.
- **Sizes:** nav 26, inline 20, space 32 (on a 48 tile), hero 56.
- **Set (about 40):**
  - navigation: Home, Spaces, Srio, Settings (active and inactive: filled vs outline-tint);
  - Spaces: Work, Personal, Money, Shopping, Entertainment, Travel, Social, Calendar, News, Health,
    Learning, Family, Other;
  - attention: Important, Safety, Handled, Not important, Later, Notification, Thread, Privacy /
    lock, Insight, Pattern, Experiment;
  - controls: Search, Back, More, Close, Chevron, Filter, Add, Undo, Reveal / Hide;
  - settings rows: Attention, Behaviour, Privacy, Appearance, Data, Diagnostics, About.
- **This is drawn work:** I'll author the paths by hand in the board's style. They'll be
  consistent and on-brand, but they're my interpretation of the board, not the board's own art (the
  board's icons are raster mock-ups and can't be used directly). **Please review the first batch
  before I do all ~40** (see Blockers).

## 11. Logo asset architecture

The approved logo exists only as the attached **1536×1024 WebP, 38 KB, on a white background**.

| Variant | Source | Plan |
|---|---|---|
| Primary (stacked: emblem + wordmark + tagline) | the attachment | `res/drawable-nodpi/riyo_logo_stacked.webp`, cropped, **pixels unchanged** |
| Emblem | cropped from the attachment | for launcher, splash and compact use; needs a transparent background |
| Wordmark (black) | cropped from the attachment | top-level branding; needs transparency |
| Horizontal | the board's "Horizontal" variant | only a mock-up in the board → need the source |
| Dark-background | — | **no approved variant exists** (see Blockers) |
| Launcher icon | emblem on cream, adaptive, 66 dp safe zone; monochrome = emblem silhouette | needs a clean, transparent, high-resolution emblem |
| Splash | Android 12+ `SplashScreen` API: cream background + emblem | same |

## 12. Component architecture (`ui/design/`)

```
ui/design/
  tokens/   RiyoColors (light/dark semantic), RiyoTypography, RiyoSpacing, RiyoShapes,
            RiyoElevation, RiyoMotion, RiyoIconSize        → provided by RiyoTheme (CompositionLocals + M3 mapping)
  icons/    RiyoIcons (vector drawables), RiyoIcon(icon, size, tint?)
  brand/    RiyoLogo(variant), RiyoEmblem, illustrations (RiyoLandscape, RiyoSun, RiyoWaves, RiyoLeaves)
  components/
    RiyoScreen / RiyoTopBar       (replaces RiyoScaffold, same API)
    RiyoBottomNav                 (custom bar: pill indicator, aqua / teal selected, labels, 48 dp targets)
    RiyoSectionHeader, RiyoDivider
    RiyoThreadCard                (consumes AttentionThread + ThreadSummary only)
    RiyoSpaceCard, RiyoStat, RiyoMetric, RiyoTimeline (lanes + hour chart), RiyoAttentionBadge
    RiyoInsightCard, RiyoPatternCard, RiyoExperimentCard
    RiyoPrimaryButton / Secondary / Tertiary, RiyoChip, RiyoSegmented, RiyoToggleRow, RiyoSettingsRow
    RiyoPrivacyReveal             (lock + "Message content is hidden" + Reveal)
    RiyoEmptyState, RiyoPermissionCard, RiyoSkeleton (shimmer), RiyoErrorState
```

## 13. Screen-by-screen redesign

| Screen | Plan (same data, same actions) |
|---|---|
| **Home** (Attention) | Wordmark + greeting (time of day, name if set) + "Here's what deserves your attention." on a soft landscape band (the board's hero). Mode selector as a quiet segmented chip. NOW / TODAY / LATER headers with counts. `RiyoThreadCard`: app icon, masked identity, "N new messages", level badge, time; Handled / Not important. |
| **Spaces** (Digital life) | 2-column grid of `RiyoSpaceCard` (Riyo Space icon, name, 3 stat lines with coloured numerals, as on the board); custom Spaces use the same card; "Needs attention" first. |
| **Space detail** | Hero stats → Attention (thread cards) → Activity (stats, thread groups) → search / filters as chips. |
| **Thread detail** | Header (app, identity, counts, time range, status) → `RiyoPrivacyReveal` ("Message content is hidden." / Reveal) → messages. |
| **Srio** (Behaviour) | Board order: hero "Your attention today / 5h 47m / ± vs usual chip" → 3 stats (checks · notification-linked · switches) → **landscape rhythm chart** (hills + bars, sun marker at now) → "Something I noticed" (`RiyoInsightCard`) → "Your progress" → Patterns → Experiments. The board's Today / 7 Days / 30 Days selector replaces the current 4 tabs; Patterns, Experiments and Progress become sections below (see Blockers, question 4). |
| **Settings** (Control) | Search field; grouped rows with Riyo icon tiles: Attention (Priorities, Spaces, People, Quiet periods / Modes) · Behaviour (Measurement, Experiments, History) · Privacy (Notification access, Sensitive content, Data retention, Clear data) · Appearance (Theme) · System (Data & Storage, Diagnostics in debug builds only, About Riyo). |
| **Onboarding** | Three illustrated pages (your copy) → notification-access explainer (`RiyoPermissionCard`, "why" first) → name (optional). |
| **States** | `RiyoEmptyState` with small illustrations (Home "You're all caught up", Spaces "Nothing here yet", Srio "Your picture is forming"); skeleton shimmer instead of spinners; human error card. |
| **Other settings screens** | Behaviour & privacy, Privacy Center, Modes, Apps, Learning, Profile, Insights, History, Notification detail, Move to Space and Space editor all move onto the shared components (no layout rethink). |
| **Appearance** | New Theme setting: System / Light / Dark (DataStore). |

## 14. Privacy presentation architecture (unchanged, and made visible)

```
Room → domain (threads, events, behaviour) → PrivacyPresentationPolicy / ThreadSummary / SafeRow
     → safe UI models → Riyo components → screens
```

- **Collapsed components take safe models only.** `RiyoThreadCard(summary)` and
  `RiyoSafeRow(SafeRow)` have no parameter that could carry message text.
- **Detail components take the raw notification, behind `RiyoPrivacyReveal`.**
- **Tests:** the existing tests prove the models are content-free. Compose UI tests will add proof
  that the rendered nodes don't contain the text either (§16).

## 15. Asset structure

```
app/src/main/res/
  drawable-nodpi/  riyo_logo_stacked.webp, riyo_wordmark.webp, riyo_emblem.webp   (from the approved source, pixels unchanged)
  drawable/        ric_nav_*.xml, ric_space_*.xml, ric_att_*.xml, ric_ui_*.xml      (Riyo icon vectors)
                   ill_*.xml                                                           (vector illustrations: landscape, waves, sun, leaves)
                   ic_launcher_foreground (emblem layer), ic_launcher_monochrome
  mipmap-anydpi-v26/ ic_launcher.xml (adaptive: cream background + emblem)
  values/          colors.xml (launcher / splash only), themes.xml (Theme.Riyo.Starting splash)
  font/            <chosen OFL font>.ttf × 4 weights + OFL.txt
docs/branding/     source files as delivered, plus a README of usage rules
```

## 16. Tests to add

- **Compose UI tests** (Robolectric): Home, Spaces, Srio, Settings, Thread detail, privacy reveal,
  navigation, empty and permission states, light and dark.
- **Assertion:** no node text contains the synthetic message body or phone number in collapsed UI,
  and does after Reveal.
- **Needs test-only dependencies:** `androidx.compose.ui:ui-test-junit4` and `ui-test-manifest`
  (downloaded by Gradle as build tooling; nothing added to the app, no INTERNET permission).

---

## 17. Blockers and decisions needed before large-scale implementation

1. **Logo source files.** The only copy is the attached 38 KB WebP on a white background.
   - Cropping it keeps the pixels. But for the **launcher icon, splash and emblem** Riyo needs a
     **transparent, high-resolution emblem** (≥ 1024 px, PNG or SVG), otherwise the soft white
     edges become a halo and compression artefacts show at 108 dp.
   - The same goes for the **wordmark** (transparent, or SVG).
   - Please add them to **`docs/branding/source/`** in the repo, ideally: `riyo_emblem.svg` (or a
     transparent PNG), `riyo_wordmark.svg`, `riyo_logo_stacked.svg`, and the horizontal variant if
     one exists.
   - I won't redraw or approximate the logo. Until the files exist I can only use the flat crop,
     or leave the old launcher icon.
2. **Dark-background logo.** The rules say the wordmark stays black, but black on the dark theme
   is invisible. Options:
   - (a) on dark surfaces, show only the emblem, never the wordmark;
   - (b) place the logo on a cream plate;
   - (c) provide an approved light wordmark.

   I recommend (a).
3. **Font.** Choose one: **Manrope** (recommended), Plus Jakarta Sans or Nunito.
   - All three are SIL OFL fonts whose official source is the Google Fonts GitHub repository.
   - May I download the chosen font's TTFs from there into `app/src/main/res/font/`, with its
     licence? Or do you want to supply the files?
   - Downloadable fonts via Google Play Services are an alternative, but they depend on GMS and
     make a network request, so I don't recommend them.
4. **Srio structure.** The board shows Today / 7 Days / 30 Days; Phase 3C set Today / Patterns /
   Experiments / Progress. I propose the board's range selector with Patterns, Experiments and
   Progress as sections of one scroll, as spec §28 lists them. OK?
5. **Icons are drawn by me in the board's style.** I'll deliver the 4 navigation icons, 6 Space
   icons and the 6 attention icons first, for your review, before completing the set.
6. **Illustrations.** The board's illustrations are painterly rasters.
   - Default: I'll build **simplified vector landscapes** (waves, sun, hills, leaves) in the same
     palette.
   - If you have the original illustration files, add them to `docs/branding/source/illustrations/`
     and I'll use those instead.
7. **Accessibility over exact colours.** Text and button colours are deepened as in §9.2 to meet
   WCAG AA. OK?
8. **Scope and effort.** This touches every screen (about 5,900 lines of UI). I'd deliver it in
   reviewable stages, each installed on the phone:
   - **A:** tokens + theme + fonts + logo / launcher / splash;
   - **B:** icons + components + navigation;
   - **C:** Home, thread card, thread detail;
   - **D:** Spaces, Space detail;
   - **E:** Srio;
   - **F:** Settings and the secondary screens;
   - **G:** onboarding, empty / loading / error states, dark polish, UI tests, visual QA.
