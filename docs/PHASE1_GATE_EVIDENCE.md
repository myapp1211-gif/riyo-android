# RIYO PHASE 1 — GATE EVIDENCE PACKAGE (0.32.3)

Build 0.32.3 (versionCode 45). App APK SHA-256 `31f754cc12962449d9c44721bb9a1a716de06c915157032a61ceb44902297688`;
on-device test APK `45d120177db330cadde6b335f66eb2e595acac60435d29e5c25eafc6137dbc81`.

Classification: **PROVEN** (a test or device run shows it) · **PLAUSIBLE** (code and bytecode show it, not yet run) ·
**UNPROVEN** · **CONTRADICTED** · **NOT TESTED**.

**Status (2026-10-04): PHASE 1 CLOSED** on build 0.37.7; see `PHASE1_EXIT_AUDIT.md` (Contract V4 exit audit PASSED). The text below is the 0.32.3 package, kept as history. Previously: **PHASE 1 NOT COMPLETE. PHASE 2 BLOCKED.** All P0 code fixes are implemented and pass on the JVM. The
real-SQLCipher tests, the OnePlus visibility and relay runs, the erase and raw-identifier checks have **not been run**
(sections 7–9).

---

## 1. Files changed

- `data/local/DatabaseStorage.kt` (rewritten), `data/local/DatabaseConverter.kt`, `data/local/DurableFiles.kt` (new), `data/local/Secrets.kt` (salt), `data/local/Daos.kt`
- `RiyoApplication.kt` (typed `StorageProblem`), `MainActivity.kt` (truthful storage screen), `data/repository/PilotReporter.kt`
- `data/repository/NotificationRepository.kt` (`relayRecovery`, `learningEvidence`), `service/RelayPoster.kt` (`presentedIds`), `service/RiyoNotificationListener.kt` (recovery, evidence, gap reconciliation)
- `data/repository/VisibilityRepository.kt` (gap detection), `domain/engine/Visibility.kt` (`allClear`, `RECOVERED`), `ui/screens/HomeScreen.kt`
- `domain/engine/Glance.kt` (`GlanceHealth`, digest basis), `service/Outside.kt` (widget and summary health)
- `ui/HomeFlow.kt` (`needsYou`, `hint`), `domain/engine/Horizon.kt`, `ui/screens/HomeFlowUi.kt`
- `domain/engine/Explainer.kt`, `domain/engine/AttentionValue.kt`, `domain/engine/LiveLayer.kt` (Noticing), `domain/engine/PriorityLearning.kt`, `ui/screens/HomeSurface.kt`, `ui/screens/NotificationCentreScreen.kt`, `ui/screens/NotificationDetailScreen.kt`, `ui/screens/HomeLive.kt`, `ui/HomeUiState.kt`, `ui/ViewModels.kt`
- Tests:
  - new: `StorageStatesTest` (17), `GateTruthTest` (7);
  - extended: `RelayDeliveryTest` (+4), `VisibilityRepositoryTest` (+4), androidTest `EncryptedConversionDeviceTest` (+7, 9 total);
  - wording updates: `HorizonTest`, `GlanceTest`, `ExplainerTest`, `AttentionValueTest`, `PrioritySuggestionTest`.
- `app/build.gradle.kts`: 0.32.3.

## 2. Exact implementation, F1–F6

**F1 — key loss (PROVEN on JVM; real library NOT TESTED).** `DatabaseStorage.readKey()` returns one of four states:

| Key state | When |
|---|---|
| `Ok` | the sealed passphrase opens |
| `Missing` | no key file |
| `Unavailable` | `KeyStoreException`, I/O, anything transient: never destructive |
| `Lost` | definitive only: `AEADBadTagException`, `KeyPermanentlyInvalidatedException`, `UnrecoverableKeyException`, truncated file (< 29 bytes), or an unsealed value that is not a 64-hex passphrase |

`keyLost()` destroys only data that depended on the key:
- a plaintext `riyo.db` is kept;
- a plaintext `.previous` is moved back over an encrypted copy;
- only when nothing but encrypted data exists are the files deleted, and `data_lost_at` disclosed.

