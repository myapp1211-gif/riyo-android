# Riyo — Pre-Phase-3 Readiness Report

Build **0.8.0 (versionCode 9)** · Room **v7** · APK `app/build/outputs/apk/debug/app-debug.apk` (40.9 MB, up from 18.7 MB because of the SQLCipher native libraries for four CPU types).
Audit: `docs/PRE_PHASE_3_READINESS_AUDIT.md`. Commits `91b70e7` → `a876f73`.

## 1. Architecture audit
The repository was at 0.7.0 (Room v6), not the 0.3.0 / Room v3 the brief assumes. That version already had, from earlier phases:
- people, conversations, message meaning and app defaults (2C V2);
- event threads and the reminder / interruption *policy* (Phase 3 readiness).

The audit classified every area A–E. Still missing were:
- "why wasn't this shown" and which rule won;
- stored reminders and snooze;
- the attention profile;
- noise fingerprints;
- time of day;
- Hinglish money phrases;
- a ride "started" stage;
- the same payment merged across apps;
- rule history;
- measuring accuracy;
- listener health;
- backup;
- contacts;
- encryption at rest.

## 2. Existing Phase 2 functionality (unchanged)
- Lifecycle OPEN/HANDLED/DISMISSED/EXPIRED.
- NOW/TODAY/LATER with the NOW limit of 3.
- History, Digest, Spaces and custom Spaces, Move to Space.
- Learning, reason codes, safety floor, OTP lifecycle.
- Diagnostics; additive migrations v1→v7.

## 3. Existing Phase 2C V2 functionality
- Modes.
- Rules per app, person and conversation, with Priority / Normal / Quiet / Ignore.
- Message meaning (small talk, routine notices, occasions, ride stages).
- The WhatsApp and Uber scenarios.
- "Treat as important?" suggestions, which only become a rule on a yes.

## 4. App-level controls
Settings → Apps & notifications: a list of the apps Riyo has seen, searchable, each with Priority / Normal / Quiet / Ignore as a *default*. People and conversations with their own settings are listed inside each app. The safety floor is kept.

## 5. Sender intelligence
- Person rules are per app and win over app rules.
- **New:** optional "Recognise saved contacts" (off by default; asks for READ_CONTACTS only when you turn it on). It only answers yes/no to "is this sender a saved contact?". A direct message from a saved contact gets +8. Nothing is copied or stored.

## 6. Conversation intelligence
- A conversation is identified from what Android exposes (MessagingStyle).
- Group names that sound like work get a boost; groups are never low priority just for being groups.
- Conversation rules beat person rules and app rules.

## 7. Message intelligence
**New** Hinglish money phrases:
- "payment fail ho gaya" → payment failed, protected by the safety floor;
- "paise kat gaye" → debit;
- "refund aa gaya" / "paise aa gaye" → credit.

These come on top of the earlier Hinglish words for time and urgency. The event extractor is now v4, so stored notifications are re-read once.

## 8. Event intelligence
- Event threads link notifications about one real-world event, per kind.
- **New:** a ride "trip started" stage.
- **New:** the **same payment reported by several apps** (bank SMS, bank app, UPI app) is one event. It links only across *different* apps, with the same amount and direction, within 30 minutes. Two real payments of the same amount in the same app are never merged.

## 9. Event grouping
- The newest update stands for the event; older ones stay in History.
- Pinned and safety items are never replaced by a newer update.
- Cards say "Ride · Driver arriving · 2 earlier updates", and the detail screen shows a timeline.

## 10. Event state
`EventStage` is separate from the attention lifecycle. Some stages close the event (completed, delivered, refunded, cancelled). No lifecycle states were added.

## 11. Attention
The order is:
1. lifecycle;
2. snoozed items leave Attention until their time;
3. **a due reminder goes to the top of NOW** (the NOW limit never pushes it out);
4. the event layer;
5. mode;
6. NOW/TODAY/LATER, with the NOW limit.

## 12. Explainability
Explanations start from the event when there is one, e.g.:
- "Active ride"
- "Driver assigned → Driver arriving (3 updates)"
- "Same payment reported by 2 apps"

New lines:
- "It keeps repeating and you never act on it"
- "Routine work, outside work hours"
- "From a saved contact"

No scores are shown anywhere.

## 13. Rule conflict diagnostics
`DecisionTrace` replays the real engine pieces; it is not a second engine. It shows, in order:
- app, person and conversation settings;
- which rules matched, the one that won, and the others marked "overridden";
- message meaning, event, safety floor, level, lifecycle and mode;
- the result: NOW / TODAY / LATER, or why it isn't shown.

