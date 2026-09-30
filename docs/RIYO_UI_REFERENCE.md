# Riyo UI reference: how the approved board maps to the implementation

**Source:** `docs/branding/source/riyo_ui_reference_board.webp`. It's the visual source of truth;
screenshots from it are not embedded in the app.

| Board element | Implementation |
|---|---|
| Logo, horizontal / stacked / icon-only | `RiyoLogo(STACKED / WORDMARK / EMBLEM)`, `RiyoBrandBar` (emblem + wordmark), launcher icon (emblem only) |
| Colour palette (Sand … Black) | `RiyoPalette` (sampled) → semantic `RiyoColors` light and dark |
| Typography ("Riyo Sans", H1 28 / 36, H2 22 / 28, Body 16 / 24, Caption 14 / 20) | Manrope; `RiyoMaterialTypography` + `RiyoType.hero / stat / numeric` |
| Home: greeting over a landscape, "Now 2", thread rows with count badges | `HomeHero` + `RiyoLandscape`, `RiyoSectionHeader`, `RiyoThreadCard` |
| Spaces: 2-column cards, icon, coloured counts | `RiyoSpaceCard` + `RiyoStatLine` |
| Srio: Today / 7 Days / 30 Days, "Your attention today 5h 47m", delta pill, 3 stats, landscape chart with sun, "Something I noticed" (Medium confidence), "Your progress" | `RiyoSegmented`, Srio `Overview` (`RiyoType.hero`, `RiyoDeltaPill`, `RiyoStat` ×3), `HourChart` landscape, `Observation` card with a confidence pill, `trends()` |
| Settings: grouped rows with icon tiles and chevrons | `RiyoSettingsRow` groups |
| App icons family | `RiyoGlyphs` (hand-authored in the board's style) |
| UI components: Primary / Secondary / Tertiary buttons, chip / selected / with icon, list item, search, segmented control | `RiyoPrimaryButton` / `RiyoSecondaryButton` / `RiyoTertiaryButton`, `RiyoChip`, thread card, pill search field (Space detail), `RiyoSegmented` |
| Charts and visuals (hill chart, focus ring, bars per Space) | Hill + bars rhythm chart; Space colours per category |
| Illustration style (landscapes, plants, stones) | `RiyoLandscape` (vector waves and sun) |

**Not taken from the board, deliberately:**
- mock data ("Riyaz", counts, "12 %");
- the avatar photo;
- the board's grey text, which is darkened for AA.
