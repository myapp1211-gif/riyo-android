# RIYO PHASE 1 — FINAL ENGINEERING REVIEW

Build 0.32.2 (versionCode 44), commit `e23b8b8` plus validation records up to `073dd89`. Date: 2026-10-03.

**Scope and method.** This is a static review of the source (and of the SQLCipher 4.6.1 bytecode and native-library
headers) against the OnePlus 13R evidence already recorded in `PHASE1_DEVICE_VALIDATION.md`. **No code was changed, no
device was touched, and the 0.30.0 backup was not opened.** "Evidence" below means a line of code, a bytecode
instruction, a recorded device observation, or a test that ran. Anything inferred from Android/OEM documentation or
general knowledge is marked *unverified*.

Status vocabulary: **PASS · FAIL · OPEN · NOT TESTED · NEEDS PRODUCT DECISION**.

---

## Headline

The encryption migration that blocked Phase 1 works on the one real device, and its file handling is sound in the
common paths. The review found **six defects the device run could not show**, four of them able to lose data or make a
false health claim:

| # | Defect | Severity | Where |
|---|---|---|---|
| F1 | **Key-loss path deletes a still-plaintext database.** If the sealed key file can't be opened (corrupt or truncated file, or Keystore key gone) *before* the database was ever encrypted, `open()` treats it as "key lost" and deletes every database file: the only copy of the user's data, which never depended on that key. | Data loss | `DatabaseStorage.open()` KeyLost branch |
| F2 | **The key file is written non-atomically** (`writeBytes`, no temp+rename, no fsync). A crash or power loss mid-write leaves a truncated file, which then triggers F1. | Data loss (via F1) | `DatabaseStorage.passphrase()` |
| F3 | **Relay recovery can clear an original whose relay was never posted.** After a restart, `relayedStillShowing` cancels every original marked RELAYED_BY_RIYO without checking that Riyo's relay notification exists. Process death between `markRelayed` and the confirmed post removes the original with no relay. | Violates Decision 1 | `RiyoNotificationListener.onListenerConnected`, `NotificationRepository.relayedStillShowing` |
| F4 | **An OEM freeze is never recorded as blind.** Gaps are measured only when the listener (re)connects; a heartbeat that resumes after a freeze silently overwrites `lastAliveAt`. Home then reports OBSERVING immediately. This is the root cause of the 37-minute silent gap. | Violates Decision 9 / Invariant 1 | `VisibilityRepository.alive()`, listener heartbeat |
| F5 | **The home-screen widget says "All clear / Nothing new. No need to check." without any visibility input**, including while paused, blind, unknown, or while storage has failed (it then reads an empty in-memory database). | Violates Invariant 1 | `GlanceSummary.title/line`, `RiyoWidget` |
| F6 | **Home copy contradiction**: Horizon's GENTLE sub-line "Nothing needs you yet." beside the NOW band hint "Needs you now". | Violates Invariant 1 (wording) | `Horizon.kt:70`, `HomeFlowUi.kt:173` |

Plus three narrower migration hardening gaps (F7–F9, §4/§6/§8) and one Invariant 8 gap set (§19).

---

## 1. REAL DEVICE STATUS — **PASS on one device; other OEMs NOT TESTED**

OnePlus 13R CPH2691, Android 16, patch 2026-08-01:
- I1, I2, A1, A2, A3 (PIN), A4, A5, A6 PASS (sessions 2–4).
- I3/I4 (hashed per-sender rows) NOT TESTED; B–H NOT TESTED; biometric change NOT TESTED.
- Two observations raised, now explained: F4 (§10) and F6 (§11).

## 2. ENCRYPTION MIGRATION STATUS — **PASS (happy path, one device) · FAIL (F1, F2) · OPEN (F7–F9)**

- The real SQLCipher conversion ran once on real data (0.30.0 → 0.32.2) and succeeded. Counts were verified in the app; the scan found no readable text.
- Recovery branches (interrupted swap, corrupt temp, retry) are exercised only by JVM tests with a fake converter. They have **never run with real SQLCipher**.

## 3. ROOT CAUSE CONFIDENCE — **PASS (high)**

- **Failure:** `SQLiteCantOpenDatabaseException (code 14)` at `ATTACH '<db>.convert'`, recorded in the device logcat.
- **Cause:** the source connection was opened `OPEN_READWRITE` without `CREATE_IF_NECESSARY`, and SQLite gives an ATTACHed database the main connection's open flags.
- **Reproduced in real SQLite:** `SqliteAttachFlagsTest`, Robolectric native mode.
- **Fix validated:** same device, same data state, conversion succeeded with the flag added.
- **Why tests missed it:**
  - Robolectric's legacy SQLite ignores open flags (shown by a probe: it creates a missing DB under READWRITE).
  - SQLCipher can't load in the JVM, so the only conversion path ever tested was "library failed to load".

