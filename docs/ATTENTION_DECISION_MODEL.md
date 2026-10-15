# Riyo Attention Decision Model — Canonical Specification (v0.5 — AD-1…AD-16 APPROVED, Master, 2026-10-09)

**Status: the single canonical Attention Decision Model. AD-1…AD-16 (with AD-7a) APPROVED by the owner at the sequential
decision gate, 2026-10-09 (ledger OWNER-AD-1 … OWNER-AD-16). Semantics locked. **IN FORCE as Master Contract v2.2 #48 (signed 2026-10-09, OWNER-SIGNOFF-48), effective
after v2.1 #47 lands with `dio-v1`.** The policy-model contract (AD-3), the V4 Decision 3 amendment (AD-8/AD-10), DD-1a
(AD-7a) and the DecisionTrace retention entry (AD-11) are signed (OWNER-SIGNOFF-PASS-CLOSED); nothing in this spec is
blocked on a text. §28 items 1–9 final. **M-a OPEN 2026-10-09 (OWNER-M-A-OPEN; documents only).** No code until M-e, which waits on the DIO V1 landing decision.** This single document
consolidates the owner's Communication Intelligence Engine foundation, the Attention Decision Model amendment, the
V1.1 review, the V1 formula review, the V1.2 calibration review, the V1.3 conflict-resolution review and the V1.4
tie-breaking review (all received 2026-10-08/09 as text; no V1.x document exists on disk) with the NMF model draft
v0.1, the Human Communication Attention draft v0.2 and the Intelligence Architecture v0.2. **Where this document and
those drafts overlap, this document wins**; the NMF model keeps event families, lifecycle verbs, modes, safety and the
visual language, the Intelligence Architecture keeps domain ownership, expected events and evidence reconciliation.
Evidence base: Android `main` `0f01d62` (code `6d3eb51`), `dio-v1` `640f5ca`, inventories NMF-A1…A5, INT-A/P3/FIO/TIO,
DIO V1 device Cases 1–2. Product rule: **the decision and the reason are the product; any score is machinery.**

## 0. The one question and the canonical pipeline

"Given everything Riyo currently knows, how justified is interrupting the user right now?"

**Runtime order (unambiguous; owner item A):**

```
SIGNAL → OBSERVATION → IDENTITY → INTENT → COMMUNICATION INSTANCE (match or create) → LIFECYCLE UPDATE
      → DOMAIN ROUTING → CANDIDATE GENERATION (one candidate per open CI / event instance)
      → HARD CONSTRAINTS (safety → explicit policy → unknown ceiling → privacy/permission → mode exceptions)
           ├─ constraint fixes the action (PROTECTED, or a policy action, or ≤ COUNT) → skip to ONE ACTION
           └─ otherwise constraints only bound the allowed range
      → ORDINARY ATTENTION EVALUATION (factors → internal normalisation → provisional action within the range)
      → CALIBRATION (± one step within the range; never across a constraint)
      → CONFLICT RESOLUTION (facts, authority, lifecycle: before candidates compete; §15)
      → TIE-BREAKING (only among valid candidates for a limited slot; §16)
      → ONE ATTENTION ACTION → REASONING (codes that fired) → PRESENTATION → USER ACTION → LIFECYCLE UPDATE
side paths: COMMUNICATION INSTANCE → EXPECTED EVENT → EVIDENCE → LIO / MIO / RIO → TIO
```
Constraints are never score points. Normalisation sees only ordinary factors. The provisional action can only move
*down* under a constraint and only by ± one step under calibration. Conflict resolution runs whenever facts disagree
(it may change the CI, the lifecycle or the authoritative evidence before evaluation); tie-breaking runs last.

**Audit verdict (no second engine):** every stage already has an owner in code; the work is to name the stages, close
the vocabularies, move constraints out of the score, and give the decision one carrier to presentation.

| Stage | Exists today as (file) | Verdict |
|---|---|---|
| Signal | `RawNotification`, listener, dedupe | KEEP |
| Observation | `TextSignals`, `NotificationClassifier`, `EventType`, `Senders.kind`, `GroupSummaries` | KEEP; RENAME conceptually "observation" (what is observable, never importance) |
| Identity | `Known.of` (contact-with-recognition, explicit rules), `AndroidContactLookup`, app-scope rules | EXTEND: identity states (§4); never merges across apps |
| Intent | `AskDetector` / `Asks`, `ReachOutLexicon`, `Mentions`, `EventType`, `FinancialParser`, `EventThreads` stage | EXTEND to the closed intent vocabulary (§5); stays rule-and-lexicon, no LLM |
| Communication instance | `CommunicationThread` (per app + conversation; NEW/ACTIVE/PERSISTENT/REACHED/SETTLED/LAPSED) + `Instances` (attention instance, V4 Decision 4) | MERGE conceptually: one Communication Instance with an attention state inside it (§6); three thread identities → one scheme (ND-6) |
| Lifecycle | `AttentionLifecycle`, `InstanceEnd`, `Transition`, dispositions | KEEP; formalise the state machine (§7) |
| Domain routing | implicit (Lio candidate scan, obligations) | NEW *table*, not engine: Core dispatch rules (§9) |
| Attention factors | `PriorityEngine` factors / reason codes, `ModePolicy`, rules, learned behaviour | KEEP as the factor source; reason codes are the reasons (§10) |
| Normalisation | `PriorityEngine` points and levels | KEEP internally; levels stop being the product centre (§11) |
| Constraints | `RelayPolicy` order (floor → protected → priority → ceiling…) | KEEP; make explicit, evaluated before the score (§12) |
| Decision + action | `AttentionPlanner` bucket + `RelayPolicy` kind | MERGE into one decision with one action set (§13) |
| Calibration | `BehaviorEntity` useful/notUseful per sender, `relevance.low` demotion | CHANGE: bounded, scoped, reversible, never on safety/policy (§14) |
| Conflict resolution | PD-4 SAME/DIFFERENT/UNSURE; supersession; relay precedence | EXTEND into a taxonomy (§15) |
| Tie-breaking | planner `leadOrder` (safety/due first), `defaultOrder`, NOW limit 3 | EXTEND into the comparator (§16) |
| Reasoning | `Explainer` + `AttentionValue.reason` | MERGE to one reasoner; reasons derived from factors (§17) |
| Presentation | `ThreadSummary`, `HomeFlow`, `RelayPoster` | CHANGE per NMF §11 (type-carrying cards) |

## 1. Vocabulary (closed)

- **Signal:** one raw input with provenance. **Observation:** what is observable about it (kind, actor kind, directed to
  user, contains request / invitation / mention / code / amount / date), never importance.
- **Identity state:** UNKNOWN · CANDIDATE · KNOWN · CONFIRMED · CONFLICT (§4). "Known" never implies friend, family or
  priority.
- **Intent:** one of the primitives in §5.
- **Communication Instance (CI):** the evolving interaction between an actor and the user on one channel/conversation
  (§6). **Attention state** lives inside the CI; a CI can exist without attention.
- **Attention candidate:** a CI (or an event instance) that the decision evaluates. **Attention action:** the one output
  (§13). **Attention type:** why (NMF §5). **Priority level:** internal normalisation output; not shown as a number.
- **Factor:** an input to the decision (§10). **Constraint:** a rule that bounds the action regardless of factors (§12).
- **Calibration:** bounded personal evidence about usefulness (§14). **Confidence:** certainty about an interpretation,
  per dimension, never an importance multiplier (§8).
- Banned on user surfaces: score, weight, threshold, band, engine, policy, ceiling, floor, instance, E1–E4, PERSISTENT,
  rule numbers, "Riyo thinks this is important".
- Product aliases (owner, OWNER-OD-A1, 2026-10-09; product writing only, not contract terms, never in code, tests,
  contracts or user-facing copy without Phase 3 wording approval): Situation = CI or event/obligation instance with its
  attention episode (§6); Situation type = attention type + intent sequence; Significance = comparator position + internal
  level (never a number); Attention Need = the AD-1 action; Attention Object = the situation as handed to presentation (§18;
  a reading, never a stored object, contract, class or schema); Re-push = re-evaluation on a meaningful change (§13; never
  an independent trigger; no cooldown or elapsed-time trigger).

## 2. Observation model

Observation fields (all derived, none new in storage): kind (`EventType`), actor kind (person / business / app /
system / group / broadcast), directedToUser (direct chat or mention), containsRequest, containsInvitation,
containsMention, containsCode, containsAmount, containsDate, urgencyWords (counted, never trusted alone), channel
(app + direct/group), group summary status, redaction status. Observation never reads the user's own text (Freeze
§3/§29, B7; DP-19).

## 3. Signal and provenance

Unchanged: identity key (package, id, tag, posted time), repost dedupe, coverage state at receipt. Outgoing messages
are not observable; calls only as notifications (E3).

## 4. Identity model (conservative)

| State | Meaning | Source | Can grant |
|---|---|---|---|
| UNKNOWN | no contact match, no rule | — | nothing beyond the ceiling |
| CANDIDATE | *dropped as a runtime state* (DIO ADM-DIO disagreement 3: it cannot be produced without reading contacts while recognition is off). With recognition off every human is UNKNOWN and coverage says so. Kept only as a future state for the user-confirmed grouping flow (OD-6a) | — | nothing |
| KNOWN | contact match with recognition on, or a positive explicit rule on this sender/chat | `Known.of` (P1: MUTE/QUIET/EXCLUDE never grant) | reach eligibility |
| CONFIRMED | the user linked this sender to a Core Person (future contract, HCA OD-6b) | user action | display in that Person's own records (DP-7) |
| CONFLICT | a contact match contradicts an explicit rule on the same sender (the only derivable half today). "Two senders claim one identity" is cross-sender inference and is **out** until OD-F5 is decided (Phase 3 B7) | derived | nothing; Diagnostics only |

