# Phase 2B plan: custom Spaces, personal rules, deeper personalization

*Written 2026-09-30 against `92e2492` (Riyo 0.3.0, Room v3, 135 tests). Scope is Phase 2B only; nothing from 2C/D/E.*

## 2B-0 Architecture audit (what exists)

| Area | Today (v3) | Where |
|---|---|---|
| **Space model** | `Category` enum: FINANCE (Money), WORK, PERSONAL, SOCIAL, SHOPPING, ENTERTAINMENT, TRAVEL_DELIVERY (Travel), CALENDAR, NEWS, OTHER. The enum name is what's stored. `typealias Space = Category`. The same type is used for **where an item lives** *and* **how it is scored** (Space base score, money parsing gate, time-sensitivity weights). | `domain/model/Models.kt` |
| **Two layers** | `notifications.systemCategory` (classifier, never changed by the user), `notifications.category` (effective), `categorySource` SYSTEM/RULE/OVERRIDE. A manual move is encoded as `category` + `categorySource = OVERRIDE`. | `Entities.kt`, `NotificationRepository.rescore` |
| **SpaceResolver** | Pure: per-item override > sender MOVE_TO_SPACE rule > app rule (newest wins) > system. Returns a `Category`. | `domain/engine/SpaceResolver.kt` |
| **Rules** | `rules` table: scope APP / SENDER / CATEGORY / APP_CATEGORY × action PRIORITIZE / MUTE / EXCLUDE / MOVE_TO_SPACE; `category` (for CATEGORY and APP_CATEGORY), `targetSpace` (for MOVE), `origin` USER/LEARNED. Space rules live in their own lane (never shadow or delete a Mute/Prioritize). | `Models.kt`, `Daos.kt` |
| **Priority precedence** | Space base + factors (incl. learned) → OTP cap → most specific Mute/Prioritize → **safety floor** (fraud / failed payment / security alert ≥ IMPORTANT unless that exact sender is muted). | `PriorityEngine.kt` |
| **Learning** | `behavior` (opens, swipes, 👍👎, handled); `corrections` (app → Space move counts, declined); `SpaceLearning.suggestion` asks after 3 consistent moves; accepted = LEARNED rule. | `SpaceLearning.kt` |
| **Space UI** | `Dashboard.summarizeSpaces` (highlights, states) → `SpaceCard`; Spaces tab; Space detail (route `space/{key}` with a Category name); Move to Space dialog (default Spaces); Digest sections grouped by `Category`. | `Attention.kt`, `HomeScreen.kt`, `SpacesScreen.kt`, `DigestGenerator.kt` |
| **Navigation** | Tabs Home · Spaces · Digest · Settings; secondary: History, Diagnostics, Learning, App rules, Privacy, Insights. | `RiyoApp.kt` |
| **Room v3** | notifications, rules, behavior, corrections, daily_stats (see `app/schemas/.../3.json`). | |

### The core problem

A custom Space has to be a *place*, but scoring still needs a *meaning* (is this money? a meeting?). v3 uses one `Category` for both.

**Decision:** separate them.

| Concept | Type | Meaning |
|---|---|---|
| **Effective Space id** (`spaceId`) | `String`: a default Space's canonical name (`"FINANCE"`) or `"custom:<uuid>"` | Where the item lives. Drives Home, Spaces, Digest, Space mute and Move to Space. |
| **Scoring category** (`category`) | `Category` | What Riyo understands the item to be. For a default Space it is that Space (unchanged v3 behaviour). For a custom Space it is the **system classification**: moving an SBI alert into "Investments" must not stop it being read as money. |

This keeps every scoring, parsing and safety rule intact. Custom Spaces are organisation on top of Riyo's understanding, never a change to it.

## Schema changes: v3 → v4 (one additive migration)

```sql
CREATE TABLE spaces (                 -- custom Spaces only; defaults stay the enum
  id TEXT NOT NULL PRIMARY KEY,       -- "custom:<uuid>", stable forever
  name TEXT NOT NULL, icon TEXT NOT NULL, accent TEXT NOT NULL,
  sortOrder INTEGER NOT NULL, enabled INTEGER NOT NULL,
  createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL);
ALTER TABLE notifications ADD COLUMN overrideSpace TEXT;   -- the user's per-item choice, kept separately
UPDATE notifications SET overrideSpace = category WHERE categorySource = 'OVERRIDE';
```

Why `overrideSpace` is its own column: in v3 an override is only recoverable as "category while source = OVERRIDE". Once a custom Space can be **disabled and re-enabled**, the effective Space must be *derived* (override → rules → system) while the user's choice is *remembered*. With the separate column, disabling a Space moves its items back to where Riyo would put them, and re-enabling it restores them exactly.

No other table changes. `rules.targetSpace`, `rules.category` and `corrections.toSpace` are already TEXT and simply may now hold a `custom:` id. Default Spaces keep their canonical enum names, so no existing row is rewritten except the one `overrideSpace` backfill.

## Domain model changes

