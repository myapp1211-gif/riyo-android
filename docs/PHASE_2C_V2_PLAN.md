# Phase 2C V2 — Plan (people, conversations, message meaning, app defaults)

## 0. Baseline correction

The brief describes a 0.3.0 baseline (Room v3, 135 tests). The code is further along than that:
**0.5.0, Room v5, 233 tests (0 failed, 1 opt-in skipped)**. It includes Phase 2B (custom Spaces and
personal rules) and Phase 2C (attention modes: Normal/Work/Focus/Sleep/Weekend). V2 builds on 0.5.0.
Nothing is rebuilt, and no second engine is added.

## 1. Current architecture (audit)

| Area | Where | What it does today |
|---|---|---|
| Capture | `service/RiyoNotificationListener` | Captures only what Android exposes. With MessagingStyle: `sender` = the message's person; groups set `isGroupConversation` and put the **conversation title** in `title`; text = the latest message. No private app data is read. |
| Model | `RawNotification` / `RiyoNotification` | App, title, text, sender, group flag, Space layers, score, level, reason codes, event, lifecycle, mode-at-arrival. |
| Signals | `TextSignals` | Regex features (money, due, deadline, urgent, security, OTP, promo, schedule change, delivery, work action, social, hidden content). |
| Classifier | `RuleBasedClassifier` | Package map, then Android category, then content. WhatsApp → Personal, Uber → Travel. |
| Events | `RuleBasedEventExtractor` (v2) | Money events, OTP, travel/meeting change, ride/delivery, appointment, work request, direct message. Redacted content → no event. |
| Priority | `RuleBasedPriorityEngine` | Additive factors → OTP cap → **the most specific user rule wins** (Sender 4 > App+Space 3 > App 2 > Space 1; Prioritize = floor at IMPORTANT, Mute = NOISE) → **safety floor** (suspicious, failed payment, security alert ≥ 65 unless that exact sender is muted). |
| Learning | `behavior` table keyed by (app, sender) | Opens, swipes, 👍/👎 and ✓ give ±15 on the score after ≥5 signals. It never creates a rule. Space suggestions ("Always put X in Y?") come from `corrections` and need a yes. |
| Context | `ModePolicy` (Phase 2C) | Runs after priority, before planning: Safety → Pin → Time-sensitive → Prioritize rule → the Space's setting in this mode. |
| Attention | `AttentionPlanner` | NOW/TODAY/LATER, NOW flood guard (3; safety items exempt). Lifecycle OPEN/HANDLED/DISMISSED (stored) + EXPIRED (derived). |
| Explanations | `Explainer` + `Reason` codes | "Why this is here" / "Why Riyo kept this quiet", no scores. |
| App settings | `AppRulesScreen` + `AppRules` | Lists apps Riyo has seen (counts, icons); per app: Space, attention Normal/Prioritize/Mute, Collect/Don't collect. |
| Detail | `NotificationDetailScreen` | Event card, "Why", ✓/Not important/pin, Move to Space, Always surface the sender/app, mute. |
| Data | Room v5 | notifications, rules, behavior, corrections, daily_stats, spaces. |

## 2. What Phase 2C already provides

The five modes and their selector, persistence, per-Space treatment per mode, quiet collection
(`heldByMode`), the "While you were in Focus" Digest card, mode counters in Diagnostics, and a
safety floor above the mode.

## 3. What V2 adds (the smallest set of extensions)

1. **Conversation identity (derived, not stored).**
   - `Conversations.of(n)` works on data we already store:
     - a group has a conversation name (from its title, with "(3 messages)" suffixes removed);
     - a direct chat's conversation is its sender;
     - anything else has none.
   - A group is also given a *kind*: `WORK` when its name reads as work (team, sales, project, client…), otherwise `GROUP`.
   - Groups are **never** treated as low priority by default. Only non-work group small talk loses the existing −8 (as it does today).
2. **Message understanding (new `TextSignals`).**
   - `smallTalk`: greetings, thanks, "ok", media placeholders with nothing else in them.
   - `routineInfo`: balance or statement notices.
   - `rideStage`: BOOKED / ASSIGNED / ARRIVING / COMPLETED.
   - `occasion`: exam, interview, class, doctor…
   - New factor weights:
     - a work conversation gets +10;
     - a plan change counts as strong (+30) in work conversations or when it names a meeting or occasion;
     - a work request counts in work conversations too;
     - ride stages: booked +10, assigned +15, arriving +20, completed +8.
   - The extractor emits `RIDE` events per stage and `WORK_REQUEST` in work conversations (version 3, so stored rows are re-read once).
3. **Rules at four scopes, in the existing rule engine.**
   - Add `RuleScope.CONVERSATION` (specificity 5: the most specific). It is stored in the existing rules table, with the conversation name in the `sender` column (the scope says how to read it). **No new table.**
   - Add two new rule actions:
     - `QUIET` (soft: routine items drop to Low, real events still come through);
     - `NORMAL` (neutral: cancels a broader rule, e.g. "College Group = Normal" under "WhatsApp = Priority").
   - Existing `MUTE` keeps its exact meaning and is presented as **Ignore**.
4. **Priority is a default, not a verdict** (sections 12 and 30 of the brief).
   - A Prioritize rule lifts **substantive** messages to IMPORTANT. Small talk and routine notices go to NORMAL; promotions are not lifted.
   - Quiet keeps routine items Low but lets meaningful events through.
   - Ignore keeps everything out of Attention except the safety floor.
