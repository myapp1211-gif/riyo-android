# Riyo Relay — notifications live in Riyo, and Riyo tells you what matters

Status: implemented in 0.28.0 (RelayPolicy, RelayBundle, RelayPoster, the listener, Settings → Notifications). Tests: RelayPolicyTest, RelayRepositoryTest. This document is the contract. Code must follow it case by case, and tests are named after its cases.

## 0. The one-line idea

Notifications leave the phone's shade and wait in Riyo. Riyo then tells you, once and well:

- what deserves you, **at once**;
- everything else, **bundled**: one line per app, not one per message;
- the rest of the day, **in a summary** at the times you chose.

Reading in the app clears it from Riyo too.

## 1. Invariants (must never break)

1. **Never lose a notification.** Riyo removes an original only if Riyo's own notification for it is already posted, or provably will be (rule R2). If Riyo can't notify you, the original stays.
2. **Safety is never relayed.**
   - Calls (incoming, ongoing, missed) stay unless you opt in, and even then only *missed* calls.
   - Codes, money, security alerts, alarms and timers, ongoing and foreground notifications, media, navigation, and anything you pinned all stay.
   - This is the existing `HoldProtection` floor, plus calls.
3. **No double ping.**
   - If the app already played its sound, Riyo's notification is silent.
   - If the app is silent, Riyo decides whether to alert.
4. **Riyo never nags or asks you to open it.**
   - No "open Riyo" and no engagement pings.
   - Reminders only about things that arrived and that you haven't seen.
5. **The lifecycles stay separate.**
   - A notification leaving the shade, by Riyo or anyone, never completes an event and never counts as you handling it.
   - Seeing it in the app is a separate, inferred signal.
6. **The existing algorithm stays intact:**
   - classification → priority → attention → event threads → lifecycles → Home, Spio, Srio and Lio.
   - The relay sits after ingestion and changes only *where the notification is shown*, never *how Riyo ranks it*.
7. **Off by default, one switch, reversible.** Turning it off stops relaying. Originals already removed can't be put back (Android doesn't allow re-posting another app's notification), so the switch says this before it turns on.

## 2. Who is relayed — the decision for one arriving notification

Inputs:

- `n`, the stored notification (level, event, conversation, sender, isGroup, pinned);
- the Android category;
- the settings: `relayAll`, `riyoOnlyApps`, `relayMissedCalls`, the current mode;
- Riyo's notification permission and channel state;
- whether the listener is connected;
- the app's loudness (did the original ping?);
- the priority people and chats (Prioritize rules).

```
KEEP_ON_PHONE when ANY of:
  R0  relay is off for this app            (not relayAll and app not in riyoOnlyApps)
  R1  protected                            (HoldProtection: code, money, security, alarm, reminder, pinned)
  R1c a call: incoming or ongoing          (category CALL / ongoing). Always, no switch changes this
  R1m a missed call and relayMissedCalls is off
  R2  Riyo can't notify you                (no POST_NOTIFICATIONS, or Riyo's relay channels blocked)
  R3  not a real notification              (group summary, ongoing, foreground service, media, progress:
                                            the listener already skips these; a summary is cleared
                                            only as an orphan, see 0.27.3)
  R4  Riyo itself or demo data
  R5  another message still showing under the same Android notification is protected (a code in the same chat):
      cancelling would take it too
already in Riyo (relayed, seen or tidied before) and the app re-posts it → QUIET: taken away again, no ping
otherwise RELAY, as one of:
  ALERT   the person or chat is a priority (Prioritize rule), OR the item is in Now
          (CRITICAL; an IMPORTANT direct message; a live event in motion; a reach-out ask, a group
          mention of you or a persistent thread from a KNOWN sender, DIO V1 DD-1..DD-3)
  BUNDLE  everything else that isn't noise (group chats, routine updates, other messages)
  QUIET   noise and promotions: no Riyo notification at all; they wait in Riyo (held quietly) and in
          the evening summary
  An ALERT for something that arrived more than 15 minutes ago (found on reconnect, or an app you just sent
  to Riyo) is a BUNDLE: old things never ping. Codes are also caught by a text check, in case the extractor missed one.
```

The order matters: safety (R1, R1c) is decided before anything learned or chosen.

## 3. What Riyo posts

Riyo uses three channels, each of which you can change in Android:

