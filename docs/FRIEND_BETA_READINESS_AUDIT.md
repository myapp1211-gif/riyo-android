# Riyo Friend Beta Readiness Audit

| | |
|---|---|
| Date | 2026-10-01 |
| Commit | `d6cbd3d` (0.21.2) |
| Scope | Audit only: no production code was changed |
| Method | Repository inspection, Gradle runs, and read-only `adb` state checks on the owner's phone (no UI driven, no data pulled) |

The status words used below:
- **VERIFIED:** observed in this audit.
- **NOT VERIFIED:** not exercised in this audit.
- **Previously documented as PASS; not independently re-verified:** an older report claims it.

---

## 1. Executive Summary

# 🟡 NOT READY — FIX REQUIRED

**What holds up:**
- **The codebase is privacy-sound.** The manifest has no INTERNET permission, enforced by a build check. There are no network SDKs, and backup and device transfer are disabled.
- **Every database migration step has a test.**
- **The full unit and Robolectric suite passes:** 690 tests, 0 failures, 7 opt-in skips.

**No RED blocker was found in the code.** The verdict is 🟡 because the things a friend beta depends on are **unverified or missing**:
1. **No installable release build.** The release APK is unsigned. The only installable artifact is a **debuggable** debug APK signed with this laptop's auto-generated debug key.
2. **The fresh-install path has never been run on a clean phone.** Nor on any second device or OEM.
3. **There is no automatic crash or ANR reporting.**
4. **Riyo's own notifications are never requested up front.** Moment reminders are on by default but cannot post. On the owner's phone, POST_NOTIFICATIONS is **denied**.
5. **Battery exemption is not part of onboarding.** ColorOS, MIUI and similar systems will throttle the listener for most friends. The owner's phone is exempt only because it was set by hand.
6. **A retention gap contradicts what onboarding says.** Per-source daily rows, which include **sender names**, and the event ledger are never pruned. Onboarding says "History is removed after 7 days by default."

Each item is cheap to fix. Together they decide whether a friend's first week produces data or silence.

---

## 2. Current Build

| | |
|---|---|
| Version | **0.21.2** |
| Version code | **28** |
| Debug build | `:app:assembleDebug`: **VERIFIED, success** |
| Debug APK | `app-debug.apk`, **36.2 MB** (36,182,541 bytes). **debuggable = true**, signed with the local debug keystore of this machine. |
| Release build | `:app:assembleRelease`: **VERIFIED, success** (R8 minify plus `lintVitalRelease` passed; the first attempt failed on a Windows file lock, and the retry was clean) |
| Release APK | `app-release-unsigned.apk`, **25.1 MB**. **Unsigned, so it can't be installed.** No `signingConfig` exists. |
| Release build on a device | **NOT VERIFIED.** The R8-minified app has never run; Room, Compose and SQLCipher JNI under R8 are untested. |
| Lint (full) | `:app:lintDebug`: **FAILED (2 errors, 27 warnings)**; see §3 and the addendum |
| Build warnings | KSP prints "Missing analysis API method" warnings, which are tooling noise. The SDK XML version warning comes from mixed command-line tools. Neither is an app problem. |
| Privacy build guard | `verifyNoInternetRelease` ran and passed: the merged manifest has no INTERNET permission. **VERIFIED.** |

---

## 3. Test Results

| | |
|---|---|
| **Total** | **690** |
| **Passed** | **683** |
| **Failed** | **0** |
| **Skipped** | **7** (opt-in: 3 need a real device database via `-PriyoRealDb`; 4 are screenshot renders via `-PriyoScreens`) |
| **Not verified** | All on-device behaviour (no instrumented tests exist) |
| `lintDebug` | **FAILED: 2 errors, 27 warnings** (one error is real, Y12; one is a false positive; details in the addendum). `lintVitalRelease` (fatal issues only) **passed**. |

