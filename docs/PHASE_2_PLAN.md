# Riyo Phase 2 implementation plan

*Personal Attention OS. Written 2026-09-30 against commit `26bc60a` (v0.2 + market-app fix), after a full read of the codebase.*

> **Status: PLAN ONLY.** Nothing in this document is implemented yet. Decisions marked **[DECIDE]** need the product owner before the phase that depends on them starts.

---

## A. Current architecture (what exists today)

```
RiyoNotificationListener ──► RawNotification
  (skips ongoing, group summaries, FGS, transport/progress/service/system; MessagingStyle sender;
   backfills active shade on connect; tap vs swipe via onNotificationRemoved(reason))
        │
        ▼  NotificationRepository.ingest()  (Mutex-serialized)
  IngestPolicy.decide()        own app / paused / EXCLUDE rule → nothing written         [pure, tested]
  dedupe (sbnKey + content hash)
  NotificationProcessor.process()
     TextSignals.extract()      16 regex signals (money, debit, due, OTP, promo, schedule…)
     RuleBasedClassifier        contextual pkgs → package map → prefix → bank title → Android category → app category → content
     RuleBasedEventExtractor    FinancialParser (13 money event types) → travel / meeting / ride / delivery / calendar / work / message
     RuleBasedPriorityEngine    Space base + 9 ScoringFactors → OTP cap (55) → user rule (MUTE/PRIORITIZE, most specific wins)
        │
        ▼
  Room v2 (riyo.db)   notifications (34 cols, event fields inline) · rules · behavior (per app / per sender)
  DataStore           onboarding, name, processingEnabled, retentionDays (1/3/7/30), autoClearNoise, lastDigestSeenAt
        │
        ▼  (in memory, from observeAll() = last 30 days)
  AttentionPlanner (isOpen, NOW/TODAY/LATER) · Dashboard/SpaceSummary · DigestGenerator+TemplateSummarizer
  LearningExplainer · InsightsViewModel (volume + shade reactions)
        │
        ▼
  Compose, 5 tabs: Home · Attention · Spaces · Digest · Settings
  + Space detail, Notification detail, Learning, App rules, Privacy Center, Insights, Onboarding, Access
```

Facts that shape the plan:

| Fact | Where |
|---|---|
| **"Handled" is implemented as `isArchived = true`.** Archived rows are then excluded from Home counts, Space summaries and Digest. | `ViewModels.kt:112`, `Attention.kt:99,108`, `DigestGenerator.kt:113` |
| **Events are columns on the notification row.** There is no event identity, so there is no aggregation and no lifecycle. | `Entities.kt:44-52` |
| **Spaces are a fixed enum.** The stored value is the enum name (`FINANCE`, `WORK`…). | `Models.kt:15` |
| **Rules have three actions** (PRIORITIZE, MUTE, EXCLUDE) and four scopes (APP, SENDER, CATEGORY, APP_CATEGORY). There is no move-to-Space and no conditions. | `Models.kt:127-164` |
| **`ScoringContext` has no mode.** It carries rules, behavior, burst count and hour only. | `PriorityEngine.kt:15` |
| **Retention caps at 30 days** and deletes whole rows. Nothing survives longer. | `Policies.kt:32` |
| **Score reasons are developer-facing** ("+28 Money left your account"). | `PriorityEngine.kt:62` |
| **The OTP cap is permanent.** An OTP keeps scoring 55 forever and never expires. | `PriorityEngine.kt:94` |
| **The whole UI works on `observeAll()`** (≤ 30 days loaded into memory). That's fine at today's volume, but it won't scale to long-term history. | `NotificationRepository.kt:61` |
| **No INTERNET permission, even in the merged manifest** (verified in the build output). | `app/build/intermediates/merged_manifests/…` |
| **Riyo posts no notifications of its own**, and the Privacy copy promises this. Reminders would change it. | README, Privacy Center |
| **The Room v2 schema is exported** (`app/schemas/.../2.json`). That makes a v2→v3 `MigrationTestHelper` test possible now. The v1 JSON never existed. | `app/schemas/` |

---

## B. Gap analysis

