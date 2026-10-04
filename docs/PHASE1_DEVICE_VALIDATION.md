# Phase 1 — Real-Device Validation Record (Riyo 0.32.1)

**Build under test:** `app-debug.apk`, versionName 0.32.1, versionCode 43, commit `840b299`
SHA-256 `4c97a88c62379a075cb7e599880fe8f7b448629357367fc84970779d89093877`.
Package `com.riyo.app`, targetSdk 35, no INTERNET permission.

**Status of this record: no device test has been performed.** Every row is NOT TESTED until someone runs it on a real
phone and fills in the fields. Automated tests do not count as device validation.

Result values: **PASS / FAIL / NOT TESTED**. For each row record: device model, Android version, launcher/OEM skin,
steps performed, observed result, and evidence (screenshot, screen recording, or command output, with a file name).

## Setup

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Use synthetic messages from a second phone or test accounts. Never paste real message content, OTPs or database files
into this record or the repository.

Useful evidence commands (the debug build allows `run-as`):

```bash
adb shell dumpsys notification --noredact > notif.txt          # active notifications: tags, channel, number=
adb shell cmd notification disallow_listener com.riyo.app/com.riyo.app.service.RiyoNotificationListener
adb shell cmd notification allow_listener com.riyo.app/com.riyo.app.service.RiyoNotificationListener
adb shell run-as com.riyo.app ls -la databases files shared_prefs
adb shell run-as com.riyo.app head -c 16 databases/riyo.db | xxd   # must NOT read "SQLite format 3"
```

## A. Encryption (Decision 7, launch gate)

| ID | Check | Steps | Expected | Result | Device / Android | Observed | Evidence |
|---|---|---|---|---|---|---|---|
| A1 | Reboot | Use Riyo, capture a few notifications, reboot, unlock, open Riyo | History intact; no storage error screen | NOT TESTED | | | |
| A2 | Lock / unlock | Lock 10+ min, unlock, open Riyo | Data readable | NOT TESTED | | | |
| A3 | Lock-screen change | Change PIN → pattern (and remove/re-add biometrics) where practical; reopen | Data readable, or an explicit key-loss notice naming what was lost; never silent | NOT TESTED | | | |
| A4 | OEM battery management | Enable the strictest OEM battery mode, leave overnight, reopen | Data readable | NOT TESTED | | | |
| A5 | No plaintext on disk | `run-as … head -c 16 databases/riyo.db` | Header is not `SQLite format 3` | NOT TESTED | | | |
| A6 | No plaintext fallback | Only if practical on a test phone: force key unavailability (e.g. clear Keystore via a credential reset) | "Riyo can't open its encrypted storage" error state or a disclosed clean start; never plaintext | NOT TESTED | | | |

## B. Notification listener and blind recovery (Decision 9)

| ID | Check | Steps | Expected | Result | Device / Android | Observed | Evidence |
|---|---|---|---|---|---|---|---|
| B1 | Realistic OEM kill | Apply OEM background restriction / battery saver; leave idle; record when the listener stops | Blind period recorded (Centre → "When Riyo couldn't see") | PASS — Smart mode only (session 6) | OnePlus 13R / 16 | Frozen by OxygenOS Hans 12:31–13:00 with the listener bound; on the first thaw Riyo recorded the 30-min gap, showed the Home notice and one trust notification; 17/17 probes captured, but **all were still in the shade** (removal step failed, see session 6 correction), so capture of items removed while frozen is NOT TESTED | evidence-s6 |
| B2 | 10–30 min loss | `disallow_listener` with Riyo in the background, wait ~15 min, `allow_listener` | One inline Home notice "Riyo couldn't see notifications between ‹t1› and ‹t2›."; dismissible; **no** trust notification | PASS (session 6) | OnePlus 13R / 16 | Cut 13:19:13–13:34:19 with Riyo in the background: Home notice "Riyo couldn't see notifications between 1:19 pm and 1:34 pm…" with Dismiss; no new trust notification (only the 13:00:44 one from B1); listener_disconnected / listener_connected logged; probes still in the shade (b2K1–4, b2T1–4) captured on reconnect | evidence-s6 |
| B3 | ≥30 min loss | Same, wait ≥35 min; repeat a second time | Notice **and exactly one** trust notification per loss; none on recovery; none if Riyo was in the foreground | PASS — two losses (sessions 6 and 13) | OnePlus 13R / 16 | Cut 13:38:46–14:13:52, Riyo in the background: one trust notification at 14:09:00 (30 min in), none on recovery; Home notice 1:38–2:13 pm; 10/10 kept probes stored, 0/10 removed probes (expected) | evidence-s6 |
| B4 | Unknown visibility | Fresh install before granting access; and right after a revoke | Home never says "Nothing needs you" | PARTIAL — revoke PASS; fresh install NOT TESTED (session 7) | OnePlus 13R / 16 | After revoke, reopened Home shows the access screen and "Riyo can't see your notifications"; never "Nothing needs you". Home already open does not update until resumed (finding) | evidence-s7/b4.txt |
| B5 | PAUSED | Pause Riyo | Home says "Paused"; no trust notification; distinct from the blind wording | PASS (session 7) | OnePlus 13R / 16 | Home: "Riyo is paused. Nothing new is being stored." / "Paused — Riyo isn't reading new notifications until you resume."; no new trust notification; probe posted while paused not stored | evidence-s7/b5.txt |

## C. Relay — Android 14 and 15 (Decision 1)

| ID | Check | Steps | Expected | Result | Device / Android | Observed | Evidence |
|---|---|---|---|---|---|---|---|
| C1 | Post before clear | Enable relay for one chat app; send a message | Riyo's relay is in `dumpsys` before the original leaves the shade | NOT TESTED | | | |
| C2 | Post failure keeps original | Block Riyo's relay channels (or revoke POST_NOTIFICATIONS); send a message | Original stays in the shade | NOT TESTED | | | |
| C3 | Swipe does not repost | Swipe the relay; have the app re-post the same notification | No new relay for that instance | NOT TESTED | | | |
| C4 | Tap opens source | Tap the relay | The source app (chat) opens; no Riyo screen in between unless it is the fallback | NOT TESTED | | | |
| C5 | No duplicate per instance | Several messages in one untouched chat | One relay updated in place, no second alert | NOT TESTED | | | |

## D. Launcher badges (Decision 1)

| ID | Launcher | Steps | Expected | Result | Device / Android | Observed | Evidence |
|---|---|---|---|---|---|---|---|
| D1 | Pixel Launcher | Generate relay, trust and reminder notifications | No dot/count on the Riyo icon; `dumpsys` shows `number=0` and channel badge off | NOT TESTED | | | |
| D2 | Samsung One UI | same | same | NOT TESTED | | | |
| D3 | Xiaomi HyperOS / MIUI | same | same | NOT TESTED | | | |
| D4 | OnePlus OxygenOS | same | same | NOT TESTED | | | |

## E. Passive notification actions (Decision 2)

| ID | Check | Expected | Result | Device / Android | Observed | Evidence |
|---|---|---|---|---|---|---|
| E1 | Tap an item's notification in the shade | Leaves Home; still in the Centre/History, labelled "Opened in App" | NOT TESTED | | | |
| E2 | Swipe it | Same; "Cleared in notification shade" | NOT TESTED | | | |
| E3 | Tap/swipe an open ask or a due item | Stays on Home | NOT TESTED | | | |
| E4 | The source app clears its own notification | Stays; "Removed by App" where shown | NOT TESTED | | | |
| E5 | Visit a relayed app for ≥3 s | Bundled relay entries go; an ALERT relay and its attention stay | NOT TESTED | | | |

## F. Attention lifecycle (Decision 4)

| ID | Check | Expected | Result | Device / Android | Observed | Evidence |
|---|---|---|---|---|---|---|
| F1 | Ride assigned | New attention item | NOT TESTED | | | |
| F2 | Driver arriving | New meaningful instance; the assigned one is superseded | NOT TESTED | | | |
| F3 | ETA changes | Same instance updated; no new alert | NOT TESTED | | | |
| F4 | Trip completed | Leaves Now; appears in History only | NOT TESTED | | | |
| F5 | Two OTPs | Newer supersedes older | NOT TESTED | | | |
| F6 | Promotions | No event, never on Home | NOT TESTED | | | |
| — | Amount/deadline change | OD-1 decided 2026-10-04 (0.34.0): an amount change updates the card in place; a due-date change moves it; T-3…T-1 "Coming up", T-0 NOW | NOT TESTED on a device | | | |

## G. Privacy with "Hide names on Home" on (Decision 10)

| ID | Check | Expected | Result | Device / Android | Observed | Evidence |
|---|---|---|---|---|---|---|
| G1 | Notification cards on Home | App and count only, e.g. "WhatsApp · 2 new messages" | NOT TESTED | | | |
| G2 | Life Moment card on Home | Kind of moment only; no name or own title | NOT TESTED | | | |
| G3 | Spio / Centre / History collapsed lists | Same rule | NOT TESTED | | | |
| G4 | Any collapsed Home card (switch on or off) | No message text, amounts, counterparties, merchants, financial/health/legal detail | NOT TESTED | | | |

## H. Erase Everything (Decision 6)

| ID | Check | Expected | Result | Device / Android | Observed | Evidence |
|---|---|---|---|---|---|---|
| H1 | Run Erase Everything | Report says complete only after verification; lists OS grants Riyo can't remove | NOT TESTED | | | |
| H2 | Storage after erase | `run-as … ls` shows no Riyo DB, key, salt, pilot files or settings | NOT TESTED | | | |
| H3 | First run | App returns to onboarding | NOT TESTED | | | |
| H4 | Capture paused | Send notifications before finishing onboarding; none is captured | NOT TESTED | | | |

## I. Real-data migration 0.31.0 → 0.32.1

| ID | Check | Steps | Expected | Result | Device / Android | Observed | Evidence |
|---|---|---|---|---|---|---|---|
| I1 | Upgrade in place | Phone with a real 0.31.0 install and data; `adb install -r` 0.32.1 | Opens without the storage error screen | NOT TESTED | | | |
| I2 | Data intact | Compare counts before/after (History, rules, People, Lio, Trio) | Unchanged, except per-sender ledger rows (rebuilt, hashed) | NOT TESTED | | | |
| I3 | Per-sender hashed | Inspect `source_days` (pulled DB, local only, never committed) | Person rows' `source` starts with `h:` | NOT TESTED | | | |
| I4 | No raw sender identifiers | Same, plus DataStore | No raw names/numbers outside the encrypted content store | NOT TESTED | | | |
| I5 | Automated real-DB test | `./gradlew :app:testDebugUnitTest -PriyoRealDb=<pulled db>` (stays on this machine) | `MigrationTest.realV02DeviceDatabaseUpgradesWithoutLoss` passes | NOT TESTED | | | |

## Summary

| Area | PASS | FAIL | NOT TESTED |
|---|---|---|---|
| A–I (44 checks) | 0 | 0 | 44 |

## Session log

### Session 1 — 2026-10-03, sections A and I requested — BLOCKED before any check

- Device seen by Windows: **OnePlus 13R** (USB VID_22D9 / PID_2764, OPPO group), as an MTP (file transfer) device only.
- `adb devices -l` after restarting the adb server (adb 1.0.41): **no devices**. No ADB interface is exposed, so USB
  debugging is off or this computer is not authorized on the phone.
- Model detail and Android version could not be read (they need adb).
- APK **not installed**. **No check in A or I was run**, and every row above stays NOT TESTED.
- To unblock: on the phone, Settings → About device → tap Build number 7× → Developer options → USB debugging on →
  reconnect the cable → accept "Allow USB debugging" (RSA fingerprint) on the phone. Then `adb devices` must list the
  phone as `device` (not `unauthorized`).

### Session 2 — 2026-10-03 01:37–01:45 IST — sections I and A — STOPPED ON FAILURE

**Device:** OnePlus 13R, model CPH2691 (product CPH2691IN), Android 16 (API 36), build CPH2691_16.0.10.500(EX01),
security patch 2026-08-01. adb serial authorized.
**Starting install:** Riyo **0.30.0** (versionCode 40) with real data, first installed 2026-09-30. Not 0.31.0 as the
plan assumed; 0.30.0 and 0.31.0 share DB schema 16, so the database path (16 → 17) is the same, but this is recorded as
a 0.30.0 → 0.32.1 upgrade.
**Backup before upgrade:** Riyo force-stopped at 01:38:15, then `riyo.db`, `-wal`, `-shm` and DataStore copied to a
local folder outside the repository (never committed).
**Baseline (from the backup copy):** plaintext SQLite (`SQLite format 3` header), user_version 16, integrity ok;
notifications 1323 (real, 0 demo), rules 23, behavior 167, usage_sessions 5527, source_days 253 (88 per-sender rows,
0 hashed); DataStore holds `user_name`, `life_lat`/`life_lon` and 2 raw `p:s:` declined entries in plaintext.

