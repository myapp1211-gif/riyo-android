# Notification lifecycle fix — report

Riyo 0.22.0 · commit `f097cce` (code) · 2026-10-01

**Final status: 🟡 FIXED WITH ANDROID LIMITATIONS.** The code is fixed, and the unit, Robolectric and Room tests pass. Real-device validation (§11) is pending because nothing has been installed yet; installs happen only when the owner says "install". The Android limitations are in §12.

> RECEIVED ≠ STILL NEEDS ATTENTION. Riyo never claims a message was *read*. Android doesn't tell an app that.

## 1. Root cause

- **App-cleared notifications were ignored.** `RiyoNotificationListener.onNotificationRemoved` acted on only two reasons, `REASON_CLICK` and `REASON_CANCEL`. Everything else returned early, including:
  - `REASON_APP_CANCEL`: what WhatsApp, Telegram and SMS apps send after you open the chat in the app;
  - "Clear all";
  - bundle dismissals;
  - another listener clearing it (for example a watch).
- **Even a tap or a swipe changed nothing.** It only set `removedFromShade` / `shadeReaction` for learning. The item's attention state stayed `OPEN`, so Home kept the "Mom · 2 new messages" thread until the 48-hour expiry.
- **Re-posts could come back.** Re-posts were deduplicated only against the latest row with the same key. A re-posted older message created a fresh row, and that row was open again.

## 2. Existing lifecycle (before)

- **Pipeline:** `NotificationListenerService` → `RawNotification` → `IngestPolicy` → `TextSignals` → classifier → area → `EventExtractor` → `PriorityEngine` → stored row → `AttentionPlanner` (Home NOW/TODAY/LATER, threads, flood guard) → History / Digest.
- **States:**
  - `OPEN`, `HANDLED` and `DISMISSED` are stored, and each one is the user's own decision.
  - `EXPIRED` is derived from the clock (48 hours; OTP 10 minutes; a deadline plus one day).
- **Grouping:** `ThreadResolver` already folds one chat into one attention thread on Home. ✓ on a thread resolves every member.

## 3. Changes

