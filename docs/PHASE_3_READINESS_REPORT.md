# Riyo — Phase 3 Readiness Report

Build: **0.7.0 (versionCode 8)** · Room **v6** (no schema change in this step) · installed on the Oppo CPH2691 (Android 16).
APK: `app/build/outputs/apk/debug/app-debug.apk`. Audit: `docs/PHASE_3_READINESS_AUDIT.md`.

## 1. Current architecture

**Capture:** `RiyoNotificationListener`. It uses only what Android exposes and respects redaction.

**Understand:** `TextSignals`, with an English and a Hinglish lexicon.

**Categorize:** `RuleBasedClassifier`, then `SpaceResolver` (per-item choice > rule > system).

**Event per notification:** `RuleBasedEventExtractor` v3.

**Significance:** `RuleBasedPriorityEngine`. Factors, then the most specific rule (conversation > person > app+Space > app > Space), then the safety floor.

**Event across notifications (new):** `EventThreads` is derived from stored rows and has no schema.

**Attention:** `AttentionPlanner`.
- Event layer: the newest update speaks for its event.
- Then the mode layer (`ModePolicy`).
- NOW/TODAY/LATER, with the NOW flood guard.

**Explain:** `Explainer` + `Reason` codes.

**Foundations for Phase 3 (new, pure):**
- `SafeActions`
- `Reminders`
- `InterruptionPolicy`

**Learn:** a behavior table for apps, people and conversations. Space suggestions and "treat as important?" suggestions become rules only on a yes.

## 2. Existing Phase 2 capabilities
- Attention lifecycle OPEN/HANDLED/DISMISSED/EXPIRED, NOW/TODAY/LATER and the flood guard.
- Home dashboard, History, Digest, Spaces and custom Spaces, Move to Space.
- Personal learning, reason codes, safety floor, OTP lifecycle, diagnostics, validation metrics.
- Additive migrations v1→v6.

## 3. Phase 2C / 2C V2 capabilities
- Modes: Normal, Work, Focus, Sleep, Weekend.
- Rules per app, person and conversation. Groups are not low priority by default.
- Message meaning: small talk, routine notices, occasions, ride stages.
- WhatsApp A–F and Uber scenarios.
- Apps & notifications screen, suggestions, diagnostics counts.

## 4. App-level notification settings
Settings → Apps & notifications. The list is built from the apps Riyo has seen (not a fixed list), and you can search it.

The four treatments are Priority / Normal / Quiet / Ignore:
- **Priority:** anything substantive from the app is at least Important.
- **Normal:** Riyo reads each notification on its own.
- **Quiet:** routine notifications stay Low; real events still come through.
- **Ignore:** stored as the existing Mute rule.

Each app's sheet lists the people and conversations that have their own settings, with Remove. The app setting is a default: person and conversation settings win over it, and message meaning still counts inside it. Under Ignore or Quiet, the safety floor still surfaces fraud, failed payments and security alerts. There is no Ignored lifecycle state.

## 5. People
- Person rules are per app and win over app defaults.
- A prioritized person is surfaced even for "hi"; promotions from them are not.
- A normal sender is judged by the message itself.
- Ignoring that exact sender is the only way to opt out of the safety floor (unchanged).

## 6. Conversations
- The conversation is derived from MessagingStyle: the group title plus the group flag. Nothing extra is stored.
- A work-sounding group name ("Sales Team") gets a +10.
- A prioritized conversation still keeps "Good morning" at Normal.
- Conversation rules win over person rules and app rules.

## 7. Message intelligence
- The same app and group give different levels depending on the message.
- English and Hinglish lexicon: "kal", "aaj", "N baje", "shift ho gayi", "jaldi", "zaroori", "bhej do", "call karo".
- "Abhi" and "AJ" are deliberately **not** read as time, because they are common names.
- Hidden content is never interpreted.

## 8. Event intelligence (new, Gate 5)
Each notification's **stage** is read from its own text:

| Kind | Stages |
|---|---|
| Ride | booked → driver assigned → arriving → completed |
| Delivery | placed → shipped → out for delivery → delivered |
| Trip | booked / changed / check-in / gate change / delayed / boarding / cancelled |
| Payment | failed → reversed / refunded |
| Meeting | scheduled / changed / cancelled |

