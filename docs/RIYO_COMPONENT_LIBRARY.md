# Riyo Component Library

**Code:** `app/src/main/java/com/riyo/app/ui/design/`.
- `RiyoComponents.kt`
- `RiyoCards.kt`
- `RiyoIcons.kt`

Screens compose these; they don't style Material directly.

| Component | What it is | Notes |
|---|---|---|
| `RiyoScaffold` (`screens/Common.kt`) | The screen frame | Title and subtitle scroll with the content; round back button on secondary screens; optional pinned `header` and `top` slots; 20 dp gutter |
| `RiyoBottomNav` + `RiyoNavItem` | Home · Spaces · Srio · Settings | Aqua pill behind the selected icon (animated), full-colour selected / duotone unselected icons, labels, `Role.Tab` |
| `RiyoLogo(variant)`, `RiyoBrandBar` | Approved logo assets | Emblem only on dark |
| `RiyoLandscape` | Vector landscape illustration | Sun optional; lower tones in dark |
| `RiyoSurface`, `RiyoCard` | Calm surfaces | `RiyoCard` (existing API) now uses the tokens: large radius, whisper shadow |
| `RiyoSectionHeader` | "Now 3" | Title-case, count badge, trailing slot |
| `RiyoStat`, `RiyoStatLine`, `RiyoDeltaPill` | Numbers | The number carries colour; the label stays quiet; value changes animate |
| `RiyoAttentionBadge`, `LevelChip` | Level as dot + word | Never a loud badge |
| `RiyoThreadCard` | Home thread | **Takes only `ThreadSummary`**: app icon, masked identity, app · count, level · time, why, count badge, menu, Not important / Handled |
| `RiyoSpaceCard` | Space at a glance | Full-colour icon, name, stat lines, attention line only when something needs you, latest time |
| `RiyoPrimaryButton` / `Secondary` / `Tertiary` | Pill buttons | 48 dp minimum; deep teal / warm white + hairline / sand |
| `RiyoIconButton` | Round 48 dp icon button | Back, History, Privacy |
| `RiyoChip` | Filter / choice chip | Deep-teal fill + check when selected |
| `RiyoSegmented` | Pill segmented control | Srio: Today · 7 Days · 30 Days |
| `RiyoPrivacyReveal` | "Message content is hidden." / Reveal | Detail screens only |
| `RiyoEmptyState` | Small landscape + two lines | `EmptyState` delegates here |
| `RiyoPermissionCard` | Why first, then Continue | No pressure; secondary option equally visible |
| `RiyoSkeleton` | Soft shimmer placeholder | Instead of spinners |
| `RiyoErrorState` | "Riyo couldn't load this right now." + Try again | Never an exception message |
| `RiyoSettingsRow`, `RiyoToggleRow` | Settings rows | Icon tile, title, one line, chevron / switch |
| `RiyoIcon`, `RiyoIconTile`, `RiyoIcons` | The icon family | See `RIYO_ICON_SYSTEM.md` |

**Srio-specific composables** stay private to `SrioScreen.kt` / `SrioChange.kt`, on the shared
tokens and components:
- the hour landscape chart and rhythm lanes;
- the insight card ("Something I noticed");
- pattern rows;
- the experiment cards;
- the approval and goal dialogs.

## Rules

- A new visual element that more than one screen uses belongs here, not in a screen.
- Colours come from `RiyoTheme.colors`, sizes from `RiyoSpacing` / `RiyoRadius` / `RiyoIconSize`,
  and durations from `RiyoMotion`.
