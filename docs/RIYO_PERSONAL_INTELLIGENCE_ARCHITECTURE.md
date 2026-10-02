# Riyo Personal Intelligence ("Shadow engine") — architecture

Status: 0.28.0. This document describes what Riyo learns, from what, and where each piece lives in the code. It is honest about what is built, what is partial, and what Android doesn't allow.

## 1. Principles

These come from the master contract and are not negotiable:

1. **On the phone only.** No internet permission, no backend, no cloud, no analytics.
2. **Counts and times, never content.** Riyo reads a notification to rank it, but learns only *who*, *when*, *how often* and *what you did*. It never learns *what was said*.
3. **A privacy gate before learning** (`LearningBoundary`, see `RIYO_PRIVACY_LEARNING_BOUNDARY.md`). Anything outside it is still received, ranked and shown, because safety comes first. It is just never learned from.
4. **Mirror, not judge.** "Most days, you open Clash around 10 PM", never "too much". No scores, no streaks, no gamification.
5. **Suggest, never decide.** Learning *offers* (asked once). Only your yes changes a rule.
6. **Explainable and forgettable.** Every pattern shows its evidence and has a Forget (`What Riyo has learned`).
7. **One engine for every app.** There is no WhatsApp brain or Swiggy brain. The same signals and the same thresholds apply to every app.

## 2. Precedence (when signals disagree)

1. **Safety floor.** Calls, codes, money, security, alarms and pinned items: `HoldProtection`, `RelayPolicy` R1/R1c.
2. **Your explicit choices.** Rules (Prioritize / Mute / Space), modes, relay and app switches, Forget.
3. **Your explicit feedback.** 👍 / 👎, Handled, Not important.
4. **Learned patterns.** BehaviorEntity counts, habits. These only suggest and adjust ranking within bounds.
5. **Generic understanding.** Classifier, event extraction, priority engine.

A lower layer never overrides a higher one. For example, a learned "you ignore this group" can never hide a code, and can never override a Prioritize rule.

## 3. Signals and where they are stored

| Signal | Source | Stored | Kept |
|---|---|---|---|
| Notification arrived (pkg, sender/chat, time, level) | Listener | `notifications` | retention setting (default 7 days) |
| What you did (opened, swiped, handled, not important, seen in app, relayed) | Listener, Riyo UI, usage records | `notifications.shadeReaction`, `attentionState` | with the notification |
| Per person / chat / app counts (posted, opened, dismissed, handled, useful) | `bumpBehavior`, **gated by `LearningBoundary`** | `behavior` | until reset or Forget |
| App use (which app, start, end) | `UsageStatsManager` (Srio, opt-in) | `usage_sessions` 14 days, day rollups 90 days | as shown |
| Daily counters (captured, grouped, surfaced…) | Repository | `stats` | 90 days |
| Content-free ledger | `LedgerRepository` | `ledger` | outlives retention, no text |

## 4. Learners (all pure functions over the above)

| Learner | Code | Learns | Output |
|---|---|---|---|
| Priority learning | `PriorityLearning`, `BehaviorEntity` | who you open or act on quickly; groups you never open | offers "Treat X as priority?" / "Keep X quiet?" (asked once) |
| Space learning | `SpaceLearning` | where you move an app's notifications | offers "Always put X in Y?" |
| Noise fingerprint | `NoiseFingerprint` | repeated promotional shapes | ranking |
| Priority engine adjustments | `PriorityEngine` + snapshot | bounded ± from your history | ranking |
| **Habits and routines** (0.28.0) | `domain/behaviour/Habits.kt` | DAILY: an app used on ≥ 70 % of measured days (≥ 5), with its usual hour if one stands out. WEEKLY: the same weekday around the same hour in ≥ 2 weeks | shown in *What Riyo has learned*; never pushed |
| Seen in app | `SeenInApp` | you opened the app after a message arrived | inferred HANDLED |
| Noticed (Srio) | `Noticed` | quiet stretches, rhythm | mirrored observations |