Notifications are **linked** into one `EventThread` when all of these hold:
- same app;
- same kind;
- a compatible identifier: order number, PNR or flight number, transaction ref or amount, or conversation / calendar title (IDs must contain a digit, so words are never read as IDs);
- within a window for that kind (3 hours for rides up to 10 days for payments).

A terminal stage closes the thread. When two open threads could both match, nothing is merged.

## 9. Event grouping
- In Attention, the newest update represents the event. Older updates are *superseded*: they leave Attention and stay in History. This is a derived treatment, not a lifecycle state.
- Pinned and safety-critical items are **never** superseded. A failed payment stays visible after "refund credited"; you decide.
- The Home card reads "Ride · Driver arriving · 2 earlier updates".
- The detail screen shows the event's timeline (stages and times only).
- Space cards and the Digest count the event once.

## 10. Attention architecture
The order is: lifecycle → event layer (superseded updates out) → mode layer → buckets → NOW flood guard (3; safety exempt). No new lifecycle states.

## 11. Context / modes
Unchanged from 2C and 2C V2. Modes apply after priority and never reclassify:
- a work group follows the Work setting, other groups follow Social;
- safety always comes through;
- Sleep keeps only protected and time-sensitive items;
- no DND control.

## 12. Learning
- Learned from: opens, swipes, 👍/👎, ✓ and Move to Space, for apps, people and conversations.
- Suggestions come after 3 or more ✓/👍. Yes creates a rule marked as learned; No is remembered.
- Explicit rules always beat learning.
- *Gap (deferred):* pinning doesn't feed learning yet.

## 13. Reminder foundation (new)
- `ReminderRequest` holds the item, its event thread (so a newer update keeps the reminder), the time and when it was made.
- `Reminders.suggestTime`:
  - an hour before a timed deadline ("due at 5 PM" → 4 PM);
  - 9 AM for a date-only deadline;
  - none when there's no deadline or it's too late.
- A request is refused for past times and for handled or dismissed items.
- Not a lifecycle state. **Storing and firing reminders is Phase 3**: it needs a v7 table, exact alarms and POST_NOTIFICATIONS.

## 14. Riyo-generated notification foundation (new)
`InterruptionPolicy` decides *whether* Riyo may interrupt. Nothing is posted yet.

Riyo may interrupt for:
- **Safety items:** always, in every mode, past the hourly cap.
- These transitions only:
  - a driver arriving;
  - boarding or a gate change;
  - a meeting that changed and starts within 2 hours;
  - a reminder you asked for (not in Sleep).

Riyo never interrupts for:
- promotions, small talk or low-value items;
- anything already read, handled, dismissed or expired;
- superseded updates.

In Sleep and Focus, only safety items interrupt. There is at most one interruption per event stage and 3 per hour.

## 15. Action foundation (new)
- `SafeActions.actionsFor(item)`:
  - Open original, Handled and Not important are available now.
  - Remind me and Add to calendar come in Phase 3, and both need your confirmation.
- `ForbiddenAction` is the list Riyo must never do: pay, approve or decline UPI, transfer money, auto-reply, send a message, delete in another app.
- Execution is unchanged: opening the original is still the only action.

## 16. Multilingual / Hinglish readiness
- Hinglish lexicon for time, urgency, plan changes and requests. "Bhai kal client meeting 3 baje hai" is Important in a work group or a direct message.
- Every language decision lives in `TextSignals`, the single place to swap for an on-device model in Phase 3. The classifier, extractor, priority and summarizer already have interfaces.
- Not done: Devanagari script, other Indian languages, and reading "3 baje" into an exact time.

## 17. Privacy
- No INTERNET permission; the merged manifest has only an AndroidX-internal receiver permission.
- No backend, cloud AI or analytics.
- Event threads are recomputed from rows Riyo already keeps. **No new data is stored.**
- Diagnostics, `validation_report.py` and the real-DB test output are counts-only.
- Redacted and hidden content is respected. Fixtures are synthetic, with no real OTPs.

