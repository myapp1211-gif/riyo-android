# Riyo — Phase 3 Readiness Audit

The audit was done on the repository at commit `a7db65a` (0.6.0, Room v6, 315 tests passing: 0 failed, 1 opt-in skipped).

> **Baseline correction.** The brief describes 0.3.0 / Room v3. The repository is further along: Phase 2B (custom Spaces, personal rules), Phase 2C (attention modes) and Phase 2C V2 (people, conversations, message meaning, app defaults) are all implemented and tested. This audit is against the code as it is, not the brief's baseline.

## The key question

**Can Riyo understand *what is happening*, not just *what notification arrived*?**

**Partly.** Riyo understands each notification well:
- the app, the sender and the conversation;
- what the message means, as an event (money, travel, meeting, ride, delivery, OTP…);
- how urgent it is and why.

But every notification is still an **independent** attention object. Four Uber updates become four items. "Order shipped", "Out for delivery" and "Delivered" are three items. The first two stay "open" after the parcel has arrived. There is no notion of *one real-world event with a current state*.

**This is the gate that blocks Phase 3.**

---

## A. Already implemented

| Area | Where | Notes |
|---|---|---|
| Local-first pipeline, no INTERNET | manifest, `verifyNoInternet` Gradle guard | Only the listener service is declared. |
| Capture | `RiyoNotificationListener` | Uses MessagingStyle for the sender, the group flag and the conversation title. Skips ongoing items and summaries. Redaction is respected. |
| Classification | `RuleBasedClassifier` | Package map (India-first), Android categories, content. Bank SMS sender codes. |
| Signals | `TextSignals` | Money, due, deadline, urgent, security, OTP, promo, schedule change, delivery, work action, social; hidden content. From 2C V2: small talk, routine info, ride stage, occasion. |
| Events (per notification) | `RuleBasedEventExtractor` v3 | Debit/credit/refund/UPI/bills/EMI/autopay/failed/suspicious/OTP/statement, delivery, ride stages, travel change, meeting change, appointment, work request, message. |
| Priority | `RuleBasedPriorityEngine` | Explainable factors, OTP cap, the most specific rule, safety floor. |
| **Gate 1: App control** | Settings → Apps & notifications | Priority / Normal / Quiet / Ignore per app, applied as a *default*. Ignore = Mute; the safety floor still applies. |
| **Gate 2: People** | Sender rules | Most specific rule wins. Rules are per app. A prioritized person is lifted, but promotions are not. |
| **Gate 3: Conversations** | `Conversation`, `RuleScope.CONVERSATION` | Work group vs other group. Groups are never low priority by default. Conversation rules beat person rules and app rules. |
| **Gate 4: Message intelligence** | Signals + factors | The same app and group can produce different levels. WhatsApp A–F and Uber scenarios are tested. |
| **Gate 6: Attention** | `AttentionPlanner` | NOW/TODAY/LATER, NOW flood guard (3, safety exempt), lifecycle OPEN/HANDLED/DISMISSED/EXPIRED. |
| Context / modes | `ModePolicy` | Normal/Work/Focus/Sleep/Weekend, applied after priority. Conversation-aware mode settings. Held items are captured and kept. No DND control. |
| **Gate 8: Privacy** | Tests + tools | Diagnostics and the validation script are counts-only. Redaction and hidden content are handled. OTPs are masked after expiry. Fixtures are synthetic. |
| **Gate 9: Learning** | behavior table, `SpaceLearning`, `PriorityLearning` | App, person and conversation behaviour. Space suggestions and "treat as important?" suggestions only become rules on a **yes**; a no is remembered. |
| **Gate 10: Regression / migration** | 315 tests, v1→v6 migrations | Checked against real device snapshots (v4→v5, v5→v6). |
| Explanations | `Explainer` + `Reason` codes | "Why Riyo surfaced this", no scores. |
| Open the original | `ActiveNotificationCache` | Opens the original notification or the app. It is the only action Riyo can perform today. |

## B. Partially implemented