| Requirement (§ in brief) | Status | Notes |
|---|---|---|
| Pipeline architecture, interfaces (§2) | ✅ Exists | Keep as is. Every stage is already behind an interface. |
| NOW / TODAY / LATER (§8) | ✅ Exists | Rules are sound. Needs mode awareness, expiry, and a guard so new items can't flood NOW. |
| Multi-factor explainable score (§9) | 🟡 Partial | Factors exist. The reasons need translating into user language ("High attention because…"). |
| Banking intelligence, ₹ grouping (§23) | 🟡 Partial | 13 types and Indian grouping (`Money.format`) exist. Missing: currency field, reference number, safely masked account hint as a field, Hinglish. |
| OTP special handling (§24) | 🟡 Partial | Capped, but never expires. |
| Spaces with descriptions (§11) | 🟡 Partial | Fixed 9 + Other. Summaries show counts, not meaning. |
| Digest with event sentences (§21) | 🟡 Partial | Sentences are event-aware, but grouped by priority level. The headline repeats Attention (duplication, §22). |
| Learning explanations (§20) | 🟡 Partial | App and sender counters only. Nothing learns from Space corrections. |
| App-level controls (§32) | 🟡 Partial | Smart / Prioritize / Mute / Don't collect exist. "Usually quiet" is missing. |
| Insights / metrics (§36) | 🟡 Partial | Volume and shade reactions exist. Missing: reviewed, handled, corrections, quiet, ignored-by-policy counts. |
| **Attention vs History (§4)** | ❌ Missing | Handled = archived = gone from most views. There is no History screen. |
| **Handled state / lifecycle (§5)** | ❌ Missing | Only a boolean. No Dismissed or Expired. |
| **Long-term history (§6)** | ❌ Missing | Hard 30-day cap on everything. |
| **Attention vs interruption (§10)** | ❌ Missing | No concept. Riyo never interrupts today. |
| **Custom Spaces (§17)** | ❌ Missing | |
| **Move to Space / personal overrides (§18, §19)** | ❌ Missing | The classifier result is overwritten into `category`, so the system's view is lost. |
| **Rules with conditions (§33)** | ❌ Missing | Nothing like "debit > ₹50,000 → high". |
| **Context modes, quiet collection (§15, §16)** | ❌ Missing | |
| **Event lifecycle, aggregation, actions, reminders (§12–14, §34, §35)** | ❌ Missing | Actions are labels only, not deep links. |
| **Hinglish / multilingual (§25)** | ❌ Missing | English regex only. |
| **Entity extraction seam (§26)** | ❌ Missing | Entities are parsed inside `FinancialParser`, with no interface of their own. |
| **Migration tests (§44)** | ❌ Missing | |
| **Terminology system (§29)** | 🟡 Partial | Space/Attention/Digest are in use. The rest is inconsistent ("Archived", "Filtered", "Useful"). |

**Do NOT change:** the listener capture rules, `IngestPolicy`, the dedupe logic, the `ScoringFactor` design, the user-rules-last principle, `FinancialParser`'s signal-plus-shape approach, `Money.format`, the no-INTERNET/no-backup manifest, the stored enum names (`FINANCE`, `TRAVEL_DELIVERY`…), all 46 existing tests, and the manual `AppContainer` (still small enough that Hilt isn't worth it).

---

## C. Database changes

One migration per phase, each small, additive and tested. No destructive fallback on upgrade (keep `fallbackToDestructiveMigrationOnDowngrade` only).

### v3 (Phase 2A + first half of 2B)

```sql
-- Attention lifecycle, separate from "archived" (hidden from lists)
ALTER TABLE notifications ADD COLUMN attentionState TEXT NOT NULL DEFAULT 'OPEN';   -- OPEN|HANDLED|DISMISSED|EXPIRED
ALTER TABLE notifications ADD COLUMN stateChangedAt INTEGER;
-- Two-layer classification: what the system thought vs. what the user wants
ALTER TABLE notifications ADD COLUMN systemCategory TEXT NOT NULL DEFAULT '';
ALTER TABLE notifications ADD COLUMN categorySource TEXT NOT NULL DEFAULT 'SYSTEM';  -- SYSTEM|RULE|OVERRIDE|SPACE_SIGNAL
ALTER TABLE notifications ADD COLUMN reviewedAt INTEGER;                             -- opened inside Riyo (metric)

UPDATE notifications SET systemCategory = category;
-- v0.2's ✓ "handled" wrote isArchived=1. Preserve meaning: they were handled.
UPDATE notifications SET attentionState = 'HANDLED', stateChangedAt = COALESCE(reactedAt, postedAt) WHERE isArchived = 1;
UPDATE notifications SET attentionState = 'DISMISSED' WHERE feedback = -1 AND isArchived = 0;

-- Personal Space corrections, for "you moved Naukri to Personal 3 times"
CREATE TABLE corrections (
  packageName TEXT NOT NULL, sender TEXT NOT NULL DEFAULT '', fromSpace TEXT NOT NULL, toSpace TEXT NOT NULL,
  count INTEGER NOT NULL DEFAULT 0, updatedAt INTEGER NOT NULL,
  PRIMARY KEY (packageName, sender, fromSpace, toSpace));

-- Counts only, no content: real-device validation without keeping text
CREATE TABLE daily_stats (
  day TEXT NOT NULL PRIMARY KEY,               -- yyyy-MM-dd local
  captured INTEGER NOT NULL DEFAULT 0, ignoredByPolicy INTEGER NOT NULL DEFAULT 0,
  quiet INTEGER NOT NULL DEFAULT 0, reviewed INTEGER NOT NULL DEFAULT 0, handled INTEGER NOT NULL DEFAULT 0,
  notImportant INTEGER NOT NULL DEFAULT 0, corrections INTEGER NOT NULL DEFAULT 0, surfacedNow INTEGER NOT NULL DEFAULT 0);

-- Rules: new nullable columns; old rows keep working unchanged
ALTER TABLE rules ADD COLUMN targetSpace TEXT;     -- for MOVE_TO_SPACE
ALTER TABLE rules ADD COLUMN keyword TEXT;         -- condition: text contains
ALTER TABLE rules ADD COLUMN minAmount REAL;       -- condition: amount ≥
ALTER TABLE rules ADD COLUMN eventType TEXT;       -- condition: event type
```

