# Active Event Intelligence — report

Riyo 0.23.0 · 2026-10-01

**Final status: 🟡 COMPLETE WITH LIMITATIONS.** Everything is unit, Robolectric and Room tested (740 tests pass). Real-device validation with real orders, rides and trips is pending (§15).

> Home = the current world. History = what happened. A notification is a signal; the event is the thing.

## 1. Existing architecture (before)

Riyo already had an event layer, derived from stored notifications and recomputed on read (no schema):

- **`EventThreads`** reads a *stage* from each notification's text, then links notifications into one thread by kind, app, a shared identifier (order id, PNR, flight number, reference) and a time window. A terminal stage closes the thread.
- **`LiveEvents`** — Home's "Happening now" strip.
- **`AttentionPlanner`** folds older updates away (`isSuperseded`).

**Gaps:**

- **Completed events stayed:** "Delivered" stayed on Home for 45 minutes, and the completing notification stayed in Attention.
- **Few kinds:** only ride, delivery, travel, payment, meeting and transaction.
- **No shared state model,** and no "problem after completion".

## 2. Event model

| Concept | Where |
|---|---|
| Notification (signal) | the stored row, unchanged |
| Attention | `AttentionPlanner`, unchanged lifecycle |
| Active event | `EventThread` (kind, identifiers, items, stages) shown in `LiveEvents` |
| History | every row, always |

Nothing new is stored. Events are derived, so they can never drift from History, and they survive restarts because the rows do.

## 3. Identity

The strongest identifier available is used, never the text alone:

- order / AWB / tracking id, booking / request / case / application / return id, PNR, flight number, transaction ref + amount;
- otherwise the same app + kind within the kind's window. Rides and food orders are one at a time per app.

The transaction kind is the only one linked across apps (same amount and direction within 30 minutes). Re-posts don't duplicate: the existing notification dedupe and thread linking handle them.

## 4. State machine (`EventPhase`)

The phases are:

CREATED · CONFIRMED · SCHEDULED · PENDING · PROCESSING · IN_PROGRESS · PREPARING · SHIPPED · IN_TRANSIT · OUT_FOR_DELIVERY · ARRIVING · BOARDING · DEPARTED · ACTIVE · DELAYED · ACTION_REQUIRED · COMPLETED · CANCELLED · FAILED · EXPIRED.

- **Each stage maps to one phase,** and only stages the text shows are used.
- **COMPLETED / CANCELLED close the event.**
- **ACTION_REQUIRED / FAILED** keep it open and in front.

## 5. Notification lifecycle vs event lifecycle

These stay separate:

- **Clearing a notification is not completing its event.** A swiped "Flight delayed" becomes inferred-handled in Attention (0.22.0 fix), but the trip is still in "Happening now" (test `notificationClearedIsNotEventCompleted`).
- **Completing an event is not handling its notification.** The rows keep their own attention state; the finished event simply leaves Home as a *treatment* (`EventThreads.isSettled`), like `isSuperseded`. Contract §12–13: no new lifecycle state.

## 6. Attention vs event

| Message | What it is |
|---|---|
| "Mom: call me" | Attention, no event |
| "Out for delivery" | Active event |
| "Delivered" | Completed: off Home, in History |
| "Delivered to the wrong address" | **DELIVERY_PROBLEM** (ACTION_REQUIRED): stays, as an alert. Not folded into completion, and put in **NOW** for 24 hours if it needs attention. |

## 7. Supported categories

