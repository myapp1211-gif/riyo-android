# Phone reliability re-measurement: OnePlus 13R, 24 hours after the settings change (read-only)

Compared with `docs/PHONE_RELIABILITY_BASELINE_2026-10-05.md`, using the same method. Nothing on the phone was changed,
Riyo was not reinstalled or reset, and no observation data was cleared. Riyo's code was not changed for this measurement.

Evidence labels: **[A]** read directly from Riyo's Diagnostics / health log, **[B]** read from Android through adb,
**[C]** inference, **[D]** unknown / insufficient evidence.

## 1. Measurement window

| | |
|---|---|
| Start (T0) | **2026-10-05 16:49:00 IST**, when the owner confirmed the settings change |
| End (T1) | **2026-10-06 16:49:00 IST** |
| Elapsed | **1,440 min** |
| Read at | 2026-10-06 18:55–19:04 IST (system state 18:55; Diagnostics 19:01) |

## 2. Device and environment

OnePlus 13R (CPH2691), Android 16, build `CPH2691_16.0.10.500(EX01)` [B]. Riyo **0.40.0 (versionCode 71)** for the whole
window; the same build as the baseline [B].

## 3. Settings changed by the owner (before T0)

| Setting | State |
|---|---|
| Battery → Unrestricted / allow background activity | Changed (owner) and confirmed by adb: Riyo is in the device-idle exemption list [B] |
| "Allow auto launch" | Owner reported that the phone has **no such option**. Not readable through adb: **insufficient evidence** [D] |
| Riyo locked in Recents | Changed (owner). Not readable through adb [D] |

## 4. Methodology (the same as the baseline)

- **Authoritative source:** Diagnostics → Evidence layer → Coverage · DIO (the 2A D11 rule: COVERED = listener alive,
  NOT_OBSERVED = not seeing notifications). This is the same source and the same definition as the baseline. The
  denominator is wall-clock minutes.
- **Window split:**
  - 5 Oct after T0 = the final 5 Oct total minus the T0 snapshot (COVERED about 352 / NOT_OBSERVED 656 at 16:49:00,
    recorded at T0).
  - 6 Oct = the Diagnostics "today" timeline, cut at 16:49:00.
- **Secondary source:** Riyo's `files/pilot/health.log` (read through `run-as`), using the events `gap_reconciled`,
  `app_start`, `listener_connected` and `backfill`. It holds counts and durations only, never notification content.
- **System state:** the same adb reads as the baseline (`deviceidle whitelist`, `am get-standby-bucket`, `appops`,
  `dumpsys netpolicy`, `cmd app_hibernation`, `dumpsys activity processes`, `service list`).
- **Fully observed hour:** a local clock hour with no NOT_OBSERVED minute (the 2C-1 definition).

## 5. Raw measurements [A]

**Coverage · DIO day totals (Diagnostics, 19:01):**

| Day | COVERED | NOT_OBSERVED |
|---|---|---|
| 6 Oct (to 18:58) | 670 min | 468 min |
| 5 Oct (final) | 739 min | 700 min |

**Window arithmetic:**

| Part | COVERED | NOT_OBSERVED |
|---|---|---|
| 5 Oct 16:49 → 24:00 (431 min) | 739 − 352 = **387** | 700 − 656 = **44** |
| 6 Oct 00:00 → 16:49 (1,009 min) | **552** | **457** |
| **Window (1,440 min)** | **939** | **501** |

**Observed coverage = 939 / 1,440 = 65%.** Fio (Android usage history) stayed COVERED throughout, the same as in the baseline.

**6 Oct timeline (Diagnostics), NOT_OBSERVED intervals up to T1. Every one is reason `UNEXPLAINED`:**

| # | Interval | Duration |
|---|---|---|
| 1 | 00:08:13–00:21:39 | 13 min |
| 2 | 01:16:47–01:30:57 | 14 min |
| 3 | **01:33:34–06:28:35** | **295 min (4 h 55 m)** |
| 4 | 06:42:20–06:53:40 | 11 min |
| 5 | 07:00:01–07:32:09 | 32 min |
| 6 | 07:59:34–08:12:28 | 13 min |
| 7 | 08:29:37–08:41:26 | 12 min |
| 8 | 10:08:29–10:20:04 | 12 min |
| 9 | 14:23:54–14:50:23 | 26 min |
| 10 | 15:17:14–15:33:27 | 16 min |
| 11 | 16:04:19–16:15:47 | 11 min |

The interval after T1 (16:50:15–17:01:56, 12 min) is outside the window and not counted.

**5 Oct after T0:** 44 min NOT_OBSERVED. Diagnostics shows only today's interval timeline, so these intervals are taken
from the health log. It records `gap_reconciled` for about 23:11–23:32 (two overlapping reconciles, 11 m + 19 m) and
about 23:39–23:52 (13 m), which together account for about 34 of the 44 minutes [A]. Where the remaining ~10 minutes
fall cannot be established [D].

## 6. Before/after comparison