`isArchived` stays. Its meaning narrows to "hide from Space lists"; it no longer affects History or Digest.

### v4 (Phase 2B, custom Spaces)

```sql
CREATE TABLE spaces (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, emoji TEXT NOT NULL,
  isDefault INTEGER NOT NULL, isHidden INTEGER NOT NULL DEFAULT 0, sortOrder INTEGER NOT NULL,
  attentionBias INTEGER NOT NULL DEFAULT 0, createdAt INTEGER NOT NULL);
-- seeded with the 10 defaults, id = existing enum name, so notifications.category needs no rewrite
CREATE TABLE space_signals (id INTEGER PRIMARY KEY AUTOINCREMENT, spaceId TEXT NOT NULL,
  kind TEXT NOT NULL,  -- APP|SENDER|KEYWORD
  value TEXT NOT NULL);
```

Custom Space ids are `custom:<uuid>`. `notifications.category` keeps holding a Space id: the defaults keep their current enum names, so existing rows stay valid.

### v5 (Phase 2C)

```sql
ALTER TABLE notifications ADD COLUMN modeAtArrival TEXT NOT NULL DEFAULT 'NORMAL';
ALTER TABLE notifications ADD COLUMN collectedQuietly INTEGER NOT NULL DEFAULT 0;
```

### v6 (Phase 2D, events and reminders)

```sql
CREATE TABLE events (
  id INTEGER PRIMARY KEY AUTOINCREMENT, correlationKey TEXT,           -- null = never merged
  type TEXT NOT NULL, title TEXT NOT NULL, spaceId TEXT NOT NULL,
  amount REAL, currency TEXT NOT NULL DEFAULT 'INR', dueAt INTEGER, counterparty TEXT,
  accountHint TEXT,            -- last 4 digits only, as the bank already masked it
  reference TEXT, action TEXT NOT NULL DEFAULT 'NONE',
  stage TEXT,                  -- e.g. PLACED|SHIPPED|OUT_FOR_DELIVERY|DELIVERED
  status TEXT NOT NULL DEFAULT 'OPEN',   -- OPEN|HANDLED|DONE|EXPIRED
  firstSeenAt INTEGER NOT NULL, lastUpdatedAt INTEGER NOT NULL, handledAt INTEGER,
  notificationCount INTEGER NOT NULL DEFAULT 1, isDemo INTEGER NOT NULL DEFAULT 0);
CREATE INDEX index_events_correlationKey ON events(correlationKey);
CREATE INDEX index_events_lastUpdatedAt ON events(lastUpdatedAt);
ALTER TABLE notifications ADD COLUMN eventId INTEGER;   -- no FK cascade: raw rows outlive or predate events
CREATE TABLE reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, eventId INTEGER NOT NULL,
  remindAt INTEGER NOT NULL, status TEXT NOT NULL,   -- SCHEDULED|SHOWN|DISMISSED|CANCELLED
  createdAt INTEGER NOT NULL);
```

Backfill: every existing notification with `eventType != null` becomes one event (no retroactive merging), and its `eventId` is set. The inline event columns stay as the per-notification extraction snapshot. They are never dropped, because dropping columns in SQLite means rebuilding the table and risking data.

### DataStore additions (no migration needed; defaults apply)

`contextMode`, `modeSchedule` (sleep window, work window + weekdays, auto-weekend), `eventHistoryDays` (0 = off), `remindersEnabled`, `reminderQuietHours`, `lastModeEndedAt`.

---

## D. Domain model changes (pure Kotlin, `domain/`)

```kotlin
enum class AttentionState { OPEN, HANDLED, DISMISSED, EXPIRED }         // lifecycle of one item
enum class CategorySource { SYSTEM, RULE, OVERRIDE, SPACE_SIGNAL }
enum class ContextMode { NORMAL, WORK, FOCUS, SLEEP, WEEKEND }
enum class Surfacing { INTERRUPT_WORTHY, SURFACE, COLLECT_QUIETLY, FILTER }   // attention ≠ interruption

data class SpaceDef(val id: String, val name: String, val emoji: String, val isDefault: Boolean,
                    val attentionBias: Int, val signals: List<SpaceSignal>)   // Category enum becomes the default set

data class Explanation(val headline: String, val because: List<String>)      // "High attention because: payment due tomorrow…"

data class RiyoEvent(val id: Long, val type: EventType, val stage: EventStage?, val status: EventStatus, …)
```

New interfaces (seams, each with a rule-based implementation first):

