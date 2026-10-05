# Phase 2A normal-use soak (OnePlus 13R, 0.38.3, 2026-10-04 19:51 → 2026-10-05 06:45)

Read-only check, run at 06:44–06:47 at the owner's request ("run the soak now"; the 08:30 scheduled run was cancelled).
Counts and times only.

| # | Check | Result | Verdict |
|---|---|---|---|
| 1 | Version, process | 0.38.3 / 68, running | PASS |
| 2 | Crashes; dropped work | 0 Riyo crashes; no `evidence_work_dropped` | PASS |
| 3 | Phase 1 overnight | shade_tidied 41, relay 22 (13 posted, 4 skipped), backfill 5. App starts 21:51, 22:06, 22:59, 04:38 (OEM kills), each followed by listener_connected and catch-up. Gaps recorded by Phase 1: 21:27–21:44 (17m), 22:07–22:24 (17m), 22:45–22:58 (13m), ~23:00–23:52 (52m), 04:39–06:43 (124m), plus the unobserved stretch until the 04:38 restart | PASS (Phase 1 behaviour unchanged; see note) |
| 4 | Evidence layer (Diagnostics) | NOTIFICATION_SUMMARY 1196 → 1256; DIGITAL_EVENT_SUMMARY 23 → 24; ATTENTION_WINDOW 264 → 275 (the 11 hours 19:00–06:00); QUIET_PERIOD 54 → 56; LIFE_MOMENT 0; PLACE_STAY 0. Queue 4 (COVERAGE 1, DIO_NOTIF 2, FIO_USAGE 1), all attempts 0, no error class. Restart reconcile at 04:38: added=5 changed=1 tombstoned=0 | PASS |
| 5 | Coverage honesty (D11) | Dio today: NOT_OBSERVED 00:00–04:38:21 (UNOBSERVED), COVERED 04:38:21–04:38:22, NOT_OBSERVED 04:38:22–06:43:21 (UNEXPLAINED), COVERED from 06:43:21. Dio 2026-10-04: COVERED 221m, NOT_OBSERVED 108m. Fio today COVERED 00:00–06:43:30 (Android usage history). Permission changes: only the known test stretches of 2026-10-04 | PASS |

**Verdict: 2A soak: PASS.**

Note (Phase 1, not 2A): the phone's battery management stopped Riyo for about 6.5 h overnight and four shorter evening
stretches. Phase 1 recorded each as unobserved and caught up afterwards; 2A reported every stretch as NOT_OBSERVED, never
as observed or quiet. This is a Phase 1 reliability item for the owner (battery "smart mode").
