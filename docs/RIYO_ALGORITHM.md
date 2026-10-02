# Riyo — the entire algorithm (0.30.0)

This is the whole decision path, from a notification arriving to what you see, what Riyo sends you and what it learns. Every number here comes from the code (file names in brackets). Deeper detail lives in:

- `RIYO_RELAY_ALGORITHM.md`
- `RIYO_PERSONAL_INTELLIGENCE_ARCHITECTURE.md`
- `RIYO_PRIVACY_LEARNING_BOUNDARY.md`

§19 lists weak points for your review.

```
 Android notification
   │
 1 CAPTURE ─────────── skip: Riyo itself, ongoing, group summary, foreground service, transport/progress/service/system
 2 PRIVACY GATE ────── paused → store nothing · excluded app → count only
 3 DEDUPE ──────────── same key + same content within 6 h → same item (no new row)
 4 UNDERSTAND ──────── Space (category) · text signals · event (type, stage, due date, amount)
 5 PRIORITY ────────── base + factors → OTP cap → your rules → safety floor → level
 6 STORE + LEARN ───── row saved · counts per app / person / chat (privacy-gated, decaying)
   │
 7 RELAY (if on) ───── keep on phone / ALERT / BUNDLE / QUIET → post Riyo's notification first, then remove original
 8 SHADE TIDY (if on)─ remove originals Riyo is done with
 9 HOLDS (if on) ───── experiment holds, Flow Guard
   │
   ▼  (everything below is recomputed on read, never stored)
10 LIFECYCLES ──────── attention state (open / handled / dismissed / expired / inferred) · event status (active / completed / stale…)
11 MODE LAYER ──────── surface / defer / quiet / bring forward
12 ATTENTION PLAN ──── NOW / TODAY / LATER + NOW flood guard (3)
13 HOME ────────────── Horizon (pulse, Now · Next · Later, kept), layers, glimpses, one observation
14 CENTRE ──────────── what Riyo moved and you haven't seen, today, search
15 LEARNING ────────── suggestions (asked once), habits, decay; never changes anything without your yes
```

---

## 1. Capture (`RiyoNotificationListener.shouldCapture`)

A notification is read only if **all** of these hold:

- it is not from Riyo itself;
- it is not ongoing (music, calls in progress, downloads);
- it is not a group summary ("3 new messages");
- it is not a foreground service;
- its category is not transport, progress, service or system;
- it has a title or a text.

**For chat apps** (MessagingStyle), Riyo reads:

- the **last message** and its real sender;
- whether it is a group, and the group's name;
- the message's own time.

**What Android allows a listener to do:**

- read new notifications;
- read the ones still in the shade when Riyo connects (backfill);
- learn why one left the shade (tapped, swiped, cleared by its app);
- remove notifications;
- snooze notifications.

**What Android does not allow:**

- stopping the original's first sound or pop-up;
- re-posting another app's notification;
- reading ones dismissed before Riyo had access.

## 2. Privacy gate (`IngestPolicy`)

The first match wins:

1. **Riyo's own package:** skip.
2. **Processing paused:** store nothing and count nothing.
3. **App excluded by your rule:** count it, without its name, and store nothing.
4. **Otherwise:** store.

## 3. Dedupe (`NotificationRepository.ingestLocked`)

