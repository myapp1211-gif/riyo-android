# Home V3 — Attention Command Center: audit

Audit of Riyo 0.13.0 before any Home V3 code.

## A. What already exists

| Need | Existing source | Real? |
|---|---|---|
| Is anything urgent? | `AttentionPlanner.planWithGuard` → `plan[NOW]` (thread leads, NOW limit 3, safety floor) | yes |
| Non-urgent items waiting | `plan[TODAY]`, `plan[LATER]` (threads) | yes |
| Threads, not notifications | `ThreadResolver` + `AttentionPlan.attentionThread()` + `ThreadSummary` (safe) | yes (0.9.1) |
| Held quietly | open items Riyo rated Low / Noise (not pinned, not needing attention), plus `DashboardSnapshot.waitingQuietly` (held back by a non-Normal mode) | yes, live counts |
| Peek at held items | the Spaces "Filtered" virtual view (`VirtualCategory.FILTERED`) | yes |
| Kept out of attention today | `DashboardSnapshot.filteredToday` | yes |
| Below your usual (behaviour) | Phase 3: baseline + rollups (`usualByNow` in `SrioViewModel`); only when Behaviour is on and the baseline is Ready | yes, conditional |
| Modes | `AttentionMode` Normal / Work / Focus / Sleep / Weekend, `setMode` (manual, no timers) | yes |
| Protection status | notification access (`rememberNotificationAccess`), `ListenerHealth`, `processingEnabled` | yes |
| Lifecycle actions | `doneThread` / `notImportantThread` / `undoThread` (OPEN → HANDLED / DISMISSED) | yes |

## B. Reusable

- The planner, `ThreadSummary`, `RiyoThreadCard`, the lifecycle actions, the card menu (reminders, prioritise, open app, details), the mode menu, the access, health and profile-prompt cards, and the optional experiment line.

## C. What's wrong now

1. **The "Spaces · last 24 hours" grid duplicates the Spaces tab.** It gets removed.
2. **The hero** is a greeting band, not an answer to "do I need to do anything?".
3. **The header** mixes the brand bar, two icon buttons, a mode chip and an Insights link.
4. **No "held quietly" or impact** is surfaced, although the data exists.
5. **NOW / TODAY / LATER all look equally loud;** the quiet state isn't calm by design.
6. **Home state is assembled inside the composable.** There is no typed `HomeUiState`.

## D. Minimum changes

- **`HomeUiModel.build(...)`:** a pure function turning the snapshot, settings and behaviour data
  into a typed `HomeUiState`:
  - `mood` (QUIET / ACTIVE);
  - `urgent` threads, and `waiting` threads (TODAY and LATER);
  - `held` (only when > 0);
  - `impact` (only non-zero facts; "below your usual" only with a Ready baseline);
  - `actions` (only modes that exist, never the current one);
  - `protection`;
  - `mode`, greeting and name.
- **Home UI:**
  - a header (greeting on the left; compact Mode / History / Protection icon buttons on the right);
  - the **Attention Center** (a calm dark surface; stronger only when something is urgent);
  - urgent thread cards;
  - "Waiting, not urgent" (collapsed by default);
  - Held quietly (Peek);
  - Attention impact;
  - quick actions.
- **Removed from Home:** the Spaces grid, the landscape hero, the Insights link and the footer line.
- **The baseline "by now" helper** moves from `SrioViewModel` to the domain (`Baseline.byNowFromRollups`), so Home and Srio share one calculation.

## E. Database changes

**None.**