| ID | Result | Steps | Observed | Evidence (local, not committed) |
|---|---|---|---|---|
| I5 | **PASS** | `testDebugUnitTest --tests *MigrationTest.realV02DeviceDatabaseUpgradesWithoutLoss -PriyoRealDb=<copy of the backup>` on this computer (Robolectric, plaintext Room; SQLCipher not exercised) | before = after: notifications 1323, rules 23, behavior 167; 16 → 17 migration succeeded on real data | test XML |
| I1 | **FAIL** | `adb install -r riyo-0.32.1-debug.apk` (SHA-256 4c97a88c…); open Riyo | Explicit error screen: "Riyo can't open its encrypted storage — Riyo couldn't encrypt its stored data, so it won't open it." Repeats on every launch. Cause in logcat (`RiyoStorage`): `SQLiteCantOpenDatabaseException: unable to open database: …/riyo.db.convert (code 14)` at `DatabaseStorage.encryptExisting` (ATTACH of the new encrypted file, DatabaseStorage.kt:66) | `I1-first-open.png`, `logcat-after-upgrade.txt` |
| I2 | NOT TESTED | blocked by I1 (app shows no data) | On disk the data is preserved: integrity ok, user_version 16, all 24 tables identical to the baseline except usage_sessions +4 (rows timestamped 01:37:44–01:39:26, written by the 0.30.0 process between backup and install and merged by the conversion's WAL checkpoint at 01:39:33). The file stays byte-identical while 0.32.1 runs | `files-after-upgrade.txt`, counts diff |
| I3 | **FAIL** | inspect `source_days` on a pulled copy | The 16 → 17 migration never ran on the device: 88 per-sender rows still hold raw (unhashed) identifiers | counts only |
| I4 | **FAIL** | inspect DB and DataStore | DataStore: PASS on its own (raw `p:s:` entries 0; `user_name`, location, declined, suggestion memory now sealed `e_*`). Database: raw identifiers remain in a plaintext file | key-name listing (no values) |
| A5 | **FAIL** | `head -c 16 databases/riyo.db` | Header is `SQLite format 3`: the database is **still unencrypted on disk** after the upgrade; key file `riyo_db.key` and `riyo_id_salt` were created but never used for a database | `files-after-upgrade.txt` |
| A6 | **PASS** | observe the behaviour after the failed conversion; generate phone activity while 0.32.1 runs; re-pull and compare | No plaintext fallback: Riyo refuses to open the plaintext DB, shows the explicit error state, captures nothing, and does not write to the plaintext file (byte-identical before and after activity) | `I1-first-open.png`, cmp result |
| A1–A4 | NOT TESTED | blocked: no encrypted database exists on the device to survive a reboot, lock change or battery management | — | — |

**Stopped here per instruction.** No code changed. Riyo on this device is in its storage error state (not capturing)
until this is resolved; the user's data is intact on disk and in the local backup.

### Fix for the session-2 failure: 0.32.2 (not yet on any device)

**Root cause.** `DatabaseStorage.encryptExisting` opened the plaintext database with SQLCipher using `OPEN_READWRITE`
only, then ran `ATTACH DATABASE '<db>.convert' AS target KEY …` to create the encrypted copy. SQLite gives an ATTACHed
database the main connection's open flags, so without `SQLITE_OPEN_CREATE` it cannot create the new file:
`SQLITE_CANTOPEN (14)`. Reproduced in real SQLite (`SqliteAttachFlagsTest`, Robolectric native mode). The old tests
could not see it: Robolectric's default SQLite ignores open flags, and SQLCipher's native library cannot load in the JVM,
so the only conversion path ever exercised was "SQLCipher failed to load".

**Fix (0.32.2).** `SqlCipherConverter` opens its source with `OPEN_READWRITE | CREATE_IF_NECESSARY`. The conversion now
works from a snapshot copy (`<db>.source`) so the original is never opened; checks the encrypted copy on its own
(`cipher_integrity_check`, `integrity_check`, user_version and every table's row count) before anything moves; sets
the original aside with its WAL; moves the checked copy in and checks it again; only then deletes the plaintext.
Interrupted conversions are finished or undone on the next start; ambiguous states stop Riyo with every file kept.

**Validated so far: JVM only.** The real-SQLCipher test (`EncryptedConversionDeviceTest`, androidTest) is built but
**has not run**: there is no emulator on this machine, and the phone may not be used without explicit permission.

### Retry plan for the SAME database state (to run only when explicitly authorised)

Reference: on-device `riyo.db` after session 2 has SHA-256
`1bd7a436a18078a25947d1308d76228d04e1d91cf45e17eaabaaa3dfd2864f64` (the 0.30.0 data plus the 4 usage rows written
before the upgrade; schema 16, plaintext). Build to install: `app-debug.apk` 0.32.2 (versionCode 44), SHA-256
`b84b966a5d69ab96030f59aa3aa73ad6328906d6bcfd8de331201b6a0f03ce3a`. The local 0.30.0 backup is read-only, has its
hashes in `backup-0.30.0-20261003-013814.sha256`, and is never written to the phone by this plan.

1. `adb devices -l` lists CPH2691 as `device`; record the build and patch level.
2. Confirm the starting state is unchanged: `adb shell am force-stop com.riyo.app`, pull `databases/riyo.db` with
   `adb exec-out run-as com.riyo.app cat databases/riyo.db > before.db`, and check its SHA-256 equals the reference.
   If it differs, stop and record why.
3. Record the before counts from `before.db` (counts only): notifications, rules, behavior, usage_sessions,
   source_days, plus person rows and how many are hashed.
4. `adb logcat -c`, then `adb install -r app-debug.apk` (0.32.2). Check `dumpsys package com.riyo.app`
   shows versionName 0.32.2.
5. Open Riyo, wait 15 s, take a screenshot. **Expected:** no storage error screen; Home appears.
6. `adb logcat -d -s RiyoStorage` must show **no** "Encrypting the existing database failed" line.
7. `run-as … ls -la databases`: `riyo.db` present; **no** `.source`, `.convert`, `.previous`, `.previous-wal`.
   `head -c 16 riyo.db` must **not** be `SQLite format 3` (A5).
8. In the app: History count and rules match the before counts (I2). Pulled DB cannot be read without the key, which is
   expected; counts are compared in the app, and with `MigrationTest -PriyoRealDb` on the local copy (I5).
9. Erase nothing. Then continue with A1–A4 (reboot, lock/unlock, lock-screen change, OEM battery) on this now-encrypted
   database, and I3/I4 (per-sender rows hashed: confirm via the app's diagnostics or a key-holding debug export, never by
   committing data).
10. If step 5 or 6 fails: stop, keep the phone as is, collect `logcat -s RiyoStorage` and the `databases` listing.

Alternative: retry from the exact backup state (byte-identical 0.30.0 files) requires first restoring the backup copy
to the phone with `run-as`. That changes the phone and needs separate explicit permission.

On an emulator (when one is installed), the real-SQLCipher test: `./gradlew :app:connectedDebugAndroidTest`
(`EncryptedConversionDeviceTest`). **Never run that on a phone with Riyo data: it uninstalls the app afterwards.**

### Session 3 — 2026-10-03 02:13–02:20 IST — 0.32.2 retry on the same phone state — CONVERSION SUCCEEDED

**Device:** OnePlus 13R CPH2691, Android 16 (API 36), CPH2691_16.0.10.500(EX01), patch 2026-08-01.
**Before (02:13:38, Riyo force-stopped):** installed 0.32.1 (versionCode 43); `databases/` held only `riyo.db`
(1,511,424 B, plaintext); SHA-256 `1bd7a436…2864f64`, equal to the session-2 reference. Counts: integrity ok,
user_version 16, notifications 1323, rules 23, behavior 167, usage_sessions 5531, source_days 253 (88 per-sender,
0 hashed). The local 0.30.0 backup is read-only and its hashes still verify; it was not used or changed.
**Install:** `adb install -r riyo-0.32.2-debug.apk` (SHA-256 b84b966a…1f03ce3a) at 02:14:18–02:14:28 over the
existing install; no uninstall, no data clear. Conversion ran at 02:14:30 when the listener restarted the app.

| ID | Result | Observed | Evidence (local, not committed) |
|---|---|---|---|
| I1 | **PASS** | Riyo opens without the storage error; Home shows real data (Now 1, 5 waiting, Next 19, Later 1, Trio "low confidence"). No crash in the crash buffer; no `RiyoStorage` warning in logcat | `01-launch.png`, `04-home.png`, `logcat.txt` |
| A5 | **PASS** | `databases/` holds only `riyo.db`, `-wal`, `-shm`; **no** `.source`, `.convert`, `.previous*`. Header is not `SQLite format 3`; `riyo.db` and `riyo.db-wal` contain 0 occurrences of `SQLite format 3`, `CREATE TABLE`, `notifications`, `WhatsApp` (the plaintext control copy: 24 and 724) | `listing.txt`, `listing-2.txt`, `header.txt`, `plaintext-scan.txt` |
| I2 | **PARTIAL** | Same 24-hour window as before the upgrade: the app shows 434 notifications / 109 surfaced; the pre-upgrade copy has 433 / 109 for that window (+1 consistent with capture resuming after 02:14:30, not proven). Sealed settings read back (the saved name shows in Settings). Totals (1323 notifications, 23 rules, 167 learning rows) **not yet read** from Diagnostics: the phone locked before the screen could be opened | screenshots, UI dumps |
| I3 / I4 (DB part) | NOT TESTED | the hashed per-sender rows can only be seen through the app; pending | — |

**Incident during this session (caused by the tester, not the app):** while navigating to Diagnostics, a tap landed on
Settings → Theme while the list was still scrolling and changed **Theme from System to Dark** (confirmed in DataStore:
`theme_mode` SYSTEM → DARK). Not yet reverted: the phone then locked (screen timeout), and the tester must not enter the
PIN. To revert: Settings → Theme → System. No other setting or data was touched.

**Stopped here per instruction** (reboot, lock and OEM tests not started).

#### Session 3 (continued) — after the user unlocked the phone, 02:2x IST

- **Theme restored:** Settings → Theme → System (tap only after the element's position was identical in two
  consecutive screen reads). DataStore `theme_mode` confirmed back to SYSTEM. Incident closed.
- **I2 → PASS** (counts read in the app on the encrypted database):
  - Diagnostics "Stored" **1324** = the 1323 pre-upgrade notifications + 1. By level the app shows Critical 4,
    Important 258, Useful 185, Low 430, Filtered 447; the pre-upgrade copy has 4 / 258 / 185 / 429 / 447. The only
    difference is one new Low item captured after the upgrade.
  - Rules screen lists **23** rules: 11 move-to-area, 6 app quiet, 1 app-category mute, 1 sender prioritize, 4 app
    prioritize. The pre-upgrade copy has 11 / 6 / 1 / 1 / 4.
  - Diagnostics: sender rules 1, conversation rules 0, suggestions declined 2 (the 2 declined entries, now hashed).
  - Learning rows (167 `behavior`) are not shown as a number anywhere in the app. Not observed directly; the
    conversion itself refuses to promote a copy unless every table's row count equals the original, and it promoted.
- I3 / I4 (per-sender rows hashed) remain NOT TESTED (not visible as raw data in the app).
- Stopped. Reboot, lock and OEM battery tests not started.

### Session 4 — 2026-10-03 from 02:28 IST — A1–A4 on 0.32.2 (OnePlus 13R CPH2691, Android 16, patch 2026-08-01)

**Baseline (02:28:35):** sealed key `files/riyo_db.key` SHA-256 05e45068…de3e377 and salt `files/riyo_id_salt`
a5abc9b4…8569a720, both created 01:39:33 (by 0.32.1, reused by 0.32.2: the key already survived one app update);
no `riyo_storage` prefs (no data-lost marker); `riyo.db` header encrypted; listener bound.

| ID | Result | Steps | Observed | Evidence (local) |
|---|---|---|---|---|
| A1 | **PASS** | `adb reboot` 02:28:48; boot completed 02:29:24; the user unlocked; open Riyo | Key and salt byte-identical (same SHA-256 and mtime); no data-lost marker; header still encrypted; Riyo wrote to the encrypted DB at 02:29:36 (WAL mtime), i.e. opened it with the surviving key; 0 `RiyoStorage` warnings, 0 crashes since boot; Home shows the real data (Now, Next, "5 waiting on you"). The ~1 min outage produced no Home gap notice (correct: < 10 min is record-only) | `A-baseline.txt`, `A1.txt`, `A1-open.png`, `A1-logcat-boot.txt` |
| A2 | **PASS** | Screen locked (`input keyevent 26`) 02:30:30 → dozing with keyguard; sampled every minute until 02:41:48; the user unlocked 02:42; open Riyo | Locked 11+ min: the same Riyo process (pid 8737) the whole time; it wrote to the encrypted DB while locked at 02:34:32 and 02:39:32 (its 5-min liveness heartbeat). After unlock: key and salt byte-identical, no data-lost marker, header encrypted, 0 `RiyoStorage` warnings, 0 crashes; Home shows the real data | `A2.txt`, `A2-while-locked.txt`, `A2-open.png` |
| A4 | **PASS** (encryption) | The user set OnePlus Settings → Riyo → Battery usage → **Restrict background activity** (confirmed on the page; Android's own appops and standby bucket do not show it). Home key, screen locked 02:45:42; sampled every minute for 35 min; the user unlocked 03:22; then open Riyo | Key and salt byte-identical, no data-lost marker, header encrypted; Riyo wrote to the encrypted DB again at 03:22:18 and Home shows the real data; 0 `RiyoStorage` warnings, 0 crashes | `A4.txt`, `A4-while-idle.txt`, `A4-battery.png`, `A4-open.png`, `A4-logcat.txt` |
| A3 | **PASS** | The user changed the screen lock (user-reported; `dumpsys lock_settings` shows credential type PIN at 03:26, the change itself is not visible to adb); then `am force-stop com.riyo.app` and relaunch, so a **new process** (pid 14050, previously 8737) must unseal the key from the Keystore again | Key and salt byte-identical; no data-lost marker; header encrypted; the new process opened the encrypted DB (WAL written 03:26:39); 0 `RiyoStorage` warnings, 0 crashes; Home shows the real data. Not covered: removing and re-adding biometrics (not reported done) | `A3.txt`, `A3-open.png`, `A3-logcat.txt` |

**Observations from A4 (not encryption failures; for sections B and G):**
1. Under "Restrict background activity", the Riyo process stayed alive (same pid) and the listener stayed bound for all
   35 min, but Riyo **wrote nothing for 37 min** (02:44:32 → 03:22:18): its 5-minute liveness heartbeat stopped, unlike
   A2 (locked, unrestricted: writes at 02:34 and 02:39). At unlock the system logged
   `OplusAlarmAdjustment: unproxyAlarmsByUid … com.riyo.app`: OxygenOS had been holding Riyo's alarms. No trust
   notification and no Home gap notice appeared, because the listener never disconnected. Whether notifications posted
   in that window were captured is **not yet determined**. Follow up under B1 (realistic OEM restriction).
2. Home showed the headline "5 people are waiting on you" with the sub-line **"Nothing needs you yet."** directly
   above "NOW 1 · Needs you now". This contradicts Invariant 1 ("Riyo says nothing needs you only when…"). Recorded for
   B4 / G review; not changed.

The battery restriction is still set on the phone (user's choice to keep or revert).

**Section A summary (OnePlus 13R, Android 16):** A1 PASS, A2 PASS, A3 PASS (PIN change; biometrics change not
covered), A4 PASS, A5 PASS (session 3), A6 PASS (session 2: no plaintext fallback). The Decision 7 launch-gate checks
pass on this one device/OEM; other target OEMs (Pixel, Samsung, Xiaomi) remain untested.

### Session 5 — 2026-10-03 12:26, install 0.32.3 (versionCode 45) over 0.32.2

Device: OnePlus 13R CPH2691, Android 16, CPH2691_16.0.10.500(EX01). Installed with `adb install -r` (no uninstall,
no data clear). APK SHA-256 31f754cc12962449d9c44721bb9a1a716de06c915157032a61ceb44902297688. Evidence:
`validation/evidence-s5/` (pre.txt, install.txt, post.txt, open.png; logcat kept local, not committed).

| Check | Result |
|---|---|
| versionName / versionCode | 0.32.3 / 45 — PASS |
| App opens, data visible (385 notifications today) | PASS (opened on last-used Spio tab) |
| Key file SHA-256 unchanged (05e45068…e3e377) | PASS |
| Salt file SHA-256 unchanged (a5abc9b4…69a720) | PASS |
| riyo_storage prefs (no data_lost_at / salt_reset_at) | PASS — no prefs file |
| No `.source` / `.convert` / `.previous` files | PASS |
| riyo.db header not plaintext | PASS (encrypted bytes) |
| RiyoStorage log lines / crash buffer entries | 0 / 0 — PASS |

This confirms an upgrade over an already-encrypted database opens it with the existing key. It does **not** cover
F4 (gap detection under OEM restriction), F3 relay recovery, or the F6 wording on the real device; those remain for
the daytime session (gate B, C). Whether "Restrict background activity" is still on was not re-checked in this session.

### Session 6 — 2026-10-03 12:29–13:15, B1 under OxygenOS "Smart" battery mode (0.32.3)

Setting: Riyo battery = **Smart** (OxygenOS default; user-confirmed), phone locked and untouched, **USB-powered**
(deep idle stayed ACTIVE, so this is not a Doze test). Oracle independent of Riyo: 17 synthetic notifications posted
from adb as `com.android.shell` with title "RiyoProbe" (no personal content): S0 at 12:30:32, then every 5 min a kept
probe P1–P8 and a probe Q1–Q8 meant to be removed from the shade (snooze) 60 s later. **Correction (13:40): the snooze
command failed silently** (the unquoted key `0|com.android.shell|…` was split by the device shell on `|`), so every Q
probe stayed in the shade.

| Observation | Evidence |
|---|---|
| Riyo wrote nothing 12:30:59 → 13:00:51 (WAL mtime); pid 752 unchanged throughout | b1-run.txt |
| OxygenOS "Hans" freezer held uid 10056 (Riyo); first thaw `Hans update:[10056=false]` at 13:00:44 when one of Riyo's inexact alarms fired; refrozen 13:01:20 and again after 13:03:13 | logcat (kept local) |
| On thaw: `gap_reconciled 30m shade=44 postedInGap=25` (F4 fix working on device) | b1-health.txt |
| Trust notification posted 13:00:44: "Riyo couldn't see notifications between 12:30 pm and 1:00 pm…" | dumpsys |
| Home: same inline notice; headline "5 people are waiting on you", **no** "Nothing needs you yet." (F6 on device) | home-gap.png |
| Centre search "RiyoProbe": **17 found** — S0, P1–P8, Q1–Q8. All 17 were still in the shade at thaw, so the post-gap reconciliation alone could have captured them | search.png |

Result: B1 PASS for this setting (gap detected and reported). Whether callbacks are queued during a freeze, i.e. whether an
item posted **and removed** while frozen is kept, is **NOT TESTED** by this run. Of what remained in the shade, nothing was
missing. How often Smart-mode freezing produces such
notifications in normal use is **UNPROVEN** (one 40-minute run). Not covered: Restrict mode, battery power / Doze, a
frozen process that is then killed, queue overflow under heavy traffic.

**B2 (13:19–13:35):** `cmd notification disallow_listener` for 15 min with Riyo in the background (Home pressed), then
`allow_listener`. PASS: one inline Home notice for 1:19–1:34 pm, no trust notification, disconnect/connect in the
health log. 8 probes were posted during the cut; because of the same quoting fault none was actually removed, so all 8
were in the shade at reconnect and Riyo stored all 8 (Centre search b2K: 4 found, b2T: 4 found). That shows the
reconnect backfill; it says nothing about items removed during the cut (expected to be unrecoverable).

**B3 (13:38–14:24):** `disallow_listener` for 35 min, Riyo in the background; removal step fixed (key quoted) and
checked after each snooze (no failures logged). Results:
- Trust notification (id 7101, replacing the B1 one) posted at **14:09:00**, 30 min into the cut: "Notification access
  was turned off or interrupted. Riyo may miss important activity." No further post after reconnect at 14:13:52. PASS.
- Home: "Riyo couldn't see notifications between 1:38 pm and 2:13 pm. Items cleared during this time may be missing." PASS.
- Kept probes b3K1–K10 all stored (10/10, found by app name); removed probes b3T1–T10 not stored (0/10). The removed
  ones are unrecoverable, which matches what the notice says.
- b3K10 was not found by its text: Android flagged it `mSensitiveContent=true` (the text "b3K10" was treated as a possible
  one-time code). Riyo lacks RECEIVE_SENSITIVE_NOTIFICATIONS (appops `ignore`), so it receives such notifications
  redacted. Riyo stored the item with its time and app but not its words.
- Repeat cut 14:21:17–14:21:52 (35 s, 5 probes rpK1–5): 5/5 stored, no notice (below the 10-min threshold). PASS.

**New findings from session 6 (not fixed; no code changed):**
1. **F3 recovery uses a stale shade snapshot (probable defect).** `onListenerConnected` reads `activeNotifications`
   once, then backfills each item (which can mark and post new relays), then runs `relayRecovery` against relay IDs
   taken from that same earlier snapshot. An item relayed during the backfill is marked but absent from the stale
   presented set, so it is wrongly restored (unmarked) while its original was already taken from the shade. Seen as
   `relay_restored 1` at 13:36:54 and 14:18:51, after connects at 13:34:19 and 14:13:52, each right after a backfill
   `relay_posted`. Causation is inferred from code and timing, not proven per item. Suggested fix: run recovery before
   the backfill, or re-read `activeNotifications` immediately before recovery, with a regression test first.
2. **Reconnect catch-up is slow:** 2.5 min (13:34:19 → 13:36:54) and 5 min (14:13:52 → 14:18:51) from connect to the
   end of the backfill and recovery coroutine, with about 45–60 items in the shade.
3. **Android 15+ sensitive-notification redaction:** notifications that Android classifies as containing an OTP reach
   Riyo redacted. This affects search, classification and any OTP-related behaviour, and should be stated truthfully
   (Invariant 8). A product decision; nothing changed.
4. The trust notification has two wordings: a frozen gap uses "between ‹t1› and ‹t2›", a listener cut uses "access was
   turned off or interrupted". Both are accurate; noted for copy review.

Not tested this session: B3 second repetition, B4, B5, C (relay death), Restrict mode, battery power / Doze, and whether
items posted *and removed* while OxygenOS has Riyo frozen are delivered after thaw.

### Session 7 — 2026-10-03 14:47–14:53, install 0.32.4 (versionCode 46) over 0.32.3

0.32.4 changes only the F3 reconnect recovery (session 6 finding 1): recovery now reads the shade fresh, runs before the
backfill, and judges only marks made before the connection. Regression test
`f3_aRelayMadeAfterTheConnect_isNotRestoredByAStaleSnapshot` fails without the fix ("not restored") and passes with it;
full gate 948 tests, 0 failures, lint and both APKs built. APK SHA-256
0f83386562f4f6a62ce4740ba6dd0fe8b4079cb18a770c172dc8fa361c86a27d. `adb install -r` (no uninstall, no data clear); it
waited for the phone to be unlocked, then succeeded.

| Check | Result |
|---|---|
| versionName / versionCode | 0.32.4 / 46 — PASS |
| Key and salt SHA-256 unchanged (05e45068…, a5abc9b4…) | PASS |
| riyo_storage prefs, conversion leftovers | none / none — PASS |
| riyo.db header | encrypted — PASS |
| RiyoStorage lines / crash buffer | 0 / 0 — PASS |
| New process (pid 21738): app_start and listener_connected 14:52:20 | PASS |

The fix itself is unit-tested only. On the device it is NOT YET observed: that needs a reconnect where the backfill
relays something, with no spurious `relay_restored`.

**B1b (session 7, 14:55–15:43, 0.32.4): items posted and removed while OxygenOS has Riyo frozen.** Battery = Smart,
phone locked, USB-powered (no Doze). Removal now uses the quoted key and is verified after every snooze. Probe text is
letters only (`fzK<word>` kept, `fzT<word>` removed after 60 s) to avoid OTP redaction. An earlier attempt at 14:53 was
void (the user unplugged USB, which disconnected adb); its first pair (alpha) remained.

| Observation | Evidence |
|---|---|
| `Hans update:[10056=true]` at 14:56:06; no thaw until `[10056=false]` at 15:41:37 (unlock); WAL unchanged 14:56:01 → 15:41:51 | b1b2-run.txt, freeze/thaw logcat (kept local) |
| 8 kept + 8 transient probes posted 14:55:57–15:31:17; all 8 removals verified (`cmd notification list` no longer had them); 7 of the 8 pairs were posted and removed entirely inside the freeze | b1b2-run.txt |
| On thaw: trust notification at 15:41:38 and Home notice "Riyo couldn't see notifications between 2:55 pm and 3:41 pm…" | dumpsys, home-after-thaw.png |
| Centre search `fzT`: **9 found** (2:53 alpha, never removed, plus 2:55 india, then 3:01, 3:06, 3:11, 3:16, 3:21, 3:26, 3:31): **every removed-while-frozen probe was stored after thaw** | search-fzT.png |
| Centre search `fzK`: 9 found (alpha + 8) | search-fzK.png |
| No `relay_restored` after this thaw (0.32.4) | health log |

Result: **PASS. No loss across a 45-minute OxygenOS freeze.** Android queued the listener callbacks of the frozen
process and delivered them on thaw, including for notifications already gone from the shade. So on this device the
trust notification's "may be missing" was again a false alarm: the gap was real, nothing was lost. `gap_reconciled` had
not been logged within ~1 min of the thaw (backfill still running); the gap itself was recorded. Main thread skipped
309 frames during thaw processing (performance note). Still not covered: battery power / Doze, Restrict mode, a frozen
process that is killed (queued callbacks would then be lost), and queue limits under heavy traffic.

**B4, revoke part (session 7, 15:44–15:46).** A first attempt at 15:43 was void (the screen had gone off). With Riyo
open on Home: `disallow_listener` at 15:45:04, `allow_listener` at 15:45:22.
- "Nothing needs you" never appeared in any captured state. PASS.
- Reopened after the revoke: the access screen, "Riyo can't see your notifications — Notification access is off, so Riyo
  may miss important activity." PASS.
- **Finding:** Home does not react while it stays open. 5 s after the revoke it still showed "5 people are waiting on
  you" with no access warning. After access was restored it kept showing the access screen until it was reopened
  (15:45:46, normal Home). Visibility is read on resume, not observed. Low severity: nothing false is claimed, but the
  open screen is stale for as long as it stays open.
- Fresh-install case NOT TESTED: it would need a data wipe, which is not allowed on this phone (emulator item).

**B5 (session 7, 15:53).** The user turned off Data & privacy → "Process notifications". Home showed "Riyo is paused.
Nothing new is being stored." and "Paused — Riyo isn't reading new notifications until you resume.", which is distinct
from the blind wording (the older gap notice for 2:55–3:41 pm stayed). No "Nothing needs you". A probe posted at
15:53:19 ("pausedprobe") was still in the shade and was not stored (Centre search: no matches). The trust notification
was unchanged (still the 15:41:38 one). PASS.

**C — relay process death (session 7, 15:55, 0.32.4).** Two bundle relays were showing (Messages and LinkedIn, each
carrying 2 item IDs, with neither app's originals in the shade). `run-as com.riyo.app kill -9 21738` at 15:55:27.
- Android restarted Riyo (pid 29849): app_start and listener_connected at 15:55:29.
- Both relays still showing afterwards, unchanged (same `when`, 2 IDs each), not re-posted, and no originals back in the
  shade.
- No `relay_restored` in the 3 min after the restart (events: app_start, listener_connected, one relay decision, one
  shade tidy). Crash buffer empty.
Result: PASS for **death after a confirmed post**. Death between mark and post, or between post and confirm, cannot be
timed by hand on a device. It is covered only by the unit tests (RelayDeliveryTest f3_*, including the 0.32.4
stale-snapshot regression), so on the device it stays NOT TESTED. C1–C5 (the individual relay behaviours) were not run
as scripted checks this session.

**0.32.5 (code, not yet on the device).**
- B4 finding fixed: `RiyoNotificationListener.link` (StateFlow) mirrors `connected`, and `rememberNotificationAccess`
  re-checks access whenever it changes, so an open Home follows a revoke or restore at once.
  **Severity raised:** the new UI test `AccessUiTest.homeLeftOpen_followsAccessLostAndRestored_withoutResume` fails
  without the fix with Home still saying "Nothing needs you. Go live your life." after access was revoked: a false
  all-clear (Invariant 1) for as long as the screen stays open. On the device in session 7 the open Home showed
  "5 people are waiting on you", so the false all-clear was not visible there only because something needed the user.
- Slow reconnect backfill: not changed. A `backfill` health-log event (item count and seconds, no content) is added to
  measure it on the device before any change.
Full gate: 949 tests, 0 failures, lint, app and androidTest APKs. APK SHA-256
7301f4e034c7bb3bdb2951bdee276f0d25279821b446b201dfb1ba6a3a81e7c2.

### Session 8 — 2026-10-03 16:36, install 0.32.5 (versionCode 47) over 0.32.4

`adb install -r` 16:36:06–16:36:18, phone unlocked, no prompt. APK SHA-256 7301f4e0…a81e7c2. Key and salt SHA-256
unchanged, no riyo_storage prefs, no conversion leftovers, header encrypted, 0 RiyoStorage lines, crash buffer empty.
New pid 5366; app_start and listener_connected 16:36:18–19. Home opened normally ("5 people are waiting on you" plus a
gap notice for 4:19–4:30 pm, which 0.32.4 had recorded at 16:35:57 as `gap_reconciled 11m shade=102 postedInGap=4`).
Shade size at reconnect: about 102 notifications. PASS.
First on-device backfill measurement (0.32.5): connect 16:36:19 → `backfill 109 in 129s` at 16:38:33, about **1.2 s per
shade item**, on the IO dispatcher, with the per-item work (ingest dedupe, relay decision, tidy, hold and flow-guard
checks) running for items that are already stored. Cause not yet isolated; no change made.

**0.32.5 open-Home check on the device (session 8, 16:39).** Riyo open on Home, screen on, no resume.
- Revoke at 16:39:33: within 4 s the open Home switched to "Riyo isn't receiving notifications — Android disconnected
  Riyo's notification access… Reconnect". The fix works for the loss; no "Nothing needs you".
- Restore at 16:39:41 (listener_connected 16:39:40): the open Home **still** said "Riyo can't see your notifications —
  Notification access is off" 18 s later. **Cause:** on this phone the connect and disconnect callbacks arrive *before*
  Android updates the allowed-listeners setting that `isGranted` reads, so a re-check triggered by the callback reads the
  old answer. That is also why the revoke showed "disconnected" rather than "access is off".
- Also seen: `listener_connected` logged twice per connect (12:26:38, 16:36:19), with two concurrent backfills (`backfill
  109 in 129s` and `in 131s`, one second apart).

**0.32.6 (code):**
- `rememberNotificationAccess` also observes `Settings.Secure enabled_notification_listeners` with a ContentObserver.
  New test `homeLeftOpen_followsAccess_whenTheSettingChangesAfterTheCallback` reproduces the phone's order; it fails
  without the observer (shows "Riyo isn't receiving notifications") and passes with it.
- One reconnect catch-up at a time: a second connect cancels the running one (every step is idempotent).
- `backfill_steps` health event: total ms per step (read, ingest, relay, tidy, hold) to find the slow one.
- Test-only: ModeRepositoryTest reopened the same DataStore file before the old instance had shut down (timing-
  dependent, and failing on the committed 0.32.5 code too); it now waits for shutdown (`cancelAndJoin`).
Gate for 0.32.6: first full run failed 2 tests (ModeRepositoryTest, fixed above; and
`AccessUiTest.homeLeftOpen_followsAccessLostAndRestored_withoutResume`, which showed the access screen after restore).
AccessUiTest passed on its own, and the second full run was green: **950 tests, 0 failures**, lint, both APKs. The
AccessUiTest failure is therefore **intermittent and not diagnosed** (suspected test timing or shared static state);
recorded, not hidden. APK SHA-256 2413cbba9fcc3f6f7dd39da34660d980ca3523ed6fccc4b54d6fb326b4c61d27.

### Session 9 — 2026-10-03 17:09–17:25, 0.32.6 on the device

Install 17:09:11–17:09:22 (`adb install -r`), APK 2413cbba…c61d27. Key and salt unchanged, no prefs, header encrypted,
0 RiyoStorage lines, crash buffer empty. **One** `listener_connected` this time (17:09:22).
- Catch-up: `backfill 122 in 147s`, `backfill_steps read=202ms ingest=9707ms relay=8739ms tidy=119862ms hold=7431ms`.
  **The shade tidy is 82% of the time:** `tidyKeysFor` reloads every stored row from the last 7 days from the encrypted
  database and re-links threads, once per shade item.
- Open Home, revoke at 17:23:59: within 4 s it showed the "Notification access" screen. Restore at 17:24:07: within 5 s
  it was back to normal Home. **PASS in both directions** (the session 8 restore failure is fixed).
- OxygenOS Hans froze and thawed Riyo several times between 17:16 and 17:20 while the phone was unlocked (Riyo not in
  the foreground).

**0.32.7 (code):** the catch-up loads the tidy rows once (`NotificationRepository.TidyWindow`). Each decision gets
exactly the slice `getSince(postedAt − 7 d)` would return, with the item itself re-read fresh. The window reloads when the
catch-up stores a new row or relays one, and an item outside the window reads the database as before. New test
`tidyWithASharedWindow_decidesExactlyAsWithout` compares the decisions with and without the window for varied items,
including one stored after the window was loaded.
Gate for 0.32.7: 951 tests, 0 failures, lint, both APKs. APK SHA-256 4d8aeb6aa871b3276a8cfb7fcee02c1d443d6f29e23beaf45df92f7ffd45be97.

### Session 10 — 2026-10-03 17:32, 0.32.7 on the device

Install 17:32:47–17:32:57, APK 4d8aeb6a…45be97. Key and salt unchanged, no prefs, header encrypted, 0 RiyoStorage lines,
crash buffer empty. Catch-up: `backfill 127 in 157s`, `read=275ms ingest=19875ms relay=10319ms tidy=115412ms
hold=10571ms`. **The 0.32.7 change did not help** (tidy 115 s against 120 s before). Reloading the rows was not the main
cost, or the window was reloaded for most items (many were `ALREADY_RELAYED`, which counts as relayed and forces a
reload). The change is behaviour-neutral (equivalence test) and stays. **0.32.8** adds finer timing only (window
loads, row slicing, thread linking, decisions, shade dismissal, plus the window load count and size) to find the real cost.
Gate for 0.32.8: 951 tests, 0 failures, lint, both APKs. APK SHA-256 171264585d2cb5aa6b30b6673e06c279ee6db448658191a2200441a1536327e4.

### Session 11 — 2026-10-03 17:51–18:00, 0.32.8 on the device

Install 17:51:18–17:51:28, APK 17126458…6327e4. Key and salt unchanged, no prefs, header encrypted, 0 RiyoStorage lines,
crash buffer empty. Catch-up: `backfill 127 in 542s`, `read=253ms ingest=14022ms relay=11375ms window=396ms
rows=11937ms link=492924ms decide=128ms dismiss=0ms hold=9830ms windowLoads=1 windowRows=1621`.
- The wall time includes two OxygenOS freezes during the catch-up (Hans 17:52:33–17:57:03 and 17:58:04–18:00:09, about
  6.5 min), attributed mostly to `link`.
- **Cause found: `EventThreads.link`** re-classifies every row (`stageOf`: TextSignals plus many regexes, and
  `identifiersOf`) for each shade item, about 1,621 × 127 ≈ 206k classifications. Loading the rows (0.4 s, once),
  decisions (0.1 s) and dismissal (0 s) are not the cost.
- New finding: OxygenOS freezes Riyo even in the middle of a reconnect catch-up, so a slow catch-up stretches into
  many minutes in which Riyo's view is incomplete.

**0.32.9 (code):** `EventThreads.LinkMemo` remembers `stageOf` and `identifiersOf` per row object (both are pure functions
of the notification); the catch-up's shared window carries one memo, and link without a memo is unchanged. Test
`linkWithASharedMemo_isIdenticalToWithout` compares threads with and without the memo over overlapping slices and a warm
memo. Not yet measured on the device.
Gate for 0.32.9: 952 tests, 0 failures, lint, both APKs. APK SHA-256 019efcfb75c5d1ac287687779bdb5bd37106e04bb590007affe5aa1eaee12d6b.

### Session 12 — 2026-10-03 18:11, 0.32.9 on the device

Install 18:11:14–18:11:24 (phone locked), APK 019efcfb…e12d6b. Key and salt unchanged, no prefs, header encrypted,
0 RiyoStorage lines, crash buffer empty. Catch-up: **`backfill 132 in 50s`** (was 147–157 s for 122–127 items without
freezes), `read=195ms ingest=15373ms relay=9341ms window=1470ms rows=10054ms link=3629ms decide=277ms dismiss=193ms
hold=8392ms windowLoads=4 windowRows=1628`. **Linking fell from ~115 s to 3.6 s.** About 0.38 s per item remains,
spread over ingest (15 s), row slicing (10 s), relay (9 s) and hold checks (8 s). Further speed-ups are possible but no
longer dominant; not changed.

### Session 13 — 2026-10-03 18:13–18:52, B3 repeat (0.32.9), switched to Restrict during the cut

`disallow_listener` 18:13:42 → `allow_listener` 18:48:48. Riyo was on screen when the cut began. The user set Riyo's
battery to **Restrict** at about 18:17 and locked the phone at 18:18. Probes were letters only (`repK<a–j>` kept,
`repT<a–j>` removed after 60 s, all removals verified).
- **One** trust notification, "Notification access was turned off or interrupted…", posted at **18:46:47**. It was due
  at 18:43:42 (30 min); under Restrict, OxygenOS held Riyo's alarms (`proxyAlarmsByUid`) and delivered this one
  **about 3 min late**, on a brief thaw (`Hans update:[10056=false]` 18:46:46). None on recovery. PASS (with the delay
  noted).
- Home: "Riyo couldn't see notifications between 6:13 pm and 6:48 pm…". PASS.
- Centre search: `repK` **10 found**, `repT` no matches (0/10, expected). PASS.
B3 now has two runs (sessions 6 and 13). Restrict mode makes the 30-min alert late by however long OxygenOS holds
Riyo's alarms, so the alert's timeliness under Restrict is **not guaranteed**.
Reconnect catch-up after this cut (18:48:48): `backfill 141 in 133s`, `ingest=87878ms ... link=12734ms windowLoads=18`.
A 35-min cut leaves many *new* items to store, and each new row reloads the shared window, so ingest dominates here.
This is slower than the 50 s restart catch-up, but no longer one step running away. Recorded; not changed.

### Session 14 — 2026-10-03 18:52–19:53, B1 under **Restrict** (0.32.9), items posted and removed while frozen

Battery = Restrict (user-set), phone locked, USB-powered (no Doze). Probes `rsK<word>` kept and `rsT<word>` removed
after 60 s, all 8 removals verified.
- 18:53:07 `proxyAlarmsByUid(com.riyo.app)` + `Hans update:[10056=true]`. **No thaw at all** until the user unlocked at
  19:50:00 (`[10056=false]`, `unproxyAlarmsByUid`): **57 min frozen, alarms held throughout.** WAL unchanged
  18:52:50 → thaw.
- On thaw: trust notification at 19:50:00, "Riyo couldn't see notifications between 6:52 pm and 7:50 pm…", and the
  same Home notice. PASS.
- Centre search: each of `rsTquebec` … `rsTxray` **1 found** (8/8; 7 of them posted and removed inside the freeze),
  `rsK` 8 found. **No loss under Restrict either**: the queued callbacks were delivered on thaw.
- Under Restrict, Riyo cannot detect or report a gap until something unfreezes it (here the unlock, 57 min later). In
  Smart mode its own alarm thawed it after about 30 min (session 6). Detection latency under Restrict is therefore
  unbounded by Riyo.
User set Riyo's battery back to **Smart** after session 14 (2026-10-03 19:54).

### Session 15 — 2026-10-03 22:52–23:40, **simulated Doze** on the OnePlus (0.32.9, battery Smart)

Phone locked, USB connected. `dumpsys battery unplug` + `dumpsys deviceidle force-idle deep` (state `IDLE`) for 40 min,
re-forced every round; restored at the end (`deviceidle unforce`, `battery reset`; deep `ACTIVE`, USB powered true).
This is Android's own Doze, forced: **not** a real night on battery (OEM behaviour on real battery can differ).
- OxygenOS froze Riyo at 22:52:29 (`Hans update:[10056=true]`) and kept it frozen until the restore thawed it at
  23:32:37. WAL unchanged 22:52:20 → thaw. Riyo's own alarms did not wake it during forced Doze.
- 8 kept (`dzK<word>`) and 8 removed (`dzT<word>`, each removal verified) probes, posted 22:52–23:28.
- After the thaw: trust notification at 23:32:38, "Riyo couldn't see notifications between 10:52 pm and 11:32 pm…".
- Centre search: `dzK` 8 found; each of `dzTalfa` … `dzThotel` **1 found (8/8)**. **No loss under simulated Doze**:
  callbacks queued while frozen were delivered on thaw.
- As with Restrict, the gap is reported only when something unfreezes Riyo (here the end of the test), so the warning
  can be late; nothing was lost.
Real-battery Doze (wireless adb, about 1 h unplugged) remains **NOT TESTED**.

**0.33.0 (approved product decisions PD-1 and PD-2, see CONTRACT_V4_OPEN_DECISIONS.md).** First gate run: 2 failures in
AccessUiTest (the intermittent one from 0.32.6). **Diagnosed:** after a revoke, Home correctly shows its "Notification
access" card (rendered exactly when access is not granted), but the tests looked only for the blind headline lower in
the list, which is not always laid out when the test reads the screen. The tests now accept either signal and still fail
on "Nothing needs you" or on a missed restore (the session 8 bug still fails them). Second gate run: **954 tests,
0 failures**, lint, both APKs. APK SHA-256 aa88f6b754217d9699a2a498e2ee4e07a1657aceb0ec0f3b1ec4131035709868.

### Session 16 — 2026-10-04 00:02, install 0.33.0 (versionCode 52) over 0.32.9

`adb install -r` 00:02:45–00:02:56 (phone locked), APK aa88f6b7…709868. Key and salt SHA-256 unchanged, no prefs, header
encrypted, 0 RiyoStorage lines, crash buffer empty, new pid 2446. PASS. The new PD-1 and PD-2 wording is unit-tested; on
the device it is **not yet observed** (it needs the next freeze of 10 min or more, and a hidden-text item opened in details).

### Session 17 — 2026-10-04 00:07–00:15, emulator `riyo35` (Android 15, API 35, x86_64, `emulator-5560`), 0.33.0

Emulator 37.2.12 with the `system-images;android-35;default;x86_64` image, both installed by the user. Every command
targeted `emulator-5560` by serial; erase and data clears were guarded by a model check (`Android SDK built for x86_64`).
The OnePlus was connected but never targeted. App APK aa88f6b7…709868, test APK 45d12017…dbc81.

**Gate A, real SQLCipher (`am instrument` EncryptedConversionDeviceTest): OK (9 tests).** rootCause_attachNeedsCreate,
convertsTheV16PlaintextDatabase_andTheAppOpensIt, A2 sqlite_sequence preserved, A3 truncated key + plaintext kept and
converted, A4 truncated key + encrypted starts clean and says so, A5 missing key never opened with a new key, A6 wrong
key unavailable and nothing deleted, A7 interrupted export retried, A8 interrupted swap finished or undone. Evidence:
evidence-emu/gateA-raw.txt.

**B4, fresh install:** `pm clear`, then intro → "Not now". Home: the "Notification access" card plus "Riyo can't see
your notifications — Notification access is off…". Never "Nothing needs you". PASS.

**D, Erase everything:** sample data loaded (29 notifications; DB+WAL about 1.2 MB, key, salt, settings, pilot logs).
Privacy Center → Erase everything → Delete. Riyo showed "Riyo erased everything it stored", restarted (new pid) and
returned to the intro. Erase record `riyo_erase.xml`: ok=true, remaining="" (nothing left). The remaining tree is the
fresh empty store recreated at the restart (new key, salt and DB at 00:11, WAL 0.23 MB, logs containing only the new
app_start and onboarding entries). Capture stayed locked until onboarding was finished (Decision 6). PASS.

**E, raw identifiers:** notification access granted on the emulator; synthetic messages from "Zelda Quill",
"+91 98765 43210" and "9876543210" (messaging style, plain, payment). After capture (Home "1 person is waiting on you"),
every Riyo file except the database was scanned: **0 hits** in settings, pilot logs, prefs, key and salt. Database
header encrypted, 0 plaintext hits in DB+WAL. PASS for the unencrypted files. The declined and forgotten learning-key
path is proven by the JVM regression test only (not exercised on the device).

**New finding (not fixed; decision needed):** three synthetic messages posted *while capture was locked after the
erase* (zq1–zq3, 00:12) were never stored, although they were still in the shade after setup; right after setup Home said
**"Nothing needs you."** (00:13) while an unread message sat in the shade. Capture resuming does not trigger a catch-up
of the shade, and the all-clear does not wait for one. Options: catch up on the shade when capture resumes, or withhold
the all-clear until Riyo has read the shade once. This touches Decision 6 (erase) and Invariant 1.

**0.33.1 (PD-3, approved option A):** post-setup reconciliation of the active shade. Gate: **961 tests, 0 failures**,
lint 0 errors / 36 warnings, app and androidTest APKs. APK SHA-256
2367eb9e5b7e870d4e9e2b8816d1d5247dcefd75de91fb90417869de7f29d709. Not installed on any device.

### Session 18 — 2026-10-04 00:35–00:41, PD-3 on the emulator `riyo35` (0.33.1)

APK 2367eb9e…f29d709 on `emulator-5560` only (model-guarded). `pm clear`, access granted, setup; `pre1` posted;
Erase Everything at 00:37:11; then, with capture locked: `zqa` "Zelda Quill" and `zqb` "Bank alert" posted and left in
the shade, `zqgone` posted and removed (snooze, verified gone). Setup finished at 00:37:46; Home sampled for 20 s:
- 00:37:46: **"Checking Riyo's connection — Riyo hasn't confirmed it can see your notifications yet."** (the gate).
- Catch-up `backfill 5 in 1s` (shade incl. Android's own items), then from 00:37:52: "3 notifications · 0 surfaced ·
  2 kept out of your way" and "Nothing needs you." **Derived from the reconciled state:** Riyo stored the items and
  judged none needs the user (Shell-posted synthetic messages are not a chat app).
- Centre search: `Zelda` 1 found, `Bank` 1 found (**reconciled**), `Gone` no matches (**not reconstructed**), `Old`
  (`pre1`) 1 found.
PD-3 **PASS** on the emulator.
**Note for the product owner:** `pre1` was posted *before* the erase and was still showing in Android's shade, so the
post-setup reconciliation stored it again as a current notification. This follows the approved boundary ("reconcile
notifications currently active when setup completes"). Erase still removed everything Riyo had stored; Android's shade
itself is not Riyo's to clear.

### Session 19 — 2026-10-04 00:41, install 0.33.1 (versionCode 53) on the OnePlus

`adb install -r` 00:41:19–00:41:32, APK 2367eb9e…f29d709. Key and salt SHA-256 unchanged, no prefs, header encrypted,
0 RiyoStorage lines, crash buffer empty, new pid 20207. PASS. To observe after the night: the PD-1 "Your phone paused
Riyo…" notice and the PD-2 hidden-text line in details.

**0.34.0 (OD-1 decided 2026-10-04).** Dated payment obligations: T-3…T-1 once per local calendar day, T-0 NOW, one
obligation per (type, app, counterparty), Close ends it for its due date, Snooze honoured on Home. First gate run: 1
failure, `AttentionHistoryTest.handledLeavesAttentionButStaysInHistory`. Its fixture made the handled item a copy of the
open card due (the same obligation), which OD-1 now correctly closes; the fixture now uses another app, and a new test
`handlingOneUpdateOfAnObligationClosesIt` asserts the OD-1 behaviour. Second run: **975 tests, 0 failures**, lint
0 errors / 36 warnings, both APKs. APK SHA-256 2c14316e85a3ad6c846799e4b95b9a26d7fb5db8e8106d92e97407631eacbfb3.
Not installed on any device.

**0.35.0 (PD-4, one bill across apps, approved 2026-10-04).** Gate: **986 tests, 0 failures**, lint 0 errors /
36 warnings, both APKs. APK SHA-256 9d81610cad0855245297724ec70a3085e9da115049374b860003e08fd64cb999. Not installed.
Grouping is tested on synthetic alerts in typical wording; not yet checked against real alerts on a device.

### Session 20 — 2026-10-04 01:47, install 0.35.0 (versionCode 55) on the OnePlus

`adb install -r` 01:47:41–01:47:54, APK 9d81610c…64cb999. Key and salt SHA-256 unchanged, no prefs, header encrypted,
0 RiyoStorage lines, crash buffer empty, new pid 8732. PASS.
First look at real data on 0.35.0 (01:50, read from Riyo's Home entries only, no message text): one dated obligation,
"Card payment · Wed" in **Coming up** (Sunday Oct 4 → due Wednesday Oct 7 = T-3, FINAL_DAYS: as OD-1 specifies), from
one app, no "Also in …", and no "Same bill?" question in the Centre. There is nothing to merge yet; cross-app grouping
on real alerts is **NOT YET OBSERVED** (it needs the same bill announced by two or more apps).

### Session 21 — 2026-10-04 02:23–02:27, storage decisions SD-1…SD-7 on the emulator `riyo35` (0.36.0)

`emulator-5560` only (model-guarded); the OnePlus was not touched.
- **Gate A, real SQLCipher: OK (9 tests)**, including A4 and A5 rewritten for SD-6 (truncated or missing key with
  encrypted data → `KEY_LOST`, encrypted file byte-identical, no key made over it; Start fresh then opens clean). The
  first attempt crashed before any test ran because the emulator still had Riyo's notification access from session 18,
  so Android bound the real listener into the bare-Application test process (ClassCastException). Access was revoked
  on the emulator and the run repeated. Environment only; the app's Application is always RiyoApplication.
- **SD-6/SD-7 screen:** fresh install, then the key file truncated to 10 bytes via `run-as`. Riyo showed exactly the
  approved "Riyo can't open your previous history … Nothing has been deleted. Riyo isn't reading new notifications until
  you choose …" with **Try again** and **Start fresh**. Database hash unchanged (dfadc374…) after opening and after Try
  again. Start fresh showed the approved "Start fresh?" confirmation with Cancel; after confirming, Riyo restarted at the
  intro with a new 92-byte key and a new empty encrypted database. (The emulator's own System UI showed an ANR dialog
  once; dismissed with Wait.)
- The 7-day choice and the space and cause lines are unit-tested (`StorageScreenTest`), not shown on a device.
**0.36.0 final gate (clean build):** 994 tests, 0 failures, lint 0 errors / 35 warnings (the three new ApplySharedPref
hints on deliberate synchronous writes are suppressed with reasons; one pre-existing hint on `open()` is covered too).
App APK SHA-256 455295da52a837dc25771c61d514f89376def00f287503825e84d1e55abbbdc2; androidTest APK 03151dc5…a8c91e
(identical to the emulator run). The emulator ran app APK 58ec944b…3d112, built incrementally from the **same source**
(no code change between them); debug builds are not byte-reproducible between incremental and clean builds. Not
installed on the OnePlus.

### Session 22 — 2026-10-04 02:39, install 0.36.0 (versionCode 56) on the OnePlus

`adb install -r` 02:39:09–02:39:19, APK 455295da…bbdc2. Key and salt SHA-256 unchanged, header encrypted, 0 RiyoStorage
lines, crash buffer empty, new pid 19570; Home normal ("5 people are waiting on you"). New: an empty
`riyo_storage.xml` (`<map />`), created when a successful open clears the SD-1 clock key that was never set; no stuck
or data-lost marker. PASS. The storage error screens did not appear (storage healthy), as expected.

### Session 23 — 2026-10-04, install 0.37.0 (versionCode 57) on the OnePlus

`adb install -r`: Success, versionName 0.37.0, data kept (database files present), notification listener bound
again. No check run.

### Session 24 — PLAN: F, G, I3/I4 on the OnePlus (0.37.0). Nothing below is run yet.

Scope is Phase 1 exit validation only. No product or architecture change. Raw names, numbers or message text seen during
these checks are compared in memory on the PC and never written to the repository. Screenshots stay local in
`Desktop\Riyo\validation\session24\` and are never committed.

**Preconditions (checked 2026-10-04):** 0.37.0 installed; USB power; listener bound; "Hide names on Home" never set (off).

**Mandatory exit checks:**

| ID | Check | Method on the OnePlus | Pass rule | Status |
|---|---|---|---|---|
| F1 | Ride booked | probe from `adb` (same title, words only, no digits so Android does not hide it): "Your ride is booked, finding you a driver" | one attention item for the ride | NOT RUN |
| F2 | Driver assigned, then arriving | probes: "Your driver has been assigned", then "Your driver is arriving now at your pickup" | the same ride thread moves on; the earlier stage is replaced, not listed twice; arriving is in NOW | NOT RUN |
| F3 | ETA changes | probe: "Your driver is arriving shortly at your pickup" | the same item updates; no second alert | NOT RUN |
| F4 | Trip completed | probe: "Your trip is completed, rate your driver" | leaves NOW; shown in History only | NOT RUN |
| F5 | Two OTPs | the tester requests two real one-time codes from one service, about a minute apart; also one `adb` probe pair | the newer replaces the older. **Known risk:** Android 16 hides OTP text from Riyo (session 15), so Riyo may only see "Sensitive notification content hidden". If so, record the result as observed, without a verdict, and raise it for a product decision; no invented behaviour | NOT RUN |
| F6 | Promotions | the tester's real promotions in the shade, plus probe "Flat half price sale today only, shop now" | no event; never on Home (NOW/NEXT/LATER or cards) | NOT RUN |
| G1 | Notification cards on Home, Hide names ON | screen text read with `uiautomator dump` and compared in memory with the sender names currently in the shade | app and count only; 0 names | NOT RUN |
| G2 | Life Moment card on Home, Hide names ON | same | kind of moment only; no name, no title you wrote | NOT RUN (or N/A if no moment within the Home window) |
| G3 | Spio, Centre, History collapsed lists, Hide names ON | same, on each screen | 0 names | NOT RUN |
| G4 | Every collapsed card, switch OFF and ON | same, plus a check for amounts (₹ / Rs + digits) and message text | no message text, amounts, counterparties or financial/health/legal detail in any collapsed card, in either setting | NOT RUN |
| I3 | Per-sender rows hashed (inside the encrypted database) | no screen shows them and the database cannot be read off the phone (Keystore key). Needs a method decision, see below | every person row's `source` starts with `h:` (counts only) | NOT RUN, method pending |
| I4 | No raw names or numbers outside the encrypted store | `run-as` read of every Riyo file other than the database (DataStore, shared_prefs, files, cache, no_backup), streamed to the PC and searched in memory for the shade's sender names and for 10-digit phone numbers; the database files checked for an encrypted header and 0 plaintext hits | 0 hits outside the encrypted store | NOT RUN |

**Method decision needed for I3:** (a) a new read-only instrumentation test that counts hashed vs raw `source` values and
prints counts only, run on the OnePlus with `am instrument` (installs the test APK next to Riyo; never
`connectedDebugAndroidTest`, which uninstalls the app); or (b) accept the emulator proof (session 17) for I3 and run
I4 on the OnePlus. Needs explicit approval before either.

**Next after these:** OD-1 (real card payment due Wed 2026-10-07) and PD-4 / wording (normal use). Optional hardening,
not exit-blocking: real battery Doze, relay death between post and confirm on the device.

#### Session 24 — observation from the tester's screenshot (Home, 0.37.0), before any planned check

- **Phone-paused notice, new wording (Invariant 8 #8):** shown on the OnePlus as "Your phone paused Riyo between 10:02 am
  and 10:24 am. Riyo caught up with what Android kept for it." The wording renders as approved. Whether this notice is
  correct is **under investigation** (next item).
- **FINDING (open): Home header time disagrees with the clock.** The status bar says 10:25; the Home header says
  "Sunday, 4 October · 3:15 am"; the paused notice (also Riyo's) says 10:02–10:24 am. 3:15 am matches the real
  time of these sessions (session 22 at 02:39 IST). Two possible causes, not yet told apart: (1) the phone's wall clock
  jumped about 7 h 10 min forward (the 10 minutes rule out a time zone change), so the notice is based on the
  changed clock and may be a false pause; (2) Home's once-a-minute clock (`minuteTicker`, `ViewModels.kt`) stopped
  while the app was frozen. Home planning (NOW/NEXT, expiry, "Longest 44h 21m") uses the same `now`, so this is not
  just a cosmetic issue. Needs `adb shell date`, the auto-time setting and logcat; the phone dropped off USB at the time.
- **OD-1 (observation only, not a verdict):** "PhonePe · Card payment · Wed" is in NEXT on Sunday (T-3, final days),
  which matches the decided window. No "Also in …" was visible in the collapsed row; PD-4 is not judged from this.

#### Session 24 — header clock finding, diagnosed on the OnePlus (10:33–10:49 IST)

- Phone clock correct: `date` 10:33:06 IST, same as the PC; `auto_time` 1, `auto_time_zone` 1, zone Asia/Kolkata;
  `dumpsys alarm` "Num time change events: 0". **Cause (1), a clock jump, is ruled out.** The earlier note's guess that
  3:15 am was the real time was wrong: the Riyo process started 03:13:25 (the 0.37.0 install) and the header kept
  its first minute-tick value. The 10:02–10:24 paused notice is therefore consistent with a real OxygenOS freeze.
- Open in the foreground: the header was right on opening (10:36) and advanced every minute (12 samples, 15 s apart).
  It trails the real minute by up to 60 s because the ticker counts 60 s from when it starts, not from the minute.
- **Reproduced:** Riyo on Home, phone locked 10:40:57 to about 10:46:45 (frozen while locked). First sample after
  unlock, 10:46:50: header **"10:40 am"**; next sample, 10:46:57: "10:46 am"; correct after that (18 samples).
- **Verdict: transient stale time after unfreeze, a few seconds (≤ 7 s observed).** For those seconds Home shows the
  lock-time clock, and anything computed from Home's `now` (NOW/NEXT, "Longest …") uses it too. The morning screenshot
  was taken inside this window. Severity low; it is a code fix (re-read the clock when Home comes back to the screen),
  pending approval. Not judged exit-blocking here; that is a product call.

#### Session 24 — clock fix 0.37.1 (versionCode 58) verified on the OnePlus

Install 11:0x IST (`adb install -r`, app APK SHA-256 `5aa81cb5…07cf46c0`; data kept; listener bound again).
Riyo on Home, locked 11:04:45 to about 11:24:05 (frozen while locked). Samples after unlock, about 4 s apart:
11:24:08 "11:24 am" (first sample, **correct**) … 11:25:02 "11:24 am", 11:25:06 "11:25 am".
**Header clock finding: FIXED and verified on the device.** Right after unlock the header now shows the current time
(it showed the lock time for up to 7 s on 0.37.0). The minute changes a few seconds after the real minute, within how
fast the screen can be sampled (it was up to 60 s late before).

#### Session 24 — F on the OnePlus (0.37.1), 11:25–11:30 IST

Probes from `adb` (package `com.android.shell`, title "Ride update", tag `f24ride`, words only), Home read with
`uiautomator dump` (zones and the test rows only); screenshots local in `validation\session24\`, not committed.

| ID | Result | Observed |
|---|---|---|
| F1 | **PASS** | 11:25:33 "Your ride is booked, finding you a driver" → one row in NEXT: "Shell · Ride booked · Ride" (NEXT 29 → 30) |
| F2 | **PASS** | 11:27:03 "Your driver has been assigned" → the same row: "Ride · Driver assigned · 2 updates" (not listed twice). 11:27:18 "Your driver is arriving now at your pickup" → the row moved to **NOW**: "Ride · Driver arriving · 3 updates" |
| F3 | **PASS** | 11:27:34 "Your driver is arriving shortly at your pickup" → same row, "4 updates", still NOW. Riyo's own notifications unchanged (only the existing WhatsApp Business relay bundle). Caveat: the shell app is not relay-enabled, so "no new alert" is trivially true for this source |
| F4 | **PASS** | 11:27:50 "Your trip is completed, rate your driver" → gone from NOW and NEXT (NEXT back to 29; full Home scrolled, no ride row); History lists all five updates (11:25, 11:27 ×4) |
| F6 | **PARTIAL — open question** | Probe 11:29:19 "Big Sale" / "Flat half price sale today only, shop now and use the coupon": not on Home (NEXT stays 29; "kept out of your way" 363 → 364). **But** real WhatsApp Business chats from brand accounts are in NEXT on Home: "Domino's Pizza India" (1 new message), "Prime Video India" (1), "The Economic Times" (3). Their text is no longer in the shade, so why Riyo kept them (promotion not recognised, or treated as a chat) is not yet known |
| F5 | NOT RUN | needs the tester's two real one-time codes |

#### Session 24 — F5 on the OnePlus (0.37.1), 11:35–11:39 IST: observed, no verdict

- The tester requested IDFC FIRST Bank one-time codes (through an Amazon payment page). The codes arrived by SMS in
  Google Messages (and a Truecaller copy). `dumpsys notification`: all three records `mSensitiveContent=true`, so
  Android 16 hides their words from Riyo.
- Riyo's History: one row, "Messages · 11:35 am · **Notification**". "Notification" is `Privacy.kind` when there is
  **no event**: Riyo did not see an OTP, because the text it received was Android's placeholder. Not on Home.
- So "the newer code supersedes the older" (Decision 4) **cannot happen on this phone for real OTPs**: Riyo never gets
  the words that make it an OTP. Recorded as observed, with no PASS/FAIL, for a product decision (as planned). How many
  codes the tester received: **one** (tester, 11:4x). A second code would reach Riyo the same way (hidden), so a repeat
  would not change the observation.
- Tester-safety note: one of the evidence commands printed a Truecaller notification title that may have been a code
  into the session output (not saved, not repeated). The filter has been fixed; the tester was told to treat the code
  as used.
- Note for F6: the 11:29 "Big Sale" probe shows in History as "Shell · Notification", i.e. no event, consistent with
  "no event, never on Home" for the probe.

#### Session 24 — F5 decision and F6 cause (tester, 11:42 IST)

- **F5: product decision (i), 2026-10-04:** on Android 15+ the OTP check is **not applicable**. Android hides the code's
  words from Riyo, so Riyo cannot know it is an OTP. Accepted for Phase 1 as long as the hidden item stays protected and is
  never presented as a code (observed: "Messages · Notification", no event, not on Home). **F5 status: N/A on Android
  15+ (decided).**
- **F6 cause (tester's screenshot of the Domino's Pizza India detail):** the message is a wallet notice ("Your wallet
  has been credited successfully … Expires Today"), not worded as a sale. Riyo: **Important**, Personal, Open. "Why":
  direct message from Domino's Pizza India; **you prioritize this app** (the tester's own rule on WhatsApp Business);
  time-sensitive ("Expires Today"); **waiting for your reply**. Learned: ranked lower (−1), opened 4, marked 1 not useful.
  - Riyo did **not** classify it as a promotion (no promotion reason), so "promotions never on Home" is not violated
    by Riyo's own decision. It is on Home because of the tester's own priority rule plus the expiry wording.
  - **Open product question (no behaviour invented):** should a message from a business account on WhatsApp Business
    count as "a person waiting on you" and as a direct message? Today it does, so brand chats may be inside "5 people
    are waiting on you". That is an inferred claim shown as fact (Invariant 8), raised for decision.
  - Prime Video India and The Economic Times rows not inspected.
- **F6 status: PASS for promotions Riyo recognises (probe: no event, not on Home); brand-chat question open for product.**

#### Session 24 — G on the OnePlus (0.37.1), 11:46–12:12 IST

Method: the visible text of Home (list expanded), Spio, Riyo Centre and History, scrolled end to end, read with
`uiautomator dump` with "Hide names on Home" **off** (11:46–11:51), then **on** (set by the tester; stored value
`hide_names_home = true` read back from DataStore, 12:05). Text kept only in a temporary folder on the PC, compared there,
then deleted; nothing committed. Navigation finding: the tester could not find the switch (it is under Settings →
**Notifications**, not "Data & privacy"); recorded as a UX point, no change.

| ID | Result | Observed |
|---|---|---|
| G1 | **PASS** | Off: Home rows name who (a chat or group name, a masked number such as "+91 ••••• ••223"). On: the same rows read "WhatsApp Business · WhatsApp Business · 21 new messages", app and count only. 0 of the 16 names seen with it off appear anywhere on Home with it on (two string hits were false matches: "Removed by App", and the app named PowerUp) |
| G2 | NOT RUN (no data) | No Life Moment card on Home today in either setting, so there was nothing to check |
| G3 | **PASS** | On: Spio orbit and the Personal area list ("WhatsApp Business · 121 messages · 21 need attention", "Weather", "Messages", "Phone"), Riyo Centre ("Messages · Message", "WhatsApp Business, Message"), History: 0 names. Off, the same lists showed chat names, sender IDs and masked numbers |
| G4 | **PASS, with notes** | Amounts (₹ / Rs / INR followed by digits): 0 in either setting on all four screens. Message text: of the 46 notification bodies in the shade, none appears on any captured screen in either setting (only "Notification" and a masked number, both Riyo's own words). Notes: (1) only bodies still in the shade could be compared; (2) with the switch **off**, some rows show a notification's own title where a name would be (Weather's "Temperature change today" on Home, "Remo, see what's on Spotlight" and "Amazon Now" in History). Titles are not message text, but one contains the tester's name; raised for product, no change |

Other observation: Home says "5 people are waiting on you" while Spio → Personal says "10 people waiting on you · oldest
22 h" at the same time. Different scopes may explain it (not yet traced); raised, no change.

#### Session 24 — I4 on the OnePlus (0.37.1), 12:15–12:25 IST: **PASS**

"Hide names on Home" back off first (tester; stored value read back `false`).

- Riyo's private storage (`run-as com.riyo.app find . -type f`): 11 files: `cache/riyo.db.lck`,
  `databases/riyo.db`, `-wal`, `-shm`, `files/datastore/riyo_settings.preferences_pb`, `files/pilot/health.log`,
  `files/pilot/usage.tsv`, `files/profileInstalled`, `files/riyo_db.key`, `files/riyo_id_salt`,
  `shared_prefs/riyo_storage.xml`. No `.source`, `.convert` or `.previous` files.
- Each file streamed to the PC and searched there in memory (temporary copies deleted), counts only:
  - **names**: 17 sender/chat names (12 seen on Riyo's screens with names shown, plus messaging-app conversation titles
    in the shade), case-insensitive: **0 hits in every file**;
  - **phone numbers** (Indian mobile, optional +91, digit-bounded so timestamps don't match): **0 hits in every file**;
  - `databases/riyo.db` header is not "SQLite format 3" (encrypted).
- Method checks: the first run was invalid (name search aborted on binary data; the number pattern matched inside
  timestamps) and was redone. Positive control on a sample containing a name and two numbers next to a timestamp:
  names 1/1, numbers 2/2, timestamp not matched.
- Result: **I4 PASS**: no raw names or phone numbers outside the encrypted database on the OnePlus.

#### Session 24 — I3 on the OnePlus (0.37.1), 12:15:32–12:15:44 IST: **PASS**

Method (approved by the tester: option (a)): `PhoneSourceHashCountTest` (androidTest, read-only). Test APK SHA-256
`9a868810…`; `adb install -r -t`, then only
`am instrument -w -r -e class com.riyo.app.PhoneSourceHashCountTest com.riyo.app.test/com.riyo.app.StorageTestRunner`
(never `connectedDebugAndroidTest`). It opened `riyo.db` with SQLCipher `OPEN_READONLY` and the app's sealed key, and
reported counts only:

| `source_days` | count |
|---|---|
| rows | 382 |
| per-app rows | 255 |
| per-person rows | 127 |
| per-person rows hashed (`h:` + 32 hex) | **127** |
| per-person rows not hashed / not in hash form | **0 / 0** |

`OK (1 test)`. Database files unchanged in name afterwards (`riyo.db`, `-wal`, `-shm`). Test APK uninstalled after the
run (`com.riyo.app.test`); `com.riyo.app` untouched. Side effect: `am instrument` restarts Riyo's process, so the
notification listener was disconnected after the run until Riyo was reopened (checked below).
- After the run: listener not bound until the tester opened Riyo (12:16); then bound again
  (`INotificationListener$Stub$Proxy` present). Capture checked with one probe ("Session check", 12:16), which appears in
  History; probe removed from the shade afterwards. Temporary text captures on the PC deleted.

#### Session 24 — product decisions 2026-10-04 (after F/G/I) and the Home vs Spio count trace

Decisions (tester, recorded verbatim in substance): (1) business, brand, service and automated WhatsApp accounts must not
count as "people waiting on you"; only individual human contacts (and, as before, groups) count; no new category;
smallest change; re-run F6. (2) Trace Home "5" vs Spio "10" before changing either; then **"fix count"** approved.
(3) Move "Hide names on Home" to Settings → Data & privacy, behaviour unchanged. (4) A raw notification title must not
bypass the Decision 10 rules (collapsed cards may show a sender/contact name, a masked number or a group name, never
message text). (5) G2 must be run with a controlled test moment, then the test data removed.

**Count trace (code, then device, 0.37.1, 12:36 IST):**
- Home: `HomeMoments.peopleWaiting(..., max = 5)` took the 5 longest waits; the headline ("5 people are waiting on
  you") and the NOW card ("5 waiting on you") counted that capped list. Scope: chat threads in Home's urgent + waiting
  lists across all areas, counted per thread (no "today" limit; waits up to 47 h).
- Spio → Personal: `SpaceLens.lens` counts **distinct names** among **today's** open chat notifications in the
  Personal area only ("10 people waiting on you · oldest 22 h").
- Both counted any "conversation", including brand accounts and app titles used as a sender.
- Device, Home expanded: exactly five entries: a masked number (47h 1m), a group "Airtel AP … Alumni Group" (46h 53m),
  **Domino's Pizza India** (46h 26m), Mahesh MSL Jio (46h 2m), **The Economic Times** (27h 21m). Two of the five are
  brands. So "5" was a cap, not a count.

#### Session 24 — 0.37.2 (versionCode 59) on the OnePlus, 12:50–13:10 IST

Install: `adb install -r`, APK SHA-256 `04739172…81cab5ba`, data kept, listener bound. Gate before install: 1008 tests
(21 skipped, 0 failures), lint 0 errors.

| Check | Result | Observed |
|---|---|---|
| F6 re-run (brand chats) | **PARTIAL** | Home: "**7** people are waiting on you" (the true count; was capped at 5). Domino's Pizza India and The Economic Times are **gone**. **"TOI Money" (a brand) still counts**: its name has no organisation word and its wording wasn't caught. Fix pending (below) |
| Home vs Spio count | Explained | Spio → Personal now "**6** people waiting on you · oldest 23 h" (was 10). Remaining 7 vs 6 is scope only: Home counts chat threads across all areas over two days ("Mahesh MSL Jio" twice: WhatsApp Business and Phone); Spio counts distinct names, today, Personal only. Not changed; reported for product |
| History titles | **PARTIAL** | "Remo, see what's on Spotlight", "Temperature change today", "Amazon Now" no longer appear in History. **cult.fit "Peak scrolling hours 🌙" still shows as the "who"** (it reads like a short name). Fix pending (below) |
| Switch location | **PASS** | Riyo Centre → Settings → Data & privacy → Controls: "Process notifications", "Keep history for", **"Hide names on Home"**, then "Encrypted on this phone, always" |
| **G2** Life Moment card | **PASS** | Test moment typed into People → Tell Riyo: "Testgee's birthday 5 October" (Friend). Hide names **off**: "A MOMENT WORTH REMEMBERING · Testgee · Birthday · Tomorrow · Want to do something for Testgee?" (names are allowed off). Hide names **on** (stored `true`, set by the tester): "A MOMENT WORTH REMEMBERING · Birthday · Someone in your world · Tomorrow · Want to do something for them?"; "Testgee" appears **0** times on Home. Test person removed ("Testgee was removed from People"; Undo not tapped); clean-up check on Home/People pending (the phone locked) |

Other observations (no change): Settings → About says "Riyo 0.31.0" (stale version label); the moment card's
"Later" button wraps as "Late / r"; People suggests "You hear from Snapchat often" and "You hear from Truecaller often"
(apps offered as people, same root as the title fallback).

**Pending fix (same decisions, smallest change):** (a) an app's title may stand in for a sender only in messaging,
SMS/calling and email apps (the classifier's Personal packages plus its contextual packages); (b) "money" added to the
organisation words (TOI Money, PowerUp Money). Then re-run F6 and the History check.

#### Session 24 — 0.37.3 (versionCode 60): gate and install record

- First full gate (tests, lint and APKs in one Gradle run): **failed**, 1 test (`AccessUiTest.homeLeftOpen_followsAccessLostAndRestored_withoutResume`,
  the "access off" card not yet shown after a fixed 1.5 s step); lint did not run. The install command had been chained
  after it and completed on the phone at 13:35:16 even though the command was stopped: **0.37.3 reached the phone before
  a passing gate.** Recorded as a process slip.
- The test passed 6 forced re-runs alone; it now waits (bounded, 5 s) for the card, like its neighbours.
- Second full gate: 4 `RiyoUiTest` failures, two of them showing Home in the "Riyo is paused" state from the previous
  test's setting (a test-setup race under load; none touch this change).
- **Sequential gate (all unit tests, then lint and both APKs): 1009 tests, 21 skipped, 0 failures; lint 0 errors.**
  App APK SHA-256 `695854e85a3e760eba8b6c39a9733f15c1495d2dcd0b6904b03da79b181c65f4`, **identical** to the APK installed at
  13:35:16, so the phone runs exactly the gated build; no re-install needed.
- Open hardening item (not exit-blocking): Robolectric UI tests race on shared settings when the machine is loaded.

#### Session 24 — 0.37.3 on the OnePlus (gated build, SHA-256 `695854e8…`), 14:0x IST

"Hide names on Home" back **off** (tester; stored `false`).

| Check | Result | Observed |
|---|---|---|
| **F6** (re-run, brand chats) | **PASS** | Home: "5 people are waiting on you": Mahesh MSL Jio (WhatsApp Business), Airtel AP … Alumni Group, a masked number, Mahesh MSL Jio (Phone), R Shaik (Messages). No business account (TOI Money, Domino's Pizza India, The Economic Times all gone). Promotion probe result from earlier still holds |
| **History titles** (decision 4) | **PASS** | History scrolled end to end (1,209 text lines): "Peak scrolling…", "Remo, see…", "Temperature change…", "Amazon Now", "Spotlight": 0 each. cult.fit rows show the app and the time only. With the switch off, real chat names and masked numbers still show (R Shaik 1, masked numbers 12, the Alumni group 6), as Decision 10 allows |
| **G2 clean-up** | **Done** | "Testgee": 0 in People, 0 on Home; no moment card on Home |
| Home vs Spio | Explained, not changed | Remaining difference is scope (threads across areas over two days vs distinct names today in Personal); awaiting product |

Temporary text captures on the PC deleted.

#### Session 24 — closure decisions 2026-10-04 (second set) and build 0.37.4 (versionCode 61): CHECKED, NOT INSTALLED

Process from now on: **CHECK → PASS → INSTALL → TEST**; installs are never chained to a check.

Changes: (4) About version label fixed (`BuildConfigInfo` 0.37.4 / 61; `BuildConfigInfoTest` fails on any drift from
`app/build.gradle.kts`). (5) Moment card buttons flow to a second line (`FlowRow`, labels single-line). (6) Entity
boundary `EntityKind` (HUMAN, HUMAN_GROUP, BUSINESS, BRAND, SERVICE, APP, SYSTEM, UNKNOWN; only HUMAN and HUMAN_GROUP are
people) applied to Home waiting, Spio people line and stat, open asks, per-person ledger rows and People suggestions;
old rows filtered by `Senders.labelCanBePerson`. (3) Home vs Spio definitions in `docs/PEOPLE_COUNTS.md`; Spio
Personal now says "N people in open chats · last 24 h" ("waiting on you" stays Home's term).

Check history: run 1 failed to compile (my new test used a wrong object name); run 2 had one real failure
(`PeopleDomainTest` fixture used a placeholder package that the new rule correctly rejects; fixture now uses
`com.whatsapp`); **run 3 (sequential): 1014 tests, 21 skipped, 0 failures; lint 0 errors; both APKs built.** App APK
SHA-256 `ce433c967ff34c37e901c081b7f918c5dc3b5e74eca5c177a6d681262a3b84c2`. Waiting for the tester's "install".

#### Session 24 — 0.37.4 on the OnePlus (installed after its passing check), then 0.37.5 (CHECKED, NOT INSTALLED)

0.37.4 install: `adb install -r`, APK `ce433c96…`, data kept, listener bound. On the phone:

| Check | Result | Observed |
|---|---|---|
| Spio wording (decision 3) | **PASS** | Spio → Personal: "4 people in open chats · last 24 h"; stat line "17 conversations · 12 people" (22 people on 0.37.2, brands and titles included). Social's "1 person" gone (an app title) |
| Home count | Observed | "5 people are waiting on you" |
| People suggestions (decision 6) | **FAIL** | Snapchat, Truecaller, Domino's, cult.fit no longer suggested. Still suggested: **"CP-PTRENG-P"** (registered business SMS header, in Messages) and **"Peter England"** (brand, in Truecaller), both from per-person rows stored before 0.37.4. R Shaik (a person) also suggested, correctly |
| About version | NOT RUN | phone locked |
| "Later" button | NOT RUN | needs a moment card on Home |

Fix → 0.37.5 (versionCode 62): registered business SMS headers (`^[A-Z]{2}-[A-Z0-9]{3,9}(-[A-Z])?$`) are BUSINESS; on each
ledger sync a stored per-person row for a recomputed day that the entity boundary no longer makes a person is deleted
(per-person rows never outlive content, so that day's content is all present). Tests: `EntityBoundaryTest` (header case),
`LedgerRepositoryTest.aBrandStoredAsAPersonIsRemovedOnSync`. **Sequential check: 1015 tests, 21 skipped, 0 failures; lint 0
errors.** APK SHA-256 `9a912788788a42862ba8e2b7a0a38aca4992d54a17c870c56df7a6d6da047aec`. Known limit: a brand whose
name reads as a person's ("Peter England") is excluded only if its messages read as promotional or automated; to be
confirmed on the phone.

#### Session 24 — 0.37.5 on the OnePlus (installed after its passing check, APK `9a912788…`)

| Check | Result | Observed |
|---|---|---|
| People suggestions (decision 6) | **PASS** | After start-up re-derivation: People suggests only "You hear from R Shaik often · On 4 of the last 30 days, in WhatsApp Business". CP-PTRENG-P 0, Peter England 0, Snapchat 0, Domino's 0, Truecaller not offered as a person |
| About version (decision 4) | **PASS** | Riyo Centre → Settings → About: "Riyo 0.37.5" (installed 0.37.5 / 62) |
| "Later" button (decision 5) | NOT RUN | needs a moment card on Home; awaiting the tester's permission for a temporary test moment. Cosmetic, not exit-blocking (decision 5) |

#### Session 24 — E run on 0.37.5 (15:29–15:40 IST): INVALID as a test, two findings

Setup: three `adb` probes (E1 tap could not be built: this Android refuses a shell content intent, "not allowed to send as
package android"), so E1 was to use a real Messages notification. Probes: "E2 delivery" (15:29:27), "Asha: can you send the
file today?" (messaging style, 15:29:27), "Ravi: see you at the cafe" (15:35:1x). Both shade-tidy switches are **on** on
this phone (`auto_clear_noise` = true, `flow_guard` = true; set by the tester in an earlier session).

Android's event log (`logcat -b events`, `notification_canceled`): every probe was removed **by Riyo's own listener**
(reason 10, LISTENER_CANCEL, component `RiyoNotificationListener`): e2swipe 15:31:12, e3ask 15:33:09, e2chat 15:35:18; also a
real Evamall notification at 15:36:48. **No user swipe (reason 2) and no tap (reason 1) was logged** for any probe or for
Messages in 15:28–15:40, so E1–E3 were not exercised by the tester; Riyo had already cleared the probes.

What Riyo showed afterwards: the delivery stayed on Home as an event (correct, Invariant 6); "Asha · Open request" stayed on
Home; Ravi left Home; History: Ravi "Message" and Asha "Message" with **no** disposition note, the delivery
"**Removed by App**".

Findings (open, not yet diagnosed to the line):
1. **Mislabel:** a notification Riyo itself removed is recorded as "Removed by App" (should be "Tidied from your
   notifications by Riyo"). Every Riyo cancel path marks the key first (`clearedByRiyo` / `relayedByRiyo`), so the callback
   was handled where that mark was not visible (the marks are per listener instance, not persisted). Decision 2 /
   Invariant 8: a fact about the original must be true.
2. **Possible over-tidy:** Riyo cleared from the shade the notification of an open request it still shows on Home
   ("Asha · Open request"); the tidy contract says protected and uncertain items always stay. To confirm against
   `tidyKeysFor` rules.

E1–E5 and Decision 12 remain **FAIL (not validated)** in the exit audit.

#### Session 24 — Decision 12 back-stack on 0.37.5 (15:4x IST)

Fresh launch (`am start`), taps on the tab bar, Back key:
- Home → Spio → Back → **Home**. Home → Trio → Spio → Back → **Home** (tabs build no history). Back from Home → **Riyo
  exits**. **PASS** (rules 1–3).
- Spio → History (sub-screen, no tab bar) → Back → **Spio**. **PASS**. Reselecting a tab from a sub-screen does not apply:
  sub-screens show no tab bar.
- Rule 4 (Riyo's own notifications and relay open above Home; relay tap opens the source app): **NOT RUN**; needs the
  tester to tap a Riyo relay notification (same session as E5).

#### Session 24 — diagnosis and fix: 0.37.6 (versionCode 63), CHECKED, NOT INSTALLED

Diagnosis of the E-run findings (on 0.37.5):
- `dumpsys notification` lists **two live bindings** of `RiyoNotificationListener` (two binder proxies; Riyo appears once
  in `enabled_notification_listeners`); Riyo's health log shows `listener_connected` twice at 15:19:47 and `shade_tidied`
  at 15:31:12, 15:33:09, 15:35:18 (the exact cancel times). Install checks counted 1 binding up to 0.37.2 and 2 from 0.37.3.
  Each removal reached Riyo twice; the "Riyo removed this" mark was consumed by the first delivery, so the second was
  attributed by its reason code (LISTENER_CANCEL → "Removed by App"). **Finding 1 confirmed: mislabel.**
- `ShadeTidy` clears NOISE-rated items; Home's open asks ignore the level. "Asha · Open request" (a NOISE-rated test chat)
  stayed on Home while tidy removed its notification. **Finding 2 confirmed: over-tidy.**

Fixes: `OwnRemovals` (shared across listener instances, kept 2 min, not consumed by the first delivery; cleared only by a
re-post newer than the mark). `ShadeTidy` keeps an open request from a person (same test as `OpenAsks`). Tests:
`OwnRemovalsTest` (4). Test-harness fix: `RiyoUiTest.start` waits (bounded) for the processing setting to arrive (4 tests
failed in a full run after the paused test).

Sequential check: **1019 tests, 21 skipped, 0 failures; lint 0 errors.** APK SHA-256
`8523535b93ea14fc542dc93ede1df572acf5b847952c69c0ebbddef3a2165c07`. Waiting for "install".

#### Session 24 — E and Decision 12 on 0.37.6 (16:15–16:36 IST), shade-tidy and Flow Guard OFF (stored false), one listener binding

Evidence is Android's event log (`notification_canceled` reason: 1 tap, 2 swipe, 8 app's own cancel, 10 a listener,
12 removed with its group; `notification_clicked`) plus Riyo's History and Home read on the phone.

| ID | Result | Observed |
|---|---|---|
| E1 tap → leaves Home, "Opened in App" | **PASS** | 16:35:27.794 `notification_clicked` on Riyo's Messages relay (reason 1). History: R Shaik 4:34 pm messages "Opened in App" (×3). Home's R Shaik row now covers only his older 4:20 pm message ("1 new message"), so the tapped ones left Home |
| D12 rule 4: relay tap opens the source app, no Riyo screen between | **PASS** | Same instant: `START … pkg=com.google.android.apps.messaging` (ConversationListActivity in front) |
| E2 swipe → "Cleared in notification shade" | **PASS (label)** | 16:28:14 reason 2 on Riyo's notification group; the WhatsApp Business relay went with it (reason 12). History: WhatsApp Business 4:21 pm "Cleared in notification shade". That item was a plain notification never shown on Home, so "leaves Home" is **not yet shown** |
| E3 open request stays | **PASS** | "Asha · Open request" stayed on Home after its notification and relay were gone (History: "Opened in App") |
| E5 visiting a relayed app clears its bundle | **PASS** | Messages opened 16:23:11; Riyo removed its own Messages relay at 16:23:35 (reason 8, Riyo's cancel) |
| E4 app clears its own notification | NOT RUN | The app self-cancels seen (Messages, WhatsApp Business) were summaries of notifications Riyo had already relayed; no clean case yet |

Observation (no change): R Shaik's 4:20 pm SMS, carried by the Messages relay removed after the app visit, kept no
disposition and stays on Home. Contract D2.4 asks only that bundle entries leave the shade; the code comment says a
Riyo-only app's items seen in the app leave Attention. Raised for review, not judged here.

#### Session 24 — E2 on 0.37.6 (16:39 IST): FAIL → fix 0.37.7 (versionCode 64), CHECKED, NOT INSTALLED

E2 on 0.37.6: SMS enqueued 16:39:36.416; the tester swiped the original 16:39:37.772 (reason 2); Riyo posted its Messages
relay carrying it 16:39:37.813. History: "Messages · R Shaik · Message" with **no** disposition; Home kept it ("R Shaik ·
2 new messages · 4:20–4:39 pm"). **FAIL**: the removal reached Riyo before the message was stored (`recordSourceRemoved`
found no row of that post; Messages reuses one key per conversation, so older rows of the chat existed), so the swipe
was lost and the relay re-delivered a dismissed message. Also observed: a tapped missed call → "Phone · R Shaik · Opened
in App" (correct).

Fix 0.37.7: a removal of a post not yet stored is kept (≤ 60 s) and applied when that same post (same `postTime`) is
stored; removals mark only that post and older rows of the key (`markShadeReactionUpTo`); the relay skips anything that
already left the shade (`leftShade`). Tests: `EarlyRemovalTest` (2). **Sequential check: 1021 tests, 21 skipped, 0
failures; lint 0 errors.** APK SHA-256 `b77e98751b9662e27e554f3a0742187f29d115cc56cb1a5100231fd60286d810`.

#### Session 24 — E2 and E4 on 0.37.7 (16:59–17:01 IST), shade-tidy OFF (stored false), Flow Guard OFF, one binding

| ID | Result | Observed |
|---|---|---|
| E2 swipe → leaves Home, "Cleared in notification shade" | **PASS** | SMS enqueued 16:59:13.596; Riyo relayed it 16:59:14 (original taken by Riyo, reason 10); the tester swiped Riyo's Messages relay 16:59:38.415 (reason 2). History: "Messages · R Shaik · 4:59 pm · Cleared in notification shade". Home: no Messages row for R Shaik any more (before: "R Shaik · 2 new messages") |
| E4 app clears its own notification → "Removed by App", no state change | **PASS** | Missed call posted 17:00:03.985; the tester opened the Phone app's call log from the home screen (no tap on the notification); the Phone app cancelled it itself 17:00:29.075 (reason 8, no listener). History: "Phone · R Shaik · 5:00 pm · Removed by App". Home still shows "Phone · R Shaik · 1 new message · 5:00 pm" (state unchanged) |