**What the tests actually cover**
| Category | Count | Reality |
|---|---|---|
| Unit (pure Kotlin: engines, parsers, policies) | ~532 | Strong: classification, attention, lifecycle, Hinglish, OTP lifecycle, privacy presentation, Srio, the Life Tree (Trio) engine, Lio, people |
| Integration (Robolectric plus in-memory Room plus repositories) | ~136 | Good. **Robolectric SQLite, not a device.** |
| Migration | Every step v2 to v14, plus a v2-to-current chain with `ALL_MIGRATIONS` | Good. **v1 to v2 has no exported v1 schema and is untested** (irrelevant unless a v0.1 user exists). |
| UI (Compose under Robolectric) | ~22 | Navigation, privacy of collapsed cards, People, Lio, Life Moments. **Not on a device.** |
| Permission tests | ~0 | Grant and deny flows are untested (they need system UI) |
| Android service tests | **0** | **`NotificationListenerService` is never exercised.** It is only fed synthetic `RawNotification`s. |
| Device / instrumented tests | **0** | No `androidTest` source set |
| Regression | Several field bugs have tests (rest window, delivery promos, Spio wording) | Good habit |
| Privacy | Collapsed-UI no-content checks, pilot report has no PII, the diagnostics language policy | Good. **Logcat is not covered by tests** (see §7). |
| Failure / recovery | Ingest errors contained, background-task handler | Thin. Listener reconnect, Doze and process death are untested. |

**Important untested paths:** the real listener lifecycle (bind, unbind, rebind); `activeNotifications` backfill on reconnect; Android redaction on real OEMs; process death; alarms after reboot; R8 release; and every permission dialog.

**All fixtures are synthetic.** That's correct for privacy, but real-world text variety (bank formats, OEM quirks) has only been seen on the owner's phone.

---

## 4. Device Validation

| Device | Android | Install | Onboarding | Notifications | Background | Crash | Result |
|---|---|---|---|---|---|---|---|
| OPPO CPH2691 (owner, ColorOS V16.1.0) | 16 (SDK 36) | **VERIFIED** (0.21.2 via adb; upgraded in place since 0.18.0) | **NOT VERIFIED** (onboarded long ago; the flow was not re-run) | **VERIFIED (state):** listener enabled; real notifications captured (the field-reported Myntra card came from a real post) | **Not representative:** Riyo is on the battery-optimisation whitelist (standby bucket 5 = EXEMPTED), set manually | No Riyo entries in the `logcat -b crash` buffer. `dropbox` returned 0 entries for **all** apps, so it is likely restricted on ColorOS: **inconclusive** | **PARTIAL** |
| Samsung (One UI) | — | NOT VERIFIED | NOT VERIFIED | NOT VERIFIED | NOT VERIFIED | NOT VERIFIED | **NOT TESTED** |
| Xiaomi / Redmi (HyperOS/MIUI) | — | NOT VERIFIED | NOT VERIFIED | NOT VERIFIED | NOT VERIFIED | NOT VERIFIED | **NOT TESTED** |
| OnePlus (OxygenOS) | — | NOT VERIFIED | NOT VERIFIED | NOT VERIFIED | NOT VERIFIED | NOT VERIFIED | **NOT TESTED** |
| Pixel / stock | — | NOT VERIFIED | NOT VERIFIED | NOT VERIFIED | NOT VERIFIED | NOT VERIFIED | **NOT TESTED** |

**Owner's phone permission state, observed:** notification listener ✔, Usage access ✔, contacts ✔, calendar ✔, activity ✔, coarse location ✔, **POST_NOTIFICATIONS ✘**.

---

## 5. Product Readiness

