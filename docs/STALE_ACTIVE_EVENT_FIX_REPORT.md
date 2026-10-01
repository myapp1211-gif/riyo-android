# Stale "Happening now" events + tidying the notification shade

Riyo 0.26.0 · 2026-10-02

**Status: 🟡 FIXED AND TESTED, NOT YET ON THE PHONE.**

- 763 tests pass (9 opt-in screenshot tests skipped), lint passes with 0 errors, and the debug build succeeds.
- Real-device validation is pending "install".

## 1. Root cause

The card in question was "Food order · Arriving · Messages · 10:53 pm · 2 updates". Four causes:

1. **No cross-source completion.** Event updates were linked only within one app. The order came by SMS (Messages); "delivered" came from the food app, so it could never close the SMS event.
2. **One time limit per event type.** An unfinished food order stayed in "Happening now" for 4 hours after its last update, whatever its stage. "Arriving" from hours ago still showed. There was no notion of STALE.
3. **A finished event could be revived.** Completion closed an event, but a later weaker update ("arriving", e.g. a late SMS) started a new active event.
4. **The same stale item stayed in Attention,** because staleness wasn't applied there either.

## 2. Existing architecture (extended, not duplicated)

- **`EventThreads`:** notification → stage → one event per real thing (kind, identifiers, window). Derived from the stored notifications on every read, never stored separately.
- **`LiveEvents`:** the domain-level "Happening now" that Home, the widget and Spio consume.
- **`Ledger` (event_ledger):** the persisted history of events.
- **`AttentionPlanner`:** Attention, with the notification lifecycle from 0.22.0.
- **`RiyoNotificationListener`:** one listener, with the existing opt-in "clear filtered noise" switch.
- **`HoldProtection`:** OTP, money, security, calls, pinned.

There is **no new event table.** Events are recomputed from evidence on every read, which is why a restart can't revive anything and nothing can drift.

## 3. Event lifecycle (what changed)

- **`EventStatus` (derived):** ACTIVE / COMPLETED / CANCELLED / FAILED / STALE, separate from the stage ("last known: Arriving").
- **Terminal stays terminal.** A later non-opening update for the same event (same source or same id), within its echo window, is absorbed by the finished event and changes nothing. Echo windows: ride 15 min, meal 2 h, others the kind's window.
- **A first stage starts a new event,** so a new order after a finished one is new. First stages: "order confirmed", "driver assigned", "booked", and so on.

## 4. Identity

- **Strong identifiers** (order, AWB, PNR, booking or request id) link updates **across apps** for food, delivery, travel, stay, return, service and application. An SMS and the food app naming the same order are one event.
- **No id anywhere:** a meal-order update from another source joins the single open meal order. Meal orders are one at a time.
- **Different ids are never merged.** Two parcels from the same app stay two events (tested).

## 5. Freshness and staleness (`EventFreshness`)

Each stage has its own freshness:

| Stage | Fresh for |
|---|---|
| Food arriving | 45 min |
| Food on the way | 90 min |
| Food preparing | 3 h |
| Ride arriving | 30 min |
| Ride started | 2 h |
| Out for delivery | 12 h |
| Shipped / in transit | 3 d |
| Boarding | 3 h |
| Departed | 18 h |
| Payment processing | 3 d |
| Refund | 10 d |
| … | |

- **Past its freshness, an unfinished event is STALE.** It leaves "Happening now" and Attention, and is **never** turned into COMPLETED.
- **Explicit completion always closes at once.**
- **History keeps the truth.** Life Ledger shows "Food order · last known: Arriving · went quiet".

## 6. Notification lifecycle ≠ event lifecycle

- **A notification leaving the shade** (tapped, swiped, cleared by its app, or cleared by Riyo) never completes an event (tested for every reason).
- **Reconnect needs no special handling.** Notification presence isn't used as event truth, and staleness comes from the evidence's age, so a listener reconnect can't complete or revive an event.

## 7. Tidying the notification shade (opt-in)

The existing "Clear filtered noise from the shade" switch becomes **"Tidy the notification shade"**. It's **off by default**, and existing users keep their current choice.