- **Same item.** The same Android key with the same content (the content hash includes a chat message's own time) within **6 h** is the same item: no new row.
- **Churn.** If an app took a notification down and put it straight back within **10 s**, Riyo treats it as never having left the shade.

## 4. Understand (`NotificationProcessor`)

1. **Space (category).**
   - Riyo's classifier proposes one of: Finance, Work, Personal, Calendar, Travel & Delivery, News, Shopping, Social, Entertainment, Other.
   - Your Space rules and moves win over the classifier.
   - Custom Spaces are supported.
2. **Text signals.**
   - promotional;
   - security alert;
   - urgent;
   - debit or credit, with the amount;
   - bill or due;
   - deadline soon;
   - plan change;
   - delivery update;
   - ride stage;
   - work request;
   - small talk;
   - routine info;
   - OTP;
   - content hidden.
3. **Event** (`EventExtractor`, `EventThreads`).
   - **Type:** OTP, payment, UPI request, failed payment, suspicious, autopay, bill, delivery, ride, travel, meeting, message…
   - **Fields:** stage, due date, amount and identifiers, read from the notification's own text.
   - **Conservative:** when unsure, it is "just a notification".

## 5. Priority (`PriorityEngine`)

**Base score by Space:**

| Space | Base |
|---|---|
| Calendar | 42 |
| Finance | 40 |
| Personal | 38 |
| Work | 35 |
| Travel & Delivery | 32 |
| Other | 25 |
| News | 22 |
| Social | 20 |
| Shopping | 18 |
| Entertainment | 12 |

**Factors** (additive, each one explained on the item):

| Factor | Points |
|---|---|
| Security or account alert | +40 |
| Urgent wording (not a promotion) | +15 |
| Money left your account | +28 (+12 if ≥ ₹10,000) |
| Money received | +10 |
| Bill or payment due | +18 |
| UPI request | +22 |
| Payment failed | +15 |
| Autopay | +8 |
| Overdue | +15 |
| Due within 3 days | +12 |
| Time-sensitive (today / tomorrow / expiring) | +12 |
| Plans changed | +30 (travel, calendar, work, occasions) or +10 |
| Delivery or ride update | +15 |
| Ride stage | booked +10 · assigned +15 · arriving +20 · started +5 · completed +8 |
| Someone needs something from you at work | +15 |
| Direct message from a person | +12 |
| Work conversation | +10 |
| Group chat | −8 |
| Promotional | −25 |
| Social activity (likes, follows) | −12 |
| Burst | ≥ 10 from the app in the last hour −12 · ≥ 5 −6 |
| Late night (11 PM–6 AM), low-value Spaces | −5 |
| Work Space | in work hours (Mon–Fri 9–18) +5 · routine work outside them −5 |
| Same wording repeated and never acted on | −10 |
| From a saved contact (contacts setting on) | +8 |
| Learned: app, person, group (each) | −15 … +15 |

**Learned adjustment** = (positive − negative) / total × 15 × min(1, total / 20).

- Positive = opened + handled + 3 × 👍.
- Negative = dismissed + 3 × 👎.
- Nothing moves with fewer than 5 signals.

**Post-steps, in order:**

1. **OTP cap.** A code (not a security alert) is capped at **55**: visible, never "needs attention".
2. **Clamp** the score to 0–100.
3. **Your rule decides.** The most specific rule wins: conversation > sender > app + Space > app > Space.
   - **Mute:** the score becomes ≤ 10 and the level NOISE.
   - **Prioritize:** the score is raised to at least 65 (IMPORTANT). There are exceptions:
     - a promotion is never lifted;
     - small talk or routine info from a prioritized *group or app* only reaches 40;
     - a prioritized *person* is always lifted.
   - **Quiet:** the score becomes ≤ 30, unless the item carries a real event, urgency, a plan change, a deadline or a ride.
4. **Safety floor.** A possible fraud, a failed payment or a security alert is lifted to at least **65**, unless you muted that exact sender.

**Level** from the final score:

| Score | Level |
|---|---|
| ≥ 80 | CRITICAL |
| ≥ 60 | IMPORTANT |
| ≥ 40 | NORMAL ("Useful") |
| ≥ 20 | LOW |
| below 20 | NOISE |

"Needs attention" means CRITICAL or IMPORTANT.

## 6. Store and learn

- **Stored:** the row, with level, score, reasons, event fields, and the mode at arrival.
- **Learned:** counts per app, per person and per group chat (`BehaviorEntity`): posted, opened, dismissed, handled, 👍, 👎.
  - **Privacy-gated** (`LearningBoundary`, §16). Intimate, secret, private-health and hidden content, and dating, password and authenticator apps are never learned from. Your explicit 👍 / 👎 still count.
  - **Decay:** after a week without activity, posted, opened, dismissed and handled halve every 30 days. 👍 / 👎 never fade.

## 7. Relay — notifications live in Riyo (`RelayPolicy`, `RelayPoster`)

The relay is **off by default**. It covers:

- **every app**, with "Riyo relay" on;
- **chosen apps only**, through "Straight to Riyo".

**Decision.** The first match wins:

| # | Condition | Result |
|---|---|---|
| R0 | the relay doesn't cover this app | keep on phone |
| R4 | sample data | keep |
| R1c | a call ringing or in progress, ongoing | keep, **always** |
| R1m | a missed call, and "Missed calls too" is off | keep |
| R1 | protected: code (also a text check), money, security, alarm, reminder, calendar, pinned | keep |
| R5 | another message under the same Android notification is protected | keep |
| R2 | Riyo can't notify you (permission off or its channel blocked) | keep (nothing is ever lost) |
| — | already in Riyo (relayed, seen or tidied) and the app re-posts it | QUIET (taken away, no ping) |
| ALERT? | Normal mode: a priority person or chat, OR (CRITICAL, or IMPORTANT and not a group, or a missed call from a priority person), OR a group that mentions you | see the limits row below |
|  | Focus mode: priority or CRITICAL only | |
|  | Sleep mode: CRITICAL only | |
| limits | arrived more than 15 min ago, or this chat alerted less than 5 min ago, or 12 alerts already this hour | BUNDLE instead of ALERT |
| QUIET | NOISE, or LOW and not a conversation (missed calls never) | no Riyo notification |
| else | | BUNDLE |

**Order.** Mark the item relayed, **post Riyo's notification first**, and only then cancel the original. If posting fails, the marks are undone and the original stays. If Riyo dies between posting and cancelling, it finishes on reconnect.

**What Riyo posts:**

- **ALERT:** one notification per chat, on a HIGH channel. It is silent if the app already pinged.
- **BUNDLE:** one notification per app, on a LOW channel: "Asha, Ravi and 4 others · 10 messages". The lock screen shows counts only.
- **Tapping:**
  - an alert opens the chat in its app (Riyo kept the app's tap action), and what it carried counts as opened;
  - the bundle opens the Notification Centre.
- **Swiping:** same as swiping the originals; it doesn't come back.

**Seen.** An item leaves Riyo's notifications when:

- you open it in Riyo;
- you handle it, or mark it not important;
- you tap or swipe Riyo's notification;
- you open its app for at least 3 s after it arrived (needs usage access). This is checked every 90 s while the screen is on and something waits, and again when you come back to Home.

## 8. Shade tidy (`ShadeTidy`, opt-in "Let Riyo clear your notification shade")

**Never removed:**

- anything protected;
- anything that still needs action.

**Removed when:**

- the real-world event finished (delivered, trip completed, refunded);
- you opened it in Riyo;
- you marked it handled;
- it is confident noise.

**Otherwise:** it stays.

Riyo's removals are recorded as Riyo's, never as yours, and never complete an event.

## 9. Holds (opt-in)

- **Experiment holds:** during an experiment you approved, a new LOW or NOISE notification is snoozed until the window ends. Protected items are never held.
- **Flow Guard:** while you're in a stretch in one app, a LOW or NOISE notification from *another* app is snoozed for 25 min. Protected items are never held.

## 10. Lifecycles (derived on read, `AttentionLifecycle`, `EventFreshness`)

**Attention state** (only OPEN can be handled or dismissed):

- **Your decision** (handled or dismissed) always wins.
- **Expired:**
  - a code after **10 min**, even if pinned;
  - a pinned item never;
  - an item with a deadline at the later of +48 h or deadline + 1 day;
  - anything else after **48 h**.
- **Inferred handled:**
  - the notification left the shade by your tap, your swipe, a bulk clear, or the app clearing it;
  - or seen in the app;
  - or you tapped or swiped Riyo's notification.

  Riyo tidying or relaying something is **not** handling it. Things that outlive their notification stay open: a bill, a request, a security alert, a code, something pinned.

**Event status:**

- **COMPLETED / CANCELLED / FAILED** only when a notification says so.
- **STALE** when the latest evidence is older than the stage allows. Examples:
  - food arriving 45 min;
  - ride arriving 30 min;
  - out for delivery 12 h;
  - in transit 3 days;
  - boarding 3 h.
- STALE leaves "now", but it is never shown as completed.

## 11. Mode layer (`ModePolicy`)

Modes: Normal, Work, Focus, Sleep, Weekend. The first match wins:

1. **Safety:** surface in every mode.
2. **Pinned:** surface.
3. **Time-sensitive:** due within hours or overdue, a plan change under 12 h, or a UPI request under 24 h → surface.
4. **Your Prioritize rule:** surface (in Sleep: defer, still visible).
5. **The mode's treatment of the item's Space:** surface / defer (LATER) / quiet (held) / bring forward (Work: into TODAY).

Normal mode surfaces everything.

## 12. Attention plan (`AttentionPlanner`)

Only open items that need attention are planned. Items whose event was superseded, settled or went stale drop out.

**Bucket.** The first match wins:

| Condition | Bucket |
|---|---|
| a reminder you set is due | NOW, top |
| suspicious / failed payment / UPI request, within a day | NOW |
| due within 6 h, or overdue | NOW |
| plan change within 12 h | NOW |
| driver arriving within 30 min | NOW |
| an event stage that needs action (within a day), or arriving / boarding (within 45 min) | NOW |
| CRITICAL within 6 h | NOW |
| due by the end of tomorrow | TODAY |
| any other due date | LATER |
| arrived today | TODAY |
| else | LATER |

**NOW flood guard.** Every safety-critical item stays in NOW. Everything else fills NOW up to **3**; the rest go to the top of TODAY. Nothing is hidden.

**Threads.** One card per person or conversation, however many messages.

## 13. Home (`Horizon`, `HomeGlimpses`)

**Pulse:**

| Condition | Pulse |
|---|---|
| any safety-critical item, or ≥ 3 urgent | STRONG |
| any urgent | PRESENT |
| a live event or people waiting | GENTLE |
| else | STILL ("Nothing needs you.") |

**Layers:**

- **NOW** (closest on the path):
  - live events in motion (ride, food, out for delivery, boarding…);
  - "N waiting on you", shown as one object;
  - "Needs you" threads (urgent minus the ones folded into their event);
  - a life moment or a Lio question.
- **NEXT:**
  - coming up;
  - approaching events;
  - open asks;
  - "Waiting · no rush" threads.
- **LATER** counts only **things worth knowing**:
  - the priority-list offer;
  - the Straight to Riyo offer;
  - the shade offer;
  - a "Riyo noticed" suggestion;
  - the summary offer.

**Kept.** What Riyo kept out of your way is said separately ("N kept out of your way"). It is never counted as attention.

**Sky.** The living sky sits behind the path and follows the real clock: the sun on its arc, the tide of what waits, boats for parcels and rides.

**Glimpses** (left out when there is no data):

- **Spio:** notifications in the last 24 h · surfaced · areas.
- **Srio:** phone time · unlocks.
- **Lio:** moments waiting for your yes, or remembered this week.
- **Trio:** today's life state.

**One observation:** a habit that fits this moment (weekly on this weekday, else daily, from 1 h before to 3 h after its usual hour). Never pushed as a notification.

## 14. Notification Centre (`NotificationCentre`)

- **In Riyo:** relayed, open, not opened or seen, not samples. Grouped by app, newest first. Open = the chat in its app; Clear = like swiping.
- **Today:** the last 24 h, newest 60.
- **Search:** who, app, title and text across everything stored, newest 100.
- **Rows:** show who, kind and when, never the message.

## 15. Learning (all suggestions are asked once; only your yes changes anything)

| Learner | When it speaks | What a yes does |
|---|---|---|
| Priority suggestion (`PriorityLearning`) | acted on (✓ + 👍) ≥ 3 times, 👎 × 3 < acted, dismissed ≤ 2 × acted, and no rule yet | Prioritize rule |
| Riyo noticed: person or chat (`Noticing`) | in the last 14 days, relevance high (mean ≥ 0.72, confident), evidence ≥ 5, not financial | Prioritize ("Always let through") |
| Riyo noticed: app | ≥ 6 notifications in 14 days, none safety or financial, relevance low (≤ 0.22), evidence ≥ 6 | Quiet rule ("Hold quietly"; real events still come through) |
| Space learning | you keep moving an app's items to one Space | "Always put X in Y?" |
| Noise fingerprint | same wording, repeated, never acted on | −10 (pattern only, never the whole app) |
| Habits (`Habits`, usage records only) | **daily:** ≥ 70 % of measured days and ≥ 5 days, with a usual hour if ≥ 60 % of days fall within ±1 h. **Weekly:** the same weekday and hour in ≥ 2 weeks, and not more than half of the days. Needs ≥ 7 measured days; only uses of at least 1 min count | shown in "What Riyo has learned" and as Home's observation |

**Control:** Forget a habit or a person; Reset learning; every rule change can be undone.

## 16. Privacy learning boundary (`LearningBoundary`)

**Never learned from:**

- sexual or intimate words;
- credentials (password, PIN code, CVV, recovery code, seed phrase, private key);
- private health (HIV, STD/STI, pregnancy, abortion, IVF, fertility, psychiatric, therapy session, rehab);
- content the app hid;
- dating, adult, password-manager and authenticator apps.

These are still received and shown. Riyo never learns or stores message text in any learner.

## 17. What Riyo sends you

| What | When |
|---|---|
| Relay alerts and bundles | §7 |
| Evening / calm summary | at the hours you chose (9 PM by default when the relay is turned on), counts only, skipped when nothing to say |
| Reminders | the ones you set |
| Life moments | on the day, if you turned them on |

Never "open Riyo", streaks or engagement pings.

## 18. Precedence (when things disagree)

1. **Safety:** calls, codes, money, security, alarms, pinned.
2. **Your explicit choices:** rules, modes, switches, Forget.
3. **Your explicit feedback:** 👍 / 👎, handled, not important.
4. **Learned patterns:** bounded ±15, suggestions only.
5. **Riyo's generic understanding.**

## 19. Weak points for your review (honest)

1. **"@mentions" are detected only by the words "mentioned you" or "@you".** WhatsApp usually shows your *name* after "@", so a mention in a group may not alert. A priority group or person always does. *Fix candidate:* also match "@<your name>" (Riyo knows your name from Settings).
2. **Opening an app marks all of its waiting messages seen**, even chats you didn't open. Android doesn't say which chat you read.
3. **Groups are bundled by default and score −8.** An important group must be ticked as priority, or it waits in the bundle (silently).
4. **The alert limits (5 min per chat, 12 per hour) and the 15-minute "old" rule** are judgement calls. Tell me if you want them looser or tighter.
5. **Every app's first sound or pop-up still happens.** Only making the app Silent in Android stops it.
6. **Habits need Behaviour measurement (usage access) and about a week of data.** Without it, Home shows no observation.
7. **The relay design doc (§8) quoted different learning thresholds** ("60 % of 8", "0 of 15") than the code uses (§15 here). The code is the truth; that doc is corrected.
8. **The relay is off for "all apps" by default.** Only apps you chose are relayed until you turn it on.
9. **Not validated on a real phone yet:**
   - alert sound and pop-up behaviour;
   - tap-to-chat on Android 15;
   - reconnect after a crash.