| Area | What exists | What's missing |
|---|---|---|
| **Gate 5: Event intelligence** | One `ExtractedEvent` per notification, with a type and a stage *title* ("Driver arriving"). | No **event identity** across notifications, no **event state**, and no way for a newer update to replace an older one in Attention. |
| Event grouping (Area 6) | `DigestGenerator` removes duplicate *sentences*; the listener groups re-posts with the same key and content. | No cross-notification grouping: Amazon ×4 is still four items. |
| Learning (Area 9) | Handled, 👍/👎, opened, swiped and Move to Space are learned. | **Pinning** doesn't feed learning. Deferred: it is a small change with no impact on the gate. |
| Hinglish (Area 13) | Indian SMS sender codes, ₹/Rs/INR amounts, Indian banks and apps. | The text lexicon is English-only: "kal", "aaj", "3 baje", "shift ho gayi", "jaldi" and "zaroori" are not understood. |
| Action foundation (Area 12) | "Open in <app>" and suggested-action *labels* on events (Pay, Check it was you, Track, Reply…). | No typed, safety-classified model of which actions an item offers and which Riyo must never perform. |

## C. Missing

| Area | Status |
|---|---|
| Event threads: one real-world event over many notifications | **Missing, blocks Phase 3.** |
| Event state (booked → assigned → arriving → completed; placed → shipped → out for delivery → delivered; failed → refunded; booked → changed → boarding) | **Missing, blocks Phase 3.** |
| Reminder foundation (a model for "remind me at 4 PM", a suggested time from the deadline) | Missing. Only a *foundation* is needed before Phase 3. |
| Interruption policy (when would Riyo itself be allowed to notify) | Missing. It must exist before any Riyo notification is posted, so that Riyo can't become a spam layer. |
| Riyo-generated notifications (channel, POST_NOTIFICATIONS, alarms) | Missing. **Deferred to Phase 3**: only the policy belongs here. |

## D. Architecturally weak (to watch, not to rewrite)

1. **`TextSignals` is a concrete regex object, not an interface.** The classifier, extractor, priority engine and summarizer each have a seam for an on-device model later; the signal layer doesn't. For now it is kept as the single place where language lives, with Hinglish added there. An interface is recommended in Phase 3, when a model actually exists.
2. **Attention is computed per notification.** This is fixed by the event-thread layer below, **without** changing the stored lifecycle.
3. **Several places re-run `TextSignals.extract`** on stored text (planner safety check, and now thread stages). This is cheap at today's volume of about 150 rows. Revisit if retention grows.
4. **Delivery and order grouping without an order ID is heuristic** (same app, time window). This is documented as a limitation.
5. **The Details section of the detail screen** still lists the engine's developer reasons (without points). Acceptable.

## E. Should NOT be changed

- The lifecycle OPEN / HANDLED / DISMISSED / EXPIRED (no Quiet, Ignored, Reminder or Superseded states).
- The safety floor and its only exemption (muting that exact sender).
- The NOW flood guard.
- The precedence of rules (conversation > person > app+Space > app > Space), and "rules set a default; meaning counts inside it".
- Modes: after priority, never reclassify, never DND.
- The additive-migration discipline, and the real-snapshot migration check.
- No INTERNET permission; counts-only diagnostics.
- Source notifications are never deleted by grouping.

---

## What Phase 2C V2 already solved

Gates 1–4 and the conversation-aware part of modes and learning: app defaults, people, conversations and message meaning, together with the WhatsApp and Uber scenarios.

## What should be added before Phase 3 (minimal)

### 1. Event threads (Gate 5): derived, **no schema change**

A new `EventThreads.link(items)` that works only from stored data:

- `EventKind`: RIDE, DELIVERY, TRAVEL, PAYMENT, MEETING.
- `EventStage` per kind, read from the text Android exposed:

| Kind | Stages |
|---|---|
| Ride | booked → assigned → arriving → completed |
| Delivery | placed → shipped → out for delivery → delivered |
| Travel | booked → changed / check-in / gate change / boarding / delayed / cancelled |
| Payment | failed → reversed / refunded |
| Meeting | scheduled / changed / cancelled |

