# Phase 2 MVP: implementation and validation

Riyo **0.3.0** (versionCode 3), 2026-09-30. Baseline: `docs/PHASE_2_BASELINE.md` (v0.2, 46 tests). Plan: `docs/PHASE_2_PLAN.md`.

## Status at a glance

| | |
|---|---|
| **Build** | **PASS**: `./gradlew :app:assembleDebug :app:testDebugUnitTest`, no compiler warnings, no-INTERNET guard passed |
| **Tests** | **135 run: 134 passed, 0 failed, 1 skipped.** The skipped test is the opt-in real-device migration check; it **passed** each time it was run with `-PriyoRealDb=…` (see §4). |
| **APK** | `app/build/outputs/apk/debug/app-debug.apk` (full path `C:\Users\user\Desktop\Riyo\Riyo\app\build\outputs\apk\debug\app-debug.apk`), about 17 MB |
| **Database** | Room **version 3** (was 2) |
| **Migration** | **PASS**: JVM schema test, app-level read test, a copy of the real phone DB (82 → 82 rows), and an in-place upgrade of the installed v0.2 app on the phone |
| **Installed** | Oppo CPH2691 (Android 16) upgraded 0.2.0 → 0.3.0 with its data intact; notification access still on |

---

## 1. What was implemented

One commit per milestone, and every milestone ended with a green build and tests.

| # | Milestone | Commit | What changed |
|---|---|---|---|
| 0 | Baseline | `d07c8f5` | `docs/PHASE_2_BASELINE.md`: build, 46 tests, DB v2, lifecycle, Attention, Spaces and learning as found |
| 12a | Safety nets (before any schema change) | `a4fdd36` | Robolectric + room-testing (test-only), MigrationTestHelper on exported schemas, `verifyNoInternet<Variant>` build guard (proven by injecting INTERNET), `.gitignore` for DB files and device data |
| 1 | Attention lifecycle | `d7ae940` | `AttentionState` OPEN / HANDLED / DISMISSED / EXPIRED; pure `AttentionLifecycle`; v3 `attentionState`; the overloaded `isArchived` mapped once and cleared |
| 2 | OTP lifecycle | `7b34fae` | Codes expire after 10 min even when pinned or prioritized; recognised from any sender; masked on screen once expired; Android redaction placeholders never parsed |
| 3 | NOW flood guard | `bc4fd25` | NOW holds at most 3, but safety items are never demoted; overflow goes to the top of TODAY. Also fixed bank SMS sender codes (`AX-ICICIB` was missed) |
| 4 | Home = attention dashboard | `19e0ea0` | NOW / TODAY / LATER on Home with Handled and Not important; Attention tab merged into Home; a Focus sentence replaces the counters |
| 5 | Why this is here | `3e648db` | `Reason` codes recorded by every scoring factor; `Explainer` builds plain-language reasons; scores only behind "Details" |
| 6 | Space summaries | `ca7b41f` | Highlights in words ("₹12,500 debited", "Card payment due tomorrow"), Space states, no raw counts |
| 7 | Attention vs History | `20a249b` | Secondary History screen with state filters and search; handled items leave Attention and stay in History |
| 8 | Digest | `6985837` | "While you were away" grouped by Space in event phrases; open items counted once, not repeated |
| 9 | Move to Space | `7609dd9` | Two layers (`systemCategory` vs effective `category`, `categorySource`); `SpaceResolver`; Move to Space per item or "always" per app |
| 10 | Personal learning | `73fd42f` | Correction counts turn into a *question* after 3; handled is a light positive signal; **safety floor** for fraud, failed payments and security alerts |
| 11 | Validation / diagnostics | `9117ea3` | `daily_stats` counters (numbers only), `ValidationMetrics`, developer-only Diagnostics screen, `tools/pull_device_db.ps1`, `tools/validation_report.py` |
| 12 | Migration safety | `c2c4b44` | App opens an upgraded v0.2 DB through its own DAOs and mappers; opt-in check against a copy of a real DB |
| 13 | Device build | `378121b`, `97bc15e` | 0.3.0; two fixes found on the phone (see §7) |

