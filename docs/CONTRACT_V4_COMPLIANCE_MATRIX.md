# Contract V4 — Compliance Matrix (Phase 1 validation build)

> **2026-10-04: Phase 1 closed on build 0.37.7.** The final row-by-row verdicts are in `PHASE1_EXIT_AUDIT.md`; this matrix is the 0.32.1 snapshot, kept as history.

Build: **0.32.1** (versionCode 43), commit `840b299`, debug APK SHA-256
`4c97a88c62379a075cb7e599880fe8f7b448629357367fc84970779d89093877`.

Status key:
- **PASS**: implemented and covered by automated tests that pass on this build.
- **OPEN**: not implemented, pending a product decision or an audit; nothing was invented to fill it.
- **DEVICE**: device validation required. The automated part passes, but the behaviour depends on a real phone, OEM or
  launcher, and **has not been performed**.

A row can be PASS for the code and DEVICE for the real-phone behaviour; both are listed.

Automated gate: `clean testDebugUnitTest lintDebug assembleDebug` gave **907 tests, 0 failures, 0 errors, 21 skipped**.
The skipped tests are 18 screenshot generators (opt-in with `-PriyoScreens`) and 3 tests that need a database pulled from
a real phone (opt-in with `-PriyoRealDb`). Lint reported 0 errors and 30 warnings. No INTERNET permission (verified with aapt2).

