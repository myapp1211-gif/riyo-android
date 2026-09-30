# Riyo Design System

The source of truth in code is `app/src/main/java/com/riyo/app/ui/theme/`:
- `Tokens.kt`: palette, semantic colours, spacing, radius, elevation, motion, icon sizes, opacity.
- `Type.kt`: Manrope and the type scale.
- `Theme.kt`: `RiyoTheme`, which maps the tokens into Material 3.

**No hex values appear anywhere else in UI code** (verified: 0 outside `ui/theme/`).

## Colour

### Brand palette (sampled from the approved reference board)

The values were sampled as 5×5-pixel averages from the reference board. Where the board differs
from the earlier written values, the board wins.

| Token | Hex | Written spec | Use |
|---|---|---|---|
| Sand | `#F2DBC0` | `#EBC9A6` | landscape, warm accents |
| Cream | `#FDF6EB` | `#FFF8F1` | launcher / splash background |
| Aqua | `#74D0CC` | `#7FDCD3` | charts, selected fills, dark primary |
| Teal | `#2E9A98` | `#2E9E8F` | numerals, charts, accents |
| Teal (deep, for buttons) | `#1F7F7D` | — | primary button fill (white text ≥ 4.5 : 1) |
| Deep teal | `#185C5E` | `#0F5555` | selected chips / segments, count badges |
| Nav teal | `#116F74` | — | selected navigation |
| Olive | `#80956B` | `#8BA471` | Social, Learning, success |
| Terracotta | `#CC7956` | `#D07F58` | attention, Shopping |
| Coral | `#D86A55` | — | Personal, Calendar (the board's coral) |
| Brown | `#6B5742` | `#684F38` | News, warm shadows |
| Mist | `#DBE2DB` | `#E6ECE8` | Other |
| Sun | `#F5A451` | — | Money, the landscape sun (sparingly) |
| Warm white | `#FFFBF5` | `#FFFFFF` | elevated surfaces |
| Black | `#111111` | `#111111` | (the wordmark is an image, never text) |

### Semantic tokens (`RiyoTheme.colors`)

| Token | Light | Dark |
|---|---|---|
| background | `#F9F3E9` | `#0E1B1C` |
| backgroundSecondary | `#F4EDE2` | `#122324` |
| surface | `#FCF8F2` | `#16292A` |
| surfaceElevated | `#FFFBF5` | `#1C3233` |
| surfaceMuted | `#EDE6DB` | `#223A3B` |
| sandContainer | `#FAE8D5` | `#3A3024` |
| aquaContainer | `#D9F0EC` | `#1E4446` |
| divider | `#EBE2D6` | `#263D3E` |
| outline | `#CFC6B8` | `#3E5657` |
| primary / onPrimary | `#1F7F7D` / white | `#74D0CC` / `#0E1B1C` |
| navSelected / navUnselected | `#116F74` / `#8E877D` | `#74D0CC` / `#8A9A96` |
| textPrimary | `#1B2628` (≈ 14 : 1) | `#F3EBDD` |
| textSecondary | `#535E5F` (≈ 6 : 1) | `#BFC8C3` |
| textMuted | `#677070` (≈ 4.6 : 1, AA) | `#94A09C` |
| attention | `#A85A3A` | `#E3A07F` |
| important | deep teal | aqua |
| safety / error | `#B4533A` | `#F08F78` |
| success | `#5E7A48` | `#A5C38D` |
| warning | `#9A6B2E` | `#E7B872` |
| chart / chartSoft / chartTrack | teal / aqua / `#EFE6D9` | `#52B5B1` / `#2E6F6E` / `#1E3435` |

**Deviations from the board, for accessibility.**
- The board's grey secondary text (about 2 : 1) and white-on-teal buttons (about 3.4 : 1) fail
  WCAG AA.
- Text colours are deepened and buttons use Teal (deep). The board's teal and aqua stay for large
  numerals, charts and selected fills.

**Dark theme.**
- A deliberate night palette: deep-teal near-black, cream text, muted aqua, and soft sand and
  terracotta accents. It is never pure black and never neon.
- The landscape illustration is drawn in lower tones at night.

## Typography: Manrope (SIL OFL)

The board's "Riyo Sans" doesn't exist as a font. Manrope is the closest open font: geometric and
humanist, with distinctive shapes and strong tabular numerals.
- **Source:** Google Fonts, `github.com/google/fonts/ofl/manrope`, the variable `wght` file.
- **Location:** bundled as `res/font/manrope.ttf`, with its licence in `assets/licenses/Manrope-OFL.txt`.

| Style | Size / line | Weight | Use |
|---|---|---|---|
| `RiyoType.hero` | 44 / 50, tabular | SemiBold | "5h 47m" |
| `RiyoType.stat` | 24 / 28, tabular | SemiBold | 74 · 19 · 23 |
| `RiyoType.numeric` | 15 / 20, tabular | SemiBold | counts, times |
| headlineLarge | 30 / 36 | Bold | top-level screen titles |
| headlineMedium | 28 / 36 | SemiBold | board "Heading 1" |
| titleLarge | 22 / 28 | SemiBold | section headers ("Now") |
| titleMedium / Small | 17 / 24, 15 / 20 | SemiBold | card titles |
| bodyLarge / Medium / Small | 16 / 24, 14 / 20, 13 / 18 | Regular | text |
| labelLarge / Medium / Small | 15 / 20, 13 / 18, 11 / 14 | SemiBold | buttons, badges |

**Hierarchy rule:** the number is the hero; secondary text is quieter. Every size is in `sp`, so
Android's font scale applies.

## Spacing (`RiyoSpacing`)

- **Scale:** 4 · 8 · 12 · 16 · 20 · 24 · 32 · 40 · 48.
- **Named:**
  - `gutter` 20 (screen sides);
  - `card` 16 (inside cards);
  - `section` 24 (between sections).
- Items in a screen's list are 8 apart.

## Shape (`RiyoRadius`)

| Name | Radius | Use |
|---|---|---|
| small | 10 | chips, small tiles |
| medium | 16 | rows, tiles, inputs |
| large | 24 | cards |
| hero | 28 | hero bands, illustrations |
| pill | full | buttons, chips, segmented control, search |

## Elevation (`RiyoElevation`)

- Surfaces separate by tone.
- Floating cards get a 2 dp shadow in warm brown at 6 % alpha, in light theme only. There is no
  shadow in dark.
- There are no hard borders, except 1 dp dividers and the icon-button ring.

## Motion (`RiyoMotion`)

| Name | Duration |
|---|---|
| short | 150 ms |
| medium | 250 ms |
| long | 400 ms |

- **Easing:** `CubicBezier(0.2, 0, 0, 1)`.
- **Screens:** fade with an 8 dp rise on enter, and fade (with a small drop on back). Never slides
  or bounces.
- **State changes:** the navigation pill, chips and segments cross-fade; stat values
  `AnimatedContent`; the rhythm chart grows once; sections expand vertically.
- **Reduced motion:** Android's "Remove animations" (animator scale 0) makes every one of these
  instant.

## Icon sizes (`RiyoIconSize`)

| Name | Size (dp) |
|---|---|
| inline | 20 |
| nav | 26 |
| Space | 32 |
| tile | 48 |
| hero | 56 |

## Accessibility

- **Contrast:** as in the colour tables above.
- **Touch targets:** every tappable element is at least 48 dp (buttons, icon buttons, navigation
  items, rows, chips at 36 dp high plus spacing).
- **Semantics:**
  - navigation items are `Role.Tab` with a selected state;
  - toggles are `Role.Switch`;
  - screen titles are headings;
  - icons carry content descriptions where they carry meaning;
  - decorative illustrations have none.
- **Font scaling:** all text is in `sp`, and layouts wrap rather than clip where it matters.
