# Phase 3A — Validation (Behaviour: measure the phone)

Build **0.9.0 (versionCode 10)** · Room **v8** · APK `app/build/outputs/apk/debug/app-debug.apk`. Plan: `docs/PHASE_3_BEHAVIOUR_PLAN.md`.

## What shipped

**Digest removed completely** (your request):
- tab, screen, generator;
- Home's "While you were away" card;
- the "last seen" setting;
- 11 Digest tests.

Held-back items are still visible in History and in Home's "waiting quietly". The bottom bar is now **Home · Spaces · Srio · Settings**.

**Measurement:**
- Android usage events → app sessions → day summaries, stored locally in three new tables (sessions kept 14 days, day and app totals kept 180 days).
- Screen time is counted once even when two apps are on screen together (split screen, picture-in-picture). Home screen and System UI are excluded.
- Midnight split, coverage per day (partial days are marked and never used as "your usual"), and restart handling.

**"Your usual":**
- weekday and weekend separately, needing ≥ 5 weekdays or ≥ 3 weekend days;
- the median of complete days;
- today compared *at the same time of day*.

**Srio:**
- a 5-step setup (Usage access is granted by you in system Settings);
- Today, compared with your usual (or "still forming");
- where your time went, and the last 7 days;
- "Phone checks, focus time and reclaimed time: not measured yet."

**Settings → Behaviour & privacy:**
- measurement on/off, per-app detail, keep history, notification analysis (a Phase 3B switch that does nothing yet);
- Usage access status;
- Clear Behaviour history.

**Battery:** no polling, alarms, wake locks or services. Riyo reads Android's records when it's already awake: at app start, when Srio is opened, and at most every 30 minutes while the notification listener is working.

**Language:** facts only. A test forbids words like "wasted", "addicted", "should", "failed", "problem" in every Srio text.

## Automated tests

**421 run, 0 failed, 2 skipped** (the opt-in real-database tests, run separately and passing).

| New test | Covers |
|---|---|
| UsageMeasurementTest (15) | Sessions, merging, screen-off, restarts, still-open apps, exclusions, moving between an app's screens, overlap counted once, midnight, time zones, coverage, missing data, "until this time of day". |
| BaselineTest (8) | Forming, partial days excluded, weekday vs weekend, median, same-time comparison, "about the same", no judging words, durations. |
| BehaviourRepositoryTest (10) | Off means nothing is read; no access means no rows (not zeros); collection; re-collecting never double-counts; complete vs partial days; per-app off; history off; clearing; permission off then on (catches up); older rules rebuilt. |
| MigrationV8Test (4) | v7→v8 and v2→v8 keep everything; Behaviour tables have no content fields. |

## Real device (Oppo CPH2691, Android 16), what was actually done

1. **Migration.** A copy of the phone's database (v7: 324 notifications, 16 rules, 86 learning rows) was checked: before = after. Installed 0.9.0; the phone's database is now **v8**, with nothing lost.
2. **Setup.** **You** went through Srio's setup and turned on Usage access in system Settings. Riyo then started measuring and read back Android's history to **23 Sep, 7:47 PM**.
3. **Accuracy vs Android's own records.** For 29 Sep 9:13 PM → 30 Sep 7:45 PM, the top 10 apps compared with `dumpsys usagestats` totals:

| App | Android | Riyo |
|---|---|---|
| ChatGPT | 163m 47s | 163m 59s |
| WhatsApp Business | 85m 11s | 85m 13s |
| Riyo | 64m 04s | 63m 51s |
| Facebook | 63m 02s | 63m 04s |
| Groww | 28m 10s | 28m 12s |
| Google | 20m 17s | 20m 17s |
| Candy Crush | 16m 40s | 16m 40s |
| YouTube | 14m 51s | 14m 51s |
| Chrome | 9m 47s | 9m 48s |
| Home screen | 41m 37s | excluded by design |

4. **A real bug found and fixed on the device.** The first build undercounted apps that move between their own screens (WhatsApp −59 %, Facebook −74 %, Groww −85 %). When one screen of an app stopped after the next one opened, it ended the whole session. Fixed and tested, and the measurement version was bumped, so the stored days were **rebuilt automatically** from Android's records after the update. The per-app match above is after the fix.
5. **Measured days (after the fix):**

| Day | Screen time | App sessions | Complete? |
|---|---|---|---|
| Wed 23 Sep | 1h 09m | 118 | partial (measured from 7:47 PM) |
| Thu 24 | 6h 41m | 260 | ✓ |
| Fri 25 | 6h 11m | 249 | ✓ |
| Sat 26 | 8h 01m | 291 | ✓ |
| Sun 27 | 3h 08m | 194 | ✓ |
| Mon 28 | 5h 05m | 367 | ✓ |
| Tue 29 | 4h 02m | 244 | ✓ |
| Wed 30 (today) | 7h 59m so far | 465 | in progress |

   78 apps; 677 unlocks stored (not shown, for 3B).
   **Baseline:** 4 complete weekdays and 2 complete weekend days, so Srio correctly says the picture is still forming. It will compare "by this time" from the 5th complete weekday.
6. **Srio on the phone:** you opened it (it showed 5h 47m, the pre-fix figure). Behaviour & privacy correctly showed "Usage access: on". I did **not** drive the UI further because you were using the phone.

### Not validated on the device yet (needs you, or time)

- Turning Usage access off and on again (tested only in unit tests).
- A phone restart.
- Crossing midnight.
- Clearing Behaviour history.
- Turning measurement off.
- Measuring while in Focus, Work or Sleep modes: modes aren't used by 3A.
- Battery over a full day.
- Srio's screens after the fix.

## Known limitations

- Android keeps usage events for only about a week (it varies by phone maker). Older gaps can't be recovered and stay marked partial.
- Screen time = apps on screen, as Android records it. It doesn't measure intent or attention.
- Home screen time is excluded, as Android's Digital Wellbeing does.
- App sessions include very short ones (≥ 1 s); today's 465 sessions include quick switches. Phase 3B will define "phone checks" separately, using unlocks and screen-on.
- A baseline needs a week of complete days, so no comparison is shown before then.

## Phase 3B readiness

- Sessions (14 days) and notification arrival times allow notification → session correlation.
- Unlocks are already stored for phone checks.
- Modes give focus and sleep context.
- Weekday and weekend baselines exist.
- The measurement version lets rules improve without leaving wrong data behind.

**Phase 3A complete. Stopped; Phase 3B not started.**