| Interface | Responsibility | First implementation |
|---|---|---|
| `SpaceResolver` | system Space + personal overrides + custom Space signals → effective Space, with its source | `PersonalSpaceResolver` |
| `InterruptionPolicy` | (priority, event, mode) → `Surfacing` | `RuleBasedInterruptionPolicy` |
| `ExplanationBuilder` | score reasons → user-language explanation | template, no numbers by default |
| `EntityExtractor` | amount, currency, account hint, merchant, reference, dates | extracted out of `FinancialParser` |
| `TextNormalizer` | Hinglish / Devanagari digits / currency variants → canonical text | small lexicon |
| `EventCorrelator` | new extraction + open events → merge target or new event | conservative key-based |
| `ReminderPlanner` | event → at most one reminder time (or none) | rule-based |

`Category` (the enum) is **kept**, both as the default Space set and as the stored id for defaults. Custom Spaces are the only reason `SpaceDef` exists, so nothing is renamed.

---

## E. Processing pipeline changes

```
RawNotification
 → IngestPolicy                          (unchanged; + counts ignoredByPolicy in daily_stats, no content)
 → TextNormalizer                        (2E) canonical text for signals; raw text is stored untouched
 → TextSignals
 → Classifier → systemSpace              (unchanged)
 → SpaceResolver → space + source        (2B) overrides/rules/custom-space signals
 → EventExtractor (+EntityExtractor)     (existing; 2E entity seam)
 → PriorityEngine                        existing factors + ModeFactor (2C) + Space attentionBias (2B)
                                         → OTP cap → safety floor → user rules
 → InterruptionPolicy → Surfacing        (2C) SURFACE / COLLECT_QUIETLY / FILTER / INTERRUPT_WORTHY
 → store (attentionState = OPEN, or EXPIRED for already-dead OTPs)
 → EventCorrelator → events table        (2D) raw row always kept, linked by eventId
 → ReminderPlanner                       (2D, opt-in) at most one reminder per event
 → daily_stats++
```

**Expiry sweep:** a pure `AttentionLifecycle.expire(items, now)` runs on app start, on listener connect, and when the Home screen opens. No background job is needed, which saves battery.
- OTP: 10 minutes after posting.
- Due items: 3 days after `dueAt`.
- No-deadline items: 48 hours, which matches today's `isOpen`.

---

## F. Attention model (Attention ≠ History)

| | Attention | History |
|---|---|---|
| Question | "What should I deal with?" | "What happened?" |
| Contents | `attentionState == OPEN` and the item needs attention (after mode/surfacing) | Every stored row in any state, plus the event ledger |
| Leaves when | Handled ✓, Not important 👎, or expired | Retention deletes it, or the user deletes it |
| Screens | Home (NOW/TODAY/LATER), Attention list | History tab, Space detail, Digest |

- **Handled ≠ deleted ≠ archived.** ✓ sets `HANDLED`. The item stays in History, the Space timeline and the Digest (as "handled"). Undo sets it back to `OPEN`.
- **Not important** sets `DISMISSED` and records 👎 learning, as `markNotImportant` does today.
- **Flood guard:** NOW may hold at most 5 items. Anything beyond that goes to TODAY, sorted by urgency, and the header says "+N more today". This follows "don't let everything become NOW". Safety items (suspicious, failed payment) are never demoted.
- **Long-term history** is two layers, both under user control:
  1. **Raw notifications:** the existing retention (1/3/7/30 days) is **unchanged**.
  2. **Event ledger:** the `events` table, with **no message text**, just type, amount, counterparty, dates and status. It has its own setting, *Keep event summaries: Off / 3 months / 1 year*. **[DECIDE]** default Off (opt-in prompt after 7 days of use) vs. 3 months. **Recommendation: Off + prompt**, because the brief says "do not silently retain".

  This gives "₹12,480 HDFC card paid in March" after the SMS itself is gone, without keeping the SMS.

---

## G. Space architecture

**Effective Space = first match in this order (deterministic and documented):**

1. **Explicit MOVE_TO_SPACE rule.** The most specific wins: SENDER > APP+KEYWORD > KEYWORD > APP. Ties go to the newest rule.
2. **Custom Space signal match** (the app is a member of the Space, or a keyword matches the text). If several Spaces match, sender beats app beats keyword, then the Space's sort order breaks the tie.
3. **System classifier result** (`systemCategory`), unchanged.

`categorySource` records which layer won, so the UI can say "In Personal because you moved Naukri here". The system classifier is never modified by user actions (§18). The global and personal layers stay separate, as the brief requires.

**Move to Space:** available on any row. The flow:
- Write `category`, set `categorySource = OVERRIDE`, and increment `corrections`.
- If this app/sender has now been moved to the same Space **3 times**, Riyo asks once: *"Always put Naukri in Personal?"* → creates a MOVE_TO_SPACE rule. It is never applied silently.

**Custom Spaces (v4):** name, emoji, apps, senders, keywords, and an attention bias (Quieter −10 / Normal 0 / More important +10). The bias replaces the base score for custom Spaces: `base = 30 + bias`. Default Spaces can be hidden but not deleted; hiding moves their items to Other.

**Space states** (computed, not stored):

| State | Condition |
|---|---|
| Needs attention | has OPEN items |
| Active | events in the last 24 hours |
| Handled | everything today was handled |
| Quiet | items were collected quietly in this mode |
| Nothing important | only filtered items |