## 18. Database changes
None in this step (Room v6 from 2C V2). Everything new is derived or pure.

## 19. Migration safety
- v5→v6 and v2→v6 are tested.
- The phone's current DB (145 notifications, 14 rules, 51 learning rows) came through the migration test with before = after.
- 0.7.0 installed over 0.6.0 without a schema change.

## 20. Tests
**344 run, 0 failed, 2 skipped** (the two opt-in real-DB tests, both run separately against the phone's DB and passing).

New in this step (29):
- `EventThreadTest` (11): Uber, Amazon, flight, payment; separate orders; ambiguity; pinned; unrecognised items; single counts in Spaces and Digest.
- `HinglishTest` (4)
- `FoundationsTest` (13): reminders, actions, forbidden actions, interruption rules.
- `RealDeviceEventsTest` (1, opt-in)

All earlier tests pass unchanged.

## 21. Real-device validation (what was actually done)
**Done**
- Installed 0.7.0 (and 0.6.0 before it) over the previous version.
- The migration test passed against the pulled phone DB (145/14/51).
- The event layer ran over a copy of the real DB and printed counts:
  - 145 notifications, **0 with a recognisable event stage**, 0 threads, 0 superseded;
  - Attention was unchanged (nothing open at the time of the snapshot).
- The earlier 2C V2 re-read found 4 small-talk messages and 1 routine notice; items affected by your own app Priority rules behaved as designed; Work mode had been used on the device.

**Not done**
- No WhatsApp group, Uber/ride, Amazon delivery, flight or meeting-change notifications have reached the phone yet. Event grouping and conversation rules are therefore proven by tests only.
- The new UI (Home filters, "N earlier updates", Updates timeline, Apps & notifications, detail actions) was **not walked through on the phone**. You were using it, so I didn't tap anything.
- I didn't post synthetic test notifications with `adb`: they would be stored in your real Riyo data.

## 22. Known limitations
- Grouping deliveries without an order number is heuristic. With two open orders it doesn't merge; with one, it assumes it's that one.
- Rides are one per app at a time.
- A refund is linked to its failure only by the same app plus the same amount or reference.
- Stage words are English plus a small Hinglish lexicon.
- The `TextSignals` extractor runs again on each plan (fine at about 150 rows).
- Pinning doesn't feed learning.
- Android limits:
  - Riyo sees a notification only after it's posted, and cannot silence it.
  - Sender and group information depend on the app using MessagingStyle.
  - Redacted content stays unknown.
  - No access to other apps' data; no replying, paying or approving.

## 23. What remains for Phase 3
1. Persist and fire reminders: v7 table, exact alarms, POST_NOTIFICATIONS, Riyo's own channel gated by `InterruptionPolicy`.
2. Riyo's own notifications for the allowed transitions.
3. Add-to-calendar as a user-confirmed action.
4. Optionally a persistent event ledger, if threads need to outlive retention.
5. An on-device model behind `TextSignals` (Devanagari, more languages).
6. Pinning as a learning signal.

## 24. Recommendation

**READY FOR PHASE 3** (architecture gates met), with one condition to clear in Phase 3's first week, not a blocker for starting it.

| Gate | Status |
|---|---|
| 1 App control | ✅ |
| 2 People | ✅ |
| 3 Conversations | ✅ (tests only; no group chats on the phone yet) |
| 4 Message intelligence | ✅ English + Hinglish lexicon |
| 5 Event intelligence | ✅ event threads and stages, grouping in Attention (tests only on events; none present in the real data yet) |
| 6 Attention | ✅ one attention object per event, flood guard intact |
| 7 Action / reminder foundation | ✅ foundation (models and policy); delivery is Phase 3 |
| 8 Privacy | ✅ |
| 9 Learning | ✅ (pinning deferred) |
| 10 Regression safety | ✅ 344 / 0 failed |

**Condition:** before Phase 3 builds on the event layer, let a few real ride, delivery and WhatsApp-group notifications arrive on the phone. Then re-run `RealDeviceEventsTest -PriyoRealDb=…` and walk through Home and Detail on the device. If real apps word their stages differently, adjust the stage patterns first.
