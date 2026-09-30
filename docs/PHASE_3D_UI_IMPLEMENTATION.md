# Phase 3D — UI implementation report

Riyo 0.13.0 (versionCode 15), commit `4363d6a`.

- **Audit:** `PHASE_3D_UI_AUDIT.md`.
- **Design references:** `RIYO_DESIGN_SYSTEM.md`, `RIYO_BRAND_GUIDELINES.md`, `RIYO_ICON_SYSTEM.md`,
  `RIYO_COMPONENT_LIBRARY.md`, `RIYO_PRIVACY_UI_SPEC.md`, `RIYO_UI_REFERENCE.md`.

## What changed (presentation only; domain, data, Room and intelligence untouched)

| Area | Before | Now |
|---|---|---|
| Colours | 7 ad-hoc colours, generic dark, blue / purple / pink Space tints | Sand + Aqua tokens sampled from the board; semantic light and dark; AA text; no hex outside `ui/theme` |
| Type | Roboto | Manrope (OFL, bundled); hero / stat / numeric styles |
| Logo | none (placeholder ring launcher; "More meaning" tagline) | approved emblem launcher (adaptive, cream), Android 12 splash, stacked logo, brand bar; "Less noise. More life." |
| Icons | 102 references to 63 Material Icons | 61 hand-authored Riyo glyphs; Material icon pack removed |
| Navigation | default `NavigationBar` | `RiyoBottomNav` (aqua pill, full-colour selected icons); fade + small-rise transitions |
| Screen frame | `LargeTopAppBar` | content-scrolling title + subtitle, round back button, 20 dp gutter |
| Home | text header, focus card, cards with tight rows | brand bar, landscape hero with greeting and focus sentence, "Now 3" headers, `RiyoThreadCard` (safe summary only), statistics-first Space cards, all-caught-up empty state |
| Spaces | Material cards, tints | Riyo icons, coloured numerals, attention line only when needed; Space detail hero + Riyo chips / search |
| Thread detail | "Show messages" text button | count / time-range header, Handled / Not important buttons, `RiyoPrivacyReveal` |
| Srio | four segmented tabs | Today / 7 Days / 30 Days; hero number, three stats, landscape rhythm with the sun at now, "Something I noticed", progress, patterns, experiments; 7 / 30 days of history + profile |
| Settings | 9 flat rows | Attention / Behaviour / Privacy / Appearance (System / Light / Dark, new) / System; About with the logo; diagnostics in debug builds only |
| Onboarding | text pager | three illustrated pages (your copy), a why-first notification-access page, the logo, an optional name |
| Emoji | 👍 👎 ✓ ⏰ in UI strings | removed ("More / less like this", the Later glyph) |

**Secondary screens restyled via the shared frame, tokens, icons and components** (no layout
rethink): History, Notification detail, Modes, Apps & notifications, Learning, Profile, Insights,
Behaviour & privacy, Privacy Center, Diagnostics, Move to Space, Space editor.

## Tests

**538 tests, 0 failures, 6 skipped.** The skipped ones are the opt-in real-database and screenshot
runs.

New `RiyoUiTest` (Compose, Robolectric, the whole app with synthetic demo data):
- Home renders thread cards without any message text or full phone number (also after scrolling);
- Spaces are statistics-first without content;
- thread detail is hidden until Reveal;
- navigation reaches all four screens;
- the dark theme renders;
- the permission is explained before it's requested;
- the thread card takes only a safe summary.

New `ScreenshotTest` (opt-in, `-PriyoScreens=true`) renders the real screens with synthetic data to
`app/build/riyo-screens`, in light and dark:
- Home;
- Spaces and a Space detail;
- Srio (Today, scrolled, 7 days);
- Settings;
- onboarding (four pages).

These images were used for visual QA against the reference board.

## Visual QA (from the rendered screens)

| Check | Result |
|---|---|
| Background warmth | cream `#F9F3E9` as on the board |
| Aqua softness | aqua only in fills, charts and pills |
| Teal saturation | board teal for numerals; the deepened teal only where white text needs contrast |
| Surfaces not too white | warm white `#FCF8F2` cards |
| Cards not heavy | 2 dp warm shadow, no borders |
| Icons not generic | Riyo glyphs throughout |
| Typography not Android-default | Manrope with a board-like hierarchy |
| Spacing not dense | gutter 20, sections 24 |

Fixed during QA:
- the duplicate Srio heading;
- Space-card truncation (the attention line is shown only when needed, and a shorter time line);
- a too-bright dark landscape;
- thread-card height (a shorter time line, compact actions);
- Material day chips → Riyo chips;
- a mid-word stat-label break.

## Real device (Oppo CPH2691, Android 16)

- Installed over 0.12.0 with data kept; `versionName=0.13.0`.
- The app process started, and there were **no crashes** in the crash log.
- **I didn't perform on-device visual QA.** The phone was in use (another app in front, then Riyo
  opened by the user), and I don't drive or capture the phone's UI while it's in use. Visual QA was
  done on the rendered screens above.
- **Still to check on the device:**
  - Home;
  - Spaces and Space detail;
  - Thread detail and Reveal;
  - Srio;
  - Settings (including Appearance → Dark);
  - onboarding (Settings → Show introduction again);
  - the launcher icon and splash;
  - scrolling, touch targets, and font scaling at the largest size.

## Known limitations and follow-ups

1. **Logo sources.** The logo assets come from a 38 KB raster, so edges show mild compression.
   Supplying SVG or high-resolution transparent files regenerates them. There's no monochrome
   themed icon or approved light wordmark yet.
2. **Illustrations** are vector reinterpretations (waves, hills, sun) rather than the board's
   painterly scenes.
3. **Icons** are my interpretation of the board's style (hand-authored). Please review the icon
   sheet (`docs/RIYO_ICON_SYSTEM.md`) and flag any glyph to redraw.
4. **Skeleton and error components** exist, but most screens load from local Room data within
   milliseconds, so they're wired only where a screen can be empty or waiting.
5. **Settings search** (shown on the board) isn't implemented; Settings is short enough to scan.
6. **Secondary screens** use the new system but keep their existing layouts.