Rules: identity is per sender per app; never merged across apps without a user action (OD-6a later); confidence on
identity is a state, not a number shown; relationship class is never derived from identity (DP-6/DP-20).

## 5. Intent primitives (final set: 18)

INFORMATIONAL · QUESTION · REQUEST · REACH_OUT · FOLLOW_UP · INVITATION · COMMITMENT · CANCELLATION · RESCHEDULE ·
COMPLETION · MENTION · GROUP_DISCUSSION · CALL (incoming / missed) · PAYMENT (request or due) · SECURITY (code,
fraud, authentication) · DELIVERY · RENEWAL · APPOINTMENT / REMINDER.

Dropped from the owner's candidate lists: EMERGENCY_CANDIDATE is not an intent, it is a **safety-floor evaluation**
(§12); "urgent" is a modifier (urgencyWords), never an intent. One primary intent per signal; a CI carries the
sequence. Detection: lexicon-and-structure rules (English + Hinglish), DIO-owned, spec per DP-5 (INT-DIO); detectability
DETECTED / WEAK / NONE per signal (a detection grade, not a confidence value: confidence is DP-9's HIGH / MEDIUM / LOW /
UNKNOWN; Lio strength STRONG / MODERATE / FILTERED is neither, OWNER-SIGNOFF-X13 item 4); never from the user's own text.

## 6. Communication Instance model

Semantics (no schema decision): `CI { actor (sender entity, identity state), channel (app, direct|group,
conversation), startedAt, lastActivityAt, intents[] in order, lifecycle state (§7), persistence (§8),
responseState, attentionState, linkedExpectedEvent? }`.

**Matching rule (deterministic, before any decision):** a new signal joins the open CI with the same actor + channel +
conversation if (a) the CI is not RESOLVED/EXPIRED and (b) either the new intent continues the CI (same intent family,
FOLLOW_UP, REACH_OUT after QUESTION, CALL after messages) **inside the CI's expiry window (48 h, AD-6)**, or arrives
within the short continuation window (owner value, AD-5; default 6 h for direct chats, same day for groups). (DIO
ADM-DIO disagreement 1 accepted: family continuation is bounded by expiry; "unrelated" means a different primitive
family, never topic, which would need an LLM.) A new signal starts a new CI when the open CI is resolved or
expired, or the intent is unrelated after the window ("Did you buy the tickets?" six hours after "Call me"). Text
similarity is never used. Existing `CommunicationThread` identity (app + conversation) is the CI key (ND-6).

Relationship to today's objects: `CommunicationThread` = CI; `Instances`/`instanceId` = the CI's attention episode
(an attention state can be opened, updated, closed and reopened several times within one CI); `EventThreads` = the
lifecycle-event equivalent for non-human sources; `AttentionThread`/`ThreadSummary` = presentation views (to be
derived from the CI, not separately identified).

## 7. Lifecycle state machine (CI)

```
NEW ──first signal──▶ ACTIVE ──continued unresolved signals──▶ PERSISTENT ──attention required──▶ ATTENTION
ACTIVE/PERSISTENT/ATTENTION ──user engages (V4 Decision 2 disposition set: reply via the app's notification action, open-and-act, Handled)──▶ RESPONDED ──counterpart acknowledges / no further ask──▶ RESOLVED
ATTENTION ──user Handled / Not important──▶ RESOLVED
ACTIVE/PERSISTENT ──counterpart cancels / "never mind"──▶ CANCELLED
any open ──no activity for the expiry window (AD-6; today 48 h)──▶ EXPIRED
RESOLVED/CANCELLED/EXPIRED ──new related signal inside the reopen window──▶ REOPENED (= ACTIVE with history)
WAITING = ACTIVE where the last signal is the user's own (observable only via disposition); FOLLOW_UP = a signal of that intent
```
RESPONDED is defined as "user engaged" (DIO ADM-DIO disagreement 2 accepted): a typed reply in the app is never
visible; an inline reply from the app's own notification is re-posted as a MessagingStyle message whose Person is the
user and **must never be analysed or stored as a sender row** (new owner rule AD-15; listener change under Freeze §33).
Transitions are caused only by signals, observable user actions (open, reply via disposition, dismiss, Handled, Not
important, pin, rules) and time. Opening never means RESPONDED; dismissing the Riyo notification never resolves the CI
(it changes attention state only). Irreversible: none; REOPENED carries history.

## 8. Persistence and confidence

**Persistence** is a property of the CI, not a message count: it rises with unresolved *asks* (QUESTION, REQUEST,
REACH_OUT, FOLLOW_UP, CALL) spaced within the window, a missed call after messages, repeated requests; it does not rise
with repeated greetings or group chatter; it resets on RESPONDED/RESOLVED. Levels: NONE · ACTIVE · PERSISTENT (E2's
N=3 / W=15 remains the *owner-set* threshold for PERSISTENT from plain messages, DD-1; asks reach it sooner, AD-7).
**Confidence** is per dimension (identity, intent, persistence, expected event, evidence) with states DETECTED / WEAK
/ NONE or HIGH / MEDIUM / LOW / UNKNOWN; it is evaluated inside its semantic class and never multiplies the decision.

## 9. Domain routing matrix (Core dispatch rules; a table, not an engine)

| Intent | DIO | RIO | LIO | MIO | FIO | TIO |
|---|---|---|---|---|---|---|
| INFORMATIONAL / QUESTION / REQUEST / FOLLOW_UP | fact | no | no | no | context | no |
| REACH_OUT / CALL | fact + attention candidate | display only if CONFIRMED identity (DP-7) | no | no | receives (never informs the decision; #47, Freeze §7; Phase 3 B5) | later, via contract |
| INVITATION / APPOINTMENT / RESCHEDULE / CANCELLATION / COMPLETION | fact | display only if CONFIRMED | expected-event candidate (DP-8) | no | context | later |
| COMMITMENT (money) / PAYMENT request | fact | display only if CONFIRMED | no | potential commitment (DP-16) | no | later |
| PAYMENT due / RENEWAL | fact (obligation detection) | no | no | owner of the obligation (DP-12) | no | later |
| DELIVERY | fact + lifecycle | no | booking/travel: expected-event evidence only | no | no | later |
| SECURITY | fact | no | no | possible | no | no |
| MENTION / GROUP_DISCUSSION | fact | no | no | no | context | no |
"Later, via contract" = only under the Tio-relationship contract (DP-13). No domain copies another's fact.

## 10. Attention factor taxonomy and ownership

| Factor | Owner | Values | Notes |
|---|---|---|---|
| intent (+ confidence) | DIO | §5 | primary driver |
| identity state | Core (identity) | §4 | gate for reach eligibility |
| relationship context | **not a factor**: enters only as explicit policy scope (authority, §12.2; OWNER-RULE-RIO-PRIORITY; Phase 3 B4) | priority person / user-named scopes | never inferred; never a multiplier |
| persistence | DIO (CI) | NONE / ACTIVE / PERSISTENT | §8 |
| resolution state | Core (CI lifecycle) | lifecycle + responseState | mutually exclusive states, not additive |
| expected event | LIO | exists? confidence; proximity (future / soon / now / passed) | three fields, not one number |
| urgency evidence | DIO observation | words counted; verified only by SECURITY or a dated obligation | never trusted alone |
| mode | Core (ModePolicy) | Normal / Work / Focus / Sleep / Weekend | context, evaluated as a constraint-with-exceptions |
| timing | Core | temporal persistence · stale age · event proximity (separate) | one weight for all four is forbidden |
| channel | observation | direct / group / call | small context, never "phone = important" |
| calibration | Core (learned) | bounded contribution | §14 |
| safety risk | Core safety contract | floor applies / does not | **not a factor**: a constraint (§12) |
| user policy | Core policy model | explicit scopes | **not a factor**: authority (§12) |

## 11. Normalisation (internal mathematics)

`PriorityEngine` may keep points and the CRITICAL / IMPORTANT / NORMAL / LOW / NOISE bands as the internal
normalisation of *ordinary* factors (intent, persistence, timing, channel, calibration). Rules: safety, policy, the
unknown ceiling, mode exceptions and identity gates are **not points**; confidence never multiplies the total; decay is
per intent class (REACH_OUT fades in hours, COMMITMENT persists, PAYMENT due persists until resolved, SECURITY handled
by the floor, expected events gain relevance as their time approaches) and applied to the CI's attention position, not the final
number (the CI's lifecycle state changes only by signals, user actions and expiry, §7; wording corrected 2026-10-09); the proposed V1 bands (0–20 / 21–40 / 41–60 / 61–80 / 81–119 / 120+) are **calibration hypotheses only**, with
non-overlapping edges if used (AD-9). The level is never shown as a number.

## 12. Constraint precedence (evaluated before and above the score)

1. **Safety floor** (protected path): **exactly DD-4's list, unchanged** — HoldProtection (codes, money, security,
   alarms, reminders, calendar, pinned, hidden content) + calls + PD-2. Protected items **stay on the phone exactly as
   posted (PM-7) and are never relayed (relay §1.2)**; they may still appear in NOW on Home (ATTENTION_POLICY §3.1).
   Never routed through ordinary factors, never calibrated downward, never suppressed by mode; "possible but unverified
   emergency" stays under HoldProtection rules. Any change to the list is a separate owner decision (Phase 3 R1).
2. **Explicit user policy** with explicit semantics: ALWAYS_SURFACE (NOW in every mode) · ALWAYS_REACHABLE (REACH incl.
   Sleep/Focus) · ALLOW_DURING_FOCUS · ALLOW_DURING_SLEEP · QUIET · MUTE · EXCLUDE · ALLOW_CATEGORY (e.g. banking visible);
   scope sender / chat / app / category / group / mode; expiry; explanation. "Always let Dad reach me" = ALWAYS_REACHABLE,
   not a phone-level escalation (AD-3). Calibration and learning never weaken a policy. Mapping of existing rules
   (Phase 3 B1/B2): today's PRIORITIZE = ALWAYS_REACHABLE **plus** ALWAYS_SURFACE (PM-10: every message from a priority chat
   alerts, 5-min silent updates; PM-13 priority-app ads counted) until the owner splits them under AD-3; QUIET/MUTE/
   EXCLUDE unchanged; CRITICAL non-floor items in Sleep keep relay §7's "only CRITICAL alerts" (B3). Nothing here
   pre-decides Riyo Mode or Close Circle (PV-10; a policy reason line must never name a Close Circle member).