| Where | Change |
|---|---|
| `SourceRemoval.observe(reason)` (domain, Android-free) | Maps every removal reason. CLICK → `OPENED`. CANCEL → `DISMISSED`. CANCEL_ALL and GROUP_SUMMARY_CANCELED → `CLEARED_IN_BULK`. APP_CANCEL(_ALL) and LISTENER_CANCEL(_ALL) → `CLEARED_BY_APP`. SNOOZED, TIMEOUT, uninstall, ban, profile-off and error → **ignored** (they say nothing about the user, and Riyo's own holds come back). |
| `ShadeReaction` | Two values appended: `CLEARED_BY_APP` and `CLEARED_IN_BULK`. They're stored by ordinal in the existing column, so **no schema change and no migration**. |
| `AttentionLifecycle.effectiveState` | An `OPEN` item whose source notification left the shade (before its own window ran out) is **`HANDLED`, inferred**. It's derived, never stored, and needs no background job. |
| `AttentionLifecycle.basis(n)` | `CONFIRMED` (your ✓ or "Not important", stored), `INFERRED` (from Android's evidence), `TIME` (expired) or `NONE`. This keeps the internal model truthful. |
| `SourceRemoval.outlivesSource(n)` | Items that **stay** after their notification goes: pinned, OTP, safety-critical, and actionable or dated events (§7). |
| `NotificationRepository.recordSourceRemoved` | Marks every row of that key still in the shade. Only a per-item tap or swipe teaches learning, and it counts once. |
| Dedupe | Matches key + content hash + the chat message's own timestamp (`messageAt` from MessagingStyle) within 6 hours. A re-post never re-opens a cleared item. If an app cancels and re-posts the same notification within 10 seconds (a re-alert), that "never left". |
| `ReminderAlerts.fire` | No Riyo reminder for an item whose source was already dealt with. |
| History label | Says exactly what Android reported: "Cleared in WhatsApp", "Opened from your notifications", "Swiped away" or "Cleared with your other notifications". It never says "read". |

The contract's four states are kept. `HANDLED` = "the user dealt with it", and its basis says whether you confirmed it or Riyo inferred it. Three existing guard tests pin that set, and they still pass.

## 4. Identity and reconciliation

- **Identity:**
  - The Android notification key (`sbnKey`), which already includes package, id, tag and user.
  - The package.
  - The conversation (title, sender, group flag) via `ThreadResolver`.
  - The content hash plus the message's own time.
  - It never relies on text alone.
- **Removal:** every row with that key that is still in the shade.
  - A chat's earlier messages share its key, so the whole conversation clears together.
  - Rows that were already removed keep their original evidence and time.

## 5. Grouping

- One chat is one attention thread on Home, as before. Three updates from Mom are three History rows and one Home card.
- When WhatsApp clears the conversation, all three rows become inferred `HANDLED`, and the card leaves Home quietly. No "Message handled" card replaces it.

## 6. Handled vs dismissed

- **Inferred `HANDLED`:** every source removal (tap, app-clear, swipe, clear-all). The contract reserves `DISMISSED` for "you said it's not important", so a swipe is not a judgement.
- **Where it shows:** under History's *Handled* filter, labelled with what Android reported.
- **Learning:** only a tap (`opened`) or a single swipe (`dismissed`) teaches, as before. An app-clear or bulk clear teaches nothing.

## 7. Actionable events (`outlivesSource`)

The notification can be dealt with while the thing it describes is not. These keep their own lifecycle:

- **Pinned** ("Keep in Attention"): your decision wins.
- **OTP:** the 10-minute expiry, unchanged.
- **Safety-critical:** suspicious transaction, failed payment, security or login alert. The NOW floor is unchanged.
- **Actionable events:**
  - payment request;
  - bill, card, EMI or auto-debit due;
  - travel change, meeting change, appointment;
  - work request;
  - anything with a due date.

## 8. Permission impact

None. There's no new permission and no prompt. Usage Access is not used for this: the removal reason is the evidence. The test `t13_noNewPermission` pins the manifest.

## 9. Privacy impact

- No new content is stored. The only new data is an int reason (in an existing column) and the MessagingStyle message timestamp, which is folded into the existing hash.
- There's no INTERNET permission, and masking is unchanged.

## 10. Tests

All 726 pass, with 7 opt-in tests skipped. The new ones:

**`NotificationLifecycleTest`** (Robolectric, real Room, a file database for restart): 12 tests.

| Spec item | Covered |
|---|---|
| 1, 2, 3 | Posted, updated and grouped |
| 4, 5, 6 | Removed → off Home, kept in History, labelled "Cleared in WhatsApp", stored state still `OPEN`, basis `INFERRED` |
| 7 | Re-post doesn't return; churn within 10 s stays open; a genuinely new message shows again |
| 8 | App opened, notification still there → not handled, basis `NONE` |
| — | Snoozed and timeout reasons change nothing |
| — | Only a tap or swipe teaches, and only once |
| 12 | Works without Usage access |
| 13 | No new permission |
| 14 | No reminder or summary afterwards |
| 15, 16 | Still cleared after restart and database reload |

**`SourceLifecycleTest`** (domain): 6 tests.

- Ordinary items clear for every reason.
- **Actionable items stay open:** meeting moved, bill due, payment request, flight cancelled.
- **OTP expiry unchanged.**
- **Safety items stay in NOW.**
- **Your ✓ stays `CONFIRMED`.**
- **Expired before clearing stays `EXPIRED`.**

## 11. Real-device validation

**Pending.** It needs "install". Steps on the OPPO CPH2691:

| Test | What to do | Expected result |
|---|---|---|
| A | Send a WhatsApp message, read it in WhatsApp, then return to Riyo | Gone from Home. History shows "Cleared in WhatsApp". |
| B | Send three messages in one chat | One Home card; it leaves once the chat is opened |
| C | Swipe the notification away without opening it | Leaves Home; History shows "Swiped away" |
| D | Post a "Meeting moved to 3 PM" style notification, then swipe it | Stays in Home |
| E | Trigger a re-post (WhatsApp Web, or an app restart) | No duplicate card |

## 12. Known Android limitations

- **Removals while Riyo wasn't listening are lost.** This includes the listener being killed by OEM battery rules (ColorOS, MIUI) and a reboot, which clears all notifications. Riyo doesn't guess afterwards: those items stay until their normal expiry or your ✓. (The friend-beta audit's battery item Y5 matters here.)
- **Reading in the app doesn't always clear the notification.** Some apps leave it in the shade; then Riyo leaves the item open (Test 8 behaviour).
- **Android doesn't say "read".** Riyo says only what was observed.
- **Some apps reuse one key for unrelated notifications.** Removing it clears all of that key's open rows, which is the same reach Android's own shade has.