### Attention states (exact meaning)

| State | Meaning | How it's reached | In Attention? | In History? |
|---|---|---|---|---|
| **OPEN** | Unresolved | Default | Only if Riyo rates it Important/Critical, or it's pinned | Yes |
| **HANDLED** | The user dealt with it | ✓ Handled | No | Yes, marked ✓ |
| **DISMISSED** | The user said it doesn't deserve attention | Not important, or 👎 | No | Yes |
| **EXPIRED** | Its useful time passed | **Computed, never stored**: OTP after 10 min; no deadline after 48 h; with a deadline, the later of 48 h and deadline + 1 day. Pinned items never expire, except OTPs | No | Yes (expired codes masked) |

Only OPEN can be handled or dismissed, and only HANDLED or DISMISSED can be reopened. A user decision always beats expiry. No state deletes anything.

### NOW flood guard

1. The bucket rules decide what *qualifies* for NOW (unchanged from v0.2).
2. Every **safety-critical** item stays in NOW: suspicious transaction, failed payment, or a security/account alert.
3. Other items fill NOW, most urgent first, until NOW holds **3** items in total.
4. The rest move to the **top of TODAY**, with a note on Home. Nothing is hidden.

### Precedence (deterministic)

- **Space:** per-item override (Move to Space) → sender Space rule → app Space rule (newest wins) → system classifier. The classifier is never modified by the user.
- **Priority:** Space base + scoring factors (incl. learned behaviour) → OTP cap → user Mute/Prioritize (most specific wins) → **safety floor**.
  - Space rules never shadow or delete Mute/Prioritize rules.
  - The safety floor can only be overridden by muting that exact sender, or by "Don't collect" (which stops capture).

## 2. What was not implemented (by design, per the stop condition)

These were left out on purpose:
- Custom Spaces
- Work / Focus / Sleep / Weekend modes and quiet collection
- DND control
- Linking several notifications to one event (e.g. placed → shipped → delivered)
- Reminders and Riyo posting its own notifications
- Hinglish / multilingual signals
- On-device AI
- Action execution
- The long-term event ledger

The v3 schema doesn't block any of them; the plan (§C) adds them in later migrations.

## 3. Database changes (v2 → v3, one additive migration: `MIGRATION_2_3`)

| Table | Change |
|---|---|
| `notifications` | + `attentionState` (default OPEN; index), `stateChangedAt`, `reasonCodes`, `systemCategory`, `categorySource`. `isArchived` is mapped once, then cleared and no longer used. |
| `rules` | + `targetSpace` (for MOVE_TO_SPACE), `origin` (USER / LEARNED) |
| `behavior` | + `handled` |
| `corrections` (new) | Per app → Space move counts, and whether a suggestion was declined |
| `daily_stats` (new) | Per-day counts only: captured, ignored by policy, skipped by the listener, grouped re-posts |

The v0.2 data mapping:

| v0.2 row | v3 state |
|---|---|
| archived + 👎 | DISMISSED |
| archived | HANDLED |
| unpinned 👎 | DISMISSED |
| everything else, including pinned | OPEN |

`systemCategory` is set to `category` for every existing row. First start re-reads events (extractor VERSION 2) and re-scores every row, which fills in `reasonCodes`.

## 4. Migration status

