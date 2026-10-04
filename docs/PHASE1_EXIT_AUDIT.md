# Phase 1 exit audit against Contract V4 (2026-10-04, final build 0.37.7)

**Final build:** Riyo **0.37.7** (versionCode 64), commit `72d0578`, app APK SHA-256
`b77e98751b9662e27e554f3a0742187f29d115cc56cb1a5100231fd60286d810`; installed on the OnePlus 13R (CPH2691, Android 16)
after its passing check (one listener binding). Earlier rows name the build they were observed on (0.37.0–0.37.7).
**Automated check (sequential, 0.37.7):** 1021 tests, 21 skipped (18 screenshot generators, 3 real-database tests), 0 failures;
lint 0 errors; no INTERNET permission.
**Gate source:** `RIYO_CONTRACT_V4.md` (Decisions 1–12, Engineering MUST / MUST NOT, Deferred, Final Invariants) and the
Phase 1 exit list (`PHASE1_FINAL_ENGINEERING_REVIEW.md` §24).
**Evidence:** `PHASE1_DEVICE_VALIDATION.md` (sessions 1–24), `PHASE1_GATE_EVIDENCE.md`, `CONTRACT_V4_COMPLIANCE_MATRIX.md`,
`INVARIANT8_AUDIT.md`, `PEOPLE_COUNTS.md`.