| Area | Assessment |
|---|---|
| **Home** | Mature; it is the most-tested surface. Collapsed cards are content-free, which is tested. A field bug (promo read as "Delivered") was fixed in 0.21.2: **VERIFIED by unit test, NOT VERIFIED on the device after the fix.** The Lio prompt and Life Moment card also appear on Home (see Y8). |
| **Spio** | The 0.21.1 fixed-frame cards were reviewed in renders; the metrics come from `SpaceStats` (no hard-coded numbers, verified in code). **Device look NOT VERIFIED.** |
| **Attention** | The lifecycle (OPEN, HANDLED, DISMISSED, EXPIRED), the NOW flood guard and rule precedence are heavily unit-tested. Good. |
| **Spaces / areas** | Move to area, custom areas and deletion are tested in Room integration tests. |
| **History** | Implemented and filter logic tested; UI on a device NOT VERIFIED. |
| **Settings** | Large surface. Diagnostics is shown only on debuggable builds, so **friends on a debug APK will see Diagnostics** (counts only). "Load samples" is visible to everyone and could confuse testers (samples are flagged `isDemo` and excluded from reports and Lio). |
| **Personalization** | Learning, suggestions and rules are tested. |
| **Modes** | Tested (migration, lifecycle, safety floor). The Quick Settings tile is NOT VERIFIED on a device. |
| **Out of beta scope but shipping** | **Srio** is mature. **Lio** (0.20) has a vertical slice but is opt-in and unvalidated on a device. **Trio** has the Life Tree engine, tested but visually new. **People** (Life 4A) has device steps not done. These are visible tabs or entries in the build friends would get (Y8). |

---

## 6. Android Reliability

| | |
|---|---|
| **Listener** | Correct pattern. It handles connect, disconnect and destroy. Reconnect backfills `activeNotifications`, with dedupe making it idempotent. It skips ongoing, group-summary, foreground-service, transport, progress, service and system notifications, and anything with no title and no text. Ingest failures are caught per item. A Home health card detects "not receiving" and offers `requestRebind`. **The service lifecycle on real OEMs is NOT VERIFIED.** |
| **What keeps it alive** | Android binds the listener while access is granted; there is no foreground service. **This is the right design, but OEM killers can still unbind it.** |
| **Battery** | No continuous work. Behaviour collection piggybacks on notifications (at most every 30 minutes). Alarms are inexact (`setWindow`). There is no WorkManager and no foreground service. **The battery impact on a device has never been measured: NOT VERIFIED.** |
| **Reboot** | No `BOOT_COMPLETED` receiver. Android rebinds the listener after boot, which starts the process, and alarms are re-armed in `Application.onCreate`. **NOT VERIFIED on a device.** |
| **Force stop** | Android removes the listener binding until the app is opened again (platform behaviour). Riyo can't prevent it. The health card should catch it on the next open. **NOT VERIFIED.** |
| **Swipe away** | On stock Android the listener survives. **On ColorOS and MIUI it may be killed unless auto-launch and background activity are allowed. NOT VERIFIED.** |
| **OEM** | Settings has a "Keep Riyo running" card (the battery exemption intent), but **onboarding never asks for it**. ColorOS has no API for its "Auto-launch" switch, so it needs written instructions. |
| **Android 13+** | The "restricted settings" block for sideloaded APKs is **explained in onboarding**, with an "Open App info" button. POST_NOTIFICATIONS is requested only when certain features are turned on. |
| **Android 15+** | Sensitive notifications (OTPs) may be redacted from listeners. This is documented and the extractor handles redacted text (tested). |

---

## 7. Privacy

| | |
|---|---|
| **Data transmitted** | **Nothing, by construction.** The manifest has no INTERNET permission, and Gradle's `verifyNoInternet<Variant>` check fails the build if one appears (**VERIFIED**, ran in this audit). There are no HTTP clients, Firebase, analytics or crash SDKs (**VERIFIED** by searching the source and the dependency list). The only way data leaves is the **user-initiated** pilot-report share (counts only, tested for no PII) and the user-initiated setup export (rules, no content). |
| **Data stored** | Raw notification **title, text and sender** in Room for the retention window (default 7 days; options 1, 3, 7 and 30). Optional SQLCipher encryption, off by default. See Appendix C for everything else. |
| **Logs** | 5 log statements in all: `Listener connected` and `Listener disconnected` (Log.i), the background-task failure (Log.w with a throwable), the database encryption failure (Log.w with a throwable), and `Ingest failed for <package>` (Log.w with a throwable). **No notification text is logged directly. However, logging a throwable prints the exception message, which could, in theory, include a fragment of notification text** (for example a parse error). That's low risk (Y7). The pilot crash log deliberately drops exception messages, which is tested. |
| **Backup** | `allowBackup="false"` and `fullBackupContent="false"`. `dataExtractionRules` exclude root, database, sharedpref and file from cloud backup **and** device transfer. **VERIFIED in the manifest.** |
| **Permissions** | Listener and Usage access are special access. Contacts, calendar, activity, coarse location and POST_NOTIFICATIONS are runtime permissions, requested only when a feature is turned on. There is no INTERNET, no fine or background location, and no SMS. |