| Channel | Importance | Used for |
|---|---|---|
| `relay_priority` | HIGH (sound, pop-up) | ALERT items: one notification per person or chat |
| `relay_bundle` | LOW (no sound, in the shade) | one notification **per app**: "WhatsApp · 10 messages from 6 chats" |
| `summary` | LOW | the evening and calm summaries (existing) |

**Sound** (no double ping): an ALERT is posted with sound only if the original was silent (`AppLoudness = false`). Otherwise it's posted silent (`setOnlyAlertOnce`, silent), because the phone already rang once.

**Bundle content.** Per app, from the relayed items still waiting:

- title: the app name;
- text: "Asha, Ravi and 4 others · 10 messages", or "3 updates";
- up to 5 lines (sender · count);
- the lock screen shows only "WhatsApp · 10 messages" (`VISIBILITY_PRIVATE` with a public version).

It's updated in place (same id, silent). It never stacks a second bundle for the same app.

**Tapping:**

- an ALERT opens the original conversation through the app's own `PendingIntent` (cached before the original was cancelled), falling back to the app, then to Riyo's thread;
- a bundle opens Riyo's list for that app;
- the summary opens Home.

## 4. Order of operations on arrival (crash safety)

1. Ingest as today: store, classify, rank, thread, event lifecycle. **Unchanged.**
2. Decide (§2). If KEEP_ON_PHONE, stop: nothing else changes.
3. Post or refresh Riyo's notification **first** (ALERT or BUNDLE). QUIET posts nothing.
4. **Only if step 3 succeeded** (or the decision was QUIET), cancel the original and record it as `CLEARED_BY_RIYO`.
5. Sweep orphaned group summaries for that app (0.27.3).

If Riyo is killed between 3 and 4, the original is still in the shade: a duplicate, never a loss. On reconnect, step 4 runs again for items Riyo already relayed.

## 5. Seen, read and cleared

An item is **seen** (and leaves Riyo's notifications and Attention, as inferred HANDLED) when any of:

- **S1** you open it in Riyo (detail or thread): it leaves Riyo's notifications; it stays in Attention until handled, like any item;
- **S1b** you tap Riyo's alert and go to the chat: that chat's waiting items are recorded as opened from your notifications (inferred HANDLED);
- **S2** you open its app for at least 3 s after it arrived (`SeenInApp`, needs usage access). While the screen is on and something relayed waits, Riyo checks every 90 s, so it clears within about a minute and a half of leaving the app;
- **S3** you mark it Handled or Not important;
- **S4** the app clears it, and the original was still in the shade (`CLEARED_BY_APP`; only for items not relayed).

After any of these, Riyo **refreshes the bundle** for that app. If nothing is left, it cancels the bundle. A seen ALERT is cancelled.

Exceptions:

- A **code** expires after 10 minutes (as today) and was never relayed anyway.
- **Something that outlives its notification** (a bill, a request, a security alert) stays in Attention even when seen (existing `SourceRemoval.outlivesSource`).

## 6. Reminding without nagging

- **Unseen ALERT.** No repeats. One ping is the deal: it stays in the shade until seen.
- **Unseen bundle.** No pings. It stays quietly in the shade.
- **Evening summary.** At your chosen time (default 9 PM when the relay is on, unless you already chose times). Counts only (it can show on the lock screen), never names or text.
  - It's suggested once, and on by default with the relay.
  - It's skipped if nothing is waiting.
- **Calm summary** (existing, optional): the same at your chosen hours.
- **Never** "open Riyo", streaks, or engagement reminders.

## 7. Rate limits and modes

- **ALERT budget.** At most 1 alert per person or chat per 5 minutes (later messages update the same notification silently). At most 12 alerts an hour overall; past that, ALERTs become BUNDLE until the hour passes. Safety items are never relayed, so they never count against the budget.
- **Focus.** Only priority people and CRITICAL items ALERT; everything else BUNDLEs.
- **Sleep and Wind down.** Only CRITICAL ALERTs; priority people BUNDLE silently. The morning summary says what came in overnight.
- **Do Not Disturb on the phone.** Android silences Riyo's alerts like any app's. That's respected and not bypassed.

## 8. Priority people and chats

- **First run** (after notification access). Riyo shows people and chats from the notifications it has seen, busiest and most-answered first. Up to 20 are suggested; you tick any number.
  - With contacts access, it marks saved contacts.
  - Riyo **doesn't read the call log** (a restricted permission it doesn't need).