Each row carries exactly one verdict: **PASS**, **FAIL**, or **N/A** with the documented reason. "Device" means the
OnePlus unless the emulator is named; Erase Everything is run only on the emulator by standing instruction (it would wipe
the tester's data).

## Product decisions recorded for this audit

- **OD-1 and PD-4 device validation moved to Phase 2** (tester, 2026-10-04: "we can add this to phase 2 the OD 1 and PD 4").
  The OD-1 behaviour is implemented and unit-tested (`Od1ObligationTest` A–P); its real-bill observation (card payment due
  Wed 2026-10-07) and the normal-use wording/duplicate watch (PD-4) become Phase 2 validation items.
- **Optional hardening, not exit-blocking** (tester, 2026-10-04): real battery-only Doze; relay death between post and
  confirm on the device.
- **F5 (newer OTP supersedes)**: N/A on Android 15+ (tester, 2026-10-04): Android hides OTP words from Riyo.

## Decision 1: Relay

| Requirement | Verdict | Evidence |
|---|---|---|
| Relay per app, off by default | PASS | `RelayPolicyTest.relayIsPerApp_offByDefault` |
| ALERT only for Now or the safety floor; kept-quiet and promotions never relayed | PASS | `RelayPolicyTest.alertOnlyForNowOrSafetyFloor`, `keptQuietAndPromotions_areNeverRelayed` |
| Post and confirm before clearing the original | PASS | `RelayDeliveryTest.regression16_*`; device: process death after a confirmed post, no loss (session 7) |
| Never re-post the same instance | PASS | `RelayDeliveryTest.regression17_*`, `RelayPolicyTest.sameInstance_*`; F3 on device: no new Riyo notification on an update |
| Relay behaviour on Android 14/15, device checks C1–C5 | N/A | Contract V4 **Deferred**: "Relay behaviour on Android 14/15 and OEM listener-death behaviour pending device validation" |
| No launcher badges, no `setNumber` | PASS | `RelayDeliveryTest.regression15_*`; device D4 (session 24): Riyo's live channels `relay_now_v2`, `relay_bundle_v2`, `riyo_trust_v1`, `riyo_calm_summary_v2` all `mShowBadge=false`; old badge channels `mDeleted=true`; posted notifications `number=0` |
| Badges on Pixel, Samsung, Xiaomi launchers (D1–D3) | N/A | Other-OEM matrix is post-Phase-1 hardening (§24 "can follow Phase 1"; OEM guidance deferred by product, SD decisions) |

## Decision 2: Passive source actions

| Requirement | Verdict | Evidence |
|---|---|---|
| A passive action is never Handled; never labelled handled/seen/read | PASS | `SourceLifecycleTest.regression6_8_*`, label scan; History on device shows "Opened in App", "Cleared in notification shade", "Removed by App" (session 24) |
| Tap/swipe leaves the Home flow, stays in the Centre/History; an unresolved obligation or open ask stays on Home (E1–E3) | PASS | Device (0.37.6–0.37.7): E1 tap on Riyo's Messages relay → "Opened in App", left Home; E2 swipe → "Cleared in notification shade", left Home; E3 "Asha · Open request" stayed. Defects found on the way and fixed: duplicate-delivery mislabel (0.37.6), over-tidy of an open request (0.37.6), swipe racing the store (0.37.7) |
| App clears its own notification: no state change, "Removed by App" (E4) | PASS | Device (0.37.7): Phone app cancelled its missed call itself (reason 8); "Removed by App"; the item stayed on Home |
| Visiting a relayed app clears bundle entries, ALERTs stay (E5) | PASS | Device (0.37.6): Messages opened 16:23:11; Riyo removed its Messages relay 16:23:35 |

## Decision 3: Handled learning

| Requirement | Verdict | Evidence |
|---|---|---|
| Handled teaches nothing; no stacked −2; no untouched −0.3; one action one effect | PASS | `ThreadRepositoryTest.handledClosesEveryMemberAndLearnsNothing`, `PersonalLearningTest`, `InstanceRegressionTest.regression10_*` |

## Decision 4: Meaningful transition and attention lifecycle

| Requirement | Verdict | Evidence |
|---|---|---|
| Five instance-end reasons; three-rule transition logic | PASS | `InstanceRegressionTest` (7) |
| (a) time-critical stage, (b) failed/cancelled, (c) priority rise, (d) new distinct ask | PASS | `regression13_*`; device F1–F2 (session 24): booked → assigned → arriving moved one ride item to NOW |
| Same-stage update in place | PASS | `regression14_*`; device F3: "4 updates", same item |
| Completed settles and leaves Now; History keeps it | PASS | `regression12_*`; device F4: gone from Home, five updates in History |
| Newer OTP supersedes older | N/A | Product decision 2026-10-04: Android 15+ hides OTP text from Riyo; observed "Messages · Notification", no event, not on Home (F5) |
| Promotion: no event, no instance, at arrival and backfill | PASS | `regression11_*`, `backfill_aPromotionNeverGainsAnEvent`; device F6: probe kept out of Home, no event |
| (e) amount/deadline, dated obligations T-3…T-0 (OD-1), implementation | PASS | `Od1ObligationTest` (A–P), `ContractV4FixesTest.amountOrDeadlineChange_*`; device: "PhonePe · Card payment · Wed" in NEXT at T-3 |
| OD-1 real-bill lifecycle Mon–Wed; PD-4 one bill across apps in normal use | N/A | Moved to Phase 2 validation (product decision 2026-10-04, above) |

## Decision 5: Retention

| Requirement | Verdict | Evidence |
|---|---|---|
| Retention table incl. `event_ledger` and per-sender rows | PASS | `StoragePrivacyTest.retentionTable`; per-person rows deleted with content (`Retention.kt`) |
| Sender identifiers hashed in `source_days`, `noticed_declined`, `forgotten_learning`; no raw identifiers in DataStore | PASS | `StoragePrivacyTest.regression18_*`; device I3 (session 24): 127/127 per-person rows `h:` + 32 hex, 0 raw; I4: 0 names, 0 phone numbers in all 11 Riyo files |

## Decision 6: Erase Everything

| Requirement | Verdict | Evidence |
|---|---|---|
| Deletes every class (incl. DataStore, pilot files, live artefacts), verified before "complete", capture paused until onboarding | PASS | `StoragePrivacyTest.regression19_*`; emulator `riyo35` (API 35, session 17): nothing remained, capture locked until setup; PD-3 (reconcile the shade after setup) passed on the emulator. Not run on the tester's phone by instruction |

## Decision 7: Encryption

| Requirement | Verdict | Evidence |
|---|---|---|
| Encrypted by default, explicit error state, no plaintext fallback | PASS | `EncryptedStorageTest`, `StorageStatesTest`; device A5/A6: header not "SQLite format 3", no plaintext copies; I4 (session 24): encrypted header |
| Key survives reboot, lock change, OEM battery management | PASS | Device A1–A4 (session 3) |
| Storage decisions SD-1…SD-7 (recovery window, retry, never plaintext, `.previous`, recovery options, ask before wipe on key loss, wording) | PASS | Implemented 0.36.0; emulator gate A 9/9 real SQLCipher; SD-6 key-lost screen with Start fresh on the emulator |
| Onboarding and Privacy state that text is stored, for how long, encrypted | PASS | `OnboardingScreen` "Stored on this phone, encrypted"; device Data & privacy: "Encrypted on this phone, always … for 7 days" |

## Decision 8: Worth It

| Requirement | Verdict | Evidence |
|---|---|---|
| Explicit evidence only, factual wording, current state | PASS | `Phase4TruthTest`, `AsksWorthTest`, `ContractV4FixesTest.worthItCounts_*` |

## Decision 9: Blind recovery and visibility

| Requirement | Verdict | Evidence |
|---|---|---|
| Unknown ≠ healthy; never "Nothing needs you" while blind, paused or unknown | PASS | `VisibilityTest`, `RiyoUiTest` blind-state tests; device B4 revoke (open Home follows it) |
| PAUSED distinct | PASS | `VisibilityTest.pausedIsItsOwnState_*`; device B5 |
| 10/30-minute ladder; one trust notification per loss | PASS | `VisibilityTest.recoveryLadder_*`, `trustNotification_*`; device B2, B3 (two runs) |
| Gaps and no loss across OEM freezes (Smart and Restrict) | PASS | Device B1 (45 and 57 min), B1b; simulated Doze 40 min no loss; PD-1 wording seen on the device ("Your phone paused Riyo … Riyo caught up with what Android kept for it.") |
| Real battery-only Doze | N/A | Optional hardening (product decision 2026-10-04) |
| Home clock correct after an OEM freeze | PASS | Fixed 0.37.1; device: correct on the first sample after 19 min locked (session 24) |

## Decision 10: Home sender privacy

| Requirement | Verdict | Evidence |
|---|---|---|
| No message text, amounts, counterparties, merchants, financial/health/legal detail in collapsed cards | PASS | `Phase4TruthTest.regression22_*`, `PrivacyPresentationTest`; device G4: 0 amounts, 0 of 46 shade bodies on Home, Spio, Centre, History in either setting |
| Names at most; titles never pose as names | PASS | `BrandChatsAndTitlesTest`; device (0.37.3): no app titles in History, real names still shown with the switch off |
| "Hide names on Home": cards show app and count | PASS | Device G1: "WhatsApp Business · 21 new messages", 0 of 16 names |
| Same rules in Spio, Centre, History | PASS | Device G3 |
| Life Moment card with the switch on | PASS | Device G2: "Birthday · Someone in your world · Tomorrow · Want to do something for them?"; test person removed after |
| Switch reachable in Data & privacy | PASS | Device (0.37.2): Data & privacy → Controls |

## Decision 11: Learning / Learned / Insights / Profile

| Requirement | Verdict | Evidence |
|---|---|---|
| Learned / Rules / Profile split; suggestions in the Centre only | PASS | UI suite; compile-level removal of Insights |

## Decision 12: Navigation back-stack

| Requirement | Verdict | Evidence |
|---|---|---|
| Tabs are peers; Back from a non-Home tab → Home; Back from Home exits; external entries open above Home | PASS | Device (0.37.5–0.37.6): Spio → Back → Home; Home→Trio→Spio → Back → Home; Back from Home exits; History → Back → Spio; tapping Riyo's relay opened Messages directly (no Riyo screen) |

## Engineering MUST NOT (Contract V4)

| Requirement | Verdict | Evidence |
|---|---|---|
| Infer Handled from passive signals | PASS | `SourceLifecycleTest.regression6_8_*` |
| Passive action ends an instance or touches an event | PASS | Same; Decision 2 rows above for the device part |
| Silence as quiet or blindness; unknown liveness as healthy | PASS | Decision 9 rows |
| Notifications beyond the enumerated set; repeated trust notification | PASS | Channels on the device: relay ×2, trust, calm summary (plus reminders and moments when used); `trustNotification_*` |
| Learning outside Decisions 2–3; learning from absence | PASS | `InstanceRegressionTest.regression10_*`, `PersonalLearningTest` |
| Raw identifiers beyond retention; raw numbers/names in DataStore | PASS | I3, I4 (device) |
| Silent encryption downgrade; erase reported before verification | PASS | Decisions 6–7 rows |
| Features or screens outside the contract | PASS | Session 24 changes were corrections inside existing screens (no new screen); Phase 2 work not started |

## Final invariants

| # | Verdict | Evidence |
|---|---|---|
| 1 "Nothing needs you" only when observed | PASS | Decision 9 |
| 2 Silence ≠ blindness ≠ quiet | PASS | Decision 9 |
| 3 Handled is explicit only | PASS | Decision 2–3 automated rows |
| 4 Five end reasons only | PASS | Decision 4 |
| 5 Passive action records a fact only | PASS | E1–E5 on the device (above) |
| 6 Signal, event, attention lifecycles separate | PASS | `regression12_*`, `SourceLifecycleTest` |
| 7 Handled teaches completion only | PASS | Decision 3 |
| 8 No uncertainty turned into certainty; provenance and confidence | PASS | `INVARIANT8_AUDIT.md` all fixed (0.37.0), `Invariant8FixesTest`; entity boundary (0.37.4–0.37.5) removes brands and app titles from "people waiting"; normal-use wording watch moved to Phase 2 (PD-4) |
| 9 Only trust, relay, user-scheduled notifications; no badges | PASS | D4 device; channel list |
| 10 Relay net-neutral, never loses the original, never re-posts | PASS | Decision 1 |
| 11 Text and identifiers within retention; raw identifiers only in the encrypted store | PASS | Decision 5 |
| 12 Encrypted at rest, never downgraded | PASS | Decision 7 |
| 13 Erase leaves nothing, no capture until onboarding | PASS | Decision 6 (emulator) |
| 14 Home shows names at most | PASS | Decision 10 |
| 15 No engagement mechanics | PASS | Notification set limited as above; no counts on the launcher; no "come back" notifications in the channel list |

## Phase 1 additions checked (session 24)

| Area | Verdict | Evidence |
|---|---|---|
| Entity classification (HUMAN, HUMAN_GROUP, BUSINESS, BRAND, SERVICE, APP, SYSTEM, UNKNOWN) | PASS | `EntityBoundaryTest`; device (0.37.5): People suggests only R Shaik; CP-PTRENG-P, Peter England, Snapchat, Truecaller, Domino's not offered |
| People semantics (only humans and human groups) | PASS | Device (0.37.3–0.37.5): Home waiting = people and a group only; Spio "12 people" after brands removed |
| Home vs Spio counts, distinct and explained | PASS | `PEOPLE_COUNTS.md`; device (0.37.4): Spio "4 people in open chats · last 24 h", "waiting on you" only on Home |
| History semantics (labels, no titles as names) | PASS | Device (0.37.3) |
| Build/version identity | PASS | Device (0.37.5): About "Riyo 0.37.5" matched the installed build; for 0.37.7 `BuildConfigInfoTest` (in the passing check) asserts About's label equals the build (0.37.7 / 64). Not re-read on the phone for 0.37.7 (phone locked) |
| Real-data migration (I1–I5) | PASS | Sessions 2–3: I1, I2, I5 PASS; I3/I4 PASS in session 24 |
| "Later" button on the moment card | N/A | Cosmetic (product decision 2026-10-04: must not delay closure); fixed in code (0.37.4), not yet seen on the device |

## Result

**Phase 1 exit audit: PASSED.** Every row is PASS or N/A with a documented reason; no FAIL row remains and none was
waived.

How the last FAIL rows were closed (0.37.5 → 0.37.7): device checks E1–E5 and Decision 12 found three real defects, each
fixed, checked and retested on the OnePlus:
1. A removal Android delivered twice (two live listener bindings) was recorded as "Removed by App" for Riyo's own tidy:
   fixed in 0.37.6 (`OwnRemovals`).
2. Riyo's shade tidy cleared the notification of an open request it still showed on Home: fixed in 0.37.6 (`ShadeTidy`).
3. A swipe 1.4 s after arrival reached Riyo before the message was stored, was lost, and the relay re-delivered the
   message: fixed in 0.37.7 (early removals, relay skips what left the shade). E2 then passed on the device.

**N/A rows (documented):** relay on Android 14/15 (Contract V4 Deferred); launcher badges on other OEMs (post-Phase-1
hardening); F5 OTP supersede (Android 15+ hides OTP text; product decision); real battery-only Doze (optional hardening;
product decision); OD-1 real-bill and PD-4 normal-use validation (moved to Phase 2 validation; product decision);
"Later" button on the device (cosmetic; product decision).

**Open observations, not exit rows:** a relayed app's item stays on Home after the app is visited (contract D2.4 asks
only that the relay leaves the shade; the code comment suggests more; for review); Robolectric UI tests can race on
shared settings (a harness wait was added; keep watching).
