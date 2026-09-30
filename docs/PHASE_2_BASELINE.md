# Phase 2 baseline (Milestone 0)

Recorded 2026-09-30, before any Phase 2 MVP code change.

## Project state

| | |
|---|---|
| Git | `main`, clean working tree. HEAD `b74752a` (Add Phase 2 implementation plan) ← `26bc60a` (market apps → Money, icon fix) ← `cc6bef2` (v0.2 baseline) |
| Toolchain | JDK 17 (Microsoft OpenJDK 17.0.20), AGP 8.7.2, Kotlin 2.0.21, KSP 2.0.21-1.0.27, Gradle 8.10.2, compileSdk/targetSdk 35, minSdk 26 |
| App version | `versionName 0.2.0`, `versionCode 2` |
| Device | Oppo CPH2691, Android 16, runs the **original v0.2 APK** (built from `cc6bef2`; `26bc60a` was never installed). This is the upgrade source for the Milestone 12 on-device migration test. |

## Build and tests

Command: `./gradlew clean :app:assembleDebug :app:testDebugUnitTest`

| | |
|---|---|
| Build | **PASS** (no compiler warnings) |
| Tests | **46 run, 46 passed, 0 failed, 0 skipped** |

| Suite | Tests |
|---|---|
| ClassifierAndDigestTest | 6 |
| FinancialEventTest | 13 |
| LearningExplainerTest | 3 |
| PriorityEngineTest | 13 |
| SpacesAttentionPrivacyTest | 11 |

No failing tests existed, so nothing had to be fixed or hidden before starting.

## Database

- Room, file `riyo.db`, **version 2**. Exported schema: `app/schemas/com.riyo.app.data.local.RiyoDatabase/2.json`. No v1 schema JSON exists.
- Migrations: `MIGRATION_1_2` (additive: event and shade-reaction columns). `fallbackToDestructiveMigrationOnDowngrade()` only.

| Entity | Table | Key | Purpose |
|---|---|---|---|
| `NotificationEntity` | `notifications` | `id` autoincrement; indices postedAt, category, packageName, sbnKey | One captured notification plus Riyo's reading of it: Space (`category`), score/level/reasons, flags (`isRead`, `isArchived`, `isPinned`, `feedback`, `removedFromShade`, `isDemo`), inline event fields (`eventType`…`eventVersion`), shade reaction (`shadeReaction`, `reactedAt`). 34 columns. |
| `RuleEntity` | `rules` | `id` | User rules: scope APP / SENDER / CATEGORY / APP_CATEGORY × action PRIORITIZE / MUTE / EXCLUDE |
| `BehaviorEntity` | `behavior` | (`packageName`, `sender`); sender `""` = app level | Learning counters: posted, opened, dismissed, useful, notUseful |

Settings live in DataStore (`riyo_settings`): onboardingDone, userName, processingEnabled, retentionDays (1/3/7/30, default 7), autoClearNoise, lastDigestSeenAt.

## Current notification lifecycle

```
posted ─► listener filters (ongoing, group summary, FGS, transport/progress/service/system)
       ─► IngestPolicy (own app / paused / "Don't collect") ─► nothing stored
       ─► dedupe (same sbnKey + same content hash)
       ─► classify → extract event → score → INSERT
stored row flags:
  isRead       set when opened inside Riyo
  isPinned     "keep in Attention"
  feedback     1 (👍) / -1 (👎) / 0
  isArchived   set by ✓ "handled" in Attention, by "Not important" in Attention, and by "Archive" in Space detail / Notification detail
  shadeReaction/removedFromShade  user tapped or swiped it in the system shade
deleted by: retention prune (app start, listener connect), "Don't collect" (that app), delete one, delete all, erase everything
```

**Problem the MVP fixes:** `isArchived` means three different things (handled, not important, archived). Archived rows are excluded from Home counts, Space summaries and Digest, so handling something makes it vanish from most of the app.

## Current Attention implementation (`domain/engine/Attention.kt`)

- `isOpen(n, now)`: `needsAttention` (pinned, or level CRITICAL/IMPORTANT) and not archived and (≤ 48 h old, or has a due date not more than 1 day past).
- `bucket()`:
  - NOW: suspicious / failed payment / UPI request ≤ 24 h; due ≤ 6 h or overdue; travel/meeting change ≤ 12 h; CRITICAL ≤ 6 h.
  - TODAY: due by end of tomorrow, or posted today.
  - LATER: everything else.
- `plan()`: open items grouped by bucket, sorted by due date → pinned/level → newest. No cap on NOW.
- OTP: priority score capped at 55 (below IMPORTANT), so it never reaches Attention. It has no expiry and stays a "Useful" item for its whole retention life.
- `Dashboard.build()`: today's counts (received/important/useful/filtered), open attention, NOW items, Space summaries of the last 24 h (non-archived).
- The UI has Home (headline + NOW preview + Spaces) and a separate Attention tab (full NOW/TODAY/LATER with ✓ and 👎).

## Current Space implementation

- `Category` enum = Space: FINANCE (Money), WORK, PERSONAL, SOCIAL, SHOPPING, ENTERTAINMENT, TRAVEL_DELIVERY (Travel), CALENDAR, NEWS, OTHER. The enum name is what's stored.
- `RuleBasedClassifier`: contextual packages (SMS/email/Truecaller/adb shell) read by content → curated package map → package prefix → bank-like title → Android notification category → app manifest category → content.
- Classification is written straight into `notifications.category`. The system's opinion isn't kept separately, and there is no user override.
- `SpaceSummary`: total, needsAttention, unread, latest item. The UI shows counts.

## Current learning implementation

- `behavior` counters per app and per sender, bumped on ingest (posted), open in Riyo, shade tap/swipe, 👍/👎 (and "Not important" = 👎).
- `LearnedBehavior` factor: `behaviorAdjustment` = ratio of (opened + 3·useful) vs (dismissed + 3·notUseful) × 15 × confidence, zero below 5 signals, range −15…+15.
- Rules are applied last (MUTE → NOISE, PRIORITIZE → ≥ 65); the most specific wins.
- **No safety floor:** app mute or strongly negative learning can push a suspicious-transaction alert down.
- `LearningExplainer.describe()` gives one plain sentence per learned app/sender.