**Space card** (Home and Spaces): up to 3 event highlights in plain language ("₹12,500 debited · ₹1,299 refund · Card payment due tomorrow"), falling back to "1 needs attention · 3 recent events". Raw counts are shown only in Space detail.

---

## H. Learning architecture

| Signal | Stored in | Effect | Explanation shown |
|---|---|---|---|
| 👍 / 👎 | `behavior.useful/notUseful` (existing) | LearnedBehavior factor ±15 after ≥ 5 signals (existing) | "You usually mark these as not important" |
| Not important | `DISMISSED` + 👎 | same as 👎 | same |
| Shade open / swipe | `behavior.opened/dismissed` (existing) | same factor, lower weight (existing) | "You usually open …" |
| Opened inside Riyo | `reviewedAt` | metric only (not a ranking signal: people open things to check them, not because they matter) | n/a |
| Handled ✓ | `attentionState` | small +: handling means it mattered (counts like 👍 at weight 1; 👍 is weight 3) | "You usually act on …" |
| Move to Space | `corrections` | rule **suggestion** after 3 | "Moved to Work based on your previous choices" (only after the user accepts) |
| Reminder snooze/dismiss (2D) | `reminders.status` | 2 dismissals of a type → stop suggesting reminders for it | "Riyo stopped reminding you about …" |

**Precedence (full, deterministic):**

```
system Space → Space overrides/signals → base(Space) + factors + ModeFactor + LearnedBehavior
→ OTP cap/expiry → SAFETY FLOOR → user priority rules → Surfacing
```

**Safety floor (new):** SUSPICIOUS and PAYMENT_FAILED events can't be pushed below IMPORTANT by learned behavior, mode, app mute, Space mute or Space bias. Only a SENDER-level mute or "Don't collect" (which stops capture) can silence them, and the Notification detail screen warns about that. Rationale: a false negative on fraud is the most costly error in the product.

`LearningExplainer` gains `describeCorrection()` and `describeHandled()`. Every learned effect remains visible on the Learning screen and can be reset.

---

## I. Context architecture

`ScoringContext` gains `mode: ContextMode`. The mode is chosen manually (a Home chip), or by an optional schedule (sleep window, work hours on weekdays, auto-weekend). It is stored per notification as `modeAtArrival`, so rescoring later stays consistent.

| Mode | ModeFactor | Surfacing |
|---|---|---|
| Normal | 0 | as today |
| Work | Work +10, Calendar +5, Social/Shopping/Entertainment −10 | low-value Spaces → collect quietly |
| Focus | everything that isn't safety, a person's DM or due within 6 h: −10 | everything except NOW-worthy → collect quietly |
| Sleep | same as Focus, and additionally LOW/NORMAL → quiet | only safety events and deadlines within 6 h surface |
| Weekend | Work −10 unless urgent or deadline | Work → collect quietly |

**Quiet collection:** `collectedQuietly = 1` keeps the item out of Home NOW/TODAY while the mode is active. When the mode ends, the Digest opens with *"While you were in Focus: Social · 3 updates, Shopping · 1 delivery"*.

**Honest limits:** modes do **not** silence the phone; the original app has already alerted by the time Riyo sees the notification. Two opt-in extensions, both later and both explicit:
- Existing *auto-clear noise* extended to "clear quietly collected items from the shade".
- Optional DND-policy access (`ACCESS_NOTIFICATION_POLICY`) to switch Android DND together with Sleep/Focus. Not in Phase 2 MVP.

---

## J. Event architecture

**Lifecycle:** `OPEN → HANDLED` (user) · `OPEN → DONE` (terminal stage seen, e.g. DELIVERED; or a matching payment for a due item) · `OPEN → EXPIRED` (deadline plus grace passed).

**Correlation (conservative: when unsure, it creates a new event instead of merging wrongly):**

| Type | Correlation key | Window |
|---|---|---|
| Delivery | app + order id (`order #…`, `AWB …`), else no merge | 14 days |
| Travel | PNR or flight/train number | until travel date + 1 d |
| Meeting | normalized title + date | 1 day |
| Card due | bank + card last 4 + statement month | 45 days |
| Bill | biller + billing month | 45 days |
| Subscription / autopay | app/biller + amount + month | 35 days |

Raw notifications are always kept and linked by `eventId`. Deleting an event never deletes its notifications, and retention deleting notifications leaves the event (if the ledger is on).

**Actions (honest):**

| Event | Suggested action | Implementation |
|---|---|---|
| Bill / card / EMI due | Pay → *open bank or app* / *Remind me* / *Mark paid* | launch intent of source app; Riyo never pays |
| UPI request | Review → open UPI app | same; copy says "Approve only if you expected it" |
| Meeting changed | View calendar | `CalendarContract` view intent (no permission needed to open) |
| Flight changed | Open airline app | source app launch |
| Delivery | Track / Mark handled | source app |
| Suspicious | Check it was you → open bank app | never a link from the notification text |