| Metric | Baseline before settings | 24 h after settings | Change |
|---|---|---|---|
| Overall coverage | 41% (539 / 1,303 min, 4 Oct 18:29 → 5 Oct 16:14) | **65%** (939 / 1,440 min) | +24 points |
| Fully observed hours, 00:00–16:00 | 1 (09:00) | **4** (09:00, 11:00, 12:00, 13:00) | +3 |
| Interruptions | about 20 (16 on 5 Oct plus 4 or more on 4 Oct) | **13 or more** (11 on 6 Oct to T1, plus at least 2 on 5 Oct evening) | fewer |
| Longest interruption | about 23:5x → 06:43 (about 6 h 50 m; stopped, then frozen) | **01:33 → 06:28 (4 h 55 m)** | shorter, still long |
| Daytime freeze pattern | every 30–60 min, 11–26 min each (14 freezes, 06:43–15:48) | 7 interruptions 07:00–16:49 (11–32 min), clustered 07:00–08:41; one unbroken run of **4 h 04 m** (10:20–14:24) | reduced, not stopped |
| Overnight interruption | process not running until 04:38, frozen until 06:43 | one block 01:33–06:28, plus short ones at 00:08, 01:16 and 06:42 | shorter |
| Battery optimisation | ON (not exempt) | **OFF** (`user,com.riyo.app` in the idle whitelist) [B] | changed |
| Standby bucket | 10 ACTIVE | **5 EXEMPTED** [B] | changed |
| Background activity / data | allowed / not restricted | allowed / not restricted [B] | same |
| Freeze exemption | `isFreezeExempt=false` | `isFreezeExempt=false` [B] | same |
| HANS / freezer | `IOplusHansFreezeManager` present | `oplus.hans.IHansComunication` and `oplus_freeze` (`IOplusHansFreezeManager`) present [B] | same |
| Auto-launch | insufficient evidence | **insufficient evidence** (owner: no such option) [D] | — |

## 7. Interruption analysis

- **Daytime (07:00–16:49):** 7 interruptions, 122 min in total. Three of them (07:00, 07:59, 08:29) fall in the early
  morning, right after the overnight block. From 08:41 to 16:49 there were 4 interruptions; the baseline had
  roughly one every 30–60 minutes over the same hours. **The 30–60 minute pattern is reduced, not gone** [A].
- **Durations:** daytime interruptions are still 11–32 min, the same 11–26 min band as before (one 32 min) [A]. This
  shape matches a freeze-and-thaw cycle more than a crash [C].
- **Overnight:** one 4 h 55 m block (01:33–06:28). The health log has **no `app_start`** between 00:00 and 07:34, so the
  process was not restarted when coverage resumed at 06:28 [A]. That points to the process being paused or frozen
  rather than killed during that block [C].
- **Morning restart:** `app_start` and `listener_connected` at 07:34:17 show that the process was started again then [A].
  This means it had stopped at some point after 06:53; the exact time and cause cannot be established [D]. The baseline
  shows the same 07:34 restart on 5 Oct [A].
- **Riyo's own logic:** Riyo labels every gap `UNEXPLAINED`; it does not choose to stop listening. Every gap was
  reconciled afterwards: 15 `gap_reconciled` events since T0, and the shade was compared again each time [A]. No
  crash is recorded in the health log [A].

## 8. System-state evidence [B]

Read at 18:55 and 19:04 IST on 6 Oct:

| Item | Reading |
|---|---|
| deviceidle whitelist | `user,com.riyo.app,10056` |
| Standby bucket | 5 (EXEMPTED) |
| App ops | `RUN_ANY_IN_BACKGROUND: allow`; `GET_USAGE_STATS: allow` |
| Background data | `Restrict background: false` |
| Hibernation | false |
| Process | pid 6000, `isFreezeExempt=false`, `isFrozen=false` at read time |
| HANS | `oplus.hans.IHansComunication` and `oplus_freeze` (`IOplusHansFreezeManager`) services present |

Not established: whether HANS froze Riyo during each interval. Android exposes no freeze history, so the link to HANS is
an inference from the presence of the freezer, the non-exempt state and the 11–30 min freeze-and-thaw shape [C].

## 9. Assessment against the existing 2C-1 coverage rule (80% per day; unchanged)

- **6 Oct to 16:49:** 552 / 1,009 = 55%. Full 6 Oct day so far (to 18:58): 670 / 1,138 = 59%.
- **Window:** 65%.
- No day in the window reaches 80%. **NOT YET.**

## 10. Conclusion

1. **Did the settings materially improve reliability?** Yes [A/B]. Coverage went from 41% to 65%. Fully observed hours
   went from 1 to 4. Battery optimisation is off and the standby bucket is now EXEMPTED.
2. **Did the 30–60 minute daytime freezing stop?** No. It **reduced**: one 4-hour unbroken run, but still 7 daytime
   interruptions of 11–32 min [A].
3. **Is coverage plausibly sufficient for the 80% rule?** **Not yet.** 65% overall, and 55–59% on 6 Oct. The single
   overnight block (295 min) is about 60% of all unobserved minutes; without it the day would be close to 80%, but it
   happened [A/C].
4. **Is the phone suitable for 2C-1/Q8 product-test evidence?** **Not ready.** At this rate C1–C3 would still be
   suppressed by the coverage rule [C, from A].
5. **Is the failure the phone/OS rather than Riyo's observation logic?**
   - Most likely the phone/OS [C]. Every gap is `UNEXPLAINED` from Riyo's side, Riyo stays alive and resumes without a
     restart (except at 07:34), and Riyo is still not freeze-exempt under an active OEM freezer [A/B].
   - This cannot be proven through adb [D].

## 11. Recommended next action

1. Keep observing without changes for **another 24–48 h**. One day is a small sample, and the overnight block decides
   most of the result.
2. The owner looks on the phone for any remaining OnePlus battery options for Riyo, such as sleep or standby
   optimisation. These are owner actions; the engineer does not change system settings.
3. Plan Q8 on testers' phones, not on this OnePlus alone. Treat coverage below 80% as an expected tester-phone
   condition; the existing rule already handles it by suppressing C1–C3.
4. Any Riyo-side mitigation for OEM freezers is a product decision for the owner and is not proposed here.

No system settings were changed, and Riyo was not reinstalled, reset or cleared for this measurement.
