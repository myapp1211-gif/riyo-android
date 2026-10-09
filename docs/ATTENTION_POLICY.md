# Riyo Core Attention Policy (DIO V1, 2026-10-08)

Status: documentation of the one attention-decision layer. Owner decisions: DIO V1 authorization (2026-10-08), DD-1 to
DD-4 in `CONTRACT_V4_OPEN_DECISIONS.md`. This document names and maps what exists; it adds no engine.

## 1. The one layer

```
Riyo Core Attention Policy = PriorityEngine + ModePolicy + RelayPolicy + AttentionPlanner
```

| Component | File | Answers |
|---|---|---|
| `PriorityEngine` | `domain/engine/PriorityEngine.kt` | WHAT: the item's level (CRITICAL / IMPORTANT / NORMAL / LOW / NOISE) from explainable factors, the user's rules and the safety floor |
| `ModePolicy` | `domain/engine/ModePolicy.kt` | CONTEXT: how the current mode treats the item (SURFACE / DEFER / QUIET / BRING_FORWARD) |
| `AttentionPlanner` | `domain/engine/Attention.kt` | WHEN: NOW / TODAY / LATER, the NOW flood guard, one thread per person or conversation |
| `RelayPolicy` | `domain/engine/RelayPolicy.kt` | DELIVERY: KEEP_ON_PHONE / ALERT / BUNDLE (and the Pull-mode dashboard), budgets, once per instance |

There is exactly one attention-decision layer. No `AttentionEngine`, `AttentionManager`, second scorer, second
planner, second delivery engine or duplicate state machine exists or may be added (Freeze §24; owner, 2026-10-08).

Dio feeds this layer with understanding (signals, Spaces, events, Event Threads, Obligations, Communication Threads,
sender and app entities). Dio does not decide delivery. RIO, Fio, Lio, Mio and Tio are not inputs to it.

## 2. Axes (kept separate, never collapsed into one score)

| Axis | Source | Values |
|---|---|---|
| WHAT | `PriorityEngine` | level and reason codes |
| WHO | the user's rules (Prioritize / Mute / Quiet / Normal / Not a person) and the optional contact recognition | KNOWN or not (DD-3) |
| CONTEXT | the user's mode | Normal / Work / Focus / Sleep / Weekend |
| BEHAVIOUR | Dio Communication Thread (derived) | NEW / ACTIVE / PERSISTENT / REACHED / SETTLED / LAPSED |
| SAFETY FLOOR | `HoldProtection`, calls, hidden content (DD-4) | protected or not |

## 3. Order of decision for one item (first match wins)

1. **Safety floor** (DD-4): codes, money, security, alarms, reminders, calendar, pinned, hidden content, calls. The
   original stays on the phone (LEAVE); the item is NOW on Home and outlives its notification.
2. **Mute** → NOISE, never relayed. **Quiet** → low unless it carries a real event.
3. **Always reach** (Prioritize, PM-10) → ALERT in every mode including Sleep; a priority app's promotions are
   counted, not alerted (PM-13).
4. **Mode treatment** (`ModePolicy`): safety → pin → time-sensitive → Prioritize → the mode's Space treatment.
5. **Planner**: NOW / TODAY / LATER. NOW-eligible without a level change (DD-2): a reach-out ask or a group mention
   from a KNOWN sender, and a PERSISTENT thread (DD-1) with an ask in the sequence or an explicit policy (DD-1a;
   volume alone is COUNT). Eligibility never raises the WHAT level.
6. **Relay**: ALERT only for what the planner surfaces as NOW in a SURFACE mode treatment, or at the safety floor;
   once per attention instance; 5-minute silent update per chat; 12 alerts an hour; items older than 15 minutes never
   ping. **Narrow unknown-sender ceiling (DD-3, U-a)**: for a human sender who is not KNOWN, urgent wording alone, a
   reach-out alone, a mention alone or persistence alone never creates ALERT eligibility. Everything else is BUNDLE
   (Pull mode: the dashboard count).

## 4. Delivery vocabulary (conceptual mapping only)

| Vocabulary | Existing mechanism |
|---|---|
| LEAVE | `RelayKind.KEEP_ON_PHONE`: Riyo posts nothing and removes nothing |
| REACH | `RelayKind.ALERT`: one Riyo alert per chat, silent if the app already sounded |
| HOLD | `ModeTreatment.DEFER` / `QUIET`, a snooze, an obligation before T-3: kept, released by its trigger |
| COUNT | `RelayKind.BUNDLE` / the Pull-mode dashboard / the evening summary |
| QUIET | `RelayPolicy.isQuiet`: no Riyo notification; in Riyo and History |

There is no SUPPRESS. Nothing becomes invisible because of a classification; everything stays findable until
retention, Erase or the user's own deletion.

## 5. Once per attention instance

Contract V4 Decision 4 governs. A new signal on a thread starts a new instance (Rule 1 after a disposition, Rule 2 on
a meaningful transition) or updates in place (Rule 3). `NotificationRepository.relayDecision` marks a row
`alreadyRelayed` when any row of its instance was presented, so an in-place update is never presented twice. DIO V1
adds no window of its own for this.

Meaningful transitions: (a) time-critical or action-required stage, (b) FAILED or CANCELLED, (c) a higher band or the
safety floor, (d) a new, distinct ask (including a reach-out ask when the previous message was not one, and a group
mention when the previous message was not one; DD-2), (e) settled as OD-1 (never by itself), **(f) thread
persistence (DD-1)**.

## 6. What this document does not do

It does not change scores, levels, modes, Pull mode, post-before-cancel, the safety floor, learning or retention. It
does not apply to iOS, where Dio is `SOURCE_UNAVAILABLE`.