`Missing` plus encrypted data is treated as `Lost`. The old file is never probed with a new key.

Every start probes the encrypted DB with the key. A failure gives `ENCRYPTED_UNAVAILABLE`, with no deletion.

**F2 — durability (PROVEN on JVM; device durability NOT TESTED).**
- **How files are written:** `DurableFiles.write`: temp file, `fd.sync()`, `Files.move(ATOMIC_MOVE, REPLACE_EXISTING)`, directory `force(true)` (best effort; real on Linux/Android).
- **Key:** a new key is written this way and read back through `readKey()`.
- **Salt:**
  - written durably and read back;
  - definitive corruption ⇒ replaced and **recorded** (`salt_reset_at`);
  - transient ⇒ `null` (never overwritten).
- **Plaintext deletion order (answer to "PROVE"):**
  1. `promote()` deletes `.previous` (plaintext) **only after** the swap;
  2. then `syncDirectory`;
  3. then `readKey()` again (file re-read, Keystore unseal);
  4. then the requirement that the persisted key equals the conversion key;
  5. then `verified(dbFile, persisted)` (`cipher_integrity_check`, `integrity_check`, census).
  - Any failure restores the original. Tests: `f2_plaintextDeletedOnlyAfterThePersistedKeyVerifiesInPlace`, `f2_ifTheKeyOnDiskIsGoneBeforeTheSwapFinishes_theOriginalIsRestored`.
  - The Room/SQLCipher *process-level* close and reopen happens at the next app start (`probe`), not before deletion: **the in-process re-verify uses a separate SQLCipher connection, not Room**.