- **Each tick** creates the existing `PRIORITIZE` rule (SENDER for a person, CONVERSATION for a group). There's no second list: the rules are the list.
- **Edit any time** in Settings → Notifications → Priority people.
- **Learning** reuses `BehaviorEntity` per person or chat (posted, opened, dismissed, handled):
  - If you open a person or chat quickly almost every time (relevance ≥ 0.72 with enough evidence, last 14 days), or act on them repeatedly (✓ or 👍 at least 3 times), Riyo **offers** "Always let them through?" (`Noticing` / `PriorityLearning`, asked once). See `RIYO_ALGORITHM.md` §15.
  - If you rarely open an app (≥ 6 in 14 days, relevance ≤ 0.22), Riyo offers "Hold them quietly?" (Quiet rule; real events still come through).
  - It **never** changes priorities by itself.
- **Groups are BUNDLE by default.** A group ALERTs only if prioritised, or if a KNOWN participant mentioned you ("mentioned you", "@you", or @ + your full profile name) and the current mode surfaces the group (DIO V1 DD-2, DD-3). Until 2026-10-08 this document claimed a plain @mention alert; the code had no such branch, and the drift is corrected here.

## 9. Worst cases and what happens

| Case | Behaviour |
|---|---|
| Riyo's notification permission revoked | R2 → KEEP_ON_PHONE for everything. Settings shows "Relay paused: Riyo can't notify you". |
| You block Riyo's relay channel in Android | Same: R2 (channel importance NONE) → keep on phone. |
| Listener disconnected or killed | Riyo sees nothing, so nothing is removed: the phone behaves normally. On reconnect, items are relayed per §4. |
| Riyo crashes mid-relay | Duplicate, never a loss (§4). |
| App re-posts the same notification (update) | Ingest dedupes as today; the bundle refreshes silently; no new ALERT within 5 min for that chat. |
| 200 messages in a busy group | One bundle line "Family group · 200 messages", silent. |
| A priority person writes 30 times | One ALERT, updated silently; no 30 pings. |
| Usage access off | S2 can't work: Riyo says so. Items clear via S1 and S3, and the evening summary still shows them. Relay still allowed. |
| Original notification has inline reply | Lost on the phone shade. Tapping Riyo's ALERT opens the chat in the app. Documented. |
| Original PendingIntent is cancelled by the app | Open the app's launch screen; else Riyo's thread. |
| You turn the relay off | Stops at once. Riyo's bundles stay until seen; removed originals can't come back (stated up front). |
| You uninstall Riyo | Riyo's notifications disappear with it. Removed originals are already gone; the warning on enabling says so. |
| Riyo and the app both silent | The ALERT plays Riyo's sound (the only sound you get). |
| An incoming WhatsApp call | Category CALL → never relayed (R1c), always on the phone. |
| A missed call | Kept unless "Relay missed calls" is on; then it's an ALERT for priority people, a BUNDLE otherwise. |
| An OTP inside a WhatsApp message | Protected (R1); stays on the phone. |
| Demo data | Never relayed (R4). |
| Two apps for one person (WhatsApp + SMS) | Separate ALERTs per app (Android can't tell they're the same person reliably); the 5-minute limit applies per chat. |
| Thousands per day | The relay is O(1) per notification; bundles are rebuilt only for the one app that changed. |

## 10. What stays exactly as before

- The classifier, PriorityEngine, rules, learning, AttentionPlanner, event threads and lifecycles, Home, Spio, Srio, Lio and Trio.
- "Let Riyo clear your notification shade" (opt-in tidying of what's dealt with) still works on its own. The relay is the stronger, separate switch.
- "Straight to Riyo" per app becomes "relay this app". `relayAll` relays every app that isn't excluded.

## 11. Android reality

- **Riyo can't stop the original's first sound or pop-up.** It arrives before Riyo sees it. The app's own notification settings (Silent), which Riyo opens in one tap, do that.
- **Riyo can't re-post another app's notification.** Its relays are its own notifications.
- **Riyo can't know which chat you read** inside an app. S2 marks that app's waiting messages seen.
- **Riyo can't read the call log** without a restricted permission, and doesn't.
