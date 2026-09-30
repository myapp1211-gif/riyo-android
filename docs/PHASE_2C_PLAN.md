# Phase 2C plan: context and attention modes

*2026-09-30, against `b74d7b6` (Riyo 0.4.1, Room v4, 194 tests, installed on the phone). Phase 2C only; nothing from 2D.*

## 2C-0 Architecture audit

| Fact | Where | Consequence for modes |
|---|---|---|
| **Priority is computed once, at arrival**, and stored (`priorityScore`, `priorityLevel`, `reasonCodes`). Re-scoring happens only when rules or learning change. | `NotificationRepository.ingest`, `rescore` | A mode must **not** be baked into the stored score. Switching modes would then mean re-scoring the whole database, and "what an item is" would depend on when it arrived. |
| **Attention is derived at read time** from stored level + event + lifecycle: `AttentionPlanner.isOpen` / `bucket` / `planWithGuard` (NOW cap 3, safety items never demoted). | `domain/engine/Attention.kt` | The natural home for a mode is here, **between stored priority and the planner**. Switching modes instantly changes NOW / TODAY / LATER for existing items, with no writes. |
| **Safety floor** lives in the engine (score ≥ 65 for fraud, failed payment, security alert, unless that exact sender is muted); `isSafetyCritical` protects NOW in the planner. | `PriorityEngine`, `AttentionPlanner` | The mode layer checks `isSafetyCritical` / `SAFETY_FLOOR` **first** and never quiets those items. |
| Space: `systemCategory` (classifier) → personal rules / overrides → effective `spaceId`. | `SpaceResolver` | The mode layer only **reads** `spaceId`; it never moves anything. |
| Explicit user signals: pin ("keep in Attention"), `RULE_PRIORITIZE` / `RULE_MUTE` codes, 👍/👎. | `RiyoNotification`, `Reason` | The mode layer can respect them by precedence. |
| Lifecycle: OPEN / HANDLED / DISMISSED / EXPIRED (EXPIRED derived). | `AttentionLifecycle` | "Quiet" is **not** a lifecycle state; it is a treatment. |
| Settings persisted in DataStore; `NotificationRepository` depends on `SettingsSource`. | `SettingsRepository` | The current mode and its settings go into DataStore, which survives restarts. |
| Counters in `daily_stats` (numbers only). | Room v4 | Mode counters are added there. |
| UI: tabs Home · Spaces · Digest · Settings; Home = greeting → Focus card → NOW / TODAY / LATER → Spaces. | `HomeScreen` | The mode selector is a small chip under the greeting. No new tab. |

## Architecture

```
Notification → Understand → Categorize (system) → Personalize (Space rules) → Priority (stored, incl. safety floor)
      → MODE ADJUSTMENT (read time, pure: ModePolicy)
      → AttentionPlanner (flood guard, unchanged) → NOW / TODAY / LATER, or QUIET (held back)
      → Home · Digest · History
```

A mode is **context, not a classifier**. It never changes `systemCategory`, the effective Space, the stored score, rules or lifecycle.

### Mode model

- `enum AttentionMode { NORMAL, WORK, FOCUS, SLEEP, WEEKEND }`, with a label, a description and a change confirmation.
- Canonical and fixed, so an enum is the right fit and there is no table.
- The current mode, when it started, and the per-mode Space settings are persisted in DataStore.

### Treatments (per item, under the current mode)

| Treatment | Meaning |
|---|---|
| `SURFACE` | Normal attention (NOW / TODAY / LATER by the existing rules) |
| `DEFER` | Still in Attention, but not NOW: placed in LATER |
| `QUIET` | Captured and kept (History, Space, Digest); **not surfaced** as attention now |
| `BRING_FORWARD` | Work mode only: a *Useful* work request or meeting change enters TODAY (never NOW directly) |

**Quiet ≠ Don't collect.** *Don't collect* (EXCLUDE rule) means nothing is stored. *Quiet* means stored and retained, just not surfaced.

### Precedence (first match wins)

1. **Safety floor:** suspicious transaction, failed payment, security alert (`isSafetyCritical` or `SAFETY_FLOOR`) → `SURFACE`, in every mode.
2. **Your per-item decision:** pinned ("keep in Attention") → `SURFACE`.
3. **Time-sensitive:** deadline within 6 h or overdue, plan change under 12 h, UPI request under 24 h (the existing NOW triggers) → `SURFACE`.
4. **Your explicit rule:** Prioritize (`RULE_PRIORITIZE`) → `SURFACE`, except Sleep → `DEFER` (kept visible, not NOW). A Mute stays muted in every mode.
5. **Current mode:** the Space treatment for this mode (defaults below, adjustable per mode).
6. **Learned behaviour and base scoring:** already in the stored level. They decide whether the item needs attention at all.

This matches the brief's order, with safety above everything. "User per-item decision" and "time-sensitive" come before "explicit rule" because a Prioritize rule is broader than either. Learned behaviour stays *inside* the stored score (it can't override a mode).