**Reminders (2D, opt-in, quiet):**
- Only for bill, card and EMI due, travel tomorrow, and meetings with a time. **At most one per event** by default.
- Delivered on a low-importance "Riyo reminders" channel (no sound), outside quiet hours, scheduled with `AlarmManager` (inexact, so no extra dependency).
- Needs `POST_NOTIFICATIONS` on Android 13+. The listener already ignores Riyo's own package.
- **[DECIDE]** The Privacy copy currently promises "Riyo posts no notifications of its own". It must change to "…except reminders you turn on".

---

## K. UI architecture

**Tabs [DECIDE]:** recommend **Home · Spaces · Digest · History · Settings**.
- Home *becomes* the attention dashboard (NOW / TODAY / LATER inline, LATER collapsed).
- The standalone Attention screen stays as "See all" from Home.

This removes today's Home/Attention duplication and gives History a first-class place.

| Screen | Answers | Main change |
|---|---|---|
| **Home** | What deserves my attention now? | Mode chip → headline → NOW/TODAY/LATER with ✓ and 👎 → Space cards with event highlights → "Nothing urgent" empty state that says so calmly |
| **Spaces** | What is happening in each area of my life? | state + highlights per Space; custom Spaces (2B); Space detail = timeline with Open/Handled/All filters |
| **Digest** | What happened while I wasn't looking? | grouped by Space, event sentences, handled items marked ✓; ends with "N things still need you → Home", never lists them again |
| **History** | Everything Riyo captured | day-grouped timeline, search, filters (Space, state, app); event ledger section when on |
| **Notification detail** | Why is this here? | "Why this is here" (plain `Explanation`; technical reasons behind "Details"), Move to Space, event card with actions |
| **Settings** | | + Modes & schedule, Custom Spaces, Rules (now incl. move/keyword/amount), Reminders, event history setting |
| **Insights** | Is Riyo helping? | + reviewed, handled, quiet, corrections, NOW precision proxy. No screen-time/unlock numbers |

### Terminology (proposal, §29)

| Android / common term | Riyo term | Meaning | Why it fits | Where |
|---|---|---|---|---|
| Notification | **Notification** | what an app posted | people know it; don't rename the raw thing | detail, History |
| Category | **Space** | area of life | already in v0.2; warmer than "category" | everywhere |
| Priority / importance | **Attention** (Now · Today · Later) | whether and when it deserves you | the product's core noun | Home |
| Priority level "Filtered" | **Kept quiet** | Riyo didn't surface it | "filtered" sounds like loss | lists, Insights |
| Parsed item | **Event** | what it means ("Card payment due") | already used | cards, Digest |
| Archive / done | **Handled** | you dealt with it; still in History | the brief's term; "archive" implies hiding | ✓ button, History |
| Dismiss / 👎 | **Not important** | teach Riyo | already used | menus |
| Summary | **Digest** ("While you were away") | what happened | already used | tab |
| Silent / muted | **Quiet collection** / "Collected quietly" | kept for later, not surfaced now | explains *where* it went | modes, Digest |
| Filter / rule | **Rule** ("Always…", "Keep … in …") | explicit instruction | plain | Settings |
| ML / adaptation | **Learning** | what Riyo picked up from you | already used | Settings |
| DND / profile | **Mode** (Normal, Work, Focus, Sleep, Weekend) | what kind of attention you have now | shorter than "context" | Home chip |
| Alarm / alert | **Reminder** | one quiet nudge for an event you care about | distinguishes from notifications | event card |
| Unread | (dropped from main UI) | | unread counts drive checking, the opposite of the goal | n/a |

---

## L. Privacy

- **No new permission for 2A, 2B, 2C or 2E.** 2D adds `POST_NOTIFICATIONS` (reminders, opt-in). The optional DND access stays opt-in and later. **INTERNET is never added.**
- **Build guard (2A, first task):** a Gradle task `verifyNoInternetPermission` fails `assembleDebug`/`assembleRelease` if the *merged* manifest contains `android.permission.INTERNET`. This catches libraries that add it on their own.
- All new tables live in `riyo.db` (app-private, backup and device-transfer excluded, as today).
- **Retention:**
  - Raw rows: unchanged.
  - Event ledger: its own opt-in window.
  - `daily_stats`: counts only, kept 90 days.
  - `corrections` and `behavior`: learning memory, cleared by *Reset learning*.
- **Every existing control is extended to the new tables** and tested:
  - *Don't collect app:* deletes its notifications, its events, its corrections and its reminders.
  - *Delete history:* deletes notifications, events and reminders; learning stays.
  - *Erase everything:* deletes all tables and custom Spaces, cancels scheduled reminders, and clears the DataStore mode schedule.
  - *Pause:* stores nothing, counts nothing.
- The event ledger never stores message text. `accountHint` stores only what the bank already masked (last 4).
- The validation report (M) is read off the device over USB only. There is no export button with network intents in the app.

---

## M. Testing plan

All JVM tests (`testDebugUnitTest`). The existing 46 must stay green at every commit.