| # | Contract item | Status | Evidence (automated) | Device check |
|---|---|---|---|---|
| D1.1 | Relay per app, off by default | PASS | `RelayPolicyTest.relayIsPerApp_offByDefault` | — |
| D1.2 | ALERT only for Now or the safety floor; kept-quiet and promotions never relayed | PASS | `RelayPolicyTest.alertOnlyForNowOrSafetyFloor`, `keptQuietAndPromotions_areNeverRelayed` | — |
| D1.3 | Post and confirm before clearing the original (reg. 16) | PASS / DEVICE | `RelayDeliveryTest.regression16_*` | C1, C2 (Android 14/15) |
| D1.4 | Never re-post the same instance (reg. 17) | PASS / DEVICE | `RelayDeliveryTest.regression17_*`, `RelayPolicyTest.sameInstance_*` | C3, C5 |
| D1.5 | No launcher badges, no setNumber (reg. 15) | PASS / DEVICE | `RelayDeliveryTest.regression15_noLauncherBadgeCount` | D1–D4 |
| D1.6 | Tap opens the source, else the launcher, else Riyo detail | PASS / DEVICE | code path `RelayPoster.open`; no automated assertion of OEM intent delivery | C4 |
| D1.7 | Riyo-originated notifications enumerated | PASS | channels: trust, relay ×2, reminders, moments, calm summary, focus; all badges off | D1–D4 |
| D2.1 | Passive actions never HANDLED (reg. 6, 7, 8) | PASS / DEVICE | `SourceLifecycleTest.regression6_8_*`, `NotificationLifecycleTest.t04*`, `t12*`, `t14*` | E1–E5 |
| D2.2 | Tap/swipe leaves the Home flow; stays in Centre; obligation stays | PASS / DEVICE | `SourceLifecycleTest.tappedOrSwiped_*`, `anUnresolvedObligationStaysOnHomeAfterATap`, `t07*` | E1–E3 |
| D2.3 | App clear = "Removed by App", no state change | PASS / DEVICE | `NotificationLifecycleTest.t04_t05_t06_*` | E4 |
| D2.4 | App visit: bundle entries cleared, ALERTs stay | PASS / DEVICE | `NotificationLifecycleTest.aRiyoOnlyApp*` (regression 7) | E5 |
| D2.5 | Words handled / seen / read never used for a disposition | PASS | `SourceLifecycleTest.tappedOrSwiped_*` (label scan) | — |
| D3.1 | Handled zero learning (reg. 9) | PASS | `ThreadRepositoryTest.handledClosesEveryMemberAndLearnsNothing`, `PersonalLearningTest.handledTeachesNothing_*` | — |
| D3.2 | 👍 +3, Pin +2, Not important −3, no stacking | PASS | `PersonalLearningTest`, `PrePhase3RepositoryTest.pinningTeaches*` | — |
| D3.3 | No untouched −0.3 (reg. 10) | PASS | `InstanceRegressionTest.regression10_noUntouchedPenalty` | — |
| D4.1 | Three-rule transition logic | PASS / DEVICE | `InstanceRegressionTest` (7 tests) | F1–F3 |
| D4.2 | (a) time-critical stage, (b) failed/cancelled, (c) priority rise, (d) new distinct ask | PASS / DEVICE | `regression13_*`, `aNewDistinctAskStartsANewInstance_aRepeatDoesNot` | F2 |
| D4.3 | (e) amount/deadline (OD-1, decided 2026-10-04) | **IMPLEMENTED (0.34.0)** | no threshold; amount/deadline changes and first appearances update in place; dated payment obligations surface T-3…T-1 once per local day and T-0 NOW (`Obligations`); `Od1ObligationTest` (A–P), `ContractV4FixesTest.amountOrDeadlineChange_*`; see `CONTRACT_V4_OPEN_DECISIONS.md` | — |
| D4.4 | Same-stage update in place (reg. 14) | PASS / DEVICE | `regression14_sameStageUpdateUpdatesInPlace` | F3 |
| D4.5 | COMPLETED settles; removed from Now (reg. 12) | PASS / DEVICE | `regression12_eventCompletionRemovesNow` | F4 |
| D4.6 | Newer OTP supersedes older | PASS / DEVICE | `aNewerCodeSupersedesTheOlder` | F5 |
| D4.7 | Promotion: no event, no instance, never escalates, at arrival **and backfill** (reg. 11) | PASS / DEVICE | `regression11_*`, `ContractV4FixesTest.backfill_aPromotionNeverGainsAnEvent` | F6 |
| D5.1 | Retention table | PASS | `StoragePrivacyTest.retentionTable` | — |
| D5.2 | Per-sender identifiers hashed; raw never persists (reg. 18) | PASS / DEVICE | `StoragePrivacyTest.regression18_*`, `sourceDays_perSenderRowsHoldOnlyAHash` | I3, I4 |
| D6 | Erase Everything complete, verified, onboarding, capture paused (reg. 19) | PASS / DEVICE | `StoragePrivacyTest.regression19_*` | H1–H4 |
| D7.1 | Encrypted by default; no plaintext fallback (reg. 20) | PASS / DEVICE | `EncryptedStorageTest` (4 tests) | A1–A6 |
| D7.2 | Key survival across reboot, lock-screen change and OEM battery management (launch gate) | **DEVICE** | cannot be tested in Robolectric | A1–A4 |
| D8 | Worth It on explicit evidence only, factual wording, current state | PASS | `Phase4TruthTest` (Worth It), `AsksWorthTest`, `ContractV4FixesTest.worthItCounts_*` | — |
| D9.1 | Unknown ≠ OK; never "Nothing needs you" while blind (reg. 1, 2) | PASS / DEVICE | `VisibilityTest.unknownListenerStateIsNeverHealthy`, `RiyoUiTest` blind-state tests | B4 |
| D9.2 | PAUSED distinct (reg. 3) | PASS / DEVICE | `VisibilityTest.pausedIsItsOwnState_*` | B5 |
| D9.3 | 10/30-minute ladder (reg. 4) | PASS / DEVICE | `VisibilityTest.recoveryLadder_*`, `gapNotice_*` | B2 |
| D9.4 | One trust notification per loss (reg. 5) | PASS / DEVICE | `VisibilityTest.trustNotification_*`, `VisibilityRepositoryTest` | B3 |
| D10.1 | No text, amounts, counterparties or merchants in collapsed Home cards (reg. 22) | PASS / DEVICE | `Phase4TruthTest.regression22_*`, `PrivacyPresentationTest`, `LioUiTest` | G4 |
| D10.2 | Hide names on Home: notification cards | PASS / DEVICE | `Phase4TruthTest.hideNamesOnHome_*` | G1, G3 |
| D10.3 | Hide names on Home: Life Moment cards | PASS / DEVICE | `ContractV4FixesTest.hideNamesOnHome_lifeMomentCardsShowNoName` | G2 |
| D11 | Learned / Rules / Profile split; Insights dissolved; suggestions in the Centre only | PASS | compile-level removal; UI suite green | — |
| D12 | Back-stack rules | PASS / DEVICE | code in `Nav.tab` and `Nav.external`; **no dedicated automated navigation test** | manual |
| Inv. 8 | Every claim carries provenance and confidence | **IMPLEMENTED (0.37.0)** | exhaustive audit `INVARIANT8_AUDIT.md` (2026-10-04); all findings fixed; `Invariant8FixesTest` (7); wording not yet observed on a device | — |
| Spio | No Handled / Needs You aggregates | PASS | `NotificationSignalTest`, `SpioMapTest` | — |
| Trio | No Calm without evidence; confidence on Home (reg. 21) | PASS | `Phase4TruthTest.regression21_*` | — |
| DB | Migration chain v2 → v17, and 16 → 17 schema | PASS / DEVICE | `MigrationTest.appOpensAnUpgradedV02DatabaseAndReadsEveryRow` (real Room, all migrations), `StoragePrivacyTest.migration16To17_*`, plus per-step tests | I1–I4 (`MigrationTest.realV02DeviceDatabaseUpgradesWithoutLoss` skipped: needs a pulled DB) |

## The four post-0.32.0 fixes: regression coverage

| Fix | Test | Result |
|---|---|---|
| 1. Hide names → Life Moment cards | `ContractV4FixesTest.hideNamesOnHome_lifeMomentCardsShowNoName` | PASS |
| 2. Withdrawn feedback stops counting | `ContractV4FixesTest.worthItCounts_followTheCurrentFeedback_notTheHighestEver` | PASS |
| 3. Promotion exclusion during backfill | `ContractV4FixesTest.backfill_aPromotionNeverGainsAnEvent` (stub extractor proves the processor rule) | PASS |
| 4. No invented (e) threshold | `ContractV4FixesTest.amountOrDeadlineChange_isNotTreatedAsMeaningfulUntilProductDecides` | PASS |

## Open items

- **OD-1** (Decision 4 (e)): **DECIDED 2026-10-04 and implemented in 0.34.0** (see `CONTRACT_V4_OPEN_DECISIONS.md`); not
  yet observed on a device.
- **Invariant 8 exhaustive audit**: **DONE 2026-10-04** (`docs/INVARIANT8_AUDIT.md`): 11 findings; all fixed in 0.37.0 (approved "fix all"; #11 and #12 needed no change).
- **No automated navigation test for Decision 12**: covered only by manual device checks.
