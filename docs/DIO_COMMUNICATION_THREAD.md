# Dio Communication Thread (derived object), DIO V1

Owner authorization 2026-10-08; decisions DD-1 to DD-3 in `CONTRACT_V4_OPEN_DECISIONS.md`. Code:
`domain/engine/Threads.kt` (`CommunicationThread`, `CommunicationThreads`).

## 1. What it is

One communication stream, one person or one conversation in one app, read from the stored notification rows at
read time. It is **derived**: no table, no column, no copied text. It is reproducible from the rows alone and cannot
drift from History. It sits beside the Event Thread (`EventThreads`, what happened) and the attention thread
(`ThreadResolver`, one Home card per conversation), and reuses the latter's identity.

## 2. Fields

| Field | Source |
|---|---|
| `id` | `ThreadResolver.threadId`: `p:<package>:<name>` or `g:<package>:<name>` |
| `kind` | `Senders.kind(lead)`: HUMAN, HUMAN_GROUP, BUSINESS, APP, SYSTEM, UNKNOWN |
| `members` | the rows of the conversation, oldest first |
| `signals` | reason codes present on members: REACH_OUT_ASK, MENTIONED_YOU; THREAD_PERSISTENT when §4 holds |
| `disposition` | whether any member carries a user disposition (V4 Decision 2 set) or a closed state |
| `state` | §3 |

## 3. States (owner list; no others)

| State | Derived from |
|---|---|
| NEW | one member, OPEN, no disposition |
| ACTIVE | two or more members, no closing condition below |
| PERSISTENT | §4 holds and no disposition since the window started |
| REACHED | Riyo presented a member carrying a reach signal (`ShadeReaction.RELAYED_BY_RIYO`) |
| SETTLED | every member is Handled or Not important, or carries a user disposition |
| LAPSED | every member is EXPIRED by the existing lifecycle (48 h without a deadline) |

Precedence: LAPSED > SETTLED > REACHED > PERSISTENT > ACTIVE > NEW. These states are explanatory and used by the
planner for eligibility; they are not lifecycle states and are never stored.

## 4. Persistence (E2, DD-1)

A thread is PERSISTENT when all of these hold:

- direct chat (`ConversationKind.DIRECT`), same conversation, same app;
- the sender's kind is HUMAN and the sender is KNOWN (DD-3);
- **N = 3** distinct messages (distinct text) with `postedAt` inside a sliding **W = 15-minute** window;
- no observed disposition on any member since the window's first message: no OPENED, DISMISSED, CLEARED_BY_APP,
  CLEARED_IN_BULK, SEEN_IN_APP or RELAY_DISMISSED reaction, and no Handled or Not important state. Riyo's own relay or
  tidy removals are not dispositions.

A disposition resets the count: only messages after the latest disposed member are counted. Re-posts of one message
are one row (dedupe) and never count twice. Groups, businesses, apps, system senders and unknown senders are never
PERSISTENT. N and W are DD-1 contract values and are unrelated to the 5-minute chat gap, the 15-minute stale rule, the
6-hour dedupe, the 48-hour expiry and the per-app burst window.

Becoming PERSISTENT is a meaningful transition, V4 Decision 4 category (f): the row that completes the window starts
a new attention instance; the existing relay rules then allow at most one alert for it. Under DD-1a (AD-7a), the
plain-message route sets the PERSISTENT state; NOW requires an ask in the sequence or an explicit policy; volume alone
is COUNT. The ask route (2 asks, or 1 ask + 1 missed call, within W) also reaches PERSISTENT.

## 5. What it must not become

Not a store, not a Person, not a sender identity, not relationship data (P3-D20), not an input to RIO or Tio, not a
count shown per person. No automatic identity merging across apps: WhatsApp Dad and SMS Dad are two threads until a
separate, user-confirmed contract exists (PD-4 principle: evidence → candidate → uncertainty → user confirmation).
