# Stream: dio-freeze-ui (visual system + reusable components)

Branch `dio-freeze-ui` from `a91ca18`. Owns `app/src/main/java/com/riyo/app/ui/dio/freeze/*` (+ tests). Visual system:
[`../freeze/VISUAL.md`](../freeze/VISUAL.md). Conflicts: [`../conflicts/freeze-ui.md`](../conflicts/freeze-ui.md).

## Built
- `DioFreezeTheme.kt`: Night/Dawn colour tokens, per-area hues, spacing, shape, Manrope type, motion, WCAG contrast helper.
- `DioFreezeLogic.kt`: pure rules (grammar tones, AreaBadgeRule, AreaGlowRule, DioTreeLayout, lifecycle marks, scene
  choice, DioTime, DioCoverageText, DioChangeStyle, DioAppProvenance, DioSearchIntents).
- `DioFreezeSurfaces.kt`: GlassSurface, OrganicBackground, DioFreezePage, DioFreezeSectionHeader, SourceBadge,
  FilterChips, AppProvenanceRow.
- `DigitalWorld.kt`: DigitalWorld, AreaNode, AreaBadge, AreaActivityGlow, WorldTransition + Modifier.worldEnter().
- `SituationScene.kt`: SituationScene (7 scene kinds for 12 types).
- `SituationComponents.kt`: SituationCard, SituationLifecycle, NeedsMeSection, HappeningSection, SettledSection,
  ArchiveItem, rememberAppLabel.
- `DioFreezeCards.kt`: ChangeCard, WhileAwayCard, UnknownCard, CoverageBanner, SearchSurface.
- `DioFreezeGallery.kt`: route `dio/freeze/gallery` (`DioFreezeRoutes.GALLERY`, `NavGraphBuilder.dioFreezeRoutes(nav)`).
- `demo/DioDemoData.kt`: demo rules only (`DioDemo`, `DemoMarker`); no demo items needed.
- `domain/engine/dio/world/DioWorldModel.kt`: TYPES STUB (contract types + addendum fields), replaced by dio-freeze-model.

## Data mapping
Components take the contract types only: DioAreaSummary (needsMeCount → AreaBadge, activityLevel → glow/branch,
happening → breath, coverage → dashed/overlay), DioSituation (grammar → section + tone, type → scene, statusLine, sources
→ SourceBadge/provenance, updatedAt → time, stages → lifecycle, evidenceCount → UnknownCard), DioChange (type → sign +
label), DioWorld (changesSince + lastLooked → WhileAwayCard, coverageGaps → CoverageBanner). App names via
`AppIdentityResolver.label` (rememberAppLabel).

## Empty states
Sections render nothing when empty unless the screen passes an `emptyLine`; WhileAwayCard renders nothing without
lastLooked or changes; AreaBadge renders nothing at 0; AreaActivityGlow nothing at 0 or NOT_OBSERVED; SituationLifecycle
nothing without stages.

## Reach
Gallery: route `dio/freeze/gallery` — NOT yet registered (DioNavGraph is foundation-owned): REQUEST to Master to add
`dioFreezeRoutes(nav)` to `dioPrototypeGraph` and a prototype-footer link.

## Known gaps
No screenshot pass (no emulator in this stream). Scenes are static and simplified at thumbnail size. The custom-area hue
is hash-based (stable per id, may repeat). Search intents only suggest; the screens stream acts on `target` strings
(`grammar:`, `type:`, `area:`, `app:`, `situation:`).
