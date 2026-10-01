# Notification lifecycle audit

Riyo 0.22.0 · 2026-10-01

This is the audit view of the same work. Implementation detail and test tables are in `NOTIFICATION_LIFECYCLE_FIX_REPORT.md`.

**Final status: 🟡 IMPROVED — ANDROID LIMITATIONS REMAIN.** Real-device validation is pending until "install".

## 1. Current behaviour (before 0.22.0)

You read Mom's messages in WhatsApp, and WhatsApp clears its notification. Riyo ignored that removal (`REASON_APP_CANCEL`), so "Mom · 2 new messages" stayed on Home for up to 48 hours. A tap or swipe in the shade was recorded for learning only, and it didn't resolve the item either.

## 2. Lifecycle architecture

`RiyoNotificationListener` (posted, removed, connected) → `NotificationRepository.ingest`, which runs the privacy gate, dedupe and processing, then stores the row → `AttentionLifecycle` (state) → `AttentionPlanner` (Home buckets, threads, flood guard) → History, Digest and the widget.

## 3. Mapping source → attention

- **Identity:** the Android key, plus package, conversation, content hash and the message's own time.
- **Removal:** the key → every row of it still in the shade.
- **Display:** `ThreadResolver` groups rows into one attention thread on Home.

## 4. Handled / dismissed / expired

| State | Meaning | How it's set |
|---|---|---|
| `OPEN` | Not resolved yet | Default |
| `HANDLED` | You dealt with it | **Confirmed:** your ✓, stored. **Inferred:** the source left the shade, derived. |
| `DISMISSED` | You said it's not important | Stored |
| `EXPIRED` | Its useful time passed | Derived from the clock |

No fifth state was added (contract §12–13). `AttentionLifecycle.basis()` keeps confirmed, inferred and time apart.

## 5. Android limitations

There's no "read" signal. The removal reason is the evidence:

- **Removals while the listener is down are lost**, for example after an OEM kill or a reboot.
- **Some apps don't clear their notification** when you read the chat.

## 6. Changes made

See the fix report, §3.

## 7. Deduplication

- **Same item:** same key, same content and same message time within 6 hours. A cleared item stays cleared.
- **Re-alert:** cancel and re-post within 10 seconds counts as still open.
- **New message:** a genuinely new message is new activity.

## 8. Grouping

App + conversation + key. One chat is one Home card, and it clears as one.

## 9. Actionable events

These outlive their notification:

- pinned items;
- OTP (its own 10-minute expiry);
- safety items (suspicious, failed payment, security alert);
- payment request, dues, travel or meeting change, appointment, work request;
- anything dated.

## 10. Privacy

There is no new content storage, no new permission and no internet.

## 11. Tests

`NotificationLifecycleTest` (12) and `SourceLifecycleTest` (6) are new. Including them, all 726 tests pass.

| Spec test | Covered by |
|---|---|
| 13: Usage Access as supporting evidence | Not needed. The removal reason is stronger evidence than "the app was opened", so Usage access is deliberately unused, and there's no new dependency on it (test t12). |
| 14: no permission | t13 |
| 15: no repeated Riyo notification | t14 |

## 12. Real-device validation

Pending. Steps A–E are in the fix report, §11.

## 13. Known limitations

See the fix report, §12. The most important one: on phones that kill background apps, missed removals leave items open until their expiry. The battery step in Riyo access helps with this.