## 4. MIGRATION STATE MACHINE — **OPEN (differs from the requested model; no persisted marker)**

**The actual implementation has no persisted state marker.** State is derived on every start from: which files exist,
the 16-byte header (plaintext or not), and a full open+verify of candidate encrypted files. It is not file existence
alone, but there is no durable record of "conversion in progress".

| State (requested model) | Files present (actual) | Authoritative DB | Next start does | Process death / force-stop | Reboot | ENOSPC | Partial copy | Corrupt temp | Corrupt key | Stale WAL |
|---|---|---|---|---|---|---|---|---|---|---|
| S0 plaintext only | `riyo.db` (+`-wal`,`-shm`) plaintext; no key | plaintext `riyo.db` | creates key, then converts | same as next start | same | key write may fail → explicit error state, files kept | n/a | n/a | n/a | WAL is part of the source set; copied, never applied elsewhere |
| S1 key persisted | as S0 + `files/riyo_db.key` | plaintext `riyo.db` | converts with the same key | converts again | same | → error state, original kept | n/a | n/a | **F1: KeyLost deletes `riyo.db` (plaintext) and everything else** | as S0 |
| S2 snapshot/conversion running | + `riyo.db.source*` (+ maybe `.convert*`) | plaintext `riyo.db` (never opened) | `recover…` deletes `.source*` and `.convert*`; converts again | same | same | copy fails → caught → `.convert` and `.source` deleted → error state | discarded | discarded | F1 | `.source-wal` belongs only to the copy |
| S3 temp complete, unverified | `.convert` present | plaintext `riyo.db` | discarded (no `.previous` ⇒ treated as stray) | same | same | — | — | — | F1 | — |
| S4 copy verified | same files as S3 (verification is not persisted) | plaintext `riyo.db` | **re-done from scratch** (verified state is lost) | same | same | — | — | — | F1 | — |
| S5 swap in progress | `riyo.db.previous*` + `.convert` and/or encrypted `riyo.db` | `.previous` until encrypted `riyo.db` verifies | no `riyo.db` + verified `.convert` ⇒ promote; no `riyo.db`, no valid `.convert` ⇒ restore `.previous`; encrypted `riyo.db` verifies ⇒ delete `.previous`; anything else ⇒ **stop, keep all** | same | same (durability caveats, §6/§10) | — | — | `.convert` fails verify ⇒ restore original | F1 (deletes `.previous` too) | **F7**: a crash between the main-file rename and the sidecar renames can leave the plaintext `riyo.db-wal`/`-shm` beside the promoted encrypted `riyo.db` |
| S6 completed | encrypted `riyo.db` (+ its own WAL); key | encrypted `riyo.db` | normal open | normal | normal | — | — | — | **wrong key ⇒ see §8** | — |

**Differences from the requested model, to decide:** (a) no persisted marker; (b) a verified copy (S4) is not
remembered, so it is redone after a crash; (c) the plaintext original is deleted in the same run once the in-place copy
verifies, so S5 "plaintext retained" lasts only milliseconds by design (retention: see §15).

**F8. Recovery may delete the only copy.** If only `.convert` survives (no `riyo.db`, no `.previous`), the branch
"`previous` absent ⇒ delete stray `.convert`" deletes it. Under the normal journaling-filesystem ordering this state
should be unreachable (`.previous` is deleted after the rename into place). It becomes reachable only if metadata
operations become durable out of order after power loss (*unverified*, §6). The cheap guard: never delete a `.convert`
that verifies when no other database exists.

## 5. KEY PROTECTION — **PASS (design) · FAIL (F1, F2) · NOT TESTED (hardware backing)**

- **Database key:** a random 32-byte passphrase (hex), sealed with AES-256-GCM by Keystore alias `riyo_db_key`, stored as `files/riyo_db.key` (credential-encrypted app storage).
- **Key spec:** no user-authentication requirement, no `setUnlockedDeviceRequired`, no StrongBox. The key is usable whenever the app runs after first unlock, which is what lets capture work while the screen is locked (A2 evidence).
- **Hardware backing:** whether the Keystore is hardware-backed on this device was not checked.
- **Generated once:** the passphrase is reused on retry (proven on the device: the 0.32.1-created key opened by 0.32.2). It is regenerated only on KeyLost.
- **Salt:** a random 32-byte value sealed by `SecretBox` (Keystore alias `riyo_prefs_key`) in `files/riyo_id_salt`. **F9: if the salt can't be unsealed, a new one is silently generated and the file overwritten.** Every stored hashed identifier (declined and forgotten keys, per-sender ledger rows) is then orphaned without disclosure. No content is lost.