3. **Unknown-sender ceiling:** identity UNKNOWN/CANDIDATE ⇒ action ≤ COUNT (today's U-a: no alert from urgent wording,
   persistence or repetition alone), lifted only by the safety floor, explicit trust, or a later identity change.
4. **Privacy and permission constraints:** nothing displayed beyond Hide-names / discreet rules; no surface without the
   source permission; coverage gaps never presented as quiet.
5. **Mode as context:** per attention type (NMF §8 table) with the exceptions above protected; never "if Sleep then
   suppress everything".
Then the ordinary decision runs on the remaining room.

## 13. Decision and action

The decision answers the one question with one action. **Canonical action set (AD-1):** NOT_SURFACE · COUNT · HOLD ·
NEXT · NOW · PROTECTED. An action is *what Riyo does with attention*; the relay channel is a separate, per-app delivery
outcome (Phase 3 R2: V4 D1 relay is off by default per app, so NOW ≠ alert). Mapping: NOT_SURFACE = QUIET; COUNT =
COUNT (bundle/dashboard, 1-A); HOLD = HOLD; NEXT = surfaced in Riyo at the next attention opportunity, no alert
(TODAY/LATER buckets; Home zone "NEXT"); **NOW = in NOW on Home now, and REACH (a Riyo alert) only where the relay is on
for that app**; PROTECTED = **stays on the phone exactly as posted, never relayed (PM-7, relay §1.2), may appear in NOW on
Home (ATTENTION_POLICY §3.1)**. ALWAYS_REACHABLE therefore means NOW + REACH in every mode for the policy scope; ALWAYS_SURFACE
means NOW/NEXT in Riyo in every mode without a forced alert (they no longer collapse). The owner's "PHONE"
appears with two meanings in the briefs (kept on the phone vs strong escalation); Riyo has no escalation mechanism
beyond a heads-up alert and never rings through, so **no PHONE action exists in V1**; the owner may re-introduce one
only with a defined mechanism (AD-1). Exactly one action per candidate per evaluation; the decision is re-evaluated on
every CI change (so after the user *engages* — an observable V4 D2 disposition, never a parsed reply — attention lowers
or resolves immediately; Phase 3 R4).

Deduplication is structural: instance matching (§6) runs before the decision; an existing attention state is UPDATED
(silently inside the 5-minute gap, re-alerted as the same notification after it), never duplicated (NMF I1, B29).

## 14. Calibration (bounded personal evidence)