- **Identity:** the same app, plus the same kind, plus the same identifier when the text has one (order ID, PNR or flight number, conversation name), within a time window per kind. A thread closes at its terminal stage.
- An item joins a thread **only when its stage is recognised**, so nothing is merged on a guess.
- **Attention:** the newest update represents the thread. Older updates are *superseded* and leave Attention (they stay in History). Superseding is a derived treatment, not a lifecycle state.
- Protected items are **never** superseded: pinned or safety-critical ones (for example a failed payment stays visible even after "refund initiated"; the user decides).
- The card shows "N related updates". The detail screen shows the thread's timeline (stages and times only).
- This is enough to prove the gate. The same identity function can be stored later if Phase 3 needs a persistent event ledger. It isn't needed now: everything is recomputed from the stored rows.

### 2. Hinglish (Area 13): a lexicon in `TextSignals`

"kal/aaj/parso", "N baje", "shift/postpone/cancel ho gaya/gayi", "jaldi/turant/zaroori", "bhej do/call karo". The example "Bhai kal client meeting 3 baje hai" becomes work, meeting, tomorrow, time-sensitive. Tested.

### 3. Action foundation (Gate 7, part 1): `SafeActions`, pure

For each item, the actions Riyo *offers*: open original, open app, set reminder, and (later) add to calendar or call. Each has `requiresConfirmation`. There is an explicit **never** list: pay, approve UPI, auto-reply, decline, anything that moves money. This is a model only; execution stays as today (open the original).

### 4. Reminder foundation (Gate 7, part 2): `Reminders`, pure

A `ReminderRequest` model (target notification or thread, time, created at) and `suggestTime(item)`: an hour before a known deadline, otherwise none. No persistence, no alarms and no permission in this step: storing and firing reminders is Phase 3, and it needs POST_NOTIFICATIONS and exact alarms.

### 5. Interruption policy (Area 11): `InterruptionPolicy`, pure

Riyo may interrupt **only** on a meaningful attention *transition* into NOW:
- a safety-critical item;
- a ride moving to "arriving";
- a travel update at boarding or a gate change;
- a meeting change under 2 hours before it happens;
- a due reminder.

It never interrupts for promotions, small talk, anything already seen, handled or dismissed, or anything superseded. At most 1 per thread per stage and 3 per hour. Sleep and Focus modes allow only safety interruptions. This is policy only; nothing is posted.

## Deferred to Phase 3 (explicitly not built now)

- Posting Riyo's own notifications (channel, POST_NOTIFICATIONS permission, alarm scheduling, persistent reminder table).
- A persistent event ledger.
- An on-device model behind `TextSignals`.
- Pinning as a learning signal.
- Calendar or call actions.
- Anything that sends, pays, approves or replies.

## Database

**No schema change for readiness.** Event threads, stages, actions, reminder suggestions and the interruption policy are all derived or pure. Room stays at **v6**. If Phase 3 persists reminders or a ledger, that will be an additive v7 with migration tests (the same discipline as v2→v6).

## Test plan

- `EventThreadTest`: Uber promo/booked/assigned/arriving/completed as one thread; Amazon placed→delivered; flight by PNR; two orders with different IDs are not merged; unrecognised items are not merged; a failed payment is never superseded; pinned items are kept; History keeps every row; the lifecycle is untouched.
- `EventAttentionTest`: planner integration. One attention object per thread; a completed thread leaves Attention; the NOW flood guard holds; handled/dismissed/expired behave as before.
- `HinglishTest`, `SafeActionsTest`, `ReminderTest`, `InterruptionPolicyTest`.
- The full existing suite (315) must stay green.

## Gates before the work

| Gate | Status |
|---|---|
| 1 App control | ✅ |
| 2 People | ✅ |
| 3 Conversations | ✅ |
| 4 Message intelligence | ✅ (English), Hinglish partial |
| **5 Event intelligence** | ❌ blocker |
| 6 Attention | ✅, but per notification: duplicates across one event |
| **7 Action / reminder foundation** | ❌ missing (foundation only needed) |
| 8 Privacy | ✅ |
| 9 Learning | ✅ (pinning deferred) |
| 10 Regression safety | ✅ |