| New / changed | Purpose |
|---|---|
| `CustomSpace(id, name, icon, accent, sortOrder, enabled, createdAt, updatedAt)` | The user's Space. `icon` and `accent` are keys into a small curated set, so storage never depends on a UI library. |
| `SpaceIds` | Helpers: `isCustom(id)`, `defaultOf(id)`, `CUSTOM_PREFIX`. |
| `SpaceCatalog(customs)` | Pure: ordered list of every Space (defaults, then enabled customs by `sortOrder`), `label(id)`, `isValid(id)`, `validateName(...)`. |
| `SpaceNames.validate` | Blank, too long, same as another custom Space (case/space-insensitive), or **same as a default Space or its alias** (Money/Finance/Banking, Travel/Delivery, …). A default match returns "use the existing Money Space" instead of creating a duplicate. |
| `RiyoNotification.customSpaceId` | Non-null when the effective Space is custom; `spaceId = customSpaceId ?: category.name`. |
| `SpaceResolution.customSpaceId` | Resolver can land on a custom Space; `space` stays the scoring `Category`. |
| `Rule.customSpaceId` | MOVE target when custom, or the Space matched by a CATEGORY / APP_CATEGORY rule when custom. `Rule.matches` compares **effective Space ids**, so "Mute Shopping" no longer touches items the user moved into a custom "Deals" Space. |
| `ScoringInput.spaceId` | Effective Space id for Space-scoped rules; `space` stays the scoring category. |
| `Correction.toSpaceId` / `SpaceSuggestion.toSpaceId` | Learning works for custom targets too. |

## Rule precedence (deterministic, tested)

**Space** (first match wins):
1. **Item override**: the user moved *this* item. Ignored only if its target Space was deleted or is disabled.
2. **Sender rule**: MOVE_TO_SPACE for this app and sender.
3. **App rule**: MOVE_TO_SPACE for this app. Among equals, the newest wins. USER- and LEARNED-origin rules are both explicit (the user said yes).
4. **Learning**: never moves anything by itself. It only *asks* (3+ consistent moves). If the user already has an explicit USER rule for that app, Riyo does not suggest a different Space.
5. **System classifier.**

A rule or override pointing at a deleted or disabled custom Space is skipped, and the next layer applies.

**Priority** (unchanged; now keyed on the effective Space id):

```
Space base (scoring category) + factors + learned behaviour
→ OTP cap → most specific Mute/Prioritize → SAFETY FLOOR
```

Broad rules (app mute, Space mute, custom-Space mute) can **never** hide a suspicious transaction, a failed payment or a security alert. Only muting that exact sender can.

## Delete and disable (safe by construction)

| Action | Notifications | History | Rules targeting it | Overrides to it | Corrections to it |
|---|---|---|---|---|---|
| **Disable** | kept, re-filed by the automatic layers (rules to other Spaces → system) | kept | kept (inactive) | kept (inactive) | kept |
| **Re-enable** | re-filed back | kept | active again | active again | kept |
| **Delete** | kept, re-filed deterministically (override cleared → sender rule → app rule → system) | kept | **deleted** (a rule to nowhere is meaningless) | **cleared** | deleted |

No notification row is ever deleted by a Space operation.

## UI changes (no redesign)

- **Settings → Personalization:** *Spaces* (defaults read-only, custom create / rename / icon / accent / reorder ↑↓ / enable / delete with an explanation of the fallback), *Rules* (plain sentences like "Amazon → Shopping", "Mute Instagram", "Always surface Amma", each removable, learned ones marked), *Learning* (existing).
- **Move to Space dialog:** lists enabled custom Spaces after the defaults.
- **Spaces tab and Home:** custom Spaces use the same `SpaceCard` (state + highlights). Home still shows only Spaces with activity in the last 24 h, so no extra clutter. Spaces tab gains "+ New Space".
- **Space detail:** works for custom ids (title, search, filters, Mute Space).
- **Digest:** sections for custom Spaces, after the defaults.
- **Explanations:**
  - "Moved to Finance because you asked Riyo to always move Amazon here."
  - "Moved to Shopping based on your previous choices." (learned)
  - "You moved this to Clients. Riyo had put it in Work."

## Test plan

| Suite | Covers |
|---|---|
| `CustomSpaceRepositoryTest` (Robolectric, in-memory Room) | create, rename, change icon/accent, reorder, disable/enable, delete, duplicate name (custom and default/alias) |
| `CustomSpaceMigrationTest` | v3 → v4: every row, state, rule, learning row, correction and reaction survives; the override backfill; default Spaces valid |
| `MoveToCustomSpaceTest` | item override, app rule, sender rule, effective Space vs scoring category, classifier unchanged |
| `RulePrecedenceTest` | item > sender > app > classifier, newest-wins ties, invalid targets skipped, Space mute on the effective Space only |
| `LearningVsRuleTest` | explicit rule beats learning, declined suggestion creates nothing, accepted suggestion creates the correct (custom) rule, no suggestion against an explicit USER rule |
| `SafetyFloorTest` | fraud, failed payment, security alert stay ≥ IMPORTANT under custom-Space mute, app mute, move to a custom Space, and learning |
| `SpaceDeletionTest` | notifications kept, rules/overrides/corrections handled, deterministic fallback, disable → re-enable restores |
| `HomeCustomSpaceTest` | custom Space appears with state + highlights, ordering, no raw count |
| All existing suites | unchanged behaviour |

## Milestones

2B-1 model + v4 migration → 2B-2 CRUD → 2B-3 Move to custom Space → 2B-4 rule management → 2B-5 precedence → 2B-6 learning → 2B-7 Home/Space UI → 2B-8 migration tests → 2B-9 regression → 2B-10 device APK. Each ends with `./gradlew :app:assembleDebug :app:testDebugUnitTest` green and a commit.

**Out of scope:** modes, DND, quiet collection, correlation, reminders, Riyo notifications, actions, Hinglish, on-device AI, the event ledger.
