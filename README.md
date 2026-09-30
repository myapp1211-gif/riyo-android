# Riyo v0.2 — Personal Attention Dashboard

**Your phone receives everything. Riyo helps you decide what deserves your attention.**
*Less noise. More meaning.*

Riyo reads Android notifications (with explicit permission), understands them, sorts them into **Spaces**, identifies **events** (a bill due, a debit, a changed flight), ranks what deserves attention, and groups it into **NOW / TODAY / LATER**, so you can stop reacting to every buzz. Everything runs on the phone; the app has no Internet permission.

Native Kotlin · Jetpack Compose · Material 3 · Room · DataStore · NotificationListenerService.

---

## What's new in v0.2

| Area | v0.1 | v0.2 |
|---|---|---|
| Navigation | Home · Attention · Digest · Settings | **Home · Attention · Spaces · Digest · Settings** |
| Organization | Categories | **Spaces** (Money, Work, Personal, Social, Shopping, Entertainment, Travel, Calendar, News) with description, count, needs-attention, unread, latest activity |
| Home | Rolling 24 h counts, top 3 items | "Your attention today": headline from the same open set as Attention, Important / Useful / Filtered today, NOW preview, active Spaces |
| Attention | Flat list | **NOW / TODAY / LATER** planner; ✓ handled, 👎 not important |
| Understanding | Keyword signals | **Notification → Event**: type, amount, due date, counterparty, suggested action |
| Banking | Amount + debit/credit/due | Debit, credit, refund, **UPI request**, bill / card / **EMI** due, **auto-debit**, failed payment, suspicious activity, OTP, statement; Indian date formats; ₹ grouping |
| Scoring | One function | **9 independent `ScoringFactor`s** + event factor (due ≤ 3 days, overdue, UPI request, failed payment) |
| Learning | Raw counters | Plain-language explanations, guided follow-up after 👍/👎, "Mark not important" everywhere |
| Digest | Generic sentences | Event sentences: "Your HDFC credit card payment of ₹12,480 is due tomorrow." |
| Privacy | Controls | + "What Riyo stores", "What Android allows", policy logic unit-tested |
| Insights | Volume | + **reactions to notifications** (phone-checking proxy), by Space, who mattered most |
| Database | v1, destructive fallback | **v2 with a real migration**: all v0.1 history, rules and learning survive; events backfilled on first start |

**Behaviour fix:** v0.1 scored the bank boilerplate "Not you? Call 1800…" as a security alert (+40 on every debit). It is now a separate `disputePrompt` signal. Genuine alerts ("suspicious transaction", "new login") still score +40.

---

## Architecture

```
NotificationListenerService ─► RawNotification
                                   │  IngestPolicy (paused? excluded app?)  ── privacy gate, tested
                                   ▼
  TextSignals ─► Classifier ─► Space            understand + categorize
             └─► EventExtractor ─► ExtractedEvent?   (FinancialParser, DateReader)   identify event
             └─► PriorityEngine = [ScoringFactor…] + OTP cap + user rules            prioritize
                                   ▼
  Room v2 (notifications + event columns + shade reaction) · rules · behavior
                                   ▼
  AttentionPlanner (NOW/TODAY/LATER) · Dashboard · DigestGenerator · LearningExplainer
                                   ▼
  ViewModels ─► Compose: Home · Attention · Spaces · Space detail · Notification · Digest · …
```

Every intelligence stage is an interface (`NotificationClassifier`, `EventExtractor`, `PriorityEngine`/`ScoringFactor`, `DigestSummarizer`). An on-device model or opt-in LLM can replace any one without touching the rest. All of `domain/` is pure Kotlin and runs on the JVM.

### Priority model (explainable, not AI)

```
score = Space base
      + Safety          security alert +40, urgent wording +15
      + Financial       debit +28 (+12 if ≥ ₹10,000), credit +10, bill/due +18
      + Events          UPI request +22, failed payment +15, auto-debit +8, due ≤ 3 days +12, overdue +15
      + TimeSensitivity today/tomorrow +12, plans changed +30 (travel/calendar/work), delivery +15
      + WorkAndPeople   work request +15, direct message +12, group −8
      + Noise           promotional −25, social activity −12
      + Frequency       burst from same app −6/−12
      + TimeOfDay       late-night low-value −5
      + LearnedBehavior app and sender ±15 (needs ≥ 5 signals)
→ OTP cap (≤ Useful) → user rules (Mute → Filtered, Prioritize → ≥ Important)
CRITICAL ≥ 80 · IMPORTANT ≥ 60 · NORMAL (Useful) ≥ 40 · LOW ≥ 20 · NOISE < 20
```