5. **Learning that asks before it acts.** Behaviour is also tracked per conversation, in the existing `behavior` table under the key `conv:<name>`. After repeated ✓ or 👍 for a person or group, Riyo asks "You often act on messages from Sales Team. Treat this conversation as important?". Only **Yes** creates a rule (origin LEARNED). **No** is remembered.
6. **Explanations.**
   - New reason codes: WORK_CONVERSATION, SMALL_TALK, ROUTINE_INFO, RIDE_*, RULE_QUIET, and scope markers PRIORITY_SENDER / PRIORITY_CONVERSATION / PRIORITY_APP.
   - Example lines: "You asked Riyo to prioritize this person", "Work conversation".
   - The heading becomes "Why Riyo surfaced this". Up to 4 reasons.
7. **Attention dashboard.**
   - Home keeps NOW/TODAY/LATER, under a "Your attention" header.
   - Group rows read "Sales Team · Ravi".
   - Light filters: All / People / Work / Groups. They filter the view only; NOW/TODAY/LATER and the flood guard stay primary.
8. **Detail screen.** Shows App · Conversation · Sender, then "Why Riyo surfaced this" with ✓ reasons, and the actions Handled, Not important, Prioritize conversation, Prioritize the sender and Open original. Each prioritize action can be undone.
9. **Apps & notifications.**
   - The existing App rules screen, renamed and extended: search, the treatments **Priority / Normal / Quiet / Ignore**, observed counts, and "Some people or conversations have their own settings" with a list of those settings to remove.
   - Don't collect stays separate: it is privacy, not attention.
10. **Diagnostics.** Level counts, sender and conversation rule counts, suggestions pending / accepted / declined. Counts only.
11. **Modes.** A work conversation uses the mode's Work column, and a non-work group uses the Social column (Focus quiets group chatter; Work brings work groups forward).

## 4. Database changes

**Room v6, one additive column:** `behavior.suggestion INTEGER NOT NULL DEFAULT 0` (0 = not asked, 1 = accepted, 2 = declined). Without it a "No" couldn't be remembered.

Everything else needs no schema change:
- conversation identity is derived;
- conversation rules reuse the rules table;
- conversation learning reuses the behavior table;
- the new actions and reasons are stored as text.

The migration is additive only and never destructive. It is tested v5→v6, v2→v6, and against a real device snapshot.

## 5. Priority precedence (after this phase)

1. **Safety floor.** Suspicious activity, failed payments and security alerts stay ≥ IMPORTANT whatever the rules say. Only muting that exact sender opts out (unchanged).
2. **Your per-item decision.** Pin keeps an item in Attention. Not important / ✓ are lifecycle decisions.
3. **Conversation rule.**
4. **Sender (person) rule.**
5. App + Space rule.
6. App rule (Priority / Normal / Quiet / Ignore).
7. Space rule.
8. Learned behaviour (±15, in the score, never a rule unless you say yes).
9. Message and event meaning (factors).
10. Context mode (after priority; Phase 2C).
11. System base score.

Only the most specific rule applies (3 > 4 > 5 > 6 > 7). Rules set the **default**; message meaning works inside it:

| Rule | Substantive / event | Small talk / routine | Promotion |
|---|---|---|---|
| Priority (conversation, app, Space) | ≥ IMPORTANT | NORMAL | natural (not lifted) |
| Priority (a person) | ≥ IMPORTANT | ≥ IMPORTANT (even "hi" from Mom) | natural (not lifted) |
| Normal | natural | natural | natural |
| Quiet | natural (meaningful events come through) | ≤ LOW | ≤ LOW |
| Ignore | NOISE | NOISE | NOISE |

The safety floor applies after all of this.

## 6. Context precedence

Unchanged from 2C: Normal → Safety → Pin → Time-sensitive → Prioritize rule (Sleep: Later) → the Space's setting in this mode. New: a work conversation uses the Work column and a non-work group chat uses the Social column. The mode never changes the score, the Space or the rules.

## 7. Privacy

- No INTERNET permission, backend or cloud AI.
- No new raw text is stored:
  - conversation names come from the title that is already stored;
  - the new signals are derived when needed;
  - behaviour rows hold counts only.
- Diagnostics and `tools/validation_report.py` stay counts-only, and tests enforce it.
- Redacted content is never interpreted (no small-talk or ride reading, and no event).
- Fixtures are synthetic.

## 8. Tests

- SenderPriorityTest, ConversationPriorityTest, MessageUnderstandingTest, PriorityPrecedenceTest.
- ContextMessageTest, UberTest, WhatsAppTest (scenarios A–F), AppDefaultTest (Priority / Normal / Quiet / Ignore and overrides).
- PrivacyTest, RedactionTest, NowFloodTest (messages), PrioritySuggestionTest (repository), MigrationV6Test.
- The whole suite runs after every major step.

## 9. Real-device validation

Install over 0.5.0 on the Android 16 phone:
1. Check the migration with a pulled DB (counts before and after).
2. Then, using real notifications that arrive: WhatsApp direct and group (only if Android exposes MessagingStyle; recorded if it doesn't), Uber when available, bank, calendar, promotion.
3. Prioritize a person and a conversation; try Not important and ✓; check Home, History, Digest and modes.

Only what actually ran is claimed.