**Decay.**

- Notifications age out with retention.
- Usage sessions are kept for 14 days, so habits are always recomputed from the last two weeks. A habit you stopped disappears by itself.
- Behaviour counts (posted, opened, dismissed, handled) fade with a 30-day half-life once a row has been quiet for a week (0.29.0). Your explicit 👍 / 👎 never fade.

## 5. Proactive notifications (the relay)

Riyo's own notifications follow `docs/RIYO_RELAY_ALGORITHM.md`:

- **Utility > interruption.** Riyo alerts only for priority people and chats, urgent items and @mentions. Everything else is bundled per app or kept quiet.
- **Never "open Riyo".** Every Riyo notification carries a real message, and tapping it opens the chat itself.
- **Limits.** 1 alert per chat per 5 minutes, 12 alerts an hour; modes are respected; nothing older than 15 minutes pings.
- **Evening summary.** Counts only, at 9 PM by default when the relay is on, and skipped when nothing waits.

Habits are **not** pushed as notifications. Riyo has no evidence yet that a habit reminder would be useful rather than nagging, so habits stay a mirror in the app (§8).

## 6. Explainability and control

- **What Riyo has learned** (Settings → What Riyo has learned):
  - habits, with their evidence ("12 of the last 14 days Riyo measured") and Forget, which never comes back (`forgottenLearning`);
  - people and chats, with counts ("You opened or dealt with 9 of 12") and Forget, which deletes that row so it starts from zero;
  - the list of what Riyo never learns.
- **Priority people & chats** (Settings → Notifications): ticks are Prioritize rules, so there is one list, not two.
- **Learning screen:** your rules, recent changes with Undo, suggestions, Reset learning.
- **Why sheets** on items explain ranking (`Explainer`, `DecisionTrace`).

## 7. Report: implemented, partial, not possible, future

**Implemented (0.28.0)**

- Relay: notifications live in Riyo, and Riyo alerts or bundles them, with post-before-cancel, safety floor, no double ping, limits, modes, tap to chat, swipe = dismiss, and reconnect recovery.
- Priority people & chats from Riyo's own history, with ticks as rules.
- Privacy learning boundary applied to every implicit learning signal.
- Habits and routines engine (daily and weekly; every app; no content).
- What Riyo has learned, with evidence and Forget.
- Missed-calls opt-in. Ringing and ongoing calls never leave the phone.

**Implemented (0.29.0)**

- Home: the Attention Horizon path (Now close, Next along the way, Later at the horizon), "Needs you" vs "Waiting · no rush", LATER counts things worth knowing, "N kept out of your way" said separately.
- Home glimpses (Signal, Rhythm, Life today, Your world; real data only) and one observation: a habit that fits this moment, shown on Home, never pushed.
- Decay for behaviour counts (30-day half-life).

**Partial**

- **"Ask the first time" for groups.** Riyo uses the existing suggestion flow (≥ 60 % opened of ≥ 8 → offer priority; 0 of ≥ 15 → offer quiet), asked once per person or chat, rather than a separate first-run questionnaire.
- **First-run priority list.** It is offered when you turn the relay on (the Priority page opens), and Home offers it once in LATER while the relay is on and nobody is a priority yet; not inside onboarding.
- **Contacts.** These are marked only if "Recognise saved contacts" is on.

**Not possible on Android (documented, not faked)**

- Stopping the original app's first sound (it plays before any listener sees it). Riyo offers the app's own Silent setting in one tap.
- Putting another app's notification back after removing it. That's why the relay warns before it turns on.
- Knowing which chat you read inside an app. Opening the app marks that app's waiting items seen.
- Reading the call log without a restricted permission. Riyo doesn't ask for it.
- Replying inline from Riyo's notification. Tapping opens the chat.

**Future (needs evidence or your go-ahead)**

- Merging one person across apps (WhatsApp + SMS). This is unreliable without contacts, so it is not done.
- Learning the evening-summary time from when you actually read it.
