# Riyo Icon System

**Code:** `app/src/main/java/com/riyo/app/ui/design/RiyoIcons.kt`. The glyphs are hand-authored in
the reference board's language, as vector paths on a 24-unit grid.

**No Material Icons are shown to users** (0 references remain; `material-icons-extended` is no
longer imported by any UI file). Third-party app icons (`AppIcon`) are data, not Riyo icons.

## Grammar

- Soft rounded forms: pebbles, arches, rounded squares; corners of 2 units or more.
- Each glyph is built from layers:

  | Layer | Drawn as |
  |---|---|
  | `BASE` | the main shape, with a top-lit gradient (tint mixed 28 % toward white at the top) |
  | `SHADE` | a deeper facet (tint mixed 20 % toward black; 12 % in dark) |
  | `HIGHLIGHT` | a cap of white at 30 % (16 % in dark) |
  | `DETAIL` | cream details (warm white in light, cream in dark) |
  | `BASE_STROKE` / `DETAIL_STROKE` | rounded strokes (caps and joins round), 1.4–2 units |
  | `LINE` / `DOT` | single-tone control glyphs |

- **Result:** slightly dimensional and never cartoonish. There are no outlines, except the control
  glyphs.

## Two renderings of one glyph

| Rendering | Where | How |
|---|---|---|
| `RiyoIcon(glyph, tint, size)` | Spaces, navigation (selected), tiles, hero moments | full colour, themed per light / dark |
| `RiyoIconTile(glyph, tint, size)` | Space and settings rows | the icon at 62 % on a rounded tile of its own colour (16 % alpha; 22 % in dark) |
| `glyph.vector` / `RiyoIcons.X` | inline in `Icon(...)` (18–20 dp) | duotone: shapes at 30–50 % alpha, lines and details solid, tinted by context |

Sizes: see `RiyoIconSize` (inline 20, nav 26, Space 32, tile 48, hero 56).

- **Navigation:** the selected icon is full colour in nav teal on an aqua pill; unselected icons
  are duotone in warm grey.
- **Dark mode:** the same glyphs; the highlight and shade intensities and the detail colour come
  from the tokens.

## The set (61 glyphs)

| Group | Glyphs |
|---|---|
| Navigation | Home (arch + wave + sun), Spaces (tiles + a circle), Srio (pebble + rhythm line), Settings (rounded square + two sliders) |
| Spaces | Work, Personal, Money, Bank, Shopping, Entertainment, Travel, Delivery, Social, Calendar, News, Health, Learning, Family, Other |
| Attention and behaviour | Important, Safety, Handled, NotImportant, MoreLikeThis, Later, History, Notification, Quiet, Thread, Privacy, Insight, Pattern, Experiment, Trend, Phone, Offline, Pause, PersonAdd, Ignore |
| Settings rows | Appearance, Data, About, Diagnostics |
| Controls | Check, ChevronDown / Up / Right, Back, Search, More, Close, Add, Edit, Undo, Filter, Open, Move, Pin, Delete, Reveal, Hide |

**Space → glyph and tint** (`Category.glyph()`, `Category.tint()`):

| Space | Glyph | Tint |
|---|---|---|
| Money | Money | Sun |
| Work | Work | Teal |
| Personal | Personal | Coral |
| Social | Social | Olive |
| Shopping | Shopping | Terracotta |
| Entertainment | Entertainment | Deep teal |
| Travel & delivery | Travel | Aqua |
| Calendar | Calendar | Coral |
| News | News | Brown |
| Other | Other | Mist |

Custom Space accents map onto the same palette.

## Adding an icon

1. Author it on the 24-unit grid, with the layers above.
2. Add it to `RiyoGlyphs` and `RiyoIcons`.
3. Preview it: `node <scratch>/icons.js RiyoIcons.kt` renders every glyph to HTML (the tool used
   during Phase 3D QA).
4. Never import Material, FontAwesome, emoji or other icon packs for user-facing icons.