**F3 — relay recovery (PROVEN on JVM against Robolectric's NotificationManager; device NOT TESTED).**
- `onListenerConnected` calls `relayRecovery(shadeKeys, presentedIds)`.
- `presentedIds` is read from Riyo's own active relay notifications (`EXTRA_IDS`).
- An original marked RELAYED is cleared only if a relay carrying that exact row id is showing. Otherwise `unmarkRelayed` restores it.
- Tests:
  - death after mark;
  - death after confirmed post;
  - post not confirmed;
  - a relay for a different item.

**F4 — visibility (PROVEN on JVM; OnePlus NOT TESTED).**
- **Gap detection:** `VisibilityRepository.alive()` compares each sign of life with the previous one. Above `ALIVE_STALE_MS` (10 min, the existing contract staleness), it records an `UNEXPLAINED` period [previous, now] and runs the 10/30-min ladder (one trust notification ≥ 30 min, suppressed in Riyo).
- **Sources of signs of life:** the heartbeat, and notification callbacks (at most one per minute).
- **Reconciliation:** after a gap, active notifications are reconciled (deduped ingest). Counts only are logged (`gap_reconciled`). Nothing claims a loss.
- **No healthy-by-assumption:** there is no sleep heuristic; ambiguity stays "couldn't see".
- **All-clear:** Home and widget never claim it while a notice is unresolved (`Visibility.allClear`). Home says "Riyo couldn't see your notifications for a while" instead.
- **Distinct states:** OBSERVING, PAUSED, UNKNOWN/unobserved, and recovered (a gap notice) are now distinct.
- **Open risk:** whether ordinary deep sleep produces false gaps is **UNPROVEN** and needs the OnePlus doze run.

**F5 — out-of-app all-clear (PROVEN on JVM).**
- `GlanceSummary` requires a `GlanceHealth`, which defaults to UNKNOWN, so no surface gets an all-clear by omission.
- "All clear" appears only when OBSERVING, storage is healthy, and no gap is unresolved.
- The widget and the calm summary are both built from it.
- Audit:
  - **QS tile:** mode only, no claim.
  - **Trust notification, reminders, moments:** no all-clear.
  - **Three unrendered in-app strings** (`HomeUiState.headline`, `SpaceLens.attentionState`, `Attention.kt` Focus): no callers in the UI; not changed.

**F6 — one needs-you truth (PROVEN on JVM).**
- `HomeFlow.needsYou(bands)` is the only definition.
- `Horizon.of(…, needsYou, allClearAllowed)` (both required) and `HomeFlow.hint(band)` consume it.
- Model test: over 1,152 combinations, "nothing needs you" never appears when `needsYou > 0` or the all-clear isn't allowed.
- Copy: the GENTLE sub-line is omitted when something needs you (final wording is the product owner's).

## 3. Storage state machine (actual)

| On-disk state | Key | Result |
|---|---|---|
| none | missing/ok | Ready (new DB) |
| plaintext `riyo.db` | ok | convert ⇒ Ready, or CONVERSION_FAILED / INSUFFICIENT_STORAGE (original byte-identical) |
| plaintext | unavailable | CONVERSION_PENDING (nothing touched) |
| plaintext | lost/missing | new key, convert (plaintext kept) |
| encrypted `riyo.db` | ok | probe ⇒ Ready, or ENCRYPTED_UNAVAILABLE (nothing deleted) |
| encrypted | unavailable | ENCRYPTED_UNAVAILABLE |
| encrypted | lost/missing | delete encrypted files, `data_lost_at`, Ready (clean) |
| `.previous` + no `riyo.db` (+ stray sidecars) | ok | sidecars moved to `.previous`; checked `.convert` ⇒ promoted; else the original goes back |
| `.previous` + encrypted `riyo.db` verified | ok | `.previous` deleted |
| `.previous` + encrypted `riyo.db` | lost | `.previous` restored, encrypted deleted, re-convert |
| `.previous` + plaintext `riyo.db` | any | CONVERSION_INTERRUPTED, all kept |
| only `.convert`, verifies | ok | promoted (F8) |
| stray `.source` / unverified `.convert` | any | deleted (copies only) |

Still **no persisted marker**; state is recomputed from files plus full verification on each start.

## 4. Key/salt durability design

See F2:
- **Algorithm:** AES-256-GCM in the Keystore, no user-auth requirement, no StrongBox.
- **Hardware backing on this device:** **NOT TESTED**.
- **Writes:** temp, fsync, atomic rename, dir fsync. Read back before use.

## 5. Tests added and results

| Suite | Result |
|---|---|
| JVM unit (clean build) | **947 run, 0 failures**, 21 opt-in skipped |
| Native-SQLite (own JVM) | **2/2** |
| Lint | **0 errors**, 36 warnings |
| On-device real SQLCipher (`EncryptedConversionDeviceTest`, 9 cases: conversion and Room v17 open, root cause, sqlite_sequence, truncated key + plaintext/encrypted, missing key, wrong key, interrupted export, interrupted swap) | **BUILT, NOT RUN**: no emulator installed |

## 6. Real-device results (0.32.2, earlier sessions)

| Check | Result |
|---|---|
| Migration 0.30.0 → 0.32.2 on the OnePlus 13R | PROVEN |
| A1–A4 | PROVEN |
| 0.32.3 on any device | **NOT TESTED** |

## 7. Visibility oracle, before/after — **NOT TESTED**

Requires the OnePlus with daytime traffic and an independent notification source (a second phone): restriction on, doze
off-restriction, 15- and 35-minute listener cuts, exactly one trust notification, PAUSED vs UNKNOWN, logcat or bugreport.

## 8. Erase file tree — **NOT TESTED**

Must run on an emulator (it deletes everything). `files()` covers `riyo.db`, `.source`, `.convert` and `.previous`, each with `-wal`, `-shm` and `-journal`. Key and salt are deleted by `defaultDelete`. That coverage is PLAUSIBLE until the file-tree capture.

## 9. Raw identifiers — **NOT TESTED** on a device

JVM regression 18 is PROVEN. On a device it needs synthetic data on the emulator, with a debug-only read of the encrypted DB.

## 10. Choke-point evidence — **PROVEN (static)**

- **Merged manifest:** no `android:process`. Providers: `androidx.core.content.FileProvider` (`com.riyo.app.files`, not exported, pilot files only) and `androidx.startup.InitializationProvider` (not exported).
- **Startup initializers:** EmojiCompat, ProcessLifecycle, ProfileInstaller. **These run before `Application.onCreate`**; none is Riyo code, and none opens a database.
- **No WorkManager**; runtime DB libraries are Room 2.6.1, sqlite 2.4.0, SQLCipher 4.6.1 only.
- **Every DB-open API in Riyo source:** `DatabaseConverter` (3, only via `DatabaseStorage.open`), `RiyoDatabase.create` (only from `openStorage`), the in-memory fallback, `getDatabasePath` (`DatabaseStorage` only).

## 11. Invariant 8 evidence — **PROVEN (JVM, wording)**

- **Notification detail "Why":** learned lines are tagged "(inferred)", plus "Inferred from your earlier choices…" with the actual counts, or "can't show the evidence".
- **Home card reasons:** tagged "(inferred)".
- **Centre suggestions:**
  - the priority suggestion gives counts ("You marked messages from X useful or pinned them N times") plus visible evidence;
  - Noticing's false claims ("quickly almost every time", "rarely open") are replaced with explicit counts plus visible evidence;
  - move suggestions are your own moves.
- **Digest offer:** "when you usually pick up your phone" appears only with measured days; otherwise it says the times are defaults.

## 12. Remaining failures / not done

| Item | Status |
|---|---|
| Real-SQLCipher tests (gate A) | PROVEN on the API 35 emulator: OK (9 tests), session 17 |
| OnePlus visibility (B) | PROVEN on this device (USB power) for: B1 gap reporting and no loss across OxygenOS freezes in Smart (45 min) and Restrict (57 min, alarms held), B2, B3 (two runs), B4 revoke (open Home follows it, 0.32.6), B5. Simulated Doze (forced deep idle, 40 min): no loss. NOT TESTED: real battery-power Doze, B4 fresh install now PROVEN on the emulator (session 17). Under Restrict or Doze, gap detection waits for an unfreeze (unbounded). Sessions 6–14 |
| Relay process death on device (C) | PROVEN for death after a confirmed post (session 7). Mark→post and post→confirm windows: unit tests only, NOT TESTED on device. F3 stale-snapshot defect found on device (session 6) and fixed in 0.32.4 (regression test); fix not yet observed on device |
| Erase file tree (D) | PROVEN on the API 35 emulator (session 17): nothing remained; capture locked until setup |
| Raw identifiers on device (E) | PROVEN on the API 35 emulator for every unencrypted file (session 17); declined/forgotten keys JVM-only |
| Deep-sleep false-gap rate | UNPROVEN. New evidence: OxygenOS freezes Riyo for 30–45 min while locked even in Smart mode, so trust notifications fire although nothing was lost (2 of 2 freezes); copy or policy decision needed |
| Product decisions | **Decided 2026-10-04:** storage SD-1…SD-7 (§23 items 1–6 and 9: recovery window, retry, never plaintext, `.previous` lifetime, recovery options, no automatic wipe, wording; F6 kept as is), implemented in 0.36.0, gate A 9/9 on the emulator. **Still open, not exit-blocking per §24:** §23 item 7 (corrupt source), item 8 (F9 salt-reset disclosure), item 10 (validation artefacts on the PC); OEM guidance deferred past Phase 1 |
| OD-1 | DECIDED 2026-10-04; implemented in 0.34.0 (`Obligations`, `Od1ObligationTest`); not yet observed on a device |
| Open findings from device sessions 6–7 | slow reconnect backfill (2.5–5 min, main-thread jank); Android 15+ OTP redaction reaches Riyo (truthful-wording decision); Home not updated while open after revoke or restore; "may be missing" is a false alarm after OEM freezes |
| New finding (session 17) | After an erase, messages that arrive while capture is locked are not caught up when setup finishes, and Home may say "Nothing needs you" with an unread message in the shade. Decision needed |
