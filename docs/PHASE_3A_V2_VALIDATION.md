# Phase 3A V2 — Validation

Riyo 0.10.0 (versionCode 12). Commits: `ec2f457` (audit + privacy policy) and `214c110` (Srio V2),
built on 0.9.1's thread-first Home (`7575671`). Every number below is a count. No message text,
contact name, phone number or app package name is recorded here.

## 1. Automated tests

**Suite:** 473 tests, 0 failures, 3 skipped. The skipped ones are the opt-in real-database checks,
which run only with `-PriyoRealDb`.

New in V2:

| Area | Tests |
|---|---|
| Privacy (`PrivacyPresentationTest`) | Phone numbers masked to the country code + last 3 digits. Links, email / UPI ids and codes are masked; contact and group names stay readable. Money and OTP senders show as the app. `ThreadSummary`, `SafeRow` (list rows) and `SpaceThread` carry no body, code, amount, URL or phone number. Reason lines mask counterparties. |
| Threads (`ThreadTest`, `ThreadRepositoryTest`, 0.9.1) | Same sender or conversation: one thread. A different sender or conversation: a separate thread. Count, first and latest time, priority from the most important member, safety and NOW-limit behaviour, handled / dismissed / expired excluded, individual storage, thread actions with learning counted once. |
| Behaviour (`InsightsTest`, `ScreenPeriodRepositoryTest`) | Screen periods built from events and stored without duplicates. Quick checks and returns within 5 min follow their definitions, and are not claimed without screen data. Rhythm splits sessions at hour edges. Switches require a different app and the screen staying on, with a minimum sample. Opens after a notification must be the same app within 2 min. Short, repeated sessions need both thresholds. Time available needs a baseline. Patterns need days, consistency and rank. Category precedence. Riyo's own use is kept apart. Per-app off means totals only. No `JUDGING` words. The v2 → v3 upgrade keeps stored days. |
| Regression | All earlier suites: Phase 2 lifecycle, rules, modes, Spaces, migrations v1→v8, and Phase 3A measurement / baseline. |

## 2. Database

No schema change; Room stays at v8.
- Screen-on periods use the existing `usage_sessions.kind` column (`SCREEN`).
- App categories and pattern "Not now" choices are DataStore preferences.
- `MEASUREMENT_VERSION` 3, upgrading from 2, only backfills screen periods. Real device: 8 stored
  days kept, and screen periods back-filled for the 8 days Android still had records for.

## 3. Real device (Oppo CPH2691, Android 16)

The APK was installed over 0.9.1 with data kept. I didn't touch the phone's UI (it was locked and
dozing). The app's own collection ran when the notification listener rebound. I compared a pulled
copy of the database with `adb shell dumpsys usagestats`, both for 30 Sep from 00:00 to about 20:24.

| Measure | Riyo | Android | Note |
|---|---|---|---|
| Unlocks | 108 | 108 `KEYGUARD_HIDDEN` | exact |
| Screen-on periods (closed) | 138 | 139 `SCREEN_NON_INTERACTIVE` | Riyo collected about 1 min before the dumpsys read; the screen was on at collection |
| App sessions today | 486 | — | per-app totals were validated against Android in Phase 3A |
| Quick checks (unlocked, < 60 s) | 40 | — | derived |
| Unlocks within 5 min of the last screen-off | 89 | — | derived |
| App-to-app switches | 352 | — | see §5 |
| Longest single-app stretch | 33 min | — | derived |
| Day parts (min): morning / afternoon / evening / late night | 160 / 171 / 58 / 106 | — | |
| Patterns | "Not enough data (4 of 5 weekdays)" | — | correct: the baseline and patterns need 5 complete weekdays |

**Home and threads:** in this copy, all 49 notifications that needed attention were already marked
Handled. Only the user's own Handled taps set that state; Riyo never does it automatically. So
Home was clear and there were no thread cards to count. Earlier today (0.9.1 copy) the same check
showed 30 open items as 14 cards, the largest holding 17 messages.

## 4. What was NOT validated on the device

- **The redesigned Srio screen, the Thread screen and the masked cards were not viewed on the
  phone.** I didn't use the phone's UI. They're covered by unit tests and a successful build, not
  by a visual check.
- The live "same sender, count goes 4 → 5" acceptance needs a new message arriving while Home is
  watched.
- Opens after notifications: the setting is off on the device (it's opt-in), so it wasn't measured.
- Time available and patterns: the baseline is still forming (4 of 5 weekdays), so neither is shown
  yet. That's the intended behaviour until then.

## 5. Known limitations and honest notes

- **Switches** count an app → home screen → another app within 60 s as one switch, because the
  home screen isn't app use. The count is high on a heavily used day (352 across 486 sessions). It
  measures movement, not distraction.
- **Categories:** many apps don't declare one. They show as "Not categorised" until the user says,
  and Srio doesn't guess. "Communication / Money / Shopping" evidence comes from Riyo's own stored
  notifications (at least 3 of that kind).
- **Riyo's own use** is shown separately and excluded from where time went. During development
  it's high because of testing.
- **Trends beyond 14 days** show screen time only; quick checks and the longest stretch need kept
  sessions (14 days). Longer trends of those would need an additive `usage_days` migration, which
  is deliberately deferred.
- Pattern [Yes] opens Modes; Riyo doesn't schedule or switch modes itself, and doesn't silence the
  phone.
