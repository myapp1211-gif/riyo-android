# DIO design freeze — visual system (Stream 2, `dio-freeze-ui`) — PROTOTYPE

Owner decisions: OWNER-DIO-DESIGN-FREEZE-1015, OWNER-DIO-FINAL-IMPL-1015. Baseline: the owner's 12-screen mockup
(approved direction, not copied pixel for pixel). Code: `app/src/main/java/com/riyo/app/ui/dio/freeze/`. Every component
is data-driven from the shared contract `domain/engine/dio/world/DioWorldModel.kt` (Stream 1); nothing here invents data.

## Character

Dark-first. A near-black navy night with an illuminated organic tree at its heart; glass surfaces floating over it;
restrained cyan energy (Riyo's aqua) for what is live or selected; warm per-area colours; editorial Manrope type. A light
**Dawn** variant follows the user's light theme (Riyo's warm cream ground, deepened hues). Calm, premium, alive only where
something is happening.

## Tokens (`DioFreezeTheme.kt`)

`DioFreezeTheme.colors` = Night when Riyo is dark, Dawn when light; `DioFreezeThemeScope(dark)` forces a variant (gallery).
This file is the only one in `ui/dio/freeze` that writes hex values; it reuses Riyo's tokens wherever one fits.

| Role | Night | Dawn | Harmonised with |
|---|---|---|---|
| `canvas` / `canvasTop` | `#070D14` / `#0C1824` (navy gradient) | `#F6F0E6` / `#EAF1EF` | Riyo background (dawn); navy is new |
| `glowCool` / `glowWarm` | aqua 10% / sun 7% | aqua 16% / sun 14% | Riyo aqua, sun |
| `glass` / `glassStrong` / `glassSheen` | white 6% / 10% / 5% | white 62% / 82% / 50% | — (translucent, no blur) |
| `hairline` / `hairlineStrong` | white 10% / 18% | ink 9% / 18% | — |
| `ink` / `inkSoft` / `inkFaint` | Riyo cream `#F3EBDD` / `#BCC6C8` / `#909DA2` | Riyo text `#1B2628` / `#4A5557` / `#5C6668` | Riyo text tokens |
| `energy` / `energyInk` / `energyContainer` | Riyo aqua / `#7FDCD8` / aqua 14% | Riyo TealDeep / `#17696A` / teal 12% | Riyo aqua/teal |
| `needs` / `needsInk` / `needsContainer` | Riyo attention / `#F0B898` / 16% | Riyo attention / `#8E4628` / 10% | Riyo attention |
| `unknown` / `unknownInk` / `unknownContainer` | cool grey-cyan `#9FB4BA` / `#B5C6CB` / 10% | `#5D7178` / `#4C5F66` / 8% | neutral (never the needs tone) |
| `coverage` / `coverageInk` / `coverageContainer` | Riyo warning / `#EDC68A` / 12% | Riyo warning / `#7A5220` / 10% | Riyo warning |
| `badge` / `onBadge` | attention / canvas | `#9A4A2A` / white | Riyo attention |
| `bark` / `barkLit` | `#2A3B44` / `#6E8F8C` | `#B9AE9C` / `#7E8F78` | Riyo olive (dawn) |
| scene layers | night sky → far → mid → ground; object; warm lights `#F7B867`; cool = aqua | dawn sky (teal-mist → peach), warm `#F2A04A` | Riyo sun, aqua |

