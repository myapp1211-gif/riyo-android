# DIO prototype visual system (Track 7) — PROPOSED

Code: `app/src/main/java/com/riyo/app/ui/dio/DioTokens.kt`, `DioSurfaces.kt`, `DioIcons.kt`, `DioWorldMap.kt`.
Every Dio prototype screen uses these; no screen writes its own colour, radius or spacing.

## Character

A lens over the user's digital world: calm, warm, organic, alive only where something is happening. Taken from the
approved Home Valley language (`docs/design/home-valley/`): warm sand/cream ground by day, deep teal by night, soft
hills, rounded cream surfaces, restrained teal, aqua, olive green and sun orange. No charts, no hero numbers, no
badges, no blur, no looping motion, few cards.

## Colour (`DioTheme.colors`)

Derived from Riyo's tokens (`ui/theme/Tokens.kt`); no new hex values. Light and dark are both first-class: the source
tokens switch with the theme, so every Dio role does too.

| Role | Light source | Dark source | Use |
|---|---|---|---|
| `canvas` | `background` (warm cream) | `background` (deep teal) | page |
| `worldTop` → `worldBottom` | `aquaContainer` → `sandContainer` over the background | `aquaContainer` (55%) → `surface` | the world field (vertical gradient, sky to ground) |
| `landA`, `landB` | olive 14%, sand 30% | olive 12%, sand 8% | two static soft land masses in the world |
| `surface` / `surfaceRaised` / `surfaceSunk` | `surface` / `surfaceElevated` / `surfaceMuted` | same tokens | rounded surfaces, separated by tone |
| `hairline` | `divider` | `divider` | 1dp borders |
| `ink` / `inkSoft` / `inkFaint` | `textPrimary` / `textSecondary` / `textMuted` | same | text (all existing AA-checked pairs) |
| `teal`, `aqua`, `green`, `orange` | `teal`, `aqua`, `olive`, `sun` | night variants | accents (paths, entry tiles) |
| `live` | `teal` | `teal` | something in progress, always with a ring + bold label + dot |
| `coverage` / `coverageContainer` | `warning` / `sandContainer` | same | Riyo can't fully see; always words + a sign |
| `markerInk` / `markerOutline` | `textSecondary` / `outline` | same | the Prototype marker |

Areas keep their existing accent and glyph (`Category.tint()`, custom `spaceAccent`), so an area looks the same in Dio,
Home and the area page.

## Spacing, shape, type, motion

- **Spacing** (`DioSpace`): Riyo's scale named by role: gutter 20, inset 16, gap 12, tight 8, hair 4, section 24;
  world height 340dp; touch target 48dp; entry row min height 64dp.
- **Shape** (`DioShape`): world 36dp, surface 28dp, tile 24dp, row 22dp, pill. Nothing sharp.
- **Type** (`DioType`, over the app's Material typography, so it follows the user's font size): title = headlineLarge;
  worldLine = titleMedium (the one sentence under the world); section = labelMedium semibold, tracked, uppercase;
  rowTitle = titleSmall; body = bodyMedium; caption = labelSmall; marker = labelSmall medium.
- **Motion** (`DioMotion`): one entrance per screen (the world's paths grow out from the centre, 900ms), skipped with
  "Remove animations" (`reducedMotion()`); nothing loops; no blur, no shader.

## Components (`DioSurfaces.kt`)

| Component | What | Notes |
|---|---|---|
| `PrototypeMarker` | small outlined pill "Prototype" | spoken as "Prototype: proposed, not part of the signed DIO V1 specification" |
| `DioSurface` | soft rounded surface; tappable when given `onClick` | tone + hairline, no shadow |
| `DioSectionHeader` | quiet uppercase heading, optional marker | semantics heading |
| `DioEntryRow` | sign + title + one line + chevron | ≥64dp, role Button, "Open {title}" |
| `DioEntryTile` | the 2-column entry tile (Situations, Threads, Changes, Archive) | ≥112dp |
| `DioEmptyState` | honest empty state | describes Riyo's record ("Riyo kept…", "appears here"); never "quiet", "nothing happened", "arrived" |
| `DioCoverageNotice` | Riyo can't fully see | uses `Visibility.headline` (shipped text) + an action (access, privacy) |
| `DioScaffold` | the page frame for every non-landing Dio screen | Riyo's scaffold + Back + Prototype marker |
| `DioLandingFrame` | the landing frame | tab root, Riyo's glyph to the Centre, "Prototype · D4 design" marker |
| `dioStubBody` | stub body for a route another stream fills | says it is not built yet; no invented data |

## The world (`DioWorldMap.kt`)

Evolved from the rev 2.6 Digital Orbit, which stays untouched. The user ("You") sits at the centre; each area is a
place with a **stable position** (the world keeps its geography day to day) on an irregular near/far ring.

- Size: grows with what Riyo kept there in the period (sqrt weight, as the orbit).
- Path from the centre: solid where something was kept, **dashed where Riyo kept nothing** in the period (shape, not
  only colour); never labelled "quiet".
- Something in progress: a ring around the place + bold label + a dot (three non-colour cues), the same rule as the
  orbit's ACTIVE state.
- No numbers on the map. Each place speaks its description: "{Area}. {n} notifications kept today." /
  "No notifications kept today." (+ "Something in progress or recent.").
- Every place is a ≥48dp button ("Open {Area}") into `dio/area/{id}`.

## Icons (`DioIcons.kt`)

Riyo's own glyph family only (no new icon set, no dependency): Explore = `MomentGlyphs.Explore`; Situations =
`Insight`; Threads = `Thread`; Changes = `Trend`; Archive = `History`; coverage = `Offline` / `Pause`; events by kind
(ride, delivery, travel, money, calendar). Areas keep their existing glyphs.

## Accessibility checklist (applies to every stream)

Contrast from existing AA token pairs only; every tappable thing ≥48dp with a role and an action label; meaning never by
colour alone; text in sp from the theme (dynamic type); headings marked; the world is fully described to TalkBack;
the state line is a polite live region; reduced motion respected.

## Performance rules (applies to every stream)

One `dioSourceFlow` collection per screen (one read of stored notifications), mapping on `Dispatchers.Default`; no
second read of the same table for the same screen; no looping animation; no blur; lists in `LazyColumn` items.
