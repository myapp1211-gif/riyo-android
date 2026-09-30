# Riyo v0.2 — Personal Attention Dashboard: implementation plan

## Audit of v0.1 (what exists and is reused)

| Area | v0.1 implementation | v0.2 decision |
|---|---|---|
| Capture | `service/RiyoNotificationListener` (skips ongoing, group summaries, FGS, media; MessagingStyle sender; backfill on connect; tap vs swipe via `onNotificationRemoved(reason)`) | Reuse. Record per-item shade reaction time. |
| Storage | Room v1: `notifications`, `rules`, `behavior`; DataStore settings | Reuse. **v1 → v2 migration** adds event + reaction columns. Destructive fallback removed for upgrades so stored history survives. |
| Categorize | `RuleBasedClassifier` (package map → bank title → Android category → app category → content) | Reuse. Its `Category` becomes the **Space** (stored enum names unchanged → no data rewrite). |
| Understand | `TextSignals` regexes | Reuse. New `FinancialParser` + `EventExtractor` on top. |
| Prioritize | `RuleBasedPriorityEngine`, one long function | Refactor into ordered `ScoringFactor`s with identical results, then add an event factor (due-date proximity, UPI request, suspicious txn). |
| Learning | `behavior` table, opens/dismissals/👍👎, rules | Reuse. Plain-language learning UI, quick-teach after feedback. |
| Digest | `DigestGenerator` + `TemplateSummarizer` | Reuse; sentences use events ("HDFC credit card payment of ₹12,480 is due tomorrow"). |
| Privacy | No INTERNET, no backup, retention, pause, per-app exclude, delete all | Reuse; gate + retention logic extracted to pure, tested functions; clearer Privacy Center. |
| UI | Home, Attention, Categories, Detail, Digest, Learning, App rules, Privacy, Settings, Insights, Onboarding, Access | Evolve: 5-tab nav (Home, Attention, Spaces, Digest, Settings); NOW/TODAY/LATER; Space detail actions. |
| Tests | 18 JVM tests (engine, classifier, digest) | Keep all; add events, finance, spaces, buckets, learning, retention, privacy gate, multi-app corpus. |

### Limitations found in the audit
1. `fallbackToDestructiveMigration()` would wipe user history on any schema change.
2. No event model; money parsing only knew amount + debit/credit/due.
3. Home used a rolling 24 h, Attention 48 h; no NOW/TODAY/LATER.
4. Scoring was a single function, hard to swap piece by piece.
5. Shade taps/swipes were only aggregated per app; no way to measure "reacting to notifications" over time.
6. Privacy gate and retention lived inside Room-bound code, untested.
7. The Android build had never been compiled (sandbox has no Maven/Google access).

## v0.2 architecture

```
RawNotification
  → TextSignals            (understand: words)
  → Classifier → Space     (categorize)
  → EventExtractor → ExtractedEvent? (identify event: type, amount, due date, counterparty, action)
  → PriorityEngine = [ScoringFactor…] + rules   (prioritize, explainable)
  → AttentionPlanner → NOW / TODAY / LATER       (when it matters)
  → Digest (event-aware sentences)
```

Every stage is an interface; an on-device model or opt-in LLM can replace any one.

## Status (end of v0.2 implementation)

- Domain layer: done. Compiled with kotlinc 2.0.21; **45/45 JVM tests pass**.
- Room v1 → v2 migration: done. The SQL was replayed in SQLite against a v1 table containing data: all 34 columns match the v2 entity and existing rows are preserved.
- UI: Home, Attention (NOW/TODAY/LATER), Spaces + Space detail, Notification (event card, guided feedback), Digest, Learning, Privacy Center and Insights are updated; 5-tab navigation.
- Android/Compose layer: parsed by kotlinc with **no syntax or redeclaration errors**. It was **not type-checked or built**, because Android SDK/AndroidX artifacts are unreachable from the authoring sandbox (Maven blocked by egress policy). First Android Studio sync is the real build check.
