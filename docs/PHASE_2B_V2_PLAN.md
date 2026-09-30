# Phase 2B v2 plan: refinement of Phase 2B

*2026-09-30, against `3149fb3` (Riyo 0.4.0 built, not yet installed; the phone runs 0.3.0). Phase 2B docs (`PHASE_2B_PLAN.md`, `PHASE_2B_VALIDATION.md`) are kept unchanged.*

**v2 is a refinement.** No rebuild, no parallel architecture, no schema change expected. The baseline is the UI reviewed on the device (0.3): tabs Home · Spaces · Digest · Settings; Settings = Privacy Center, App rules, Learning & preferences, Insights, Notification access, Diagnostics.

## 2B-v2.0 Audit

### A. Already implemented in Phase 2B (keep as is)

| Area | Where | Status |
|---|---|---|
| Custom Space model: stable `custom:<uuid>` id, name, icon, accent, sortOrder, enabled, createdAt, updatedAt | `domain/model/CustomSpace.kt`, `spaces` table (Room v4) | ✅ |
| CRUD in the repository: create, rename, appearance, reorder, enable/disable, delete (notifications never deleted; rules/overrides/corrections to it removed; deterministic re-filing) | `NotificationRepository` | ✅ tested |
| Name collisions: blank, too long, duplicate custom, **default Space or alias** (Money/Finance/Banking…, "Other") | `SpaceNames` | ✅ tested |
| Default Spaces can't be deleted | `deleteSpace` ignores non-custom ids | ✅ tested |
| Two layers: `systemCategory` never rewritten; effective Space id in `category`; `categorySource` SYSTEM/RULE/OVERRIDE; per-item choice in `overrideSpace` | Entities, repository | ✅ |
| `SpaceResolver.resolveId`: item override > sender rule > app rule (newest wins) > system; deleted/disabled targets skipped | `SpaceResolver.kt` | ✅ tested |
| Space mutes match the effective Space; safety floor above all mutes and learning | `PriorityEngine`, `Rule.matches` | ✅ tested |
| Move to Space incl. custom Spaces; repository supports this item / app / sender | `MoveToSpace.kt`, `moveToSpace(id, targetId, always, forSender)` | ✅, but UI offers only "this item" or "always for this app" (checkbox) |
| Learning: corrections counted, question after 3, Not now remembered, never against an explicit USER rule, LEARNED rules marked | `SpaceLearning.suggestFor`, `corrections` | ✅ tested; suggestion only shown on a notification's detail screen |
| Rule explanations ("…because you asked Riyo to always move Amazon here", "…based on your previous choices") | `spaceSourceLine` | ✅ |
| Custom Spaces on Home / Spaces tab / Space detail / Digest with the same card and summary engine | `Dashboard.summarizeSpaces`, `SpaceCard` | ✅ |

### B. Needs refinement in v2 (conflicts with the reviewed baseline)

| Issue | v2 change |
|---|---|
| Phase 2B added **Settings → Personalization** with new *Spaces* and *Rules* screens, and renamed "Learning & preferences". That duplicates the existing App rules / Learning & preferences screens. | **Remove** the Personalization section, `ManageSpacesScreen` and `RulesScreen`. Restore the baseline Settings entries and names exactly. |
| Create Space lives in Settings; the Spaces tab only has a text link. | **"+ Create Space" becomes a card in the Spaces grid**, using the existing card component. The dialog asks for **name + icon** only; the accent is picked automatically from the existing palette (no extra customization). |
| Rename / reorder / delete live only in the removed Settings screen. | Move them to the **custom Space's own detail screen** (top-bar menu: Rename & icon, Move earlier, Move later, Delete Space). Same detail design as default Spaces. |
| Move to Space: a single "Always put <app> here" checkbox. | **Two steps: "Just this / Always".** Pick a Space, then choose *This notification only*, *Future notifications from this app*, or (when there is a sender) *Future notifications from this sender*. |
| App rules: one Smart/Prioritize/Mute/Don't-collect dropdown per app, no Space. | **Expand the existing screen.** Each row shows the app's Space, Attention and Collection in one line; tapping opens an **App rule** sheet with Space (Riyo decides / any Space), Attention (Normal / Prioritize / Mute), Collection (Collect / Don't collect), status, and Remove rule. |
| Learning & preferences mixes rule rows (with jargon like "sender · type") and learned behaviour; suggestions aren't shown here. | Refine into **Your rules** (plain sentences, removable) · **Learned patterns** (opens/swipes/👍👎 *and* "You often move Zepto → Shopping (4×)") · **Suggestions** (Always do this / Not now). |

### C. Not yet implemented (added in v2)

- A pure `AppRuleState` (app → Space rule, attention, collection) and a repository `applyAppRule(...)` that writes exactly one Space rule and one priority/privacy rule per app, in their existing lanes.
- Suggestions across **all** apps (`SpaceLearning.suggestionsForAll`) and learned-pattern sentences (`SpaceLearning.patterns`).
- A repository flow of all corrections (`observeAllCorrections`).

No schema change is needed: v4 already has every field. **The database stays v4.**

## Precedence (unchanged, re-tested)

- **Space:** item override → sender rule → app rule → learned preference (a LEARNED rule exists only after the user said *Always do this*; nothing is applied from counts alone) → system classifier.
- **Priority:** scoring → learned behaviour → explicit rule (most specific Mute/Prioritize) → **safety floor**.
- An App rule sheet's "Mute" never hides fraud, failed payments or security alerts, and the sheet says so.

## Real-device observation (business SMS as "Message from …")

The classifier is **not** changed in v2. The fix path is the user's: Move to Space → Shopping → *Future notifications from this sender* (or app). The classification issue is logged as still open.

## Milestones

| Milestone | Scope |
|---|---|
| v2.1 | Custom Spaces in the Spaces grid: Create card, simplified dialog, management on Space detail; remove duplicate Settings screens |
| v2.2 / v2.3 | Move to Space: two-step Just this / Always (app, sender) |
| v2.4 | App rules: rows show Space/Attention/Collection; App rule sheet; `AppRuleState` + `applyAppRule` |
| v2.5 | Learning & preferences: Your rules / Learned patterns / Suggestions |
| v2.6 | Precedence and safety regression (extend the existing suites) |
| v2.7 | Home/Spaces integration check, UI quality pass |
| v2.8 | Migration (v2→v4, v3→v4 still green) and full regression |
| v2.9 | Device build (0.4.1); on-device validation only if the phone is connected |

Every milestone ends with `./gradlew :app:assembleDebug :app:testDebugUnitTest` green.

**Tests:** extend the existing suites (`CustomSpaceRepositoryTest`, `LearningVsRuleTest`, `SafetyFloorTest`, `HomeCustomSpaceTest`, `RulePrecedenceTest`) rather than adding parallel ones. New: `AppRuleTest` (state mapping and apply). Phase 2C remains out of scope.