---

## 8. Security

| Finding | Severity |
|---|---|
| **Friends would get a debuggable build** (`debuggable=true`). With USB debugging on and physical access, `adb run-as com.riyo.app` can copy the notification database. | **YELLOW (Y1)** |
| Exported components: `MainActivity` (launcher), `RiyoNotificationListener` (guarded by `BIND_NOTIFICATION_LISTENER_SERVICE`), `ModeTileService` (guarded by `BIND_QUICK_SETTINGS_TILE`) and `RiyoWidget` (`APPWIDGET_UPDATE`, standard). An unprivileged app could trigger a widget refresh, which is harmless. | GREEN |
| PendingIntents use `FLAG_IMMUTABLE` everywhere that was inspected (reminders, digest, focus nudge, moments, widget). | GREEN |
| FileProvider is not exported, grants URIs only for the share, and exposes only `cache/pilot/`. | GREEN |
| No WebView, no deep links, no cleartext config (no network at all), no secrets in the repo (`local.properties` is gitignored and contains only `sdk.dir`). | GREEN |
| R8 release with `-keep` only for the listener has **never run on a device**. Room and Compose ship consumer rules; SQLCipher JNI is not verified. | YELLOW (Y1) |
| Debug-only Diagnostics screen: on a debug APK, friends see it. It shows counts only, which is acceptable. | GREEN |

---

## 9. Beta Infrastructure

| | State |
|---|---|
| **Crash reporting** | **BETA INFRASTRUCTURE GAP.** Not automatic. A local health log records crash *locations* (no messages) and goes into the manual pilot report. |
| **ANR monitoring** | **BETA INFRASTRUCTURE GAP.** None. |
| **Bug reporting** | **BETA INFRASTRUCTURE GAP.** There is no "Report a problem". The pilot report share can be used for this, but it carries no free-text note. |
| **Feedback collection** | Manual (WhatsApp). The pilot console exists (`tools/pilot-console.html`). |
| **Tester IDs** | A random install ID plus an optional nickname in the pilot report. **VERIFIED in code and tests.** |
| **Version identification** | `versionName` and `versionCode` appear in Settings › About and in the pilot report. |
| **Distribution** | **Undecided.** The only installable APK is the debug build. Google Play Internal or Closed testing would give automatic crash and ANR vitals, but it needs a developer account and a signed bundle. |
| **Updates** | With the APK route, friends must sideload each update, and **the signing key must never change**. Today the key is this laptop's debug keystore: if it's lost, every tester must uninstall and lose their data. |
| **Rollback** | None defined. Room refuses downgrades (`fallbackToDestructiveMigrationOnDowngrade` = **data wiped** on a downgrade). |
| **Privacy disclosure** | The Privacy Centre is thorough. There's no standalone tester consent or privacy note to send with the APK. |
| **Support contact** | None in the app. |

---

## 10. BLOCKERS (RED)

**None confirmed in code.** No crash on startup, data loss, broken migration, privacy leak or network transmission was found.

> The verdict is 🟡, not 🟢, because the **new-user path and multi-OEM behaviour are unverified** and the **release, update and crash infrastructure is missing**, not because a defect was proven.

---

## 11. SHOULD FIX (YELLOW)