| Area | New tests |
|---|---|
| Attention | NOW/TODAY/LATER per event type; flood guard caps NOW at 5 and never demotes safety; handled leaves Attention but stays in History and Digest; dismissed; expired (OTP 10 min, due + 3 d, 48 h); undo; deadline moved by a newer notification |
| Spaces | default classification unchanged; override beats system; rule precedence table (sender > app+kw > kw > app, newest tie); custom Space signal; Move to Space records correction; 3 corrections → suggestion, never auto-rule |
| Learning | 👍/👎 (existing); handled weight; repeated corrections; learned change needs ≥ 5 signals (existing); reset clears corrections |
| Safety floor | muted app + SUSPICIOUS stays ≥ IMPORTANT; learned −15 + FAILED stays ≥ IMPORTANT; sender mute is allowed to silence |
| Modes | each mode's factor and surfacing; Sleep lets only safety + ≤ 6 h deadlines through; quiet items appear in the post-mode Digest; mode stored at arrival is used on rescore |
| Events | correlation keys per type; no-key → no merge; stage progression; DONE on DELIVERED; backfill from inline columns |
| Reminders | at most one per event; none for types not opted in; quiet hours; cancelled on Handled/Done/erase |
| Banking | existing ₹ grouping, debit/credit/refund/UPI/due/EMI/failed/suspicious/OTP + reference, currency, account hint; Hinglish samples (2E) |
| Privacy | pause/exclude/erase/retention across **all** new tables; daily_stats has no text columns (schema test) |
| Explanation | no numbers in the default explanation; top reasons map to plain phrases |
| **Migrations** | Robolectric + Room `MigrationTestHelper` (JVM, runs in `testDebugUnitTest`): v2→v3 with real-shaped rows (handled/archived/feedback mapping, no row loss), then v3→v4 … v5→v6, plus a full v2→v6 chain. **[DECIDE]** adds `robolectric` + `room-testing` as *test-only* dependencies |
| Build | `verifyNoInternetPermission` runs on every assemble |

**Real-device validation (§38),** with the phone already in use:
1. A small script in `tools/validation_report.py` pulls `riyo.db` over adb into `Desktop\Riyo\device-data` (outside the repo, never committed). It prints counts: captured, ignored by policy, per Space, events per type, NOW/TODAY/LATER, handled, not important, corrections, learning changes.
2. **False positives (proxy):** items that reached NOW/TODAY and got 👎, Not important, or a swipe without an open.
3. **False negatives (proxy):** items ranked LOW/Kept quiet that were opened from the shade within 5 minutes, pinned, 👍'd or moved into Attention. Plus a manual review of every Money/Travel/Calendar item ranked below IMPORTANT.
4. Misclassifications become **anonymized** fixtures (names, amounts, account numbers and references replaced; OTPs never kept) in `app/src/test/.../corpus/`, one test per failure.

---

## N. Migration plan

- `RiyoDatabase.version` goes 2 → 3 (2A/2B-lite) → 4 (custom Spaces) → 5 (modes) → 6 (events/reminders). Each `MIGRATION_n_(n+1)` is additive SQL only, and every version's schema JSON is exported and committed.
- v0.2 data mapping (v3): `isArchived=1 → HANDLED`, `feedback=-1 → DISMISSED`, `systemCategory = category`. No row is deleted or rewritten except those two columns.
- Startup backfills are idempotent and versioned like the existing `eventVersion`: events backfill (v6) and Space seed (v4).
- Before each release: install the previous APK on the phone, use it, install the new APK over it, then pull the DB and diff the row counts. This is in addition to the JVM migration tests.
- `fallbackToDestructiveMigrationOnDowngrade()` stays (only reachable by manual downgrade). There is **no** destructive fallback on upgrade.

---

## O. Implementation sequence

Each step: implement → build → test → fix → test → commit → install on the phone.

**2A: Information architecture**
1. `verifyNoInternetPermission` Gradle guard. Add Robolectric + room-testing, and a MigrationTestHelper harness on the v2 schema.
2. `AttentionState` + v3 migration (+ test). Repository: `markHandled`, `markNotImportant` → DISMISSED, `undo`, `reviewedAt`.
3. `AttentionLifecycle` (expiry incl. OTP) + flood guard, all in the pure domain layer.
4. `ExplanationBuilder` → "Why this is here" on the detail screen.
5. Home = attention dashboard; Space cards with highlights and states; tabs Home · Spaces · Digest · History · Settings.
6. History screen (timeline, filters, search) using paged DAO queries instead of `observeAll()`.
7. Digest by Space, no duplication with Attention.
8. `daily_stats` counting + Insights additions + `tools/validation_report.py`.

**2B: Personalization**
9. `SpaceResolver` + Move to Space + `corrections` + the 3-strike suggestion (v3 columns already exist).
10. Rules with `MOVE_TO_SPACE`, keyword and `minAmount` conditions; rules screen; "Usually quiet" app mode.
11. Safety floor.
12. v4: custom Spaces (create/edit/hide, signals, bias).

**2C: Context**
13. `ContextMode` + ModeFactor + `InterruptionPolicy` + v5 migration.
14. Mode chip + schedule; quiet collection; post-mode Digest.