It appears under Details on the notification screen, and never contains message text (tested).

## 14. Quiet vs Ignore
| Treatment | What it does |
|---|---|
| Quiet | Collected; routine items stay low, but real events still come through. |
| Ignore | Kept out of Attention (the stored rule is still called Mute). |
| Normal | Riyo reads each notification on its own. |
| Priority | Substantive items are raised; promotions are not. |

The safety floor applies under all of them.

## 15. Learning
- **New:** pinning counts as a "useful" signal (unpinning takes it back).
- **New:** *Recent changes* on the Learning screen lists every rule added or removed, with **Undo** for each. It is recorded by comparing the rules before and after each change, so no path is missed.
- Suggestions still become rules only on a yes.

## 16. Personal Attention Profile
Settings → Your attention profile shows:
- how many important people, important conversations, priority / quiet / ignored apps, rules and waiting suggestions you have;
- switches for the people and apps Riyo has seen.

It shows no notification-volume statistics. Home shows a one-time "Tell Riyo who matters" card once 3 or more people have been seen and nothing has been personalised yet.

## 17. Context / modes
Unchanged. **New:** a Quick Settings tile ("Attention mode") that moves to the next mode on each tap. It never changes Do Not Disturb.

## 18. Time-aware treatment
**New:** a light work-hours rule (Mon–Fri, 9 AM–7 PM):
- work items during work hours +5;
- routine work outside them −5;
- never applied to anything urgent, time-sensitive or safety-related.

Your rules always win over it.

## 19. Reminder foundation
**Now stored (Room v7).** On a Home card menu or the detail screen you can choose:
- Remind me: in 1 hour / this evening / tomorrow morning / before it's due;
- Snooze until tomorrow.

A due reminder brings the item to the top of NOW inside Riyo. A reminder follows its event to the newest update, and is cancelled when you handle or dismiss the item. It is not a lifecycle state.

## 20. Riyo-generated notification foundation
`InterruptionPolicy` is unchanged. **Riyo still posts no notifications**, and the UI says so ("Phone alerts from Riyo come later").

## 21. Action foundation
The Home card menu has:
- Keep in Attention;
- Remind me, Snooze;
- Prioritize the person or conversation;
- Open the app;
- Details and Move to Space.

The list of actions Riyo must never do is unchanged: pay, approve UPI, auto-reply…

## 22. Hinglish readiness
Time, urgency, plan changes, requests and money phrases are covered. Words that are also common names ("abhi", "AJ") are excluded. `TextSignals` stays the single place where language lives, for an on-device model later.

## 23. Privacy
- **Spaces show counts, not content** (your mid-task request): see "Spaces" below.
- **Optional database encryption** (Privacy Center → "Encrypt stored data", off by default):
  - SQLCipher, with a random passphrase kept encrypted by an Android Keystore key;
  - applied by restarting Riyo; the original file is only replaced after the converted one is complete, and it is reversible;
  - while it's on, the USB database-pull tools can't read the database.
- Setup backup and restore (Settings → Your setup):
  - uses the system file picker; the file holds rules, custom Spaces and mode adjustments only, with **no notifications or messages**;
  - "Don't collect" is never imported silently.
- No INTERNET permission. Diagnostics stay counts-only.

### Spaces: counts first, no message previews
- **Card:** name → "N need attention" / "Nothing needs attention" / "Quiet" → "N notifications" plus up to 2 counts that fit the Space → "Latest activity · 4:32 PM" (a time, never what it was).
- **Counts per Space:**

| Space | Counts shown |
|---|---|
| Money | transactions (one payment reported by two apps counts once), alerts, payments due |
| Work | conversations, requests, meetings |
| Personal, Social | conversations, people |
| Shopping | orders, offers |
| Travel | trips, rides, deliveries |
| Calendar | events, schedule changes |
| Entertainment, News, Other, custom Spaces | only the counts Riyo can count reliably (so no "subscriptions" or "releases") |

- **Detail:**
  - an Overview card, then **Attention** and **Activity** sections of *threads* (a conversation, an event, or an app);
  - each thread shows title, count, level and time; its notifications appear only when you tap it;
  - searching or filtering still shows matching notifications, because you asked for them.
- **Home vs Spaces:** Home stays the attention view; its "Spaces · last 24 hours" section uses the same count-only cards.