| # | Issue | Why it matters for friends |
|---|---|---|
| **Y1** | **No signed release build. The installable APK is debuggable and tied to this laptop's debug key. The R8 release has never run on a device.** | Updates break, and data is lost if the key changes. A debuggable build exposes the database over adb. Minification bugs are unknown. |
| **Y2** | **The fresh-install flow has never been run end to end on a clean phone.** No second OEM has been tested. | Friends are new users: install, restricted settings, listener access, first notification, Home. Zero evidence this path works outside the owner's phone. |
| **Y3** | **No crash or ANR reporting (beta infrastructure gap).** | Crashes on friends' phones would go unseen unless they send a report. |
| **Y4** | **POST_NOTIFICATIONS is never requested up front.** Moment reminders default ON but fail silently (denied on the owner's phone). The reminders, calm summary and focus nudge depend on it. | Features look broken ("Riyo didn't remind me"). |
| **Y5** | **There is no battery and auto-start step in onboarding.** ColorOS, MIUI and OneUI will throttle or kill Riyo. | The most likely friend complaint is "it stopped working after a day". |
| **Y6** | **A retention gap contradicts what onboarding says.** `source_days` (sender **names** plus counts) and `event_ledger` are never pruned by time, while onboarding says "History is removed after 7 days by default". | It's a misleading privacy statement. |
| **Y7** | `Log.w(..., throwable)` on ingest and background failures can print exception messages. | Low risk, but it's a logcat path for fragments of text. |
| **Y8** | **Out-of-scope features are visible:** the Lio and Trio tabs, the Life Moment card and Lio prompt on Home, People, and the Diagnostics screen on debug builds. | It confuses what friends should test and adds unvalidated surfaces. Decide whether to show them in the beta, hide them, or label them "Preview". |
| **Y9** | There's no in-app "Report a problem" and no support contact. | Friends won't know how to report issues. |
| **Y10** | "Load samples" is visible to all users in Settings. | Testers may load fake data and report it as real. |
| **Y11** | Lint warnings: outdated AndroidX (Room 2.6.1 vs 2.8.5, etc.), `commit()` vs `apply()`, and no monochrome launcher icon. | Housekeeping; no user impact for the beta. |
| **Y12** | **Real lint error, `NewApi`:** `ModeTileService` calls `Tile.setSubtitle` (API 29) with minSdk 26. | On **Android 8 or 9**, adding Riyo's Quick Settings tile would crash the app process (`NoSuchMethodError`). Small population, but it's a real crash. |

---

## 12. SAFE TO TEST (GREEN)

- Classification and priority imperfections. Field bugs are fixed with regression tests, as with the 0.21.2 delivery-promo fix.
- Spio fixed-frame card spacing (empty slots on cards with few stats).
- Wording and empty states in Srio, and Lio heuristics (if left visible as a preview).
- Pilot console workflow (manual reports).
- Theme (light and dark both exist); rotation is not specifically handled. Compose state survives in most screens: **NOT VERIFIED**.
- Widget, Quick Settings tile, and calm summary (optional features).

---

## 13. Required Before Friend Beta

- [ ] **Decide the distribution channel.** The recommendation is Google Play **Closed testing**, which gives automatic crash and ANR vitals with no INTERNET permission. The alternative is APK.
- [ ] **Create a permanent release keystore** (backed up), and build and **install the signed, minified release** on the OPPO. Smoke-test Home, Spio, Srio, Settings and a real notification.
- [ ] **Run the fresh-install flow on a clean phone, or after Clear data:** install, onboarding, restricted settings, listener access, first notification, Home, Spio, History, deny and re-grant.
- [ ] **Request POST_NOTIFICATIONS during setup,** or turn moment reminders off until it's granted (Y4).
- [ ] **Add a battery and auto-launch step to onboarding,** with ColorOS, MIUI and Samsung instructions (Y5).
- [ ] **Align retention with the promise,** or change the promise (Y6).
- [ ] **Decide what's visible for the beta:** Lio, Trio and People shown, hidden, or labelled preview (Y8).
- [ ] **Add a simple "Report a problem" route** (share the pilot report plus a note) and a one-paragraph tester privacy note (Y9).

---

## 14. Recommended Beta Size

**3 testers.**

- **Device coverage first:** one **Samsung**, one **Xiaomi/Redmi**, and one **OnePlus or Pixel**, alongside the owner's OPPO.
- **Why so few:** with no automatic crash reporting (unless Play Closed testing is used) and zero validation outside one phone, each tester must be someone who will answer messages and share reports. Three is the most the owner can support by hand.
- **When to grow:** move to **5–10** after one week with no listener-death or crash reports and the Y-items closed. Move to 20 only with Play Closed testing (automatic vitals) in place.

---

## 15. Exact Next Steps

1. Choose **Play Closed testing** (recommended) or APK, and create a permanent release keystore.
2. Build the **signed release**, install it on the OPPO, and smoke-test it (verifies R8, SQLCipher and Room).
3. Do **Clear data** on the OPPO (or use a spare phone) and walk the **fresh-install path**, recording every step.
4. Fix **Y4** (notification permission) and **Y5** (battery and auto-launch step in onboarding).
5. Fix **Y6** (retention) and decide **Y8** (preview features).
6. Add **"Report a problem"** (share the pilot report plus a note) and write the tester note: install, privacy, how to report.
7. Repeat steps 2–3 on **one Samsung and one Xiaomi** (borrowed for an hour each).
8. Send to **3 friends**. Each shares a pilot report on day 1, day 3 and day 7.
9. Triage weekly in the pilot console. If there's a crash, a dead listener or data loss, fix it before adding testers.
10. After a clean week, expand to 5–10 testers.

---

### Addendum: lint (`:app:lintDebug`, run in this audit)
**Result: FAILED: 2 errors, 27 warnings.** The report is at `app/build/reports/lint-results-debug.html`.

| Error | Verdict |
|---|---|
| `ModeTileService.kt:41`: `Tile#setSubtitle` requires API 29 (minSdk 26) [NewApi] | **Real** (Y12): a crash on Android 8 or 9 when the tile is used |
| `LifeSensors.kt:66`: location call without an explicit permission check [MissingPermission] | **False positive:** `PlaceFinder.permitted()` is checked first and the call is inside `runCatching` |

**Warnings (27):**
- 14 GradleDependency (newer AndroidX available);
- 3 "library lint checks out of date";
- 3 `commit()` should be `apply()` in `DatabaseStorage` (intentional: the key must be written before a restart);
- 3 widget attributes that only apply on API 31+;
- 2 missing monochrome launcher icons;
- 1 unused resource (`riyo_tagline.png`);
- 1 obsolete `mipmap-anydpi-v26` folder;
- 1 Compose `ModifierParameter`.

None of the warnings blocks the beta.

---

## Appendix A: Real-user failure scenarios

**Key:**
- **PASS (code/test):** logic inspected or unit-tested, not on a device.
- **NOT VERIFIED:** needs a real device.

| # | Scenario | Status | Notes |
|---|---|---|---|
| 1 | Deny notification access | PASS (code) · device NOT VERIFIED | "Not now" in onboarding; Home shows an access card with an optional demo |
| 2 | Grant it later | PASS (code) · NOT VERIFIED | Home's access card opens settings; the listener backfills the shade on connect |
| 3 | Disable notification access | PASS (code) · NOT VERIFIED | The health check marks the listener as off and shows a card |
| 4 | Reboot the phone | NOT VERIFIED | Relies on Android rebinding the listener; alarms are re-armed when the process starts |
| 5 | Force stop Riyo | NOT VERIFIED | Platform unbinds the listener until the app is opened; nothing Riyo can do |
| 6 | Swipe Riyo away | NOT VERIFIED | OEM-dependent (ColorOS and MIUI risk) |
| 7 | Battery saver on | NOT VERIFIED | Inexact alarms are delayed; the listener usually survives |
| 8 | Revoke runtime permissions | PASS (code) · NOT VERIFIED | Each optional feature checks `permitted()` and degrades (contacts, calendar, steps, location) |
| 9 | 100 notifications quickly | PASS (unit: NOW flood guard, dedupe) · device NOT VERIFIED | One coroutine per post on IO; no back-pressure test |
| 10 | Duplicate notifications | PASS (unit: same key and content are grouped) | `grouped` counter |
| 11 | OTP | PASS (unit: OTP lifecycle, never on collapsed UI) · NOT VERIFIED | Android 15+ may redact OTPs; handled |
| 12 | Banking notification | PASS (unit: financial parser, privacy presentation) | Amounts never on collapsed UI |
| 13 | WhatsApp group messages | PASS (unit: MessagingStyle conversation and sender) | `extractMessagingStyleFromNotification` is real code, but never run against a live WhatsApp notification in tests |
| 14 | Notification with no text | PASS (code) | Dropped if both title and text are blank |
| 15 | Redacted notification | PASS (unit: redaction tests) | |
| 16 | Open with zero notifications | PASS (UI test: empty and demo states) · NOT VERIFIED | |
| 17 | Open after several days | NOT VERIFIED | Retention prune runs at process start and listener connect |
| 18 | Change settings | PASS (unit and Robolectric) | |
| 19 | Move notifications between areas | PASS (Room integration tests) | |
| 20 | Handle, dismiss, reopen attention | PASS (lifecycle tests) | |
| 21 | Update Riyo | PASS (migration tests v2→v14) · owner device upgraded repeatedly | **Breaks if the signing key changes (Y1)** |
| 22 | Uninstall and reinstall | Expected: all data gone (backup disabled) · NOT VERIFIED | Correct for privacy, but it should be told to testers |
| 23 | Use the phone offline | **PASS (by construction):** no network use at all | |
| 24 | Low storage | NOT VERIFIED | SQLite errors are caught per ingest; no test |
| 25 | Rotation / configuration change | NOT VERIFIED | No `configChanges`; Compose state is mostly `rememberSaveable` |

## Appendix B: Tester device matrix

| Device | What to validate specifically |
|---|---|
| **OPPO CPH2691 / Android 16 / ColorOS 16.1** (owner) | Signed release (R8) smoke test; **Clear data** and fresh onboarding; behaviour *without* the battery whitelist; Auto-launch off vs on; reboot |
| **Samsung (One UI 6/7, Android 14/15)** | "Sleeping apps" / "Deep sleeping apps" killing the listener; restricted settings on a sideloaded APK; notification grouping (One UI bundles) |
| **Xiaomi / Redmi (HyperOS / MIUI)** | Autostart permission; "Battery saver: No restrictions"; the listener after a swipe-away; MIUI's own notification permission screens |
| **OnePlus (OxygenOS 14/15)** | Same family as ColorOS: background freezing; OTP redaction on Android 15 |
| **Pixel / stock Android 15–16** | The reference behaviour; sensitive-notification redaction; POST_NOTIFICATIONS flow; Doze after hours of idle |

## Appendix C: Data retention

| Data | Where | Kept | Deleted |
|---|---|---|---|
| Notifications (title, text, sender, app, event) | Room `notifications` | Retention setting: 1, 3, **7 (default)** or 30 days | Pruned at process start and listener connect; "Delete history"; "Erase everything" |
| Daily stats, rule log | Room | 90 days | Pruned with notifications |
| Rules, learning, corrections, areas | Room | Until the user changes them | Erase everything |
| **Event ledger** (kind, stage, app, times) | Room `event_ledger` | **Indefinitely** (no time prune) | Erase everything only (**Y6**) |
| **Per-source days** (sender **label**, counts) | Room `source_days` | **Indefinitely** (no time prune) | Erase everything only (**Y6**) |
| Srio sessions / days | Room | 14 days / 180 days (2 without history) | Pruned on collect; clear Behaviour history |
| Trio days and snapshots | Room | 180 days (2 without history) | Pruned; clear Trio history |
| People, life moments | Room | Until the user deletes them | Per item, clear all, Erase everything |
| Lio candidates / memories | Room | 90 days (closed, no evidence) / until forgotten | Forget, Forget all, Erase everything |
| Settings, decline keys | DataStore | Until reset | Erase everything does **not** clear DataStore (settings stay); uninstall clears it |
| Pilot health log, usage counters | `files/pilot/` | Capped (about 400 lines / 60 days) | Uninstall (no in-app clear) |
| Pilot report share file | `cache/pilot/` | Until the next share or a cache clear | Overwritten on each share |
| Backup / device transfer | — | **Excluded** (all domains) | — |
| Uninstall | — | Everything is removed (app-private storage) | — |
