# Phone reliability baseline: OnePlus 13R, 2026-10-05 (read-only)

Device: OnePlus 13R (CPH2691), Android 16, build `CPH2691_16.0.10.500(EX01)`. Riyo 0.40.0 (versionCode 71).
Nothing on the phone was changed. Every value below was read with adb or from Riyo's Diagnostics; none is estimated
unless marked.

## 1. Current baseline (16:11)

| Item | Reading | Source |
|---|---|---|
| Battery optimisation | **ON** (Riyo is not in the device-idle exemption list) | `dumpsys deviceidle whitelist` |
| App standby bucket | **10 = ACTIVE** (best) | `am get-standby-bucket` |
| Background activity (Android) | allowed (`RUN_ANY_IN_BACKGROUND: allow`) | `appops` |
| Background data | not restricted (uid 10056 not on the deny list; Data Saver off) | `cmd netpolicy` |
| Unused-app hibernation / auto-revoke | off / default | `cmd app_hibernation`, `appops` |
| Freezer | **not freeze-exempt** (`isFreezeExempt=false`); OnePlus freezer **HANS** present (`IOplusHansFreezeManager`) | `dumpsys activity processes`, `service list` |
| ColorOS "Allow auto launch" | **Insufficient evidence** (not readable through adb) | — |

## 2. Evidence: coverage since Phase 2A began observing (4 Oct 18:29:43 → 5 Oct 16:14:51)

Authoritative source: 2A Dio coverage in Diagnostics (Phase 1 blind periods; D11 rule).

| Day | Observed (COVERED) | Not observed | Coverage |
|---|---|---|---|
| 4 Oct (18:29–24:00) | 221 min | 108 min | 67% |
| 5 Oct (00:00–16:14) | 318 min | 656 min | **33%** |
| **Total window (1,303 min)** | **539 min** | **764 min** | **41%** |

- **Interruption events:** 16 on 5 Oct (00:00–04:38 process not running; 04:38–06:43 frozen; then 14 freezes between
  06:43 and 15:48 of 11–26 min each), plus 4 or more on 4 Oct (17 m, 17 m, 13 m, 52 m in Riyo's log).
- **Longest:** about 23:5x on 4 Oct → 06:43 on 5 Oct, almost continuous: process stopped until 04:38, then frozen until
  06:43 (1 s observed in between).
- **Pattern:** not only overnight. During the day Riyo was frozen roughly **every 30–60 minutes** (08:03, 10:14, 10:54,
  11:36, 12:29, 13:13, 13:32, 13:51, 14:07, 14:26, 15:01, 15:31).
- **Covered hours (2C-1 definition: a whole hour fully observed):** on 5 Oct only **1** local hour (09:00–10:00) was
  fully observed between 00:00 and 16:00.
- Fio (Android usage history) stayed COVERED the whole time (974 min on 5 Oct), because Android records usage while
  Riyo is frozen.

## 3. Impact on Mirror validation

At this behaviour no day reaches the **80% coverage rule** for notifications (5 Oct: 1 fully covered hour). C1–C3 would
be suppressed every week, and the Mirror would show "Riyo had limited visibility into part of this week." C4/C5 (phone
checks) are largely unaffected. A Q8 product test on this phone in this state would not be representative of the Mirror.
This is a material risk to 2C-1 validation.

## 4. Recommended settings (for the owner to change; Riyo's engineer does not change system settings)

1. **Settings → Apps → Riyo → Battery usage → "Unrestricted"** (ColorOS: "Allow background activity" ON). This removes
   battery optimisation.
2. **Same page → "Allow auto launch" ON**, so ColorOS may restart Riyo after stopping it.
3. Optional: **lock Riyo in Recents** (pull down on its card → lock) so memory cleanup does not stop it.

Re-measure about 24 hours after the change with the same method, and compare with this baseline.

## 5. No automatic system changes were made.
