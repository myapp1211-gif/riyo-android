# Phase 2C-2: Deeper Understanding (SPEC DRAFT)

**Status: SPEC DRAFT — OWNER DECISIONS REQUIRED — VALIDATION BLOCKED (2C-1 product gate).**
It is not labelled "BUILD READY": Freeze §23 freezes **nothing** in 2C-2 ("each candidate has its own entry gate"), and
§33 forbids Engineering from deciding anything that changes what Riyo claims, collects, retains, infers or shows. Each
candidate becomes BUILD READY when its owner decisions below are answered.

Authority: Master Plan v1.0 §27–30 and the 2C-2 sub-gates; Freeze §23; owner decisions D1–D13, B, A–E, M, N, O.

## 1. Objective

Extend the Mirror with carefully gated, user-governed lenses, without inference, scores or judgment. Sub-gates
(Master Plan), each separately specified, built and validated:

| Sub-gate | What | Entry (Freeze §23 / Master Plan) |
|---|---|---|
| 2C-2a **Intentions** (likely first) | User-authored intention ("More reading", "Protect mornings") with explicit evidence criteria from closed primitives; Riyo reports counts only | 2C-1 passed. User-authored name, meaning, criteria, parameters, consent scope. No success/failure, no target |
| 2C-2b **Life Texture** | Closed deterministic templates describing grounded qualities ("several long uninterrupted periods") | User-visible definitions; no free text; no profiling |
| 2C-2c **Rhythms (R-1)** | Weekday × daypart notification volume against a baseline | ≥ 3 baseline weeks (P10), full coverage, absolute and relative thresholds, one rhythm statement per Mirror, confidence ≤ MEDIUM |
| 2C-2d **Life Weather** comprehension experiment | A possible expression over observed evidence | Name not frozen (OD-F7); comprehension test first; no weather or emotion vocabulary unless it passes |
| 2C-2e **Silence Maps / quiet digital time** | — | **Conflict:** Freeze lists Absence Maps as DEFERRED ("missing logging is not absence"); D7 bans "quiet" in C4 wording but leaves "quiet digital time" as a possible future expression. Needs an owner decision before any spec |
| 2C-2f Additional Mirror expressions | New templates | Each through the Freeze §18 template contract and lexicon |

## 2. Architecture (reuses what exists; no new engines)

- Inputs: 2A evidence only (NOTIFICATION_SUMMARY, ATTENTION_WINDOW, QUIET_PERIOD, LIFE_MOMENT) plus coverage, read with
  the consent check. No new collection.
- Engine: new templates in the `domain/mirror` registry (Freeze §18 record), the same selection rules (§19), the same
  "Why" and "Not true" contracts. Intentions are a new store of **user-authored** definitions plus a deterministic
  evaluator over closed primitives.
- Storage: new tables per sub-gate (intentions, their parameters); multi-week baselines (R-1) need retained weekly
  aggregates. **Retention conflict:** D5 ties notification evidence to notification retention (default 7 days), so a
  3-week R-1 baseline cannot exist from current evidence. That needs an owner decision (a new retained aggregate class,
  or R-1 is not possible under D5).
- UI: inside the Mirror and Lio only (B1 for user text). No Home surface, no push, no streaks.

## 3. Data flow and state (Intentions example)

User creates intention → definition stored (user content) → each settled week, the evaluator counts the chosen
primitive inside covered time → the Mirror shows "Riyo saw N … this week" with evidence and coverage → no comparison to
a target. States: DRAFT → ACTIVE → PAUSED → DELETED (user-only transitions).

## 4. Requirements common to every sub-gate

Permissions: none new. Offline: fully on device. Errors: below coverage → suppressed with the coverage line; expired
evidence → removed (R2). Recovery: deterministic regeneration and pinned versions (M2a). Logging: counts-only pilot log
events. Privacy: never analyse user text (B7); no cross-domain bridge (OD-F8) unless separately consented. Security:
Erase Everything covers all new tables; no plaintext outside SQLCipher. Rollback: each sub-gate behind its own build
flag, defaulting to off until validated.

## 5. Tests (per sub-gate, to be expanded when decided)

Lexicon lint; determinism; coverage gating; no absence wording; replay idempotency; expiry and revocation removal;
static checks (no user-text reads, no Home or push); Erase. R-1: baseline sufficiency, unobserved windows excluded,
one rhythm statement cap. Intentions: user-only creation, no target or score fields exist, counts only.

## 6. Dependencies

2C-1 product gate PASS (Q8) → each 2C-2 sub-gate's owner decisions → build → its own validation.

## 7. Owner decisions required before any 2C-2 build

1. Which sub-gate first (Master Plan suggests Intentions).
2. Intentions: the closed list of evidence primitives; parameter ranges; where intentions are created and shown; consent
   scope; wording.
3. Life Texture: template menu and wording (lexicon).
4. R-1: how a 3-week baseline is retained under D5 (new aggregate class with its own retention, or not possible).
5. Life Weather: whether to run the comprehension test, and with what candidate names.
6. 2C-2e: Silence Maps vs the Freeze's "Absence Maps DEFERRED" and D7.
7. Per sub-gate validation design (as Q8 for 2C-1).