### Default Space treatments

| Space | Normal | Work | Focus | Sleep | Weekend |
|---|---|---|---|---|---|
| Money | through | through | through | quiet | through |
| Work | through | through (+ bring forward) | later | quiet | later |
| Personal | through | later | later | quiet | through |
| Social | through | quiet | quiet | quiet | through |
| Shopping | through | quiet | quiet | quiet | through |
| Entertainment | through | quiet | quiet | quiet | through |
| Travel | through | through | through | quiet | through |
| Calendar | through | through | through | quiet | through |
| News | through | quiet | quiet | quiet | through |
| Other / custom | through | later | later | quiet | through |

Money in Sleep being "quiet" never hides fraud or failed payments (rule 1) or a bill due within hours (rule 3). Only routine money items wait. Each mode except Normal can be adjusted per Space (**Let through / Later / Keep quiet**) in Settings → Attention & modes. That is a small v1 config, not a rule matrix.

### Flood guard

Unchanged. The mode layer runs first, then `planWithGuard` caps NOW at 3 (safety items exempt). `BRING_FORWARD` items enter TODAY, never NOW.

## Database (v4 → v5, additive)

```sql
ALTER TABLE notifications ADD COLUMN modeAtArrival TEXT NOT NULL DEFAULT 'NORMAL';
ALTER TABLE notifications ADD COLUMN heldByMode INTEGER NOT NULL DEFAULT 0;  -- quieted/deferred when it arrived
ALTER TABLE daily_stats ADD COLUMN modeChanges INTEGER NOT NULL DEFAULT 0;
ALTER TABLE daily_stats ADD COLUMN quietedByMode INTEGER NOT NULL DEFAULT 0;
ALTER TABLE daily_stats ADD COLUMN surfacedDespiteMode INTEGER NOT NULL DEFAULT 0;
ALTER TABLE daily_stats ADD COLUMN overridesAfterMode INTEGER NOT NULL DEFAULT 0;
```

These are needed for "While you were in Focus" (which mode an item arrived under, and whether it was held) and for diagnostics. Existing rows become NORMAL / not held, which is true: modes didn't exist before.

## UI

| Screen | Change |
|---|---|
| **Home** | A small chip under the greeting ("Normal ▾"). The menu lists each mode with its one-line description. A snackbar confirms the change ("Riyo will keep low-value notifications quiet until you switch back"). In a non-Normal mode, the Focus card adds "N notifications are waiting quietly". |
| **Digest** | A "While you were in Focus" card: "Riyo kept 14 notifications quiet · Work 4 · Social 5 · Shopping 3 · Entertainment 2". Counts per Space, never message text. |
| **History** | Held items are labelled "Held back in Focus". The *Kept quiet* filter includes them. |
| **Settings → Attention & modes** (one row) | Explains every mode, and per mode lets you set each Space to Let through / Later / Keep quiet. It does **not** duplicate the selector; it links back to Home. |
| **Diagnostics** | Current mode, mode changes, quieted by mode, surfaced despite mode (protected), NOW overflow, user overrides after a mode decision. |

## Honesty about Android

Riyo sees notifications **after** Android has shown them. A mode changes what *Riyo* surfaces; it does **not** silence the phone or control DND. Every mode description says what Riyo does, never "phone silenced".

## Tests

| Suite | Covers |
|---|---|
| `ModeRepositoryTest` | default Normal; persist and restore mode and config (DataStore on a temp file) |
| `ModePriorityTest` | Normal baseline equals v0.4; Work, Focus, Sleep, Weekend adjustments |
| `ModeSpaceTest` | per-Space defaults; custom Spaces; user overrides of the treatment |
| `ModeSafetyFloorTest` | fraud, failed payment, security alert surface in every mode, including a Mute rule plus Sleep |
| `ModePersonalRuleTest` | Space never changes; Prioritize kept (deferred in Sleep); Mute stays muted |
| `ModeQuietTest` | quiet items stay stored, in History and in the Digest "while you were in Focus" |
| `ModeNowFloodTest` | Work's bring-forward can't exceed the NOW cap; overflow goes to TODAY |
| `ModeLifecycleTest` | no new states; handled / dismissed / expired unchanged by any mode |
| `ModeMigrationTest` | v4 → v5 keeps custom Spaces, overrides, rules, learning, corrections, states |

All existing suites must stay green.

## Milestones

2C-1 model + persistence (+ v5) → 2C-2 selector → 2C-3 ModePolicy + planner → 2C-4 quiet collection (heldByMode at arrival) → 2C-5 Digest → 2C-6 Home → 2C-7 Settings → 2C-8 safety and precedence tests → 2C-9 migration → 2C-10 regression → 2C-11 device APK.

**Out of scope:** schedules, automatic detection, DND control, and everything in Phase 2D.