### Attention planner

| Bucket | Rule |
|---|---|
| NOW | suspicious / failed payment / UPI request (< 24 h) · due within 6 h or overdue · plan change < 12 h · Critical < 6 h |
| TODAY | due by end of tomorrow ("due tomorrow" → handle today) · otherwise posted today |
| LATER | due later · older unresolved items |

"Open" = needs attention, not archived, and < 48 h old or with a live deadline. Home, Attention and the Spaces "needs attention" counts all use this one definition.

---

## Project structure (v0.2 changes marked ★)

```
app/src/main/java/com/riyo/app/
├── RiyoApplication.kt              retention prune + ★ event backfill on start
├── domain/model/Models.kt          ★ Category = Space (labels, descriptions, DEFAULT_SPACES), ShadeReaction
├── domain/model/Event.kt           ★ EventType, SuggestedAction, ExtractedEvent
├── domain/engine/
│   ├── TextSignals.kt              ★ disputePrompt, tighter security pattern
│   ├── NotificationClassifier.kt
│   ├── FinancialParser.kt          ★ banking intelligence
│   ├── Parsing.kt                  ★ DateReader (Indian formats), Money (₹1,20,000)
│   ├── EventExtractor.kt           ★ Notification → Event
│   ├── PriorityEngine.kt           ★ ScoringFactor refactor + Events factor
│   ├── NotificationProcessor.kt    ★ pipeline incl. events
│   ├── Attention.kt                ★ AttentionPlanner, Dashboard, SpaceSummary
│   ├── DigestGenerator.kt          ★ event-aware sentences, injectable clock
│   ├── LearningExplainer.kt        ★
│   ├── Policies.kt                 ★ IngestPolicy, RetentionPolicy
│   └── DemoData.kt                 ★ + bill, UPI request, EMI, Uber, newsletter
├── data/local/                     ★ Room v2, MIGRATION_1_2, event + reaction columns
├── data/repository/                ★ policy gate, events, reactions, backfill, markNotImportant
├── service/                        unchanged (listener, access, tap-intent cache)
└── ui/
    ├── RiyoApp.kt                  ★ 5-tab navigation
    ├── ViewModels.kt               ★ Home/Attention/Spaces/SpaceDetail/Insights
    ├── components/Components.kt    ★ EventLine, dueLabel
    └── screens/                    ★ Home, Attention, Spaces (+ detail), Notification, Digest,
                                      Learning, Privacy Center, Insights, Onboarding, Settings
app/src/test/java/com/riyo/app/domain/   45 JVM tests (4 suites + explainer)
docs/V0_2_PLAN.md                        audit + plan
```

---

## Build & run

1. Open the `Riyo` folder in Android Studio (Ladybug 2024.2+; JDK 17).
2. Sync (AGP 8.7.2, Kotlin 2.0.21, KSP, Gradle 8.10.2 wrapper).
3. Run `app` on Android 8.0+.

CLI: `./gradlew :app:assembleDebug :app:testDebugUnitTest`

**Upgrading an installed v0.1:** install over it. Room runs `MIGRATION_1_2`, then Riyo backfills events for old notifications on first start.

## Test it

**Unit tests (JVM, synthetic data only).** 45 tests:
- `PriorityEngineTest`: ranking, rules, learning thresholds.
- `ClassifierAndDigestTest`: Spaces for known apps, Gmail context, SMS bank alerts, digest counts.
- `FinancialEventTest`: debit, credit, card/bill/EMI due, UPI request, suspicious, OTP, statement, failed payment, auto-debit, promo rejection, ₹ formatting, year roll-over.
- `SpacesAttentionPrivacyTest`: a synthetic day across SBI, HDFC, WhatsApp, Instagram, Amazon, Gmail, Teams, Slack, Uber, Swiggy, Netflix and Calendar. It checks Space assignment, 9-Space dashboard agreement with Attention, NOW/TODAY/LATER, event-based digest, Instagram dismissals lowering and sender opens raising, ignore-this-type, privacy gate (pause/exclude/own app), retention clamps, and factor modularity.
- `LearningExplainerTest`.