| Case | Behaviour (code) |
|---|---|
| key exists, DB missing | Ready; Room creates a new empty encrypted DB (correct for first run and after erase). |
| DB (encrypted) exists, key file missing | A new key is generated; Room opens with the wrong key ⇒ open fails (§8). Not destructive per bytecode, but no disclosure: the app fails on first query. **OPEN.** |
| key file corrupted or truncated | AEADBadTag ⇒ KeyLost ⇒ deletes all DB files ⇒ restarts clean with disclosure. Correct only if the DB was encrypted; **F1 if plaintext**. |
| salt corrupted | F9. |
| encrypted DB corrupted | `cipher_integrity_check` is not run at normal open; Room/SQLCipher fails on access (§8). |

**Claim limit:** encryption at rest protects against offline extraction of app files (DB and key file are useless
without this device's Keystore). It does not protect against code running as the app, or root.

## 6. WAL / SIDECAR SAFETY — **PASS (normal path) · OPEN (F7, durability)**

1. **Source WAL capture.** The original is never opened. `riyo.db`, `-wal`, `-shm` and `-journal` are byte-copied to `.source*` while no connection exists (`open()` runs in `Application.onCreate` before any component; single process). SQLCipher opens the copy and reads through its WAL; on device, rows that existed only in the WAL were converted (session-2 evidence, unit test).
2. **Source checkpoint.** Only the copy is checkpointed. The original stays byte-identical on failure (unit test).
3. **Old sidecars surviving the swap.** The swap moves the original *with* its `-wal`, `-shm` and `-journal` to `.previous*`. **F7:** they are renamed one by one after the main file, so a crash between those renames can leave a plaintext `riyo.db-wal` beside the new encrypted `riyo.db` after recovery promotes `.convert`.
4. **Stale WAL associated with the encrypted DB.** Possible only through F7. SQLCipher would try to apply plaintext frames; expected result is a failed open, not silent corruption (*unverified*).
5. **Death during swap.** Handled by recovery (§4), except F7 and F8.
6. **Reboot or power loss during swap.**
   - `File.renameTo` and `copyTo` are not followed by file or directory `fsync`.
   - SQLite does fsync the `.convert` content on the export's commit (default synchronous mode).
   - The renames rely on the filesystem journal ordering their metadata in program order (*unverified* for this device's filesystem).
   - **Not atomic in the power-loss sense. Do not claim atomicity.**

## 7. DATA INTEGRITY — **PASS (row counts) · OPEN (verification gaps)**

**Checked today**, as SQLCipher export, then an independent read-only open:
- `PRAGMA cipher_integrity_check` (page HMACs)
- `PRAGMA integrity_check` (structure)
- `user_version`
- row count of every table in `sqlite_master`. This includes `room_master_table` (the Room identity row count) and excludes `sqlite_%` tables, such as `sqlite_sequence`.
- **Re-checked after the swap, in place**, before the plaintext is deleted.

**Not checked:**
- Schema SQL equality (indices, triggers, views)
- `sqlite_sequence` values
- page size
- `PRAGMA foreign_key_check`
- content equality (checksums)
- the Room identity hash *value*. Room validates it at first open, and that open succeeded on the device, so this is indirect coverage only.

`sqlcipher_export` is documented to copy all schema objects (*unverified here*). These are gaps to decide, not silently
added requirements.

## 8. CORRUPTION / WRONG-KEY SAFETY — **PASS (by bytecode) · FAIL (F1) · OPEN**

- **SQLCipher default handler (bytecode):** `DefaultDatabaseErrorHandler.onCorruption` begins `if (SQLiteDatabase.hasCodec()) return;`. In a SQLCipher build it never deletes the file on corruption or a wrong key.
  - *Runtime confirmation that `hasCodec()` returns true: NOT TESTED.*
- **No custom error handler** is installed (`SupportOpenHelperFactory(passphrase)` only).
- **Failed open** cannot silently recreate the DB via that handler. Room does not recreate on open failure.
- **Downgrade risk:** `fallbackToDestructiveMigrationOnDowngrade()`:
  - Installing an older build with a lower schema version recreates (wipes) the database.
  - **Installing a pre-encryption build (≤0.31.0) over 0.32.x is worse:** the old app opens the encrypted file as plain SQLite, and Android's *framework* default error handler (no codec) deletes it as corrupt (*by framework behaviour; unverified on device*).
  - **The "downgrade to 0.30.0" recovery option offered earlier must not be used.**
- **Migration failure can't overwrite the only valid copy** — PASS, except F1 and F8.
- **Old plaintext deleted only after verified encrypted open in place** — PASS.

## 9. SINGLE DATABASE CHOKE POINT — **PASS**

- **Single process:** no `android:process` anywhere.
- **The only non-test `Room.databaseBuilder` is `RiyoDatabase.create()`**, called only from `RiyoApplication.openStorage()`.
- **Startup order:** `DatabaseStorage.open()` runs synchronously in `Application.onCreate`, which Android completes before creating any Activity, Service (listener), Receiver, Provider or widget in the process.
- **Every repository receives the instance** through `AppContainer`. There is no other DB path for receivers, relay, widget, tile, boot, diagnostics or erase.
- **No component can reopen the plaintext DB during migration**, and no second opener exists; the in-process sequencing is the single-flight guard.
- **Tests:** they use their own in-memory or named databases; the on-device test uses its own file names and a bare Application.

## 10. VISIBILITY / BLIND RECOVERY — **FAIL (F4) · NOT TESTED (B)**

1. **Liveness mechanism:**
   - (a) `RiyoNotificationListener.connected` (in-process static, set by `onListenerConnected/Disconnected`);
   - (b) `lastAliveAt` (in-process static, plus the DB `liveness` row), written every 5 min by a coroutine `delay` loop inside the listener's process;
   - (c) notification access granted;
   - (d) user pause or capture lock.
   - Home computes `Visibility.state(...)` from the **in-process statics**.
2. **What updates them:**
   - `alive()` (heartbeat) writes `liveness`.
   - `onConnected()` closes an open blind period, or records one retrospectively from `lastAliveAt` if the gap is > 5 min, then runs the trust ladder.
   - `onDisconnected()` opens a blind period and schedules the 30-minute trust check (alarm).
3. **Why the 37 minutes left no blind period:** no disconnect callback, no reconnect, and the heartbeat simply resumed, overwriting `lastAliveAt`. **Nothing compares a heartbeat with the previous one.**
4. **What OxygenOS did** (evidence, limited):
   - The process was **not killed** (same pid throughout) and the listener stayed bound.
   - Riyo's in-process heartbeat (a coroutine, not an alarm) stopped for 37 min, while in A2 (locked, unrestricted, also dozing) it ran every 5 min.
   - At unlock: `OplusAlarmAdjustment: unproxyAlarmsByUid … com.riyo.app` (alarms had been proxied) and `OplusHansManager … cannot transition from R to M, importance=bound-fg-service` (OPPO's app freezer, "Hans", was managing Riyo).
   - Most consistent explanation: **the process was frozen or starved of CPU under "Restrict background activity"**, not killed. The logcat for the freeze window had rotated out, so the freeze itself is *inferred, not observed*.
   - Whether listener callbacks were dropped, queued or delivered late is **unknown**.
5. **Observable evidence:**
   - From inside the app: heartbeat gaps in wall-clock time, compared with `SystemClock.uptimeMillis` (CPU awake) and `elapsedRealtime` (includes deep sleep). A wall gap with uptime advancing means the CPU ran but Riyo did not, i.e. a freeze. A wall gap with uptime frozen means the device slept, and Android still wakes the listener for new notifications.
   - Also `ApplicationExitInfo` for kills (API 30+), and `getActiveNotifications()` at resume (anything posted inside the gap and still showing, but absent from the DB, proves missed callbacks).
   - From adb only: logcat, `dumpsys`.
   - Notifications removed during the gap are unknowable.
6. **After a 37-min gap:** the heartbeat writes `now`, Home and widget treat Riyo as OBSERVING, no notice, no trust notification.
7. **`getActiveNotifications()` reconciliation** runs only in `onListenerConnected` (backfill, deduped). **Not after a freeze.**
8. **Knowable versus unknowable:** not modelled. There's no "N notifications found that arrived while Riyo couldn't see" or "removals during the gap can't be known".
9. **The 10/30-min ladder** runs only via connect, disconnect or the trust alarm. After a freeze: **no**.
10. **Can Riyo distinguish these states?**
    - Paused (yes, setting).
    - Permission revoked (yes, the enabled-listeners setting).
    - Listener disconnected (yes, callback).
    - Process dead (yes, retrospectively at reconnect).
    - Alive with no notifications (yes: fresh heartbeat, "low activity" internal).
    - **OEM-suspended (no).**
    - Storage unavailable (yes, error screen; but see §N and F5).
11. **No invented heartbeat:** the heartbeat proves *the process ran*, not that callbacks arrive. **"Confirmed alive" today means "the process ran its timer within 10 minutes and believes it is bound".** It is not proof of delivery.
12. **Process killed and restarted:** Android rebinds; `onConnected` measures from the persisted `lastAliveAt` ⇒ blind period plus ladder. **PASS (code), NOT TESTED (device).**
13. **Android never tells Riyo:** heartbeats stop; Home (if opened) shows UNKNOWN after 10 min stale (static). But a frozen process can't render, and after thaw the gap is erased (F4).

**Proposed options, not implemented:**
- **(A)** In `alive()`, when `now − previous lastAliveAt > threshold`, record an UNOBSERVED period [previous, now] and run the existing ladder.
  - Raw wall-clock gaps would also fire during ordinary deep sleep, which is **not** blindness.
  - So qualify the gap with the uptime/elapsed discriminator and, at resume, with active-notification reconciliation.
  - Thresholds must be the contract's (10/30 min) and **must not be tuned**.
- **(B)** At resume after a qualified gap: reconcile `getActiveNotifications()` and ingest anything missed (dedupe exists). Record "known missed: n; removals unknowable".
- **(C)** A truthful note in onboarding and Settings that OEM battery restriction makes Riyo blind (product wording).
- **Tradeoffs:** false-positive blind notices on sleep (mitigated by the uptime test, *needs device data*); no way to prove delivery, only absence of evidence.
- **Tests required:** JVM tests for gap detection with all three clocks; device tests B1 (restrict + traffic), B2/B3, and doze without restriction (no false blind period).

## 11. HOME CONTRADICTION — **FAIL (F6), cause identified**

- **The two strings:** "Nothing needs you yet." is `Horizon.of`'s sub-line for PulseLevel.GENTLE (no urgent threads; ≥1 person waiting or a live event). "Needs you now" is a **constant** NOW-band hint in `HomeFlowUi.kt:173`, shown for any non-empty NOW band.
- **Same source:** both come from the same `ui` snapshot in one composition. **Not stale state, not cache, not a second ViewModel.**
- **Visibility is not involved:** when Riyo isn't OBSERVING, `blocked` replaces both centre and sub.
- **Why they collide:** the waiting-people object sits in NOW with `needsYou = true`, while Horizon calls the same state GENTLE.

**Smallest correction consistent with v4** (wording only; no attention semantics change):
- **(i)** change the GENTLE sub-line to "Nothing urgent." (the wording already used for STILL with an invite); or
- **(ii)** make the band hint say "Now" when the pulse is GENTLE.

Either is a one-line copy change. Choosing it is a product wording decision.

## 12. RELAY SAFETY — **PASS (live path) · FAIL (F3)**

- **ALERT / BUNDLE:**
  - the database is marked, the relay is posted and `confirmed()` (active-notification poll, 10×50 ms);
  - **only then** `takeAway`;
  - on failure `unmarkRelayed` and the original stays.
  - Device: NOT TESTED.
- **Duplicate prevention:** `relayState` and instance checks (unit tests PASS).
- **Relay tap and swipe:** recorded as SOURCE_OPENED / RELAY_DISMISSED; not re-posted (unit tests PASS).
- **Storage unavailable:**
  - `captureAllowed` is false ⇒ `ingest` returns null ⇒ `relay()` is never reached. No clearing **(PASS, code)**.
  - On restart, `relayedStillShowing` reads the in-memory DB ⇒ nothing.
- **Process restarted (F3):** `relayedStillShowing` cancels originals marked RELAYED without verifying a relay is showing. A crash in the ~0.5 s between `markRelayed` and confirmation, or a relay that failed to post, loses the original from the shade (Riyo still has the content). **FAIL.**
  - Fix direction: cancel only when Riyo's relay for that package or instance is in `activeNotifications`, otherwise `unmarkRelayed`.
- **Migration in progress:** the listener can't run before `Application.onCreate` returns. PASS.

## 13. BACKUP / RESTORE — **PASS**

- `allowBackup="false"` and `fullBackupContent="false"`.
- `data_extraction_rules.xml` excludes `root`, `file`, `database` and `sharedpref` from both cloud backup and device transfer.
- Riyo stores nothing in device-protected or external storage. Keystore keys are never backed up.
- So no restore can produce a DB without a key, a key without a DB, migration leftovers, or orphan plaintext. *Not device-tested (a restore needs a second device).*

## 14. ERASE EVERYTHING — **PASS (code) · NOT TESTED (device, H)**

- **Covered:**
  - `DatabaseStorage.files()`: `riyo.db`, `.source`, `.convert` and `.previous`, each with `-wal`, `-shm` and `-journal`.
  - the key file and salt file;
  - all DataStore keys except the capture lock;
  - pilot files;
  - every Room table, cleared before the files are deleted;
  - live artefacts (notifications, alarms, caches).
- **Afterwards:** a verified report, back to onboarding, capture locked until onboarding completes (unit test regression 19).
- **Residue:** the two **Keystore key aliases** (`riyo_db_key`, `riyo_prefs_key`) are not deleted. Not user data; they are re-used by the next install-lifetime's new key files. Note only.

## 15. RETENTION — **OPEN / NEEDS PRODUCT DECISION**

| Artefact | Maximum lifetime today |
|---|---|
| `.source*` (plaintext copy) | Duration of one conversion attempt; deleted in `finally`, or at the next start if the process died. |
| `.convert*` | Discarded at the next start unless used in recovery. |
| `.previous*` (plaintext original) | Milliseconds after a verified swap, **but indefinite if recovery stops in the "keep everything" state**. |
| **Plaintext `riyo.db` after a failed conversion** | **Indefinite.** Retention can't run (storage not opened); content older than the 1/3/7/30-day setting persists unencrypted. This is what happened between 01:39 and 02:14 on the device. |
| Diagnostics | 30-day rolling. |
| **Validation artefacts outside the app** | The 0.30.0 backup and the evidence folders on the development PC hold real content, names and a phone number. No retention rule covers them. |

Product decisions are needed for each indefinite row (§23); no values are invented here.

## 16. REAL SQLCIPHER COVERAGE

| Coverage | Status |
|---|---|
| Normal unit tests (916) | PASS |
| Native-SQLite root-cause test (2) | PASS |
| File-handling and crash-recovery tests with fake converter (9) | PASS |
| Real-data copy migration test (Room, plaintext) | PASS |
| Real SQLCipher conversion, real device, happy path | **PASS (once, OnePlus 13R)** |
| Real SQLCipher on desktop | NOT POSSIBLE (Android-only native library) |
| `EncryptedConversionDeviceTest` (instrumented) | **NOT RUN** |
| Emulator conversion | NOT TESTED (no emulator installed) |
| 16 KB page size | **PASS (static)**: `libsqlcipher.so` LOAD segments `p_align=16384` (arm64, x86_64); AGP 8.7.2. NOT TESTED at runtime. |
| Real SQLCipher recovery branches (interrupted swap, corrupt temp, wrong key) | NOT TESTED |

**Minimum before Phase 1 exit:** run `EncryptedConversionDeviceTest` once on an emulator (Android 14 or 15, x86_64), plus
one wrong-key open on an emulator to confirm §8 at runtime.

## 17. ANDROID / OEM RISKS — **NOT TESTED except OnePlus**

| Risk | Evidence |
|---|---|
| OnePlus freezer / alarm proxy | **Observed** (F4). |
| Samsung, Xiaomi, Pixel background killing | NOT TESTED. |
| Android 14 / 15 | NOT TESTED (device is Android 16). |
| Before-first-unlock | Riyo is not directBootAware, so it cannot start before first unlock. A1 showed the start after unlock (*the BFU window itself was not observed*). |
| Low storage | Handled in code (copy failure ⇒ error state); NOT TESTED. |
| Concurrent access | None possible (§9). |
| Native library | 16 KB-ready (static). |
| Backup/restore | Disabled (§13). |

## 18. FAILURE-INJECTION COVERAGE

| Injection | Today | Recommendation |
|---|---|---|
| Kill during snapshot, export, verify | JVM (fake) | **MUST**: once with real SQLCipher (emulator) |
| Kill between swap renames (F7) | not covered | **MUST** (fix F7, then test) |
| Force-stop during conversion | not covered | SHOULD |
| Reboot or power loss during swap | not covered | future hardening (fsync design) |
| ENOSPC | code path only | SHOULD (emulator with full disk) |
| Corrupt or truncated temp | JVM (fake) | SHOULD (real) |
| Missing key with encrypted DB | not covered | **MUST** (wrong-key behaviour, §8) |
| Corrupt or truncated key file | not covered | **MUST** (F1, F2) |
| Missing DB with key | normal first-run path | — |
| Stale WAL | not covered | **MUST** with F7 |
| Read-only directory | not covered | future |
| Corrupt source | not covered | SHOULD, plus a product decision |
| Leftover temp | JVM (fake) PASS | — |
| Concurrent open | impossible by design (§9) | — |
| Downgrade attempt | not covered | **MUST be documented** (§8: destructive) |

## 19. INVARIANT 8 AUDIT ("every claim carries provenance and confidence") — **FAIL (partial coverage)**

A static audit of where claims are rendered with an explicit provenance or confidence label. Files that render
labels: HomeFlow (observations "Riyo noticed, a pattern, not a plan"), Srio (patterns, insights, change), Trio
(provenance + confidence), Learned (Inferred), Worth It (Inferred + days), Home Trio glimpse (Inferred · confidence),
Centre, Diagnostics.

| World / surface | Example claim | Source | Provenance shown | Confidence shown | Status |
|---|---|---|---|---|---|
| Home horizon | "5 people are waiting on you", "Nothing needs you." | observed counts | implicit OBSERVED; visibility-gated | n/a | PASS (except F6) |
| Home habit observation | "On Fridays, you often open Swiggy around 8 PM" | usage habits | "Riyo noticed, a pattern, not a plan" | no explicit confidence | **OPEN** |
| Home Trio glimpse | "Changing r… · low confidence" | Trio state | Inferred | yes | PASS |
| Notification detail "Why" | "You usually act on these", "You often mark these not important", "You usually open these within 10 min" | learned relevance and pace | **none** | **none** | **FAIL** |
| Centre suggestions (Noticing, priority, move) | "You often act on messages in X. Treat … as important?" | learned behaviour | "Why" shows the line, not provenance | **none** | **FAIL** |
| Spio orbit and summary | "Personal is most active today" | observed counts | implicit | n/a | PASS (observed) |
| Spio signal | counts | observed | implicit | n/a | PASS |
| Srio patterns, insights, experiments | "You check your phone more on…" | usage | Inferred labels | confidence labels | PASS |
| Srio forecast | "Tomorrow: a stormy morning…", "~3 interruptions" | your last N similar days | "From your own last N similar days…" (source stated) | **none** | **OPEN** |
| Lio prompt | "Was this a coffee break?" | inference | phrased as a question; "Why?" | strength not shown | **OPEN** |
| Lio memories | "You remembered…" | user-confirmed | CONFIRMED by wording | n/a | PASS |
| Trio | moods, seasons, explanations | inferred | Provenance enum shown | yes | PASS |
| Life Moments | "Asha's birthday is today" | user-entered | CONFIRMED (Profile) | n/a | PASS |
| People "heard from" | counts over 14 days | observed | implicit | n/a | PASS |
| Learned | habits, people | inferred | Inferred | evidence text (days), no level | **OPEN** |
| Worth It | "You marked 4 items … as not important" | explicit | Inferred · days | yes | PASS |
| Widget | "All clear" | counts | none; **not visibility-gated** | n/a | **FAIL (F5)** |
| Calm summary notification | needs-you counts | observed | implicit | n/a | PASS (posted only when non-empty) |
| History, Centre lists | dispositions ("Opened in App") | observed | factual labels | n/a | PASS |

**Gaps to fix (wording/UI, no new semantics):** detail "Why" learned lines; Centre suggestion texts; forecast confidence;
Lio prompt strength; Learned confidence level; habit observation confidence.

## 20. CONTRACT V4 COMPLIANCE (actual gaps only)

| Decision / invariant | Gap |
|---|---|
| D1 Relay | F3 (restart recovery can clear an unrelayed original). |
| D5 Retention | Plaintext persists indefinitely after a failed conversion; no product rule. |
| D7 Encryption | F1, F2, F7, F8, F9; wrong-key runtime unconfirmed; destructive downgrade. |
| D9 Blind recovery / Inv. 1, 2 | F4 (OEM freeze not recorded; "confirmed alive" ≠ delivery); F5 widget all-clear without visibility. |
| D10 / Inv. 14 | none found beyond earlier fixes. |
| Inv. 1 wording | F6. |
| Inv. 8 | §19 gaps. |
| D2, D3, D4 (except OD-1), D6, D8, D11, D12 | no new gaps (D12 has no automated test; device-only). |

## 21. REQUIRED CODE FIXES (proposed; none implemented)

| ID | Fix | Size |
|---|---|---|
| F1 | KeyLost must not delete a plaintext `riyo.db` or `.previous`: if the DB is plaintext, a lost key only means "create a new key". Delete only encrypted files, with disclosure. | small |
| F2 | Write the key file atomically: temp, fsync, rename. | small |
| F3 | `relayedStillShowing`: cancel only when Riyo's relay for that item is in `activeNotifications`; otherwise `unmarkRelayed`. | small |
| F4 | Gap detection in `alive()` with the uptime/elapsed discriminator, plus resume reconciliation (§10 A+B). Needs device data to validate; thresholds per contract. | medium |
| F5 | Widget: visibility- and storage-aware title (never "All clear" unless observing and storage OK). | small |
| F6 | One-line copy change (product picks i or ii). | trivial |
| F7 | Before promoting `.convert`, delete stray `riyo.db-wal`/`-shm` (their data is already in the verified copy); move sidecars before the main file. | small |
| F8 | Never delete a verifying `.convert` when no other database exists. | small |
| F9 | Salt: on unseal failure, stop with explicit error instead of silently regenerating, or disclose (product). | small + decision |
| Inv. 8 | Labels on the §19 surfaces. | small–medium |

## 22. REQUIRED DEVICE TESTS (daytime, with traffic)

1. **B1:** restriction on, lock 30–40 min with traffic; compare system-received with Riyo-stored, before and after F4.
2. **Doze without restriction:** confirm no false blind period, before and after F4.
3. **B2/B3:** listener cut via `cmd notification disallow_listener` for 15 and 35 min.
4. **B4/B5:** unknown and paused wording.
5. **C1–C5:** relay on Android 16 (14/15 on other devices).
6. **E/F:** passive actions and instances with real ride, delivery and OTP traffic.
7. **G:** hide names; **H:** erase.
8. **I3/I4:** hashed per-sender rows, via a debug-only read or the app.
9. **Emulator:** run `EncryptedConversionDeviceTest` once, plus one wrong-key open.

## 23. PRODUCT DECISIONS REQUIRED — **NEEDS PRODUCT DECISION**

1. Maximum time Riyo may stay in a failed-migration state (with plaintext on disk).
2. Retry policy: every launch (today), backoff, or user-initiated.
3. Whether plaintext may **ever** be reopened while migration is stuck (today: never).
4. Maximum lifetime of a plaintext rollback copy (`.previous`) in the "keep everything" state.
5. User recovery options when conversion can't succeed (export? erase and restart? wait for space?).
6. Wipe-and-restart: allowed automatically or only by the user.
7. Corrupt-source handling.
8. Salt-loss handling (F9): disclose, or stop.
9. Wording for F6 (i or ii), the failure screen (§M below), and OEM-restriction guidance (§10 C).
10. Retention of validation artefacts holding real data on the development PC.
11. **OD-1** (materially different amount/deadline): **OPEN, not decided here.**

**Failure UX (Part M).** "Riyo can't open its encrypted storage" is **not truthful** when encryption never succeeded:
the data is intact and unencrypted, not unopenable. The distinct conceptual states that should exist (wording is a
product decision):
- **conversion pending or failed:** data safe, unencrypted, untouched, Riyo not reading;
- **conversion interrupted:** all files kept;
- **encrypted storage unopenable:** key unavailable, possibly temporary;
- **key lost:** data unrecoverable, started clean;
- **not enough space.**

All of them must also say Riyo is not reading notifications (blind), which the current text does.

**Visibility during storage failure (Part N).**
- Liveness and blind periods live in the same database, so during a storage failure they go to an in-memory database and are lost.
- No gap is recorded for that time; the app is fully blind by design.
- Home is replaced by the error screen (no false all-clear), but the **widget (F5)** does claim all-clear.
- Relay does not run (§12).
- **Architectural dependency:** visibility evidence shares the failure domain of the main database. Moving a minimal, content-free liveness record to a separate store is an option to decide.

## 24. PHASE 1 EXIT BLOCKERS

**Must fix before exit (code):** F1, F2, F3, F5 (data loss or false all-clear), F4 (Decision 9 core), F6 (one-line copy, after a product pick).

**Must test before exit:**
- `EncryptedConversionDeviceTest` on an emulator;
- the wrong-key runtime check;
- B1 with traffic before and after F4;
- doze with no false blind period;
- the remaining device checklist B–I on the OnePlus.

**Must decide before exit:** items 1–6 and 9 in §23 (they set what F1/F8/F9 and the failure screen do). OD-1 stays OPEN
and does not block, per the contract's deferral.

**Can follow Phase 1 (hardening):**
- F7, F8 and fsync durability (low likelihood; recommend doing F7/F8 with F1 since they touch the same code);
- verification depth (§7);
- Keystore alias cleanup on erase;
- other-OEM matrix beyond one Samsung or Xiaomi pass;
- the Invariant 8 label work, if product accepts it as post-exit. Otherwise it's a blocker, because Invariant 8 is a contract invariant.

**Verdict:** **Phase 1 is NOT complete.** Encryption migration: proven on one device. Six defects (F1–F6) and the listed
tests/decisions stand between this build and exit.