## 24. Database changes
Room **v7**, additive:
- `reminders` table;
- `rule_log` table;
- nullable column `notifications.expectedLabel` (your accuracy labels).

The event extractor went to v4 (stored notifications are re-read once).

## 25. Migration
- Tested v6→v7 (every row, ID, state, mode flag, conversation rule and answered suggestion kept) and the full chain v2→v7.
- **Checked against your real phone database** (latest pulled snapshot: 145 notifications, 14 rules, 51 learning rows): before = after.

## 26. Tests
**395 run, 0 failed, 2 skipped** (the opt-in real-database tests, run separately against your snapshot and passing).

Added in this build:

| Test class | Tests |
|---|---|
| PrePhase3IntelligenceTest | 11 |
| DecisionTraceTest | 5 |
| ReminderPlanTest | 12 |
| MigrationV7Test | 3 |
| PrePhase3RepositoryTest | 10 |
| SpacesStatsTest | 7 |
| DatabaseStorageTest | 3 |

`RealDeviceEventsTest` now also prints the Space cards (counts only). No earlier test was changed in this build.

## 27. Device validation (what actually happened)
- **Not done for 0.8.0:** the phone was **not connected** when the build finished (`adb devices` listed nothing). Nothing was installed, and no UI was checked on the phone.
- **Done with real data, off the phone:**
  - the migration check above;
  - the event layer over your real snapshot: 145 notifications, 0 with a recognisable event stage, so nothing was grouped (correct, but it proves nothing);
  - the Space cards Riyo would show for your last 24 hours, counts only:

| Space | Attention | Notifications | Other counts |
|---|---|---|---|
| Money | Nothing needs attention | 28 | none (no recognised transactions in the snapshot, so nothing is invented) |
| Work | Nothing needs attention | 16 | 2 requests |
| Personal | Nothing needs attention | 20 | 7 conversations, 7 people |
| Social | Nothing needs attention | 6 | 2 conversations, 2 people |
| Shopping | Nothing needs attention | 26 | 10 offers |
| Entertainment | Nothing needs attention | 6 | — |
| Travel | Nothing needs attention | 5 | — |
| News | Nothing needs attention | 32 | — |
| Other | Nothing needs attention | 6 | — |
| Calendar | Quiet | 0 | — |

- **Never validated on a device so far:** rides, deliveries, flights, WhatsApp groups, meeting changes and redacted OTPs, because none of these have arrived on the phone.
- **Encryption** was not tried on your phone: it would change how your real data is stored, so it needs your go-ahead.

## 28. Known limitations
- Merging one payment across apps relies on the same amount within 30 minutes. A genuine second payment of the same amount from a *different* app within 30 minutes would be merged. That is rare, and History keeps both.
- Delivery grouping without an order number is heuristic.
- The work-hours window is fixed (not yet a setting).
- Reminders only show inside Riyo (no alarm or notification yet).
- The contacts check matches an exact display name or a phone number.
- The APK is larger because of encryption.
- A Space card's counts cover the last 24 hours; the Space detail covers the whole retention window.
- Android: Riyo sees notifications only after they're posted and cannot silence them; sender and group information depend on the app using MessagingStyle; redacted content stays unknown.

## 29. Exact remaining Phase 3 work
1. Riyo's own notifications through `InterruptionPolicy`: channel, POST_NOTIFICATIONS, exact alarms for reminders.
2. A work-hours setting.
3. Calendar and call actions, with confirmation.
4. An on-device model behind `TextSignals` (Devanagari, more languages).
5. A persistent event ledger, if threads need to outlive retention.
6. Optional: store only the ABI your phone needs (split APKs), to shrink the download.

## Verdict

**NOT READY FOR PHASE 3**

There are no code blockers: every gate is implemented and covered by tests. The blockers are validation the brief requires that hasn't happened:
1. **Install 0.8.0 on the Android 16 phone and walk through it on the device:**
   - Home card menu, reminders and snooze;
   - Spaces cards and threads;
   - detail trace and labels;
   - attention profile, rule undo, health card and the Quick Settings tile.

   None of this has been seen on the device yet.
2. **Real event data on the device:** at least one ride, one delivery chain and one WhatsApp group conversation must arrive and be checked with `RealDeviceEventsTest -PriyoRealDb=…`. Event grouping (Gates 5–6) and conversation rules (Gate 3) are still proven by tests only.

Once both pass, Riyo is ready for Phase 3.