**On an emulator:** Home → *Try sample data* (29 synthetic notifications). Then check:
- Attention shows NOW (SBI debit, meeting moved, UPI request), TODAY (HDFC due tomorrow, Teams request due EOD) and LATER (electricity bill in 3 days). The EMI due in 5 days is ranked Useful, so it stays in Money.
- Open the HDFC item and see "What Riyo understood: Credit card payment · ₹12,480 · due tomorrow · Suggested: Pay".
- Spaces → Money → ⋮ on any row: Mark not important / Mute app / Prioritize sender.
- Digest → "Your HDFC credit card payment of ₹12,480 is due tomorrow."

**With real notifications (adb):**
```
adb shell cmd notification post -S bigtext -t "AD-PWRBIL" bill1 "Electricity bill Rs 4,820 due on 03-Oct"
adb shell cmd notification post -S bigtext -t "PhonePe" upi1 "Rohit has requested Rs 2,500"
adb shell cmd notification post -S bigtext -t "AX-SBIINB" sbi1 "Rs.45,000 debited from A/c XX4521. Not you? Call 1800"
```
Swipe some away and tap others in the shade. Insights → *Reacting to notifications* counts them, and Settings → Learning explains what changed.

---

## Privacy

- **No `INTERNET` permission.** Android blocks every connection the app could make. No backend, accounts, analytics SDKs or AI APIs.
- Room DB in app-private storage. Backups and device transfer are excluded.
- Retention 1/3/7/30 days (default 7), enforced on app start and when the listener connects.
- Pause processing; per-app "Don't collect" (also erases what was stored); delete all history; erase everything; revoke access via system settings.
- Riyo posts **no notifications of its own**.

## Android limitations (unchanged by v0.2, stated plainly)

- Access requires the user to enable *Notification access* in system settings. On Android 13+, sideloaded apps must first allow *restricted settings*.
- A listener sees a notification **after** it is posted. Riyo **cannot stop the original sound or vibration**. The opt-in "clear filtered noise" removes items from the shade afterwards. Positioning: *Riyo helps you stop reacting to every notification*, not "blocks notifications".
- "Open original" works only while the notification is still in the shade (PendingIntents can't be persisted). Otherwise Riyo opens the app's launcher screen.
- Riyo can't pay, approve UPI requests or reply. Suggested actions are guidance; the detail screen says so.
- Android 15+ may redact OTPs and other sensitive content for third-party listeners. Apps can hide content too.
- "Reacting to notifications" counts only taps and swipes on notifications Riyo stored. Unlock counts and screen time would need *Usage access* (`PACKAGE_USAGE_STATS`), which v0.2 deliberately does not request.
- OEM battery managers may kill the listener; users may need to exempt Riyo.

## Known v0.2 limitations

- **Not compiled in the authoring sandbox.** Google Maven and Maven Central are blocked there by egress policy, so the Android/Compose layer was verified by review only. The pure-Kotlin domain layer, which holds all intelligence and policies, was compiled with `kotlinc` 2.0.21 and all 45 tests pass. The v1→v2 migration SQL was checked against the v2 entity in SQLite. First Android Studio sync may surface minor compile issues.
- No Room `MigrationTestHelper` test yet. It needs the exported v1 schema JSON, which is generated on first build (`app/schemas/`).
- Event extraction is English-first regex. Hindi or Hinglish alerts and unusual date formats may be missed; the UI labels events as Riyo's reading.
- Travel changes without a date word (e.g. "New departure 18:40") get no time.
- Spaces are fixed (no custom Spaces or "move to Space" yet).

## Next

1. Build in Android Studio, fix any first-sync issues, and add `MigrationTestHelper` with the exported v1 schema.
2. Custom Spaces + "Move to Space" (feeds classifier learning).
3. Work / Sleep / Weekend modes as `ScoringContext` inputs; optional DND-policy access for real silencing.
4. Reminders from events (bill due → one quiet reminder, opt-in); the first step of Notification → Event → Action.
5. On-device model behind `EventExtractor` / `NotificationClassifier`, multilingual signals.