| Check | Result |
|---|---|
| `MigrationTest.v2SchemaHoldsV02Data` | PASS |
| `v2ToV3KeepsEveryRowAndMapsArchivedToOneClearState`: row counts, state mapping, events, reactions, pins, feedback, learning, rules, new columns, `daily_stats` has no content columns | PASS |
| `appOpensAnUpgradedV02DatabaseAndReadsEveryRow`: real Room + DAOs + `toDomain` | PASS |
| `realV02DeviceDatabaseUpgradesWithoutLoss` on a **copy** of the phone DB: first 8 rows, then **82 rows** | PASS: notifications 82 → 82, rules 0 → 0, behavior 39 → 39 |
| **On-device**: `adb install -r` of 0.3.0 over the installed 0.2.0, then pull and compare (counts only) | **PASS**. `user_version` 3. All 82 original ids present. 7 👎 rows → DISMISSED, 76 OPEN, 0 archived left. `systemCategory` filled for every row. `eventVersion` 2 everywhere. Rules 0, behavior 39, shade reactions 2, feedback 7 all unchanged. Listener still enabled. No crash in the crash log. |

Upgrades never use destructive migration; only a manual downgrade can recreate the database.

## 5. Test results

**135 run: 134 passed, 0 failed, 1 skipped (opt-in).** That's 89 new tests on top of the 46 original ones, all still green. Two original tests were adapted to the new model (`isArchived` → `state`) with the same assertions.

| Suite | Tests | Covers |
|---|---|---|
| AttentionLifecycleTest | 13 | every transition, invalid transitions, expiry windows, pins, decisions beat expiry |
| OtpLifecycleTest | 7 | new / active / expired OTP, masking, history, pinned or prioritized OTP expires, non-bank OTP, hidden content |
| NowFloodGuardTest | 8 | 1 critical, 5 important, 20 normal, financial, social and promotional floods, safety ordering |
| HomeFocusTest | 5 | Home headline wording, never about volume |
| ExplainerTest | 9 | card due, flight change, fraud, large debit, promo, OTP, user choices, **no scores or points**, codes round-trip |
| SpaceSummaryTest | 6 | highlights in words, ₹1,25,000 grouping, OTP and noise excluded, states, fallback |
| AttentionHistoryTest | 4 | handled leaves Attention and stays in History, filters, search, masked OTP search |
| DigestSectionsTest | 6 | grouping by Space, handled marked, open items not repeated, noise excluded, short sections, window |
| MoveToSpaceTest | 7 | precedence, override vs rule, classifier unchanged, Space rule doesn't shadow a Mute |
| PersonalLearningTest | 12 | suggestion after 3, declined, dominant Space, handled weight, safety floor vs app mute, Space mute, learning and sender mute |
| ValidationMetricsTest | 7 | counters, lifecycle, FP/FN candidates, review list, demo excluded, **no message text** |
| MigrationTest | 4 | see §4 |
| FinancialEventTest | +1 | bank SMS sender codes |
| Original suites | 46 | unchanged behaviour |

## 6. Android / device considerations

- **No INTERNET permission**, and the build fails if a library ever adds one to the merged manifest.
- **Redaction:** Android 16 on this phone hid one real SMS ("Sensitive notification content hidden"). v0.2 had read it as a "Message from …" event; v0.3 correctly extracts nothing. Expect more of this for OTPs.
- **Sound and vibration:** Riyo still sees notifications only after they're posted and can't stop the original sound or vibration. Nothing in the MVP claims otherwise.
- **Background activity:** ColorOS can stop Riyo in the background. This phone is battery-exempt; other phones need the same.
- **Diagnostics** exists only in debuggable builds (checked with `FLAG_DEBUGGABLE`). A release build shows no developer screen.
- **Time-based state needs no background work:** EXPIRED is computed on read, so no scheduled jobs are needed. Screens refresh once a minute while open.
- **UI checked on the phone** (screenshots, not stored): Home ("You're clear." + Spaces with states) and Digest ("Nothing urgent requires your attention", "kept 12 quiet"). The detail screen, History, the Move dialog and Diagnostics compile and are wired up but weren't walked through on the device.

## 7. Known limitations and issues found

**Found and fixed during the MVP:**
- A failed-payment SMS from `AX-ICICIB` wasn't read as a bank message (M3).
- The reconnect backfill was counted as "grouped" re-posts: 10 after reinstall (device).
- A Space card repeated "Active" twice (device).
- A safety-floor explanation could be cut off by the three-reason limit (M10).