`ShadeTidy.decide` (domain, pure) answers RETAIN or DISMISS:

| Rule | Result |
|---|---|
| Switch off | RETAIN, always |
| Protected (OTP, money and financial alerts, security, calls / alarms / reminders, pinned) | RETAIN |
| Still needs action (delivery problem, failed payment, document needed) | RETAIN |
| Its real-world event finished | DISMISS (that event's earlier updates still in the shade too) |
| You marked it Handled in Riyo | DISMISS (Handled ≠ event finished; only the notification goes) |
| Confident noise (Filtered, not something that needs you) | DISMISS (as before) |
| Anything else: important personal messages, unknown, uncertain | RETAIN |

- **Mechanism:** the running listener (`RiyoNotificationListener.tidy`, reached through a weak reference; Riyo never creates a listener) calls `cancelNotification`.
- **Riyo's own removals** are recorded as `CLEARED_BY_RIYO` ("Tidied from your notifications by Riyo"). They are **never** read as you handling something, never teach learning, and never change an event (tested).

## 8. Home

Home, the widget and Spio consume `LiveEvents` (domain), which now excludes completed, cancelled and stale events. Attention and Spio counts exclude stale event updates. There's no UI redesign and no logic in Compose.

## 9. Promotions

Promotion detection runs before any event stage is read. It now also catches "place your order", "order now / today / tonight", "buy now", "get yours", "unbox", "delivered by 6–9 AM", "delivered tomorrow", "delivery available" and "if you order". The reported "Dream it, unbox at sunrise! Place your order tonight, delivered right by 6–9 AM!" is no longer an event (tested).

## 10–11. Database and migration

No schema change. `ShadeReaction` gains `CLEARED_BY_RIYO` (ordinal 5) in the existing int column. Room stays at v15, and nothing is destructive.

## 12. Tests

**New tests:**

- **`StaleEventTest` (9):**
  - the exact critical test (SMS "arriving" then the app's "delivered" → one event, completed, off Home; an old "arriving" processed again changes nothing);
  - no-id meal order closing across sources;
  - missed completion → STALE, not COMPLETED, off Home and Attention, while a shipped parcel stays current;
  - promotions including the reported one;
  - multiple orders;
  - cancelled not revived;
  - a new order after a finished one;
  - notification removal by any reason (including Riyo) never completes;
  - tidy policy: off by default; OTP, security, money, important message, unknown and needs-action retained; finished, handled and noise may go.
- **`NotificationLifecycleTest.tidyingTheShadeIsOffByDefaultAndNeverChangesTheEvent`** (real Room): off → nothing; on → the finished event's keys; Riyo's removals recorded as Riyo's; the event stays COMPLETED; still absent after a restart; ✓ Handled tidies a chat but never a code.

**Existing:** `EventThreadTest`, `ActiveEventTest`, `DeliveryPromoTest` and the lifecycle, attention and Trio tests all pass.

## 13. Build

`assembleDebug` succeeds (0.26.0, versionCode 33). `lintDebug` passes, after fixing the two errors from the friend-beta audit:

- the Quick Settings tile subtitle is now guarded for Android 10+;
- the coarse-location read is annotated, since its permission is checked first.

No INTERNET permission was added.

## 14. Real-device validation

**Not performed** (no install requested). On the OPPO, check:

1. A real food order: the "arriving" update shows; once "delivered" arrives (from any source), the card leaves Happening now.
2. A food order whose "delivered" never comes: it leaves about 45 min after "arriving", and the Life Ledger shows "went quiet".
3. With "Tidy the notification shade" on, a finished order's notifications leave the shade, and a bank OTP stays.
4. Restart the phone: nothing finished comes back.

## 15. Known limitations

- **Freshness values are safety limits,** not real delivery times. A slow delivery with no further update leaves "Happening now" early, as stale, never as delivered.
- **Two meal orders at once with no ids** would be treated as one.
- **Android plays the original notification's sound before Riyo sees it.** Tidying can't silence it.
- **Riyo can only tidy while its listener is connected.**
