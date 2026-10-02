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
| B1 | Realistic OEM kill | Apply OEM background restriction / battery saver; leave idle; record when the listener stops | Blind period recorded (Centre → "When Riyo couldn't see") | NOT TESTED | | | |
| B2 | 10–30 min loss | `disallow_listener` with Riyo in the background, wait ~15 min, `allow_listener` | One inline Home notice "Riyo couldn't see notifications between ‹t1› and ‹t2›."; dismissible; **no** trust notification | NOT TESTED | | | |
| B3 | ≥30 min loss | Same, wait ≥35 min; repeat a second time | Notice **and exactly one** trust notification per loss; none on recovery; none if Riyo was in the foreground | NOT TESTED | | | |
| B4 | Unknown visibility | Fresh install before granting access; and right after a revoke | Home never says "Nothing needs you" | NOT TESTED | | | |
| B5 | PAUSED | Pause Riyo | Home says "Paused"; no trust notification; distinct from the blind wording | NOT TESTED | | | |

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
| — | Amount/deadline change | **Not validated: OD-1 is OPEN.** Record what you see for information only; it is neither PASS nor FAIL | n/a | | | |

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