Position: **after the core decision, before the final action, below all constraints** (the second ordering in the
V1.2 brief; constraints must bound it, and it may only move a candidate that already qualifies). It never creates a
candidate, never raises an UNKNOWN sender past the ceiling, never touches SECURITY or policy-scoped senders, never
rewrites facts. Evidence hierarchy: explicit policy > explicit feedback (Useful / Not useful on an attention; mute;
pin) > observed engagement (V4 D2 dispositions) > observed open. **Absence of reaction is never evidence** (V4 D3; Phase 3 R5).
Any new learning signal or bound needs a V4 Decision 3 amendment (Phase 3 B8); learned state lives inside V4's 180-day
learned-state retention and is cleared by Erase/Reset. Scope hierarchy for lookup: sender × intent (if ≥ N
outcomes) → sender → intent → global default; relationship-class and app scopes only as policy, not learning.
Observations: one outcome per attention episode (a burst is one observation); dismissed-then-replied revises to neutral;
opening alone is weak. Contribution: bounded (at most one band step; never across a constraint); confidence smoothing
by independent episodes; per-dimension decay (sender slow, group fast), monthly; daily update cap. Hard invariants:
safety never learns downward; policy senders are excluded from learning; removing a policy resets that sender's
learned state to neutral (AD-10); every learned change is explainable in Learned and reversible there ("Riyo keeps
this quieter because you marked three of these Not useful" / "Show as before"). Anti-bubble: learning narrows to
sender × intent, never to "only Rahul"; it can lower an ordinary candidate by at most one step and raise by at most one
step; it cannot silence a category. Existing seed: `BehaviorEntity.useful/notUseful` per sender (bumpBehavior) and
`relevance.low`; the Not-useful chip's current dismiss side-effect is re-specified under this section (ND-9).

## 15. Conflict resolution (semantic, not score vs score)

Principle: prefer the most authoritative applicable evidence or policy, preserve uncertainty, respect safety.
Algorithm: identify → classify → safety → explicit policy → hard constraints → domain owner → verified evidence →
lifecycle state → CI matching → ordinary factors → calibration → action → reasoning → provenance.

| Conflict type | Disputed | Authority | Mechanism |
|---|---|---|---|
| A Policy | two policies apply | most specific scope, then most protective | explicit, explained |
| B Safety | floor vs anything | floor | protected path |
| C Identity | a contact match vs an explicit rule on the same sender (cross-sender identity inference is out until OD-F5, §4) | explicit rule on the sender > contact match; never auto-merge | CONFLICT state, Diagnostics |
| D Intent | two intents in one signal | primary intent by position in the §5 precedence (SECURITY > PAYMENT > CALL > REACH_OUT > INVITATION… > INFORMATIONAL) | CI keeps the sequence |
| E Lifecycle | later signal vs state | latest **verified** state; valid transitions only; ambiguous ("maybe not") does not overwrite a confirmed cancellation | §7 |
| F Domain ownership | who owns the fact | domain-specific ownership (DIO the communication, MIO the money, LIO the event); never one winner | §9 |
| G Evidence | user confirmation vs metadata vs inference | CONFIRMED (user) > OBSERVED (explicit source metadata, contact data) > INFERRED, mapped onto the existing provenance states (Freeze §9: no second provenance machine; Phase 3 B9); authority before recency | provenance |
| H Timing | newer weak vs older verified | most recent **valid** evidence subject to authority | §11 decay |
| I Attention | two candidates one slot | tie-breaking §16 | comparator |
| J Calibration | learning vs policy/constraint | policy, constraints | §14 |
| K Deduplication | same event from several apps | structural matching (PD-4 rule: cross-verified fields; otherwise UNSURE and ask once) | §13 |
| L Expected event | later message vs event state | valid transitions; cancellation needs a cancellation intent | §7, DP-8 |
| M User action | open vs resolved | observable state only (open ≠ responded; dismiss ≠ resolved) | §7 |
Provenance stored per decision: source, authority, confidence state, timestamp, rule version, action, reasons,
superseded state; no raw content (fits the existing DecisionTrace).

## 16. Tie-breaking comparator (pairwise, deterministic, no score)

`compare(A, B)`: 1 safety applicability → 2 explicit applicable policy → 3 other hard constraint → 4 existing attention
/ lifecycle continuity → 5 verified event state → 6 temporal relevance (event proximity, due state) → 7 unresolved
human intent (REACH_OUT/CALL/FOLLOW_UP over INFORMATIONAL) → 8 expected-event proximity → 9 mode fit → 10 persistence
→ 11 calibration (one step) → 12 recency → 13 stable order (existing active attention, earliest unresolved, domain
order, local id). Never random; never a universal score; uncertainty is preserved (a winner is still uncertain if it
was). Financial category hierarchies (rent > loan > …) are **not** canonical until MIO defines them. Direct-vs-group is
not a rule; steps 1, 2, 7 decide. Cross-app "same communication" is a matching problem (§6), not a tie.

## 17. Explainability contract

Reasons are the factors and constraints that actually fired, carried as reason codes on the decision (existing
codes, extended: human_reach_out, persistent_contact, known_person, unresolved, policy_always_reach, mode_focus_hold,
unknown_ceiling, safety_floor, expected_event_soon, calibration_lowered). One reasoner (`Explainer`) renders them in
plain language for Home, shade, detail and Diagnostics: "Rahul appears to be trying to reach you." / "Because you
asked Riyo to always let Dad reach you." / "Riyo kept this quiet because you asked it to during Focus." / "Someone Riyo
doesn't recognise appears to be trying to reach you. Riyo kept it quiet." (M6 bans the stem interrupt-; intent hedged) Developers may see the codes
in Diagnostics; users never see scores, bands, rule numbers or engine names.

## 18. Presentation

Per NMF §5/§11 and HCA v0.2: attention type carried from the decision; one evolving object per CI ("Rahul appears to be trying
to reach you · 3 messages · 1 missed call · last 2 min ago"; hedged per AD-13, corrected 2026-10-09); seven card families; no colour-only coding.

## 19. Expected-event and evidence bridges

Per Intelligence Architecture v0.2 Part C and DP-8/9/19: a CI with INVITATION + counterpart confirmation yields an
expected event (PROPOSED → AGREED → DUE → PASSED → candidate → confirmed Moment / closed / retained); the decision
may use "expected event soon/now" as a factor; silence is never evidence; the user's own replies are never parsed.

## 20. Failure and unknown

Identity unavailable → UNKNOWN (ceiling); contacts off → KNOWN undefined, no reach from E1/E2/E4 (DIO V1 known risk,
stated in coverage); notification access off → LEAVE, coverage NOT_PERMITTED; classification uncertain → lowest
intent (INFORMATIONAL) with WEAK confidence, never escalated; process or device restart → CI state persists in
storage, in-memory limits reset, catch-up idempotent; DB or post failure → LEAVE; evidence delayed → UNKNOWN for the
expected event, no question; phone behaves as if Riyo is absent whenever Riyo fails.

## 21. Mandatory scenario walkthroughs (consolidated; 40)

Format: input → CI → factors → constraints → decision/action → reason (user-facing) → lifecycle result. "Policy" =
explicit; "mode" Normal unless stated. Sender-specific rules are never used; the same primitives decide every row.

| # | Input | CI | Factors | Constraints | Action | Reason shown | Lifecycle |
|---|---|---|---|---|---|---|---|
| 1 | Dad (policy ALWAYS_REACHABLE): "Call me" | new CI, REACH_OUT | known, reach-out, unresolved, persistence NONE | policy applies | NOW | "Because you asked Riyo to always let Dad reach you." | ATTENTION |
| 2 | Dad: "Hey" | new CI, INFORMATIONAL | known, no ask | policy ALWAYS_REACHABLE applies to reach; plain chat | NEXT (policy means reachable, not every message alerts; AD-3) | — | ACTIVE |
| 3 | Rahul (known, no policy): "Hey" | new CI | known, no ask | none | COUNT | — | ACTIVE |
| 4 | Rahul: "Call me" | same CI | reach-out, unresolved | none | NOW | "Rahul appears to be trying to reach you." | ATTENTION |
| 5 | Rahul: "Hey" "Are you free?" "Call me" "Please call" | one CI | persistence PERSISTENT, reach-out, unresolved | none | NOW at "Call me"; "Please call" UPDATEs silently | "Rahul still appears to be trying to reach you · 4 messages · 12 min" | ATTENTION |
| 6 | Rahul: "Lunch tomorrow?" | same or new CI, INVITATION | known, invitation | none | COUNT (no interruption; expected event PROPOSED) | — | ACTIVE; LIO candidate PROPOSED |
| 7 | Rahul: "Great, 1 PM at ABC then" | CI, COMPLETION of agreement | expected event AGREED (from the counterpart only) | none | COUNT | — | expected event AGREED |
| 8 | Rahul: missed call then "Call me" | one CI (CALL + REACH_OUT) | persistence, unresolved | none | NOW, one object | "Rahul appears to be trying to reach you · 1 missed call · 1 message" | ATTENTION |
| 9 | Unknown: "Hi" | new CI | identity UNKNOWN | ceiling | COUNT | — | ACTIVE |
| 10 | Unknown: "URGENT CALL NOW" | CI | reach-out, urgency words unverified | ceiling (no verified safety) | COUNT/HOLD | "Someone Riyo doesn't recognise appears to be trying to reach you. Riyo kept it quiet." (detail only) | ACTIVE |
| 11 | Unknown: repeated messages | CI PERSISTENT | persistence | ceiling: persistence never lifts it | COUNT | — | PERSISTENT, no attention |
| 12 | Family group burst (no mention) | group CI GROUP_DISCUSSION | group, no ask to user | none | COUNT (one group object) | — | ACTIVE |
| 13 | Family group @exact name | group CI, MENTION | known participant, mention | none | NOW (one object; group context kept) | "Mentioned you in Family." | ATTENTION |
| 14 | Work group @name in Work mode | group CI, MENTION | mention | mode Work allows work | NOW | "Mentioned you in Project X." | ATTENTION |
| 15 | Manager: "Can you send the file?" | CI REQUEST | known (policy scope "work" if set), request | mode | NEXT (NOW only with a policy) | — | ACTIVE |
| 16 | Customer: "Can you share the proposal?" | CI REQUEST | known or candidate, request | ceiling if unknown | NEXT / COUNT | — | ACTIVE |
| 17 | Bank app: "Payment due tomorrow" | event instance PAYMENT | obligation, due soon | — | NEXT (Coming Up); NOW at T-1 per OD-1 | "Card payment due tomorrow." | obligation lifecycle |
| 18 | Courier: "Out for delivery" | event thread DELIVERY | stage change | — | NEXT (update in place) | "Out for delivery." | stage |
| 19 | Bank: "Suspicious transaction" | SECURITY | — | safety floor | PROTECTED | "Possible security or payment problem." | floor |
| 20 | OTP | SECURITY code | — | safety floor | PROTECTED (phone) | — | 10-min code |
| 21 | Row 4 in Focus | CI | reach-out | mode Focus: personal DEFER | HOLD | "Riyo kept this quiet because you asked it to during Focus." | ACTIVE |
| 22 | Row 4 in Sleep | CI | reach-out | mode Sleep: QUIET | NOT_SURFACE until morning (HOLD) | same pattern | ACTIVE |
| 23 | Row 1 in Sleep | CI | reach-out | policy ALWAYS_REACHABLE wins over Sleep | NOW | policy reason | ATTENTION |
| 24 | User replies "Sure" (observed disposition) | CI | resolution RESPONDED | — | attention resolved | — | RESPONDED |
| 25 | User opens, no reply | CI | responseState OPENED | — | unchanged (open ≠ responded) | — | ATTENTION |
| 26 | User ignores | CI | no action | — | unchanged; no inference | — | ATTENTION until stale |
| 27 | User dismisses the Riyo notification | CI | attention DISMISSED | — | no further alert this episode; CI unchanged | — | ACTIVE |
| 28 | User mutes sender | policy MUTE | — | policy | NOT_SURFACE for that sender; KNOWN no longer grants reach (P1) | Learned entry | — |
| 29 | Stale "Call me" 10 h old | CI | decay (REACH_OUT fades) | — | NEXT/COUNT; a new ask reopens | — | EXPIRED at window |
| 30 | Expected event 13:00, now 12:45, "See you at 1" | CI linked to event | expected event SOON | — | NOW | "Lunch is starting soon." | event DUE |
| 31 | Event passed, booking seen | LIO | evidence HIGH | — | candidate Moment (Lio), no interruption | — | HAPPENED_CANDIDATE |
| 32 | Event passed, no positive evidence | LIO | UNKNOWN | question budget | one question, well timed (MEDIUM) or none (UNKNOWN) | "Did you end up having lunch with Rahul?" | retained |
| 33 | Riyo restarts mid-CI | — | stored state | — | catch-up; no duplicate alert | — | unchanged |
| 34 | Active attention receives another message | CI | — | — | UPDATE (silent in gap / re-alert after) | updated count | ATTENTION |
| 35 | Same name on WhatsApp and Signal | two CIs | identity per app | no auto-merge | two objects unless the user grouped them (OD-6a) | — | — |
| 36 | Dad "Call me" vs Rahul "Call me", one slot | two CIs | equal factors | policy on Dad | Dad first (comparator step 2) | policy reason | both ATTENTION |
| 37 | OTP vs Dad reach-out | — | — | safety step 1 | OTP protected; Dad NOW next | — | — |
| 38 | 100 group messages vs one direct question | group CI vs direct CI | directness via intent | none | direct first (step 7), group COUNT | — | — |
| 39 | Calibration says lower, policy says NOW | — | — | policy (J) | NOW | policy reason | — |
| 40 | Calibration says raise, unknown ceiling | — | — | ceiling | COUNT | — | — |

Calibration matrix (owner V1.2 §26, 30 rows) and tie-break matrix (V1.4 §21, 25 rows) are instances of §14 and §16
over the same inputs; representative rows above (36–40) show the mechanism; the full tables are produced in NMF Phase O
after AD-1…AD-14.

## 22. Calibration methodology and success criteria

Scenario-based, offline first: replay the device PilotLog/DecisionTrace histories (content-free) through the model,
count false interruptions, missed legitimate attention, over/under-escalation, unknown abuse, spam, policy and mode
violations, safety failures; initial weights are hypotheses; no parameter is tuned on engagement; success = fewer
false interruptions and no missed policy/safety items, never more opens.

## 23. Migration plan from DIO V1 (no rewrite)

M-a name the stages and close the vocabularies (docs); M-b derive the attention type and one reasoner (NMF M1);
M-c single NOW decision and action set (NMF M2 + AD-1); M-d UPDATE verb / consolidation fix (NMF M3, B29); M-e
KNOWN never from MUTE/QUIET, rollback-safe rule default, anchored lexicon (DIO P1–P3); M-f intent vocabulary extension
and CI matching window (DP-5 spec, then code); M-g calibration bounds and Learned reversibility (ND-9/§14); M-h
conflict taxonomy and comparator formalised in the planner ordering; M-i expected-event bridge (after X-13). Each step
one branch, scenario-family tests, device validation on the owner phone under the slot.

## 24. Assignments, dependencies, tests, device validation

DIO Phase: §2 observation fields, §5 intent spec (INT-DIO), §6 matching rules, §8 persistence (spec; then code after
approval). Phase 2 Engineering: §12 constraint order explicit in RelayPolicy, §13 single decision/action, §14 bounds in
BehaviorEntity/relevance, §16 comparator in the planner, B29. Phase 3: policy-model contract (§12.2), identity/Person
contracts, amendments. Tio/Fio/LIO: bridges per their drafts. Master: this spec, scenario and test matrices, acceptance.
Dependencies: AD-1…AD-14 → NMF ND-1…ND-13 (as amended here) → DIO V1 landing → M-a…M-h → device validation (Cases 1–7
re-run plus rows 21–28, 33–38 above) → expected-event bridge after X-13.
Tests: one test per row of §21 per actor class and per mode (generated from the same primitives), plus the invariants
(no sender rule, no PHONE, ceiling, safety never learns down, policy beats learning, one object per CI, deterministic
comparator). Device: owner phone, single-driver slot, verified taps; the first WhatsApp Business non-priority path needs
the app-level rule removed for the window (OD-9).

## 25. Architectural decisions AD-1…AD-14 with dispositions (owner item B)

Classes: **L** safe to lock now · **C** requires contract clarification (Phase 3) · **D** requires DIO validation ·
**G** requires Phase 3 governance · **P** must remain parameterised. Dispositions come from the code and contract
inventories already on disk; the pending specialist reviews (ADM-P3, ADM-DIO, ADM-A) may move an item between C/D/G
but may not change the owner's recommendation.

| AD | Decision | Class | Basis | Blocks implementation of |
|---|---|---|---|---|
| AD-1 | Action set NOT_SURFACE/COUNT/HOLD/NEXT/NOW/PROTECTED; no PHONE escalation; mapping to REACH/COUNT/HOLD/QUIET/LEAVE | **APPROVED by the owner 2026-10-09 (OWNER-AD-1)** | V4 Decision 1 enumerates Riyo notifications; the mapping must be recorded as a V4 clarification (Phase 3 ADM-P3 check 5); code has no escalation (RelayKind has none) | M-c |
| AD-2 | Safety as a protected path outside the score; floor list unchanged (DD-4 exactly) | **APPROVED by the owner 2026-10-09 (OWNER-AD-2)** | RelayPolicy already evaluates floor first (:89-122); DD-4; HoldProtection | — |
| AD-3 | Policy semantics ALWAYS_REACHABLE … ALLOW_CATEGORY; "Always let Dad reach me" = ALWAYS_REACHABLE; existing PRIORITIZE rules map to ALWAYS_REACHABLE + ALWAYS_SURFACE until changed | **APPROVED by the owner 2026-10-09 (OWNER-AD-3); policy-model contract signed 2026-10-09 (OWNER-SIGNOFF-POLICY) — implementation unblocked, effective with #48 after #47** | PM-10/PM-13 define priority behaviour; the new names need the policy-model contract (INT-P3-2 item 3); the app-scope Prioritize rule on the owner phone shows scope semantics matter | M-c, §12.2 |
| AD-4 | 18 intent primitives; EMERGENCY_CANDIDATE is a safety evaluation; "urgent" a modifier; FOLLOW_UP / INVITATION / COMMITMENT / COMPLETION are read-time derivations over the CI | **APPROVED by the owner 2026-10-09 (OWNER-AD-4)** | detectability per intent must be confirmed from notification text (ADM-DIO item 3) | M-f |
| AD-5 | CI continuation window 6 h direct / same local day groups; intent-family continuation first, bounded by the 48 h expiry | **APPROVED by the owner 2026-10-09 (OWNER-AD-5); values are owner parameters** | window values are owner parameters; the "unrelated intent" judgement needs DIO's feasibility answer | M-f |
| AD-6 | Expiry 48 h of inactivity (CI only); reopen window = AD-5 continuation window | **APPROVED by the owner 2026-10-09 (OWNER-AD-6); values are owner parameters** | 48 h exists (AttentionLifecycle); G5 time constants | — |
| AD-7 | Asks reach PERSISTENT sooner (two unresolved asks, or ask + missed call); DD-1 N=3/W=15 stays for plain messages; with AD-7a | **APPROVED by the owner 2026-10-09 (OWNER-AD-7); DD-1a clarification text signed 2026-10-09 (OWNER-SIGNOFF-DD1A); DIO applies it on dio-v1; implementation with M-f** | DD-1 is an owner value; the ask rule needs DIO's proposal and tests (ADM-DIO item 4) | M-f |
| AD-8 | Calibration after the core decision, below constraints; one-step bound; sender × intent (≥ 5 episodes); policy senders excluded; safety never learns down; reset on policy removal; reversible in Learned; daily cap 2 steps/dimension; monthly decay sender 2 % / group & channel 5 %; explicit feedback decays; V4 180-day retention | **APPROVED by the owner 2026-10-09 (OWNER-AD-8); V4 Decision 3 amendment signed 2026-10-09 (OWNER-SIGNOFF-V4D3) — implementation unblocked for M-g; Mute is a policy (AD-3), not a learning signal** | BehaviorEntity useful/notUseful exists; relevance.low demotion exists; V4 D3 governs learning | M-g |
| AD-9 | Internal bands allowed, non-overlapping, never shown, hypotheses until calibrated; constraints never points; confidence never multiplies; decay per intent class on CI state | **APPROVED by the owner 2026-10-09 (OWNER-AD-9)** | PriorityEngine bands exist; no user surface shows numbers | — |
| AD-10 | "Not useful" = one-step feedback on sender × intent, never dismisses the CI, never re-ranks a sender globally; reversible by toggling; shown in Learned; "Not important" remains the explicit end (V4 D2) | **APPROVED by the owner 2026-10-09 (OWNER-AD-10); V4 Decision 3 amendment signed 2026-10-09 (OWNER-SIGNOFF-V4D3) — implementation unblocked for M-g; "Not important" records no calibration step** | the chip has no owner text today (Phase 3 C9); setFeedback dismisses + re-ranks (NotificationRepository.kt:637-654) | M-g |
| AD-11 | Conflict taxonomy A–M and algorithm order; "verified" = CONFIRMED or OBSERVED from an explicit source | **APPROVED by the owner 2026-10-09 (OWNER-AD-11); provenance retention signed 2026-10-09 (OWNER-SIGNOFF-DT): DecisionTrace derived at read time, never stored (Option A)** | semantic; no code dependency; PD-4 is instance K | — |
| AD-12 | Thirteen-step pairwise comparator; deterministic; no financial hierarchy until MIO; NOW limit stays an engineering parameter (3) | **APPROVED by the owner 2026-10-09 (OWNER-AD-12)** | planner leadOrder/defaultOrder/NOW_LIMIT exist (Attention.kt:141-164); determinism to confirm (ADM-A item 5) | M-h |
| AD-13 | Explainability contract (reasons = codes that fired; one reasoner; hedged plain language; Freeze §18/§20 + M6 extended to attention wording) and banned-word list; no reason in lock-screen public copies. *Wording clarification (owner, OWNER-M-A-RES item 3): the causal-verb ban covers inferred causal claims about the user, their intent, emotion or relationship; a reason that restates an explicit user instruction ("Because you asked Riyo to…") is valid* | **APPROVED by the owner 2026-10-09 (OWNER-AD-13); wording clarified 2026-10-09** | Freeze §18/§20 are Mirror-scoped; extension to attention wording is a clarification (Phase 3 B1, ADM-P3 check 6) | M-b |
| AD-14 | This spec supersedes overlapping HCA/NMF parts (ND-1 → §13; ND-3 → AD-16; ND-4/5 → AD-13/§18; ND-9 → AD-8/10); numbering MC v2.2 #48 (this spec), #49 (intelligence-first), after v2.1 #47 | **APPROVED by the owner 2026-10-09 (OWNER-AD-14)** | documentation | — |
| AD-15 | A MessagingStyle message whose Person is the user (inline reply) is never analysed or stored as a sender row; RESPONDED = user engaged (V4 D2 dispositions), never "user replied" by text; makes DP-19 unconditional | **APPROVED by the owner 2026-10-09 (OWNER-AD-15)** | DIO ADM-DIO item 2; listener :400-407 would ingest it today | M-f |
| AD-16 | The planner's flood-guarded plan is the single source for relay and Home (NotificationRepository.kt:462 calls the unguarded `bucket`); the unknown-sender ceiling, policy and mode are evaluated in the same pre-score pass for both surfaces; Home stops re-sorting by the numeric AttentionValue.score (HomeUiState.kt:164-169) | **APPROVED by the owner 2026-10-09 (OWNER-AD-16)** | Phase 2 ADM-A §12/§13/§16 | M-c, M-h |
| AD-7a | Plain-message persistence (DD-1 N=3/W=15) yields PERSISTENT *state*; attention from volume alone is COUNT unless an ask is present or a policy applies; PERSISTENT also when ≥ 2 ask-family rows within W, or 1 ask + 1 missed call | **APPROVED with AD-7 (OWNER-AD-7); DD-1a text signed (OWNER-SIGNOFF-DD1A); clarifies DD-1, keeps "never (d)"** | §26.2; DIO ADM-DIO item 4 (ten tests listed) | M-f |

Items the owner must still give a value for (P): AD-5 windows, AD-6 expiry, AD-7 ask rule threshold, calibration
bound (one step) and daily update cap, the question budget (DP-14).

### 25.1 Original decision list (unchanged wording)

- **AD-1** Action set NOT_SURFACE · COUNT · HOLD · NEXT · NOW · PROTECTED; no PHONE escalation in V1 (mapping to
  REACH/COUNT/HOLD/QUIET/LEAVE as in §13). [Recommend yes.]
- **AD-2** Safety as a protected path outside the score; floor list unchanged = **DD-4 exactly** (HoldProtection: codes,
  money, security, alarms, reminders, calendar, pinned, hidden content; plus calls; plus PD-2); "possible but unverified
  emergency" stays under HoldProtection rules, never promoted by words. [APPROVED 2026-10-09; wording aligned to §12.1.]
- **AD-3** Policy semantics: ALWAYS_REACHABLE (reach in every mode, not every message), ALWAYS_SURFACE, ALLOW_DURING_FOCUS,
  ALLOW_DURING_SLEEP, QUIET, MUTE, EXCLUDE, ALLOW_CATEGORY; "Always let Dad reach me" = ALWAYS_REACHABLE. Migration:
  existing PRIORITIZE = ALWAYS_REACHABLE + ALWAYS_SURFACE until the user changes it. [APPROVED 2026-10-09.]
- **AD-4** Intent vocabulary of 18 (§5); EMERGENCY_CANDIDATE is a safety evaluation, "urgent" a modifier; the four
  context-dependent primitives are derived at read time over the CI, never scoring-time codes. [APPROVED 2026-10-09.]
- **AD-5** CI continuation window: 6 h direct, same local day groups; intent-family continuation first, bounded by the
  48 h expiry. [APPROVED 2026-10-09 as owner parameters.]
- **AD-6** Expiry: 48 h of inactivity (communication instances only); reopen window = the AD-5 continuation window.
  [APPROVED 2026-10-09 as owner parameters.]
- **AD-7** [APPROVED 2026-10-09 with AD-7a] Persistence: asks reach PERSISTENT sooner than plain messages (two unresolved asks, or ask + missed call);
  DD-1's N=3/W=15 remains for plain messages. [Yes.]
- **AD-8** [APPROVED 2026-10-09; parameters: one step; sender × intent after 5 episodes; daily cap 2; decay 2 %/5 % monthly] Calibration position after the core decision and below all constraints; one-band-step bound; sender × intent
  scope; policy senders excluded; safety never learns down; reset on policy removal; reversible in Learned. [Yes.]
- **AD-9** [APPROVED 2026-10-09] Internal bands may exist with non-overlapping edges; never shown; hypotheses only until scenario calibration.
  [Yes.]
- **AD-10** [APPROVED 2026-10-09] "Not useful" = feedback on this attention (one step down for sender × intent) and never a dismissal of the
  CI; the current dismiss side-effect is removed (ND-9). [Yes.]
- **AD-11** [APPROVED 2026-10-09] Conflict taxonomy A–M and the algorithm order of §15. [Yes.]
- **AD-12** [APPROVED 2026-10-09] Comparator order of §16, deterministic, no financial category hierarchy until MIO. [Yes.]
- **AD-13** [APPROVED 2026-10-09] Explainability contract §17 and the banned-word list §1. [Yes.]
- **AD-14** [APPROVED 2026-10-09] Supersession: this spec supersedes the overlapping parts of the HCA draft and NMF model draft (vocabulary,
  decision, delivery actions, calibration); ND-1 is amended to the §13 mapping. [Yes.]

## 26. Final consistency review (owner items C–L; Master, from code and contracts on disk)

### 26.1 Communication Instance stress test (item C)

Rule under test: a signal joins the open CI with the same actor + channel + conversation when the CI is not
RESOLVED/EXPIRED and the intent continues it or arrives inside the continuation window; otherwise a new CI starts.
Attention objects are created per CI attention episode, never per signal.

| Case | Expected CI result | Attention objects | Verdict |
|---|---|---|---|
| Same actor, channel, conversation, continuous | one CI, UPDATE | one | OK (CommunicationThread identity today) |
| Unrelated message after the window ("Did you buy the tickets?" 6 h after "Call me") | new CI | at most one per CI | OK by rule; **D**: "unrelated" is judged by intent family + window, never by text similarity (ADM-DIO item 1) |
| Long gap, same topic phrase | new CI (window expired) unless the open CI is still ATTENTION (then UPDATE) | one | OK |
| Follow-up after the user responded | CI RESPONDED → new ask reopens the same CI (REOPENED) within the window | one, new episode | OK (Transition NEW instance inside the CI) |
| Missed call after message | joins the sender's CI (E3) | one object with "1 missed call" | OK (dio-v1 E3) |
| Message after missed call | same CI | one | OK |
| Group conversation | group CI; mentions open an attention episode without leaving the group CI | one group object + one mention episode | OK; group persistence excluded (DD-1) |
| Multiple apps, same name | two CIs | two objects unless user-grouped (OD-6a) | OK by contract (#40, P3-D05) |
| Restart / recovery | CI state stored (rows, instanceId, instanceEnd); in-memory relay limits reset; catch-up idempotent | no duplicate alert | OK (Phase 2 NMF-A1 §failure); **ADM-A item 7** confirms |
| Resolved then reopened | REOPENED with history | new episode, same CI | OK |
| Invitation then agreement (counterpart) | one CI; expected event PROPOSED → AGREED | no attention for the agreement itself | OK (DP-19: only the counterpart's confirmation) |
| Cancellation | CI unchanged; expected event CANCELLED (needs a cancellation intent, not "maybe not") | none | OK (§15 E/L) |
| Reschedule | expected event RESCHEDULED with new time; CI continues | none | OK |
| Completion ("Done, sent it") | CI → RESOLVED by the counterpart's completion when the user's ask was the open item | episode closed | OK; requires that the open ask was the user's (observable only as a prior counterpart REQUEST answered) — **D** |
Known gap carried from the audits: a new attention episode inside the 5-minute chat gap of an alerted chat is not
UPDATED today (B29); the rule above requires it.

### 26.2 Persistence test (item E)

| Sequence | Asks (QUESTION/REQUEST/REACH_OUT/FOLLOW_UP/CALL) | Persistence | Attention |
|---|---|---|---|
| "Hey" · "Are you free?" · "Call me" · "Please call" | 3 unresolved asks within the window | PERSISTENT (reached at "Call me" under AD-7: ask + ask) | NOW at "Call me"; "Please call" UPDATEs |
| "Hey" · "Hey" · "How are you?" · "😂" · "Okay" | 1 weak question, no reach-out, no request | ACTIVE only (DD-1 counts distinct *messages*: 5 → would mark PERSISTENT at message 3 **today**) | COUNT; **today's E2 would alert at message 3** |
Finding: DD-1's N=3 plain-message rule, taken alone, makes the second sequence persistent. AD-7 keeps DD-1's value but
the spec must state that plain-message persistence yields PERSISTENT **state without attention** unless an ask is
present or the sender holds a policy; attention from pure volume is COUNT. **This is a clarification of DD-1 for the
owner (AD-7a), recommended; DIO to confirm the device observation of Case 2 against it.**

### 26.3 Safety (item F)

OTP, authentication, bank security, fraud/security alerts, protected (hidden) content, emergency calls and alarms are
evaluated at constraint step 1 before any factor; the path is PROTECTED and calibration is excluded by rule (§14);
mode never applies. Unknown urgency: words only raise an ordinary factor; the ceiling (step 3) caps UNKNOWN at COUNT;
the only way past is a *separately valid* safety condition (a code, a verified security event from a recognised
source), which is step 1 and independent of the sender's identity. Code today: RelayPolicy evaluates protected items
first and the ceiling applies only to CRITICAL-by-words from people (Phase 2 B02); consistent. Residual to confirm in
ADM-A item 1: whether urgent words can still produce CRITICAL → NOW for an unknown sender *before* the ceiling in the
planner path.

### 26.4 Policy semantics (item G)

| Policy | Meaning | "Dad: Hey" | "Dad: Call me" in Sleep | Every Dad message an interruption? |
|---|---|---|---|---|
| ALWAYS_REACHABLE | reach-out and calls from this scope reach the user in every mode | NEXT (no ask) | NOW | **No** |
| ALWAYS_SURFACE | every message from this scope surfaces in Riyo (not an alert) in every mode | NEXT | NEXT/NOW per ask | No (surfaces, does not alert) |
| ALLOW_DURING_FOCUS / ALLOW_DURING_SLEEP | normal evaluation continues in that mode | per factors | per factors | No |
| QUIET | never alerts; visible in Riyo. Ordinary communication stays quiet (COUNT/NEXT, no NOW, no relay); a qualifying real event (e.g. a due-today bill) follows its own lifecycle and may reach NOW (owner, OWNER-M-A-RES item 5) | NEXT/COUNT | COUNT | No |
| MUTE | never surfaces; counted. A qualifying DD-4 safety-floor item from a muted sender stays visible through the protected path (floor beats MUTE; DD-4 not expanded; owner, OWNER-M-A-RES item 2) | NOT_SURFACE | NOT_SURFACE | No |
| EXCLUDE | left alone by Riyo in Pull mode (PMC §3; AD-3 authoritative, owner OWNER-M-A-RES item 1). The code's "never store" concept is a different thing and is renamed at a later vocabulary review (no symbol invented now) | — | — | No |
| ALLOW_CATEGORY | a category (e.g. banking) stays visible in every mode | — | — | No |
Today's single "Prioritize" rule collapses ALWAYS_REACHABLE and ALWAYS_SURFACE (PM-10 alerts every message from a
priority chat, as observed with the app-scope rule). The spec splits them; **this is a change to PM-10's behaviour
and needs the policy-model contract (AD-3, class C+G).**

### 26.5 Calibration invariants (item H)

Cannot create a candidate (runs only on an existing candidate inside the bounded range) · cannot override safety
(excluded at step 1) · cannot override policy (policy senders excluded from learning; policy fixes the action before
evaluation) · cannot bypass the ceiling (range already capped) · one episode = one outcome (bursts are one) · sender ×
intent is the primary scope · bounded to one step · reversible in Learned with the reason · policy removal resets that
sender's learned state · safety never learns downward (no learned state is kept for SECURITY) · no bubble (narrow
scope, symmetric one-step bound, no category silencing). Code today violates three of these: `setFeedback` dismisses
and re-ranks the sender globally (AD-10), learned relevance demotes reach items on Home only (ND-3/M2), and the
useful/notUseful counters are per sender, not sender × intent (M-g).

### 26.6 Conflict resolution vs tie-breaking (item I)

Kept separate by construction (§15 runs before candidates compete; §16 runs last over valid candidates for a limited
slot). Neither produces a score; both are deterministic. No universal score exists anywhere in the pipeline.

### 26.7 Domain ownership vs attention (item J)

Ownership answers "who owns the fact" (§9); attention is decided only by Riyo Core's constraints and factors (§10–§13).
No domain row in the routing matrix carries a priority. RIO never enters attention except through explicit policy
(OWNER-RULE-RIO-PRIORITY); FIO is context only (ND-13); MIO's facts do not alert by themselves (obligations alert
through OD-1's window as an ordinary dated factor).

### 26.8 Expected-event chain (item K)

"Lunch tomorrow?" → INVITATION detected (DIO) → counterpart confirms ("Great, 1 PM at ABC then") → expected event
AGREED (LIO; the user's own "Yes" never parsed, DP-19) → event approaches (factor expected_event_soon; "See you at 1" may
NOW) → passed → cross-check on positive evidence only (booking, payment near the time, calendar, a later message; never
location in Phase 2, never silence) → HIGH prepares a candidate Moment; MEDIUM asks once; LOW/UNKNOWN retains → user
YES/NO/NOT SURE → confirmed Moment (CONFIRMED, USER_CONFIRMED) → RIO shows it only in a linked Person's own records
(DP-7) → TIO links only under the Tio-relationship contract. Forbidden inferences stated: location ≠ lunch, payment ≠
lunch, presence ≠ Rahul, presence ≠ enjoyment. Blocked until X-13, OD-F5, Freeze §8 amendment (Phase 3 INT-P3).

### 26.9 Presentation (item L)

WHAT = action and priority level (secondary label); WHY = attention type line + Why. One CI → one evolving attention
object. Visual redesign is **not** part of the intelligence migration: M-b only carries the type line and one reasoner
into the existing card and shade text; the seven-family visual language (NMF §11, ND-12) is a later UX item.

## 27. Canonical acceptance scenario matrix (item M; 65 rows)

Columns compressed: Input → Obs/Identity/Intent → CI & lifecycle → Routing → Constraint → Ordinary → Calib → Action ·
Type → Reason → Lifecycle update. "—" = none. Mode Normal unless stated; "policy" = explicit scope on the sender.

| # | Input | Obs · Identity · Intent | CI / lifecycle | Routing | Constraint | Ordinary | Calib | Action · Type | Reason (user) | Update |
|---|---|---|---|---|---|---|---|---|---|---|
| 1 | Dad (ALWAYS_REACHABLE) "Call me" | direct · KNOWN · REACH_OUT | new CI → ATTENTION | DIO | policy fixes NOW | — | excluded | NOW · PRIORITY_PERSON | "Because you asked Riyo to always let Dad reach you." | episode open |
| 2 | Dad (same) "Hey" | direct · KNOWN · INFORMATIONAL | new CI ACTIVE | DIO | policy: reachable, no ask | low | excluded | NEXT · INFORMATIONAL | — | ACTIVE |
| 3 | Mom (no policy, FAMILY scope unset) "Call me" | KNOWN · REACH_OUT | CI → ATTENTION | DIO | none | reach-out, unresolved | ±1 | NOW · HUMAN_REACH_OUT | "Mom appears to be trying to reach you." | open |
| 4 | Sibling "Are you coming Sunday?" | KNOWN · QUESTION | CI ACTIVE | DIO | none | question | ±1 | NEXT · INFORMATIONAL | — | ACTIVE |
| 5 | Close friend (user-named scope "close") "Hey" | KNOWN · INFORMATIONAL | CI ACTIVE | DIO | none | low | ±1 | COUNT | — | ACTIVE |
| 6 | Close friend "Call me" "Please call" | KNOWN · REACH_OUT ×2 | CI PERSISTENT → ATTENTION | DIO | none | persistence | ±1 | NOW then UPDATE · PERSISTENT_REACH_OUT | "…trying to reach you · 2 messages · 3 min" | open |
| 7 | Friend "Lunch tomorrow?" | KNOWN · INVITATION | CI ACTIVE | DIO, LIO candidate | none | invitation | — | COUNT | — | expected PROPOSED |
| 8 | Friend "Great, 1 PM at ABC then" | KNOWN · COMPLETION (agreement) | CI ACTIVE | DIO, LIO | none | — | — | COUNT | — | expected AGREED |
| 9 | Friend "Can't make it today" | KNOWN · CANCELLATION | CI ACTIVE | DIO, LIO | none | — | — | NEXT · INFORMATIONAL | "Lunch with Rahul appears to have changed." (detail) | expected CANCELLED |
| 10 | Friend "Can we do 4 instead?" | KNOWN · RESCHEDULE | CI ACTIVE | DIO, LIO | none | question | — | NEXT | — | expected RESCHEDULED (pending) |
| 11 | Friend "Sent you the photos" | KNOWN · COMPLETION | CI | DIO | none | — | — | COUNT | — | RESOLVED if it answers the user's ask |
| 12 | Colleague "Can you send the file?" (Work mode) | KNOWN · REQUEST | CI ACTIVE | DIO | mode Work allows work scope | request | ±1 | NEXT · INFORMATIONAL | — | ACTIVE |
| 13 | Colleague same in Focus | | | | Focus: DEFER personal; work scope per policy | | | HOLD | "Riyo kept this quiet because you asked it to during Focus." | ACTIVE |
| 14 | Manager "Need the deck before 3" | KNOWN · REQUEST (+ date) | CI ACTIVE | DIO | none | request, deadline soon | ±1 | NOW · LEVEL (dated) | "Asked for the deck before 3 PM." | ACTIVE |
| 15 | Manager same in Sleep | | | | Sleep: QUIET unless ALLOW_DURING_SLEEP | | | HOLD (morning) | — | ACTIVE |
| 16 | Customer (business chat, CANDIDATE identity) "Can you share the proposal?" | CANDIDATE · REQUEST | CI ACTIVE | DIO | ceiling (CANDIDATE = unknown for attention) | — | — | COUNT | — | ACTIVE |
| 17 | Customer with explicit ALLOW scope, same | KNOWN by rule · REQUEST | | | policy allows | request | — | NEXT | — | ACTIVE |
| 18 | Vendor "Invoice attached, due Friday" | BUSINESS · PAYMENT (request) | event instance | DIO, MIO | none | dated | — | NEXT · PAYMENT | "Invoice due Friday." | obligation (if parsed) |
| 19 | Unknown "Hi" | UNKNOWN · INFORMATIONAL | CI ACTIVE | DIO | ceiling | — | — | COUNT | — | ACTIVE |
| 20 | Unknown "URGENT CALL NOW" | UNKNOWN · REACH_OUT + urgency words | CI | DIO | ceiling caps at COUNT; no safety condition | — | — | COUNT | (detail) "…appears to be trying to reach you. Riyo kept it quiet." | ACTIVE |
| 21 | Unknown ×6 messages | UNKNOWN | CI PERSISTENT | DIO | ceiling | — | — | COUNT | — | PERSISTENT, no episode |
| 22 | Unknown "Your OTP is 4821" | UNKNOWN · SECURITY code | event | DIO | safety step 1 | — | excluded | PROTECTED | — | code 10 min |
| 23 | Unknown becomes known (contact saved) | KNOWN next signal | new signals only | | ceiling lifted going forward | | | per factors | — | — |
| 24 | Known becomes CANDIDATE (recognition off) | CANDIDATE | | | ceiling | | | COUNT | coverage: contacts off | — |
| 25 | Family group burst, no mention | GROUP · GROUP_DISCUSSION | group CI | DIO | none | low | — | COUNT (one object) | — | ACTIVE |
| 26 | Family group @exact name | GROUP · MENTION (KNOWN participant) | group CI + episode | DIO | none | mention | ±1 | NOW · MENTION | "Mentioned you in Family." | episode |
| 27 | Family group @name in Focus | | | | Focus DEFER | | | HOLD | — | episode pending |
| 28 | Work group @name in Work | | | | Work allows | | | NOW · MENTION | "Mentioned you in Project X." | episode |
| 29 | Group reply to the user's message | GROUP · QUESTION directed | group CI | DIO | none | directed | — | NEXT | — | ACTIVE |
| 30 | Two priority people inside a group burst | GROUP; policy scopes are sender-level | group CI | DIO | policy on senders does not apply to group chatter (scope) | — | — | COUNT unless mention | — | ACTIVE |
| 31 | Dad calls, missed | KNOWN · CALL(missed) | joins Dad's CI | DIO | policy NOW | — | — | NOW · MISSED_CALL | "Missed call from Dad." | open |
| 32 | Friend: message then missed call | REACH_OUT + CALL | one CI | DIO | none | persistence (ask + call) | ±1 | NOW · PERSISTENT_REACH_OUT | "…1 message · 1 missed call" | open |
| 33 | Friend: missed call then "Call me" | CALL + REACH_OUT | one CI | DIO | none | same | ±1 | UPDATE of 32's object | updated | open |
| 34 | Bank "Payment due tomorrow" | BUSINESS · PAYMENT due | obligation | DIO, MIO | none | dated T-1 | — | NEXT → NOW at T-1 per OD-1 · PAYMENT_DUE | "Card payment due tomorrow." | lifecycle |
| 35 | Same bill from a second app | obligation UNSURE | PD-4 | DIO, MIO | — | — | — | COUNT + "Same bill?" once | provenance "you said…" | grouped on YES |
| 36 | Service "Renew by 10 Oct" | BUSINESS · RENEWAL | obligation candidate | DIO, MIO | none | dated | — | NEXT · RENEWAL | "Renewal due 10 Oct." | lifecycle |
| 37 | Promo "Big renewal sale" | BUSINESS · INFORMATIONAL (promo guard) | — | DIO | none | noise | — | NOT_SURFACE | — | — |
| 38 | Courier "Out for delivery" | BUSINESS · DELIVERY | event thread stage | DIO | none | stage | — | NEXT (UPDATE in place) · DELIVERY_UPDATE | "Out for delivery." | stage |
| 39 | Courier "Delivered" | DELIVERY completion | stage | DIO | none | — | — | NEXT → CLOSE | "Delivered." | closed |
| 40 | Bank "Suspicious transaction" | SECURITY | event | DIO, MIO possible | safety step 1 | — | excluded | PROTECTED | "Possible security or payment problem." | floor |
| 41 | Bank OTP | SECURITY code | event | DIO | safety | excluded | excluded | PROTECTED (phone) | — | 10 min |
| 42 | Expected lunch 13:00; 12:45 "See you at 1" | KNOWN · INFORMATIONAL linked to event | CI | DIO, LIO | none | expected_event_soon | — | NOW · LEVEL (upcoming) | "Lunch is starting soon." | event DUE |
| 43 | Event passed, booking evidence | — | — | LIO | — | — | — | no interruption; candidate Moment | — | HAPPENED_CANDIDATE |
| 44 | Event passed, no positive evidence | — | — | LIO | question budget | — | — | one question (MEDIUM) or none (UNKNOWN) | "Did you end up having lunch with Rahul?" | retained |
| 45 | Row 3 in Focus | | | | Focus DEFER personal | | | HOLD | Focus reason | ACTIVE |
| 46 | Row 3 in Sleep | | | | Sleep QUIET | | | HOLD (morning) | — | ACTIVE |
| 47 | Row 1 in Sleep | | | | policy beats Sleep | | | NOW | policy reason | open |
| 48 | Row 12 on Weekend | | | | Weekend: work scope DEFER if policy says so, else Normal | | | NEXT/HOLD | — | ACTIVE |
| 49 | User sets MUTE on a sender | policy MUTE | — | — | policy | — | reset learned state | NOT_SURFACE | Learned entry | — |
| 50 | User marks an attention "Not useful" | feedback | episode | — | — | — | −1 step for sender × intent | no change to the CI | Learned entry "…because you marked these Not useful" | episode continues |
| 51 | User replies (disposition) | — | CI RESPONDED | — | — | — | +outcome once | attention resolved | — | RESPONDED |
| 52 | User opens, no reply | — | OPENED | — | — | — | weak | unchanged | — | ATTENTION |
| 53 | User dismisses the Riyo notification | — | attention DISMISSED | — | — | — | weak, revised if later reply | no re-alert this episode | — | CI unchanged |
| 54 | Riyo restarts mid-episode | — | stored | — | — | — | — | catch-up, no duplicate | — | unchanged |
| 55 | Duplicate reposted notification | dedupe | no change | — | — | — | — | — | — | — |
| 56 | Same name on two apps "Call me" twice | two KNOWN senders · REACH_OUT | two CIs | DIO | none | each | — | two objects unless grouped (OD-6a) | — | two |
| 57 | "Call me" 10 h old, nothing since | — | CI stale (REACH_OUT decays) | — | — | decayed | — | NEXT/COUNT | — | EXPIRED at 48 h |
| 58 | Unresolved request 2 days old, no reply | — | CI EXPIRED | — | — | — | — | NOT_SURFACE (History keeps it) | — | EXPIRED |
| 59 | Counterpart "Done" after the user's ask | COMPLETION | CI RESOLVED | — | — | — | — | COUNT | — | RESOLVED |
| 60 | Dad vs Rahul, one slot | — | two CIs | — | policy on Dad (comparator 2) | — | — | Dad first | policy reason | both open |
| 61 | OTP vs Dad | — | — | — | safety (comparator 1) | — | — | OTP PROTECTED; Dad NOW | — | — |
| 62 | 100 group messages vs one direct question | group CI vs direct CI | — | — | none | intent (comparator 7) | — | direct first; group COUNT | — | — |
| 63 | Calibration lower vs policy NOW | — | — | — | policy | — | bounded | NOW | policy reason | — |
| 64 | Calibration raise vs unknown ceiling | — | — | — | ceiling | — | bounded | COUNT | — | — |
| 65 | User's own inline reply re-posted as a MessagingStyle message (Person = the user) | not a signal (AD-15) | CI unchanged; the reply is a disposition only | DIO | none | — | — | no row, no action, no sender row | — | RESPONDED (via disposition) |

## 28. Implementation gate (item N) and test invariants

| Gate item | Status (2026-10-09 01:30) |
|---|---|
| 1 Canonical architecture review | DONE in this version (§0 runtime order, §26) |
| 2 AD-1…AD-14 disposition | DONE (§25); 6 lockable now, 4 need contract clarification, 3 need DIO validation, 3 parameter values |
| 3 DIO feasibility review | **DONE** (`Riyo/docs/ADM_DIO_FEASIBILITY_2026-10-09.md`): CI key exists (ThreadResolver app + conversation); intents DETECTED today: REQUEST, REACH_OUT, MENTION, GROUP_DISCUSSION, CALL, SECURITY, DELIVERY, RENEWAL (promo-confounded), app PAYMENT/APPOINTMENT; WEAK: QUESTION, CANCELLATION, RESCHEDULE, chat PAYMENT/APPOINTMENT; NONE: FOLLOW_UP, INVITATION, COMMITMENT, chat COMPLETION (context-dependent ⇒ read-time derivations over the thread, never scoring-time codes, which settles ND-2 in practice); three disagreements accepted (§4, §6, §7); §2–§8 need no storage |
| 4 Phase 2 migration map | **DONE** (`Riyo/docs/ADM_ENGINE_MAP_PHASE2_2026-10-09.md`): today ordinary factors DO override constraints (urgent +15 → CRITICAL → planner NOW for an unknown sender; relevance.low demotes NOW on Home while the relay alerts; flood guard bypassed at NotificationRepository.kt:462); safety and policy are partly points (+40 security, floor 65, PRIORITIZE ≥ 65, QUIET ≤ 30, MUTE → NOISE); policy sits before the ceiling and before mode in the relay (priority alerts in Sleep while the planner defers); seven shade-vs-Home contradictions listed; **no escalation beyond a heads-up exists (AD-1 confirmed)**; LearnedBehavior ±15 inside the sum can cross a band; explicit feedback never decays; Forget person does not reset relevance; comparator lacks continuity/intent/expected-event/mode/persistence/id tie-break and Home re-sorts by numeric score; RESPONDED/CANCELLED(chat)/WAITING/FOLLOW_UP unobservable; migration risks M-c (Pull dashboard, PM-10, Sleep priority, OD-1 T-0 NOW), M-d (tags, post-before-cancel), M-g (level shifts for every app incl. bills) |
| 5 Phase 3 contract dependencies | **DONE** (`docs/phase3/ADM_SPEC_REVIEW_2026-10-09.md`): 6 conflicts (R1 floor list, R2 NOW≠REACH, R3 CANDIDATE, R4 parsed reply, R5 absence of reaction, R6 PROTECTED semantics) and 9 ambiguities — **all folded into v0.4**; AD classification: owner AD-1/2/3/4/5/6/7/8/10/13, engineering AD-9, mixed AD-11, owner-light AD-12, governance AD-14; numbering: ADM = MC v2.2 #48, intelligence-first = #49, both after v2.1 #47. Plus the six INT-P3-2 sign-off drafts |
| 6 Full acceptance scenario matrix | **FINAL v1 (§27, 65 rows; row 65 added 2026-10-09 for AD-15, M-a C-17)** against the approved AD-1…AD-16; rows citing expected events (42–44) are contract-only until DP-8 (X-13, OD-F5) |
| 7 Test invariants | **FINAL v1 (below)**; generated per actor class × mode × channel from the same primitives |
| 8 Device validation requirements | **FINAL v1**: owner phone under the single-driver slot, verified taps with foreground check, no hardware BACK; re-run DIO Cases 1–7 plus matrix rows 1, 2, 19–23, 26, 31–34, 40–41, 47, 49–50, 53, 57, 60–62 on the merged build; OD-9 (remove the app-scope Prioritize rule for a test window) for the true non-priority path; before/after readings recorded in Android docs |
| 9 Migration/rollback plan | **FINAL v1**: order M-a (name stages, close vocabularies; docs) → DIO V1 landing decision (after Cases 3–7) → M-e (P1/P2/P3; P2 first so any rollback is safe) → M-b → M-c (+AD-16) → M-d (B29) → M-g → M-h → M-f → M-i (expected events, after X-13/OD-F5); each step one branch from main with its scenario-family tests and a device re-validation; rollback = revert that branch (no schema changes anywhere, so no data migration to undo); versions bump per step at the owner's rule (next 0.52.0 / 88) |

Test invariants (one test each, generated across actor classes, modes, channels): no sender-specific rule anywhere
(assert by construction: the only sender inputs are identity state and policy scope) · no PHONE action · UNKNOWN never
exceeds COUNT without a safety condition · safety never calibrated, never moded · policy beats learning and mode ·
constraints never appear as points · one object per CI; a second signal UPDATEs · persistence from volume gives state
not attention · comparator deterministic (same inputs, same order) · reasons equal the codes that fired · no score on
any user surface · opened ≠ responded; dismissed ≠ resolved · silence never evidence · user text never parsed.

**Engineering findings that must be fixed before any migration step is validated (from ADM-A):** the unknown ceiling
must exist in the planner, not only the relay; policy must not alert in Sleep unless its semantics say so (AD-3);
the flood-guarded plan must feed the relay (AD-16); Home must not re-sort by score (AD-16); LearnedBehavior must leave
the sum (M-g); explicit feedback must decay or be reversible (M-g); Forget person must reset relevance (M-g).

**Governance amendments this spec needs before it is in force (Phase 3 ADM-P3):** MC v2.2 #48 (delivery vocabulary
sentence of #47; ATTENTION_POLICY §4; relay §2/§3), V4 Decision 3 amendment for calibration signals and bounds, V4
rules / relay §8 for the new ALLOW_DURING_* actions and the PRIORITIZE split, DD-1 amendment for AD-7a (keeping "never
(d)"), Freeze §18/§20 + M6 extension for attention wording, DIO thread doc for AD-5/AD-6 parameters; decision-trace
retention to be stated.

**Contradictions found in this pass:** (1) PHONE has two meanings in the owner's briefs (AD-1 resolves); (2) DD-1's
plain-message persistence would alert on volume alone (AD-7a clarification); (3) PM-10's single Prioritize rule
conflates ALWAYS_REACHABLE and ALWAYS_SURFACE (AD-3 needs the policy-model contract); (4) the "Not useful" chip is a
dismissal today (AD-10); (5) Freeze §18/§20 are Mirror-scoped while the explainability contract extends them (AD-13).
No contradiction was found between the spec and DIO V1's DD-1…DD-4 beyond item (2), nor with PD-4/OD-1.