Per-area hues (`DioAreaHue`, `dioAreaHue(areaId)`, `colors.area(id)`): Money amber, Work blue, Personal rose, Shopping
coral, Travel teal, Social green, Entertainment violet, News sand, Calendar periwinkle, Other grey. Night values are
bright (≥ 8:1 on the canvas); Dawn values are deepened (≥ 4.4:1). Custom areas take a stable hue from their id (never
Other's grey, which reads as unknown).

**Contrast (tested, `DioFreezeThemeTest`)**: every text token ≥ 4.5:1 on canvas, canvasTop, glass, strong glass and every
tone container, in both themes (lowest: Night `inkFaint` 4.59 on needs container; Dawn `inkFaint` 4.62); badge text ≥ 4.5;
area hues ≥ 3:1 as icons (WCAG 1.4.11); hero text on a scene's bottom vignette ≥ 4.5.

**Spacing** (`DioFreezeSpace`): gutter 20, inset 16, gap 12, tight 8, hair 4, section 28, touch 48, row 68.
**Shape** (`DioFreezeShape`): hero 32, card 24, row 20, thumb 16, pill. Nothing sharp.
**Type** (`DioFreezeType`, Manrope, sp): display 40 Bold (−1.2 tracking: "Dio"), tagline 17, headline 26 SemiBold,
title 19, rowTitle 15 SemiBold, body 14, meta 12 Medium tabular, overline 11 Bold tracked 1.4 (section headers), badge 11
ExtraBold tabular, chip 13 SemiBold.
**Motion** (`DioFreezeMotion`): entrance 900 ms; world transition 420 ms; HAPPENING breath 4.8 s per cycle at 10 fps.

## Components

| Name | File | What |
|---|---|---|
| `GlassSurface` | DioFreezeSurfaces | translucent fill + top sheen + hairline; optional tint and click |
| `OrganicBackground` / `DioFreezePage` | DioFreezeSurfaces | navy/cream gradient, two soft glows, a faint fern; static |
| `DigitalWorld` | DigitalWorld | the tree (below) |
| `AreaNode` | DigitalWorld | a leaf's glass circle in the area hue with the area's glyph; dashed ring when coverage incomplete |
| `AreaBadge` | DigitalWorld | needs-me count; renders nothing at 0 (`AreaBadgeRule`) |
| `AreaActivityGlow` | DigitalWorld | radial glow from `activityLevel` (`AreaGlowRule`); none when NOT_OBSERVED; breathes only for HAPPENING |
| `WorldTransition` + `Modifier.worldEnter()` | DigitalWorld | leaf → area: the area page grows out of the tapped leaf (scale + circular reveal + fade), not a page slide |
| `NeedsMeSection` / `HappeningSection` / `SettledSection` | SituationComponents | grammar header (count; Prototype marker on Needs me) + `SituationCard`s + "View all" |
| `SituationCard` | SituationComponents | scene thumbnail, title, toned status line (dot + words), `SourceBadge`, time, chevron |
| `SituationLifecycle` | SituationComponents | done (filled) / current (ring, bold) / ahead (hollow, dashed line) for any type |
| `SituationScene` | SituationScene | layered vector scene per type (below) |
| `ArchiveItem` | SituationComponents | settled row "status · date" |
| `ChangeCard` | DioFreezeCards | one change: shape sign per type (dot, arrow, diamond, check) + label + time |
| `WhileAwayCard` | DioFreezeCards | changes since lastLooked: summary line + up to 3 ChangeCards; nothing when no lastLooked or no change |
| `UnknownCard` | DioFreezeCards | neutral "Riyo isn't sure what this means yet" + source + evidence count; Open source / Was this useful? (callbacks) |
| `CoverageBanner` | DioFreezeCards | "Your digital world may be incomplete. Riyo couldn't observe activity from {a} to {b}." + Review coverage |
| `SearchSurface` | DioFreezeCards | glass field "Search your digital world…" + deterministic `DioSearchIntents` rows |
| `SourceBadge` | DioFreezeSurfaces | provenance chip (app icon + name, "+n") |
| `FilterChips` | DioFreezeSurfaces | pill tabs (role Tab), cyan when selected |
| `AppProvenanceRow` | DioFreezeSurfaces | app icon, name, "{n} situations · {m} in Needs me" (`DioAppProvenance`) |
| `DioFreezeSectionHeader` | DioFreezeSurfaces | overline header, heading semantics |

## The tree (`DigitalWorld`)

- Geography (`DioTreeLayout`): stable slot per default area tuned to the mockup (Work at the crown; Money, Personal
  either side; Calendar under the crown; Other, Social; Shopping on the trunk; News; Entertainment, Travel low). Custom
  areas add rows of three above the crown and the tree grows taller. Leaf hit boxes (88 × 78 dp at 360 dp, scaled) never
  overlap and stay in bounds (tested at 320/360/411/600 dp, plus 7 custom areas).
- Drawing (one Canvas): ground glow, roots, tapered trunk with a lit cyan seam, curved branches (width + hue vein by
  activity; dashed when not observed), a leaf blade per area (alpha by activity; dashed outline when coverage incomplete).
- Leaf: `AreaActivityGlow` + `AreaNode` + `AreaBadge`, label below (faint when dim). One ≥ 48 dp button per leaf,
  "Open {Area}", spoken "{Area}. {n} in Needs me, {n} happening, {n} settled recently." (+ coverage line).
- Uncertainty: PARTIAL / NOT_OBSERVED → dashed ring and blade; NOT_OBSERVED → no glow (dark would read as "nothing");
  "Coverage incomplete" overlay pill (dashed, sign + words) when any area is uncertain (or the caller says so from
  `coverageGaps`).
- Motion: one entrance (trunk and branches grow, leaves fade in). A breath only on leaves with HAPPENING situations: a
  10 fps loop that runs only while the tree is on screen (`boundsInWindow`) and the lifecycle is RESUMED
  (`repeatOnLifecycle`), stretched by the animator duration scale, off when it is 0. Only the draw phase updates.

## Scenes (`SituationScene`)

Static, code-drawn, decorative (hidden from TalkBack): sky gradient + horizon glow (+ stars at night) → far layer → mid →
ground → subject → warm lights → bottom vignette for text. Kinds (`DioSituationType.scene()`): STREET_VAN (delivery, food:
houses with lit windows, street lamp, van with parcel and headlight beam), RUNWAY_PLANE (flight: runway in perspective
with edge lights, plane climbing), ROAD_CAR (ride: skyline, curving road, car with head/tail lights), DOCUMENT (bill,
payment, refund, application: tilted paper with lines and an amount stamp under a desk lamp), CONVERSATION (two bubbles
with abstract lines; never message text, never a typing indicator), BUILDING (booking, meeting: lit windows, entrance
glow, trees), GENERIC (other: hills and a calm cyan orb). `compact = true` drops detail for 36–52 dp thumbnails.

## Rules every screen inherits

No photos, no new assets or dependencies, no blur, no shadows; meaning never by colour alone (dot + words, shapes per
change type and stage, dashed for uncertainty); every tappable ≥ 48 dp with a role and label; text in sp; Needs-me
surfaces carry the Prototype marker; UNKNOWN is always the neutral tone (tested). Demo data: only in
`ui/dio/freeze/demo/DioDemoData.kt`, labelled "Demo" (currently no component needs any); the gallery's sample values exist
only in `DioFreezeGallery.kt` under "Component gallery · sample values".