**2D: Event intelligence**
15. v6: `events` table + backfill + `EventCorrelator` (delivery first, then card/bill, then travel/meeting).
16. Event status/stage UI; actions via source-app intents.
17. Opt-in reminders (`POST_NOTIFICATIONS`, AlarmManager, one per event) + updated Privacy copy.
18. Event ledger retention setting.

**2E: Intelligence**
19. `TextNormalizer` (Hinglish/Hindi financial lexicon, Devanagari digits) driven by real anonymized samples.
20. `EntityExtractor` seam out of `FinancialParser` (reference, currency, account hint).
21. Labeled local corpus + precision/recall harness per event type. An on-device model is only adopted where it beats the rules on this harness.

**2F: Polish**
22. Terminology pass, empty states, onboarding update (modes, reminders), motion where it clarifies, accessibility.

---

## P. Risk analysis

| Risk | Where | Mitigation |
|---|---|---|
| **Data loss on upgrade** | v3–v6 migrations | additive SQL only; MigrationTestHelper per step and full chain; on-device over-install check; no destructive upgrade fallback |
| **Data loss by redefinition** | `isArchived` meaning changes | explicit mapping in v3 (archived → HANDLED); archived still hidden in Space lists, so no visible surprise |
| **Privacy: longer retention** | event ledger | opt-in, no message text, own window, covered by every delete control, stated in Privacy Center |
| **Privacy: accidental network** | new libraries | merged-manifest guard fails the build; test-only deps for Robolectric |
| **Privacy: device data in repo** | validation | data stays in `Desktop\Riyo\device-data`; fixtures anonymized by hand; `.gitignore` for `*.db` added defensively |
| **Wrong financial priority: false negative** | mute/learning/modes burying fraud | safety floor + tests; Sleep still surfaces safety; manual review of Money items below IMPORTANT in every validation |
| **Wrong financial priority: false positive** | "debit > ₹50k" rules, flood | rules are explicit; flood guard; Not important learning |
| **Wrong merges** | event correlation | only merge on a strong key; otherwise new event; raw rows always kept |
| **Excessive alerts** | reminders | opt-in, one per event, silent channel, quiet hours, auto-stop after 2 dismissals per type |
| **Android: OEM kills listener/alarms** (ColorOS on your phone) | listener, reminders | battery exemption guidance (already done on your phone); inexact alarms; the expiry sweep runs on app open, not in a background job |
| **Android: POST_NOTIFICATIONS denied** | reminders | feature degrades to in-app "Due soon" only |
| **Android: OTP/content redaction (15+)** | signals | treat blank or redacted text as unknown, never infer; already documented |
| **Performance** | `observeAll()` in memory with long history | History and Space detail move to paged/indexed queries; Home queries only OPEN + last 48 h; new indices on `attentionState`, `eventId` |
| **Battery** | rescoring on every feedback (`rescore(getByPackageSince(pkg, 0))`), expiry | rescore only OPEN/recent rows; no periodic jobs; the expiry sweep is an in-memory pass |
| **Architectural debt** | growing `NotificationRepository` (347 lines) and `ViewModels.kt` (442 lines) | split into `AttentionRepository`, `SpaceRepository`, `EventRepository` behind the same container; one ViewModel file per screen as they're touched |
| **Scope creep** | 22 steps | the MVP (Q) is the gate: ship it to the phone, measure, then continue |

---

## Q. MVP definition (the first thing to build)

**Phase 2 MVP = steps 1–9 + 11.** Concretely:

1. **Safety nets:** no-INTERNET build guard, migration test harness, and a v3 migration that preserves all v0.2 data.
2. **Attention vs History:** Open / Handled / Not important / Expired states. Handled items stay in History and Digest.
3. **OTP expiry and a NOW flood guard.**
4. **Home as the attention dashboard:** NOW/TODAY/LATER, plus Space cards showing meaning, not counts.
5. **History tab.**
6. **"Why this is here"** in plain language.
7. **Digest by Space** that doesn't repeat Attention.
8. **Move to Space** with the personal-override layer and the 3-correction suggestion.
9. **Safety floor** for fraud and failed payments.
10. **Validation counters** and the report script.

Out of the MVP: custom Spaces, modes, event aggregation, reminders, Hinglish, and the event ledger. All of these have their seams and migrations designed above, so building them later won't mean rework.

**MVP success check (on your phone, one week):** NOW rarely contains things you 👎; no Money, security or travel item you cared about ranked below TODAY; handled items findable in History; every misclassification from the validation turned into a test.

---

### Decisions needed before starting

| # | Decision | Recommendation |
|---|---|---|
| 1 | Tabs: merge Home + Attention, add History | **Yes**: Home · Spaces · Digest · History · Settings |
| 2 | Test-only deps: Robolectric + room-testing for JVM migration tests | **Yes** (test scope only, no app/network impact) |
| 3 | Event ledger default (2D) | **Off + opt-in prompt** after 7 days |
| 4 | Reminders mean Riyo posts its own (silent) notifications; Privacy copy changes (2D) | **Yes, opt-in**, one per event |
| 5 | Safety floor overrides app-level mute for fraud / failed payment | **Yes**; only sender-level mute or Don't collect silences them |