| Kind | Stages |
|---|---|
| Food order | confirmed → preparing → out for delivery → arriving → delivered; problem |
| Package delivery | placed → shipped → in transit → out for delivery → delivered; problem |
| Ride | booked → assigned → arriving → started → completed |
| Travel (flight / train / bus) | booked → check-in → boarding → departed → arrived; changed, gate, delayed, cancelled; baggage / missed-connection problem (a new event after "landed") |
| Stay | booked → checked in → checked out; cancelled |
| Payment | processing → completed (closes on the same app's "successful" with the same amount or ref); failed; reversed; refunded |
| Return / refund | requested → approved → pickup → refund processing → refunded; refund failed |
| Service / repair | requested → assigned → scheduled → technician arriving → in progress → resolved |
| Application | submitted → under review → approved; not approved; needs documents |
| Meeting / calendar | scheduled → changed → cancelled (as before) |
| Transaction | one money movement across apps (as before, never "settled": financial rules unchanged) |

**Not separate kinds:**

- **Subscriptions** stay "upcoming actions" through the existing dues logic (auto-debit or bill due → Coming up), never a long-running event.
- **Event tickets** and **security events** are not event kinds either. Security keeps its own protected rules.

Every rule is a text signal plus a context word. **No package names.** A test (`anUnknownCourierAppWorksTheSame`) uses an app that appears nowhere in the code. Promotions are dropped before any stage is read.

## 8. Home behaviour

**SHOW:**

- unresolved attention;
- active events ("Happening now");
- action-required events (NOW);
- arriving or boarding (NOW for 45 minutes).

**DON'T SHOW:**

- completed events, which leave at once from both Attention and "Happening now";
- expired or handled items;
- older updates.

**Cancellations** stay visible for 6 hours so they're not missed.

The UI is unchanged.

## 9. Spaces

Events stay in their area. Food counts with orders and deliveries; stays count with trips. There's no "Events" area.

## 10. Spio

Order, delivery and trip counts are distinct events (`distinctEvents`), so five updates about one order count as one order.

## 11. Srio

Untouched. Srio counts phone behaviour; events count real-world things. Neither reads the other.

## 12. Lio

Untouched. Completed events are not memories. Lio still uses only its own signals (payment place, quiet stretch, calendar) and asks before remembering anything. (Trio may show completed events as observed context later, labelled *observed*.)

## 13. Privacy and retention

- **"Happening now"** shows the kind, the stage and the app ("Package delivery · Out for delivery"). Never ids, amounts, addresses or text.
- **Identifiers** are read from stored rows on the fly and never stored separately.
- **Retention:** the 7-day History retention removes events with their rows.

## 14. Tests

The new `ActiveEventTest` has 13 tests:

- food: one event that leaves when delivered (8–11);
- shopping order (12–16);
- wrong address stays as an action;
- an unknown courier app works the same;
- ride (17–20);
- flight boarding / departed / landed, plus baggage as a new event (21–24);
- payment processing → completed, and failed (25–27);
- return / refund (28–30);
- service (31–34);
- OTP and security unchanged (35–36);
- notification cleared ≠ event completed;
- promotions are never events;
- re-posts don't duplicate.

`NotificationLifecycleTest.completedEventStaysGoneAfterRestart` covers spec items 5–7 with a real Room database closed and reopened.

Three older tests pinned the old "Delivered lingers 45 min" behaviour and the old path or wording; they were updated to the new rule. A navigation test's word-boundary regex, corrupted in 0.21.0 so it could never fail, was repaired.

**Result:** 740 tests, 0 failures, 7 opt-in skipped.

## 15. Real-device validation

**Pending.** It needs real orders, rides and trips on the phone. For each one, check:

1. The notification becomes one "Happening now" track.
2. Each update moves the same track.
3. Completion removes it.
4. After a restart it doesn't return.
5. A problem shows as a new item.

| Event type | Real one tried? |
|---|---|
| Food | Not yet |
| Shopping | Not yet |
| Courier | Not yet |
| Ride | Not yet |
| Travel | Not yet |
| Payment | Not yet |
| Refund | Not yet |

No sample events are shipped. The fixtures are unit-test only.

## 16. Known limitations

- **Wording varies by app and language.** The regexes cover common English (and some Hinglish elsewhere); an app with unusual wording falls back to plain attention, never a wrong event.
- **Food orders without an id** are one at a time per app. Two simultaneous orders in one app would merge.
- **An event that goes silent** leaves "Happening now" after its kind's window (for example a parcel after 3 days without an update), not by a completion signal.
- **No ticket or event-booking kind** yet.
- **"Delivered" from a rider app** with no food or order words isn't read as food.