**Seen on the phone, left for real-device validation (not tuned on synthetic data):**
- **Business SMS read as personal messages.** Two appear in Personal as "Message from …": a shopping-app notification (Zepto) and an SMS from a business sender code (`VM-SCMCS…`). They show as messages from a person; they're in Personal but not in Attention. Likely the rule should be: SMS sender codes (`XX-XXXXXX`) are not people.
- **Old rows keep their original Space.** Notifications stored before the market-app fix (e.g. Investing) stay in Work, because classification isn't re-run on old rows; only new ones use the fix. Move to Space can correct them.

**By design:**
- History is limited to the retention setting (max 30 days) and loads in memory; paging comes with long-term history.
- Correction suggestions are per app, not per sender.
- `LearningExplainer` still shows the ±N adjustment on the Learning settings screen.

## 8. Real-device testing instructions

1. **Install:** the phone already has 0.3.0. For a fresh copy, connect over USB and install with the command in *Commands* below; your data is kept.
2. **Use the phone normally for 3–7 days.** Open Riyo when *you* choose to, not on every buzz.
3. **On Home:**
   - Mark things **✓ Handled** when you've dealt with them.
   - Tap **Not important** when something doesn't deserve to be there.
4. **When something important is missing from Home**, open it from Spaces or History and tap **Keep in Attention** (pin) or 👍. That is the false-negative signal.
5. **When a Space is wrong**, use **Move to Space**. After 3 moves of the same app, answer Riyo's question.
6. **Settings → Retention:** set it to 30 days so the evidence isn't pruned.
7. **Settings → Diagnostics (developer):** check the numbers any time.
8. **To analyse:** plug the phone in and run the pull and report commands below. The report prints aggregates and app/Space/level/event only, never message text. The pulled DB lands in `Desktop\Riyo\device-data\`, outside the repo, and is ignored by git.

**Commands** (run in `Desktop\Riyo\Riyo`):

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

```bash
powershell -File tools/pull_device_db.ps1
```

```bash
py tools/validation_report.py "<pulled riyo.db>"
```

Optional, to replay the upgrade on a copy: `./gradlew :app:testDebugUnitTest -PriyoRealDb=<pulled riyo.db>`

**Fixture rule:** a real misclassification becomes a test only after it's **anonymised by hand**: made-up names, amounts, account numbers and references. **OTP codes are never kept.**

## 9. Metrics to collect

| Metric | Source | Good sign |
|---|---|---|
| **False positives** (Important, then Not important / 👎 / swiped unopened) | Diagnostics, report | Few, and falling as learning kicks in |
| **False negatives** (below Important, then 👍 / pinned / opened within 5 min) | Diagnostics, report | Near zero for Money, security, travel, calendar |
| Money / travel / calendar below Important | report "REVIEW" list | Every row checked by hand; none you cared about |
| NOW size and how often the flood guard triggers | Diagnostics | NOW usually 0–2; overflow rare |
| Handled vs expired among Important | Diagnostics | Most important items get handled, not left to expire |
| Space corrections and accepted suggestions | Diagnostics, Learning | A few early, then stable |
| Pipeline: captured / skipped / ignored / grouped | `daily_stats` | Sanity (listener alive every day, no gaps) |
| Shade reactions to things Riyo kept quiet | Insights | Falling: the phone-checking proxy Android actually gives us |

**North star:** did Riyo show what mattered, so you didn't have to keep checking the phone? Captured volume is **not** a success metric.

## 10. Recommended next step

**Stop here and validate on the phone for 3–7 days.** Then pull the DB and review the report together, focusing on:
- Banking, UPI and card false negatives
- Business SMS treated as personal messages
- Anything NOW should or shouldn't have held

Fix what the evidence shows, with anonymised regression tests, *before* starting Phase 2B (custom Spaces and personal rules). Phase 2B is not started.
