# Phase 2A exit audit: Trustworthy Evidence

Date: 2026-10-05. Device: OnePlus 13R (real data). Authority: Freeze v1.0 §26 / §48 2A exit, owner decisions D1–D13
(docs/PHASE2A_PLAN.md §14 onwards).

Builds: 0.38.0 → 0.38.3 validated on the device. **0.38.4** (outbox wake fix; found by the gate, delay-only defect)
installed after the soak.

| # | Exit criterion | Evidence | Result |
|---|---|---|---|
| 1 | Envelope, schema allowlist, deterministic opaque IDs | `EvidenceCoreTest` | PASS |
| 2 | Coverage registry; precedence NOT_PERMITTED → SOURCE_UNAVAILABLE → NOT_OBSERVED → DELAYED → UNKNOWN; UNKNOWN never stored | `EvidenceCoreTest`; device timeline (0.38.3) | PASS |
| 3 | Consent registry; read-time check; revocation purges, blocks reads and survives replay; location non-grantable (D1) | `EvidenceRepositoryTest.revocation_…`, `…location_…` | PASS |
| 4 | Retention inherits the source ceiling (D2, D5); completed work deleted at once; bounded retry (D3) | `…nothingOutlivesItsSource_…`, `…failingWork_…`, `…aSourceWrite_…` | PASS |
| 5 | Durable outbox in the same transaction as the Phase 1 write (Freeze §28.2); never fails a Phase 1 write | `…aSecondWriteToAQueuedUnit_…`, `EvidenceMigrationTest`; device traffic | PASS |
| 6 | Process death: no durable work lost; recovery = rebuild | `…processDeath_…`; device force-stop (0.38.0); device OEM kills overnight (4 restarts, one repair `added=5 changed=1`) | PASS |
| 7 | Replay idempotent; rebuild = incremental; drift detected and repaired | `…replayIsIdempotent_…`, `…rebuild_equalsIncremental`, `…drift_…`, `…currentHourWork_…`, `…aNewWrite_wakes…` | PASS |
| 8 | Dio evidence content-free (text, name, amount never stored) | `…aNotificationWithTextNameAndAmount_…` | PASS |
| 9 | Fio aggregated evidence; no durable per-check records (D6); quiet only inside COVERED (D7 wording is 2C-1) | `…noDurablePerCheckRecords`, `…unobservedTime_isNeverQuiet`; device ATTENTION_WINDOW +11 overnight | PASS |
| 10 | Lio confirmed Moments only; place-derived prompts excluded; deletion propagation, links UNAVAILABLE | `…aDeletedMoment_…`; `EvidenceCoreTest` Lio exclusion | PASS |
| 11 | Permission loss recorded as NOT_PERMITTED, never quiet | Device: Usage access off/on 19:31:04–19:36:24 matched Android (0.38.2+); `…usageAccessOffThenOn_…` | PASS |
| 12 | Interruptions >5 min NOT_OBSERVED (D11) | Device soak: Dio NOT_OBSERVED 00:00–04:38 and 04:38–06:43, matching Phase 1's own record | PASS |
| 13 | No location: no location API in Phase 2 code, no PlaceStay emitter, PLACE_STAY 0 (manifest check waived, D1) | `EvidenceMigrationTest.phase2Sources_…`; device PLACE_STAY 0 | PASS |
| 14 | Erase Everything leaves no Phase 2 row; an interrupted Erase resumes | `…eraseEverything_…`; `EvidenceEraseDeviceTest` on real SQLCipher (emulator only) | PASS |
| 15 | Explain: debug Diagnostics (counts, coverage per day, interval timeline, permission changes, link states, queue) | Device 0.38.3 | PASS |
| 16 | Migration 17 → 18 on the real encrypted database, data kept | Device install over 0.37.7; `EvidenceMigrationTest` | PASS |
| 17 | Phase 1 behaviour unchanged | Device soak 19:51–06:45: 0 crashes, tidy 41, relay 22, catch-up after every restart | PASS |

**Defects found during 2A validation (all fixed before 2A closed):** current-hour work dropped before publishing
(0.38.1); permission changes sampled lazily (0.38.2); Diagnostics could not explain intervals (0.38.3); a new write not
waking a waiting unit (0.38.4).

**Open, not a 2A item:** Phase 1 reliability under the phone's battery management (about 6.5 h stopped overnight;
caught up afterwards; reported honestly by 2A). Recorded for the owner.

**Verdict: Phase 2A is CLOSED (2026-10-05 07:20).** 0.38.4 (versionCode 69) installed and confirmed running: no crash, listener connected, relay active.

Gate note: on 2026-10-05 two clean runs hit `RiyoUiTest.homeFlow_…` timing out on its 10 s settings wait after a cold `clean` start; the test passes alone, the class passes alone, and the full suite passed 1053/0 on the same commit (and on 2026-10-04). It is a load-dependent harness timing issue, to be hardened separately.
