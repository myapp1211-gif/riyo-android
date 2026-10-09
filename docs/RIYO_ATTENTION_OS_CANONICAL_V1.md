# Riyo Attention OS: canonical architecture V1.1 (DOCUMENTATION ONLY, 2026-10-09; Master + Phase 3 review fixes folded)

**Status: DRAFT architecture for review.** Documentation only. No code, schema, runtime, DIO, `dio-v1` or domain
change. M-e is **CLOSED**; the M-a gate state is unchanged.

**Author:** Phase 2 Engineering.

**Rule of this document:** the Attention OS is **the product-level description of the model that is already signed**.
It is not a second architecture. Every concept below is either:
- **mapped** onto a signed concept;
- marked **NEW (proposal)**, with the decision it needs; or
- recorded as a **conflict** (§23).

No signed text is overridden.

**Authorities (cited as):**

| Cited as | Source |
|---|---|
| **#48** | the Attention Decision Model, `riyo-ios/docs/master/RIYO_ATTENTION_DECISION_MODEL_CANONICAL_SPEC_DRAFT.md` v0.5, MC v2.2 #48 (cited by §; AD-1…AD-16 in §25) |
| **#49** | `riyo-ios/docs/phase3/DRAFT_MC_AMENDMENT_V2_2_49_INTELLIGENCE_FIRST.md` (OWNER-SIGNOFF-49) |
| **PMC** | the policy-model contract `riyo-ios/docs/phase3/DRAFT_POLICY_MODEL_CONTRACT_OUTLINE.md` (OWNER-SIGNOFF-POLICY) |
| **X-13** | ledger OWNER-SIGNOFF-X13 |
| **V4 D2 / D3** | Contract V4 Decisions 2 and 3 (D3 as amended, OWNER-SIGNOFF-V4D3) |
| **Freeze** | `riyo-ios/contracts/PHASE2_ENGINEERING_FREEZE_V1.0.md` (§9 provenance) |
| **NMF** | `riyo-ios/docs/master/NMF_MODEL_DRAFT.md` (only where #48 points to it; AD-14 supersession applies) |
| **M-a** | `docs/ADM_MIGRATION_M-A_STAGE_MAP.md` (revision 3) |
| **OWNER-M-A-RES** | ledger row of that name |

---

## 1. Executive definition

The **Riyo Attention OS** is the orchestration layer that turns permitted signals into **situations** the user can
understand. For each situation it decides **one attention action** (#48 §13, AD-1) through the **single guarded plan**
(AD-16). Home and the shade present that one decision.

It owns no domain fact (§19). It adds:
- no source, permission, engine, score or state machine (#49: "This item adds no source, permission, engine or
  inference");
- no second planner (AD-16).

In #48's own words, the one question is: *"Given everything Riyo currently knows, how justified is interrupting the user
right now?"* (#48 §0).¹ The Attention OS answers it per situation, and re-answers it **only when something meaningful
changes** (§9).

¹ This is a quotation in an internal document. The stem *interrupt-* stays banned on user surfaces (#48 §17, M6 as
extended by AD-13) and must not propagate into product copy.

## 2. Product philosophy

1. **Situations, not notifications.**
   - The unit the user meets is one evolving object per situation (#48 §18: "one evolving object per CI").
   - A notification is evidence, never the product.
2. **Meaningful change, not elapsed time.**
   - Attention is re-evaluated on every situation change (#48 §13).
   - It re-surfaces only on a meaningful change (§9).
   - Time can only *lower* attention (expiry, staleness, decay), except where the user set the time (a reminder) or a
     dated obligation enters its window (OD-1).
3. **The decision and the reason are the product; any score is machinery** (#48 header).
   - No universal number.
   - Ordering is the AD-12 pairwise comparator.
4. **Constraints before factors** (#48 §12):
   - safety → explicit policy → unknown ceiling → privacy / permission → mode exceptions;
   - learning never weakens policy (AD-8).
5. **Intelligence first, honest uncertainty** (#49):
   - interpret what may lawfully be observed;
   - ask only when material, once, never on Home or the lock screen, within the owner-set daily question budget (DP-14);
   - UNKNOWN is acceptable;
   - silence is never evidence;
   - the user's own text is never analysed.
6. **Domains own facts; the Attention OS owns attention** (#48 §9; §19).

## 3. The five-layer model (mapped onto the #48 runtime order)

| Layer | Question | #48 stages it covers (§0) | Canonical output | Owner |
|---|---|---|---|---|
| **L1 Event understanding** | What happened? | SIGNAL → OBSERVATION | an observation: kind (`EventType`), actor kind, directed-to-user, contains request / invitation / mention / code / amount / date, urgency words (counted, never trusted alone), channel, redaction (#48 §2) | DIO (communication), source domains |
| **L2 Meaning / situation** | What does this mean? | IDENTITY → INTENT → COMMUNICATION INSTANCE (match or create) → LIFECYCLE → DOMAIN ROUTING | a **situation** = a Communication Instance (CI; #48 §6) or a lifecycle-event / obligation instance, with identity state (#48 §4), intents (18 primitives, AD-4), lifecycle state (#48 §7), persistence (#48 §8) | DIO (CI, intents); Core (identity, lifecycle); MIO (obligations, PD-4); LIO (expected events, later) |
| **L3 Significance** | How meaningful is it? | CANDIDATE GENERATION → ORDINARY EVALUATION → CALIBRATION → CONFLICT RESOLUTION → TIE-BREAKING | no number. Significance is the situation's position under the **AD-12 comparator** (§16 of #48), plus the internal level band (AD-9), which is never shown | Core |
| **L4 Attention need** | Does the user need attention now? | HARD CONSTRAINTS → ONE ATTENTION ACTION | **one AD-1 action**: NOT_SURFACE · COUNT · HOLD · NEXT · NOW · PROTECTED | Core (one guarded plan, AD-16) |
| **L5 Presentation** | How does Riyo communicate it? | REASONING → PRESENTATION | one Explainer rendering the reason codes that fired (AD-13); Home zones NOW / NEXT; shade REACH / COUNT where the relay is on; type line per attention type | Core |

**Importance ≠ immediate attention.** L3 orders situations; L4 decides the action. A highly significant situation can
still be NEXT (important, can wait) or HOLD (a mode holds it). A modest one can be NOW (a policy fixes it). The mapping
of the brief's examples is in §4.3. No second vocabulary is created.

## 4. Canonical vocabulary

### 4.1 Terms used by this document, and their signed equivalents

#48 §1 is a closed vocabulary. The product words below are **aliases**, proposed for product writing only. Adopting
them as canonical terms needs owner approval (§25, OD-A1).

| Attention OS word | Signed equivalent | Source |
|---|---|---|
| Signal | Signal | #48 §1, §3 |
| Observation | Observation | #48 §2 |
| Evidence | provenance-carrying facts from observations (OBSERVED / INFERRED / CONFIRMED) | Freeze §9; X-13 (4) |
| Situation | Communication Instance (human communication), or event / obligation instance (lifecycle events, PD-4 obligations); with its attention episode | #48 §6; NMF §2–§3 |
| Situation type | attention type (12, NMF §5 via #48 §13 / §18), plus intent sequence (AD-4) | #48 §13, §18 |
| Significance | comparator position (AD-12) + internal level (AD-9) | #48 §11, §16 |
| Attention need | the attention action (AD-1) | #48 §13 |
| Attention Object | the situation as carried from the decision to presentation (§7) | #48 §18 |
| Re-push | re-evaluation on a meaningful change that raises the action or re-presents (UPDATE / CREATE per Decision 4) | #48 §13; NMF §7 |
| Escalate / de-escalate | the action rises / falls on re-evaluation | #48 §13 ("re-evaluated on every CI change") |

### 4.2 Closed vocabularies used unchanged

Detail and code mapping: M-a Part 2.

- **Attention actions** (AD-1): NOT_SURFACE · COUNT · HOLD · NEXT · NOW · PROTECTED. There is **no PHONE**.
- **Identity states** (#48 §4): UNKNOWN · KNOWN · CONFIRMED · CONFLICT. CANDIDATE is not a runtime state.
- **Policy semantics** (PMC §3): ALWAYS_REACHABLE · ALWAYS_SURFACE · ALLOW_DURING_FOCUS · ALLOW_DURING_SLEEP · QUIET
  (as clarified by OWNER-M-A-RES 5) · MUTE (as clarified by item 2) · EXCLUDE (Pull mode; item 1) · ALLOW_CATEGORY.
  Scopes: sender / conversation / app / category / mode.
- **Intent primitives** (AD-4, 18): INFORMATIONAL · QUESTION · REQUEST · REACH_OUT · FOLLOW_UP · INVITATION · COMMITMENT
  · CANCELLATION · RESCHEDULE · COMPLETION · MENTION · GROUP_DISCUSSION · CALL · PAYMENT · SECURITY · DELIVERY · RENEWAL
  · APPOINTMENT / REMINDER.
- **CI lifecycle** (#48 §7, AD-6): NEW · ACTIVE · PERSISTENT · ATTENTION · RESPONDED · RESOLVED · CANCELLED · EXPIRED ·
  REOPENED (WAITING derived).
- **Episode verbs** (NMF §7 *draft* vocabulary, **not signed**; only UPDATE, with the structural dedupe, is in #48
  §13; these are aliases pending OD-A1, C-19 / C-26): CREATE · UPDATE · SUPERSEDE · MERGE · BUNDLE / COUNT · HOLD ·
  CLOSE · REOPEN. MERGE: PD-4 SAME groups automatically on cross-verified fields (PD-4); AutoPay alerts that differ only
  by institution or payee wording are UNSURE and asked once (OWNER-PD4-AUTOPAY); otherwise MERGE only by user
  confirmation.
- **Candidate lifecycle** (X-13 (7); OWNER-M-A-RES 6): CANDIDATE → question → CONFIRMED / REJECTED / IGNORED → EXPIRED.
  **No SILENT.**
- **Provenance** (Freeze §9): OBSERVED · INFERRED (confidence cap MEDIUM) · CONFIRMED + source_kind.
- **Confidence** (DP-9): HIGH · MEDIUM · LOW · UNKNOWN. Detectability DETECTED / WEAK / NONE is a separate scale
  (C-8 disposition).
- **Reason codes** (#48 §17): human_reach_out, persistent_contact, known_person, unresolved, policy_always_reach,
  mode_focus_hold, unknown_ceiling, safety_floor, expected_event_soon, calibration_lowered (+ calibration_raised =
  LEARNED_UP, C-12).

### 4.3 The brief's attention-need examples, mapped (no new vocabulary)

| Brief example | AD-1 action |
|---|---|
| important but can wait | NEXT |
| relevant at next interaction | NEXT |
| requires NOW | NOW (Home NOW; REACH only where the relay is on, #48 §13) |
| requires interruption | NOW + REACH (delivery). "Interruption" is not a separate action. The stem *interrupt-* is banned on user surfaces (#48 §17, M6) |
| should remain held | HOLD |
| should never surface | NOT_SURFACE |
| phone-level alert | **no such action** (AD-1: "no PHONE action exists in V1") |
| digest | summary (existing COUNT presentation; OWNER-OD-A8). "Digest" is not adopted; new attention wording never uses the stem *calm-* (M6 + AD-13); see C-10 |

## 5. Observation → evidence model

```
Raw signal (RawNotification; dedupe)                  [DIO / listener]
  ↓  source-specific correction (e.g. P6 pseudo-label)  [listener, evidence-only]
Observation (#48 §2)                                  [DIO]
  ↓
Evidence (provenance OBSERVED / INFERRED / CONFIRMED)  [owning domain]
  ↓
Situation (CI / event / obligation instance)           [Core + owning domain]
```

**Rules (all from signed texts):**
1. **Source domains own their evidence** (X-13 (2); #48 §9 "No domain copies another's fact"). Lio owns the candidate
   record and lifecycle; each source domain owns its evidence.
2. **No new evidence source, no new permission** (#49; MC #44; D1 no location).
3. **Guesses are INFERRED**, with confidence capped at MEDIUM. Confirmed means CONFIRMED + `source_kind` through the
   approved confirmation path (X-13 (4)).
4. **Candidates and guesses never become evidence.** Only confirmed Moments are (LIFE_MOMENT; X-13 (8)).
5. **The user's own text is never evidence.** That includes inline replies (AD-15; #49 text boundary). Agreement is
   read only from the other party's messages.
6. **Silence or absence is never evidence** (#49; V4 Invariant 2).

**How evidence acts on a situation:**

| Effect | Meaning | Mechanism |
|---|---|---|
| Strengthen | adds support for the situation's current interpretation: a further ask in the same CI; a missed call after a message (AD-7a); a second app's alert agreeing on cross-verified fields (PD-4 SAME) | persistence rises (#48 §8); UPDATE; PD-4 grouping |
| Weaken | the situation loses relevance: no new evidence while the clock runs (decay per intent class, #48 §11, an ordinary-evaluation effect applied to the attention position; the CI's lifecycle state changes only by signals, user actions and expiry, #48 §7); the user engaged (RESPONDED) | lower attention position; expiry; RESPONDED resets persistence (#48 §8) |
| Confirm | the user answers ("Same bill", a candidate YES), or an authoritative source state arrives (a verified event stage) | CONFIRMED provenance; conflict type G ordering (user > explicit source > inference) |
| Contradict | evidence disagrees: a cancellation intent vs an agreed event; a contact match vs a rule on the same sender | conflict resolution (#48 §15, types A–M): the latest *verified* state wins on valid transitions; "maybe not" does not overwrite a confirmed cancellation (E); CONFLICT identity → Diagnostics (C); never auto-merge |

## 6. Situation model

A **situation** is the canonical object the user experiences. It is **not new storage**. It is a view over:

| Situation family | Signed carrier | Identity key |
|---|---|---|
| Human communication | CI (#48 §6) with its attention episode(s) (`Instances`) | actor + channel (app, direct / group) + conversation (`ThreadResolver.threadId`, ND-6) |
| Lifecycle event (delivery, ride, travel, appointment change) | event instance (`EventThreads`) | the event key |
| Obligation (bill, card, EMI, AutoPay, renewal) | the obligation (`Obligations.Index`; PD-4 / OD-1) | cross-verified fields; user-confirmed merge |
| Security / code | single-signal event (never merged or updated across messages, NMF §7) | the signal |
| Expected event | **NEW, not implemented** (M-i, last). X-13 is decided (OWNER-SIGNOFF-X13; P3-D73) and the Lio candidate-source contract is approved (OWNER-SIGNOFF-LIO-CSC; P3-D74). Expected events from DIO threads still need a gate and the contract's §6 Data Source Card conditions: bridge `BRIDGE:DIO->LIO:CANDIDATE` default OFF; the other party's messages only | per the approved Lio candidate-source contract |

**Scenarios are compositions, not types.** A scenario is a situation family + its intent sequence + identity state +
policy scope + mode + lifecycle state. "Dad calls twice during Sleep after asking 'call me'" is:
- a human-communication CI;
- intents REACH_OUT, CALL, CALL;
- identity KNOWN;
- policy ALWAYS_REACHABLE;
- mode Sleep;
- state PERSISTENT.

No scenario-specific event type is created (#48 §5 final set of 18; NMF §5 12 types).

## 7. The Attention Object

The Attention Object is **the situation as the decision hands it to presentation** (#48 §18 "attention type carried
from the decision; one evolving object per CI"). The table below is **a reading of #48 §6 / §18 (proposal, OD-A1)**,
not a new runtime contract. It sets the meaning of each field beside one way an implementation could hold it. It is
derived, not stored.
- **DecisionTrace** is derived at read time, never stored (AD-11 / OWNER-SIGNOFF-DT).
- The CI itself has no table: `CommunicationThread` is derived (DIO V1); no schema change.

| Field | Reading of #48 §6 / §18 (proposal, OD-A1) | Implementation detail |
|---|---|---|
| Identity | the situation key (§6 table) and identity state of the actor (#48 §4) | `ThreadResolver.threadId`, `instanceId`, obligation root |
| Situation type | the primary attention type (NMF §5 precedence) + the CI's intent sequence (AD-4) | derived at plan time (M-b) |
| Participants | the actor (sender / conversation) at its identity state. A CONFIRMED sender↔Person link allows display in that Person's own records only (#48 §4, DP-7); it has no attention effect beyond KNOWN | sender label, conversation name |
| Evidence references | ordered references to source observations, by provenance; no copied content | row ids |
| Lifecycle | CI state (#48 §7), and the episode state (open / superseded / closed) | `AttentionState`, `InstanceEnd`, `Transition` |
| Current significance | comparator position in the current plan (no number); internal level band (AD-9, never shown) | plan order; `PriorityLevel` |
| Attention state | the current AD-1 action from the guarded plan | plan bucket + relay decision (one source, AD-16) |
| Created time | first signal of the episode | `postedAt` of the first member |
| Last meaningful update | time of the last change that §9 counts as meaningful | latest member that caused UPDATE / CREATE |
| Presentation state | where it is shown: Home zone (NOW / NEXT), shade (REACH / COUNT where the relay is on), with the type line | `FlowZone`, relay tags |
| Provenance | per evidence reference (Freeze §9) | evidence layer / row codes |
| Relationship to source observations | many observations → one situation; an observation belongs to at most one situation per family | `instanceId`, event key, obligation group |
| Merge identity | the key under which evidence may join (§12): same CI key; PD-4 SAME on cross-verified fields (automatic) or UNSURE → ask once; any other cross-app merge only by user confirmation | `pairKey` (PD-4), CI key |
| Reopen identity | the same key, inside the reopen window = the AD-5 continuation window (AD-6) | CI key + window |

The earlier TypeScript proposal's numeric fields (score, weight, escalation level counters, cooldown timers) are
**excluded from the contract**. Ordering is the comparator; timers are classified in §10–§11.

## 8. Lifecycle

Three different lifecycles exist. **They are not collapsed** even where words look alike.

| Lifecycle | States | Scope | Source |
|---|---|---|---|
| A. Communication Instance | NEW → ACTIVE → PERSISTENT → ATTENTION → RESPONDED → RESOLVED; CANCELLED; EXPIRED; REOPENED (= ACTIVE with history); WAITING (derived) | one human situation | #48 §7, AD-6 |
| B. Attention episode (verbs) | CREATE · UPDATE · SUPERSEDE · MERGE · BUNDLE / COUNT · HOLD · CLOSE · REOPEN (NMF §7 draft; only UPDATE is signed in #48 §13; aliases pending OD-A1) | the attention state inside a situation; a CI can open, update, close and reopen several episodes | #48 §6, §13; NMF §7 (draft) |
| C. Lio candidate | CANDIDATE → question → CONFIRMED / REJECTED / IGNORED → EXPIRED (no SILENT) | a possible life moment, Lio-only | X-13 (7); OWNER-M-A-RES 6 |

**The brief's verbs, mapped:**

| Brief verb | Maps to |
|---|---|
| CREATE | B CREATE |
| UPDATE | B UPDATE |
| MERGE | B MERGE: PD-4 SAME automatic on cross-verified fields; AutoPay UNSURE asked once; otherwise user-confirmed only |
| HOLD | B HOLD / action HOLD |
| DISMISS | the user's Not important → A RESOLVED, B CLOSE. Dismissing *Riyo's notification* is a disposition and never resolves the CI (#48 §7, conflict type M) |
| CLOSE | B CLOSE |
| REOPEN | A REOPENED / B REOPEN |
| ESCALATE / DEESCALATE | **not lifecycle states.** They are the *action* changing on re-evaluation (#48 §13) |

**The brief's product lifecycle, reconciled:**
- NEW, ACTIVE and PERSISTENT are A's states, the same words with the same meaning.
- **ESCALATED** is not a state. It is "the action rose": the decision is re-evaluated (#48 §13). An ATTENTION state
  exists for "attention required".
- **SATURATED** is not a signed state. It is proposed (§9.4) as a *decision rule*, not a state. Owner decision OD-A3.
- **RESOLVED / CLOSED:** A RESOLVED, B CLOSE.

## 9. Re-push model

**Principle:** Riyo re-surfaces a situation **only when something meaningful changes**. Elapsed time alone is never a
reason to raise attention or re-present. This restates #48 §13 ("re-evaluated on every CI change") and Decision 4's
meaningful transitions; it introduces no new rule.

### 9.1 Allowed triggers, each tied to an existing rule

| Trigger | Existing rule |
|---|---|
| State change | Decision 4 (a) time-critical stage; (b) failed / cancelled / reversed |
| Evidence change | a new signal in the CI (UPDATE); a new distinct ask (Decision 4 (d)); a mention (DD-2) |
| Lifecycle change | CI state transition (#48 §7); reopen inside the window (AD-6) |
| Risk change | the safety floor newly applies (Decision 4 (c), the SAFETY_FLOOR transition) |
| Context change | mode ends / changes; a policy is added (re-evaluation under #48 §12). The situation is re-presented **in Riyo** (NOW / NEXT); no REACH for an item older than the 15-minute stale rule (relay §2) |
| Meaningful persistence change | PERSISTENT reached (DD-1 / DD-1a / AD-7a; category (f)) |
| Deadline / event proximity change | OD-1 window entry (T-3…T-1 → NEXT, T-0 / overdue → NOW); expected-event proximity (M-i, later) |
| User-set time | a reminder the user set becomes due (the user's explicit instruction; not elapsed time) |

**Prohibited:** time passing alone; repeating a reminder the user didn't set; "it's been a while"; volume alone
granting NOW (AD-7a: persistence from volume gives *state*, attention COUNT unless an ask is present or a policy
applies).

### 9.2 The required examples

| Example | Outcome | Rule |
|---|---|---|
| Rahul: "Call me". User ignores. No new evidence | **No re-push.** The situation keeps its action until expiry; decay lowers it (REACH_OUT fades in hours, #48 §11); never re-alerted | §9.1 (no trigger); #48 §27 row 57 |
| "Call me" → "Please call" → "Are you there?" | **UPDATE the same situation.** A repeated or reworded reach-out updates in place (DD-2: "repeated or reworded reach-outs in the same instance stay IN_PLACE"); ≥2 ask-family rows within W may make it PERSISTENT (AD-7a) | §9.1; DD-2; AD-7a |
| Message → missed call | **Same situation, higher attention need** (ask + missed call = PERSISTENT route, AD-7a; E3 joins the call to the sender's CI *in the same app*) | #48 §27 rows 32–33. Cross-app: §12 |

### 9.3 Presentation of a re-push

- An UPDATE inside the 5-min chat gap is silent: the same notification is refreshed.
- After the gap, a meaningful change re-alerts **as the same notification** (#48 §13; B29, M-a stage 7).
- A re-push never creates a duplicate object.

### 9.4 Saturation (proposal; OD-A3)

A situation must not escalate indefinitely. Proposed rule:
- Once the situation's action has reached the highest action its constraints allow (e.g. NOW + REACH for ALWAYS_REACHABLE;
  ≤ COUNT for UNKNOWN), further signals **UPDATE** without re-alerting...
- ...until a *different kind* of meaningful change occurs (§9.1: new state, new risk, lifecycle change, context change).

**This is not only existing behaviour.** Adopting it would **amend signed behaviour**:
- **#48 §13:** today an existing attention state is UPDATED silently inside the 5-minute gap and **re-alerted as the
  same notification after it**;
- **V4 Decision 4 (d) / DD-2:** today a new distinct ask after the gap starts a new episode, which may alert once.

The hourly alert budget (12) is **not** a ceiling for ALWAYS_REACHABLE, which alerts past the hourly budget (PMC §7;
PM-10 as amended).

Adoption therefore needs a Phase 3 amendment text and the owner's signature. It stays **OD-A3**. No count constant is
introduced either way.

**Not adopted; see OWNER-OD-A3** (deferred until after M-d device validation).

## 10. Threshold classification

| Threshold (source) | Class | Reconciliation |
|---|---|---|
| Persistence N = 3 distinct messages within W = 15 min (DD-1) | **scenario parameter, owner-set (signed value)** | DD-1, DD-1a; changes only by the owner |
| ≥2 ask-family rows within W, or 1 ask + 1 missed call → PERSISTENT (AD-7a) | **canonical rule; owner parameter for the threshold** | AD-7 / AD-7a; the threshold value is "P" in #48 §25 |
| CI continuation 6 h direct / same local day for groups (AD-5) | **scenario parameter (owner value)** | AD-5 |
| CI expiry 48 h of inactivity; reopen window = continuation window (AD-6) | **scenario parameter (owner value)** | AD-6 |
| Calibration: at most one step; never across a constraint (AD-8) | **canonical invariant** | AD-8, #48 §14 |
| Calibration: sender × intent after ≥5 episodes; daily cap 2 steps per dimension; decay sender 2 % / group & channel 5 % monthly | **calibration parameters** | AD-8 |
| NOW limit 3 | **implementation (engineering) parameter** | AD-12 ("NOW limit stays an engineering parameter (3)") |
| Daily question cap 1 | **owner number** | X-13 (7); #49 / DP-14 |
| OTP window 10 min; repost dedupe 6 h; 12 alerts per hour | **owner parameters (G5 / ND-10) / implementation today** | NMF §4; unchanged until ruled |
| "Plan change ≤ 12 h → NOW" (current code: `AttentionPlanner.bucket`, `ModePolicy.isTimeSensitive`) | **uncited implementation parameter pending the M-a audit; not approved** (not a product rule or owner parameter) | OWNER-OD-A4; M-a §3.1 audit row |

None of these is shown to the user, and none is a user setting except through a policy (§16).

## 11. Cooldown classification

| Cooldown | Class | Reconciliation |
|---|---|---|
| 5-min chat gap (no second alert for the same chat; UPDATE silently inside it) | **owner-set (PM-10 / 1-B: "a further message within 5 minutes updates that alert silently"); owner parameter (G5)** | `CHAT_ALERT_GAP_MS`; PM-10 / 1-B; #48 §13; B29 |
| 15-min stale rule (nothing older than 15 min alerts) | **owner parameter (G5), existing** | `STALE_ALERT_MS`; NMF §7 ("stale = 15-min rule → COUNT") |
| 12 alerts per hour budget | **owner parameter (G5), existing** | `ALERTS_PER_HOUR` |
| Once per attention episode | **canonical invariant** (V4 Decision 1 + 4) | `alreadyRelayed` |

## 12. Merge and reopen

**When evidence may join one situation:**
1. **Same app, same actor and conversation (CI key):** joins by the matching rule (#48 §6, AD-5 window, intent-family
   continuation bounded by the 48 h expiry).
2. **Same app, call ↔ chat:** a call notification whose title names the sender joins that sender's CI in **the same
   app** (E3; DIO V1). A Person never holds a sender identifier (#40).
3. **Same real-world obligation across apps:** PD-4 SAME groups automatically on cross-verified fields. AutoPay alerts
   that differ only by institution or payee wording are UNSURE (OWNER-PD4-AUTOPAY). UNSURE → ask once → user MERGE
   (conflict type K).
4. **Same person across different apps** (WhatsApp "Call me" + dialer missed call + Signal "Hey"): **not merged
   automatically.**
   - Identity is per sender per app and is "never merged across apps without a user action (OD-6a later)" (#48 §4).
   - Outside PD-4, MERGE happens "only by user confirmation" (NMF §7).
   - These are **separate situations**, each decided on its own and ordered by the comparator, until OD-6a
     (user-confirmed sender grouping, no Person) exists.
   - OD-6b (a CONFIRMED sender↔Person link; OWNER-SIGNOFF-SPL, OD-F5) gives display in that Person's records only
     (DP-7), never attention.
   - The brief's one-situation example is therefore **future**, gated on OD-6a (C-3).
   - **No retroactive merging (OWNER-OD-A7):** a link applies only to signals from the moment it becomes effective. It
     never merges previously separate situations, rewrites past decisions, notifications or history, or combines past
     signals. Before linking, the same human across apps stays separate situations; appearing more than once in NOW is
     accepted.
   - Required tests when built (OWNER-OD-A7): a static test that no cross-app link exists without user action; a test
     that a link affects only later signals; a regression that prior situations and history are unchanged.
5. **Identity below KNOWN, or CONFLICT:** keep separate (#48 §4, conflict type C).

**Reopen:**
- A RESOLVED / CANCELLED / EXPIRED CI that receives a related signal **inside the reopen window** (= AD-5 continuation
  window, AD-6) **reopens**: REOPENED = ACTIVE with history (#48 §7).
- Outside the window, a new CI starts.
- An obligation reopens on a new due date (NMF §7 REOPEN).
- A user can reopen Handled / Not important (`AttentionAction.REOPEN`).
- Riyo never creates a new situation while the lifecycle identity remains valid.

## 13. Cross-app normalization

| Step | Responsibility | Rule |
|---|---|---|
| Source-specific observation | listener (DIO) | captures `RawNotification`; may **correct malformed source representation**, evidence-only, from an explicit closed list (P6 pseudo-label: WhatsApp's "📣 Mentioned you" with text `<name>: …` → sender `<name>`, prefix stripped) |
| Normalized communication event | DIO observation | actor kind, channel, directed-to-user, contains-* fields (#48 §2) |
| Actor resolution | Core identity | identity state per sender per app (#48 §4); KNOWN only from a contact with recognition or a positive explicit rule (P1) |
| Canonical understanding | DIO intents → CI | REACH_OUT / MENTION / REQUEST… (AD-4) |

**The Attention OS never depends on app-specific labels.** App quirks stop at the listener (P6 and its fence: the
pseudo-label list takes evidence-only additions; M-a Part 4 "DIO fence"). The intelligence layer reasons only about
normalized observations.

## 14. Policy, mode and safety

The Attention OS uses #48's order unchanged:
- **Constraints first** (#48 §12): safety floor → explicit policy → unknown ceiling → privacy / permission → mode
  exceptions.
- **Then the ordinary decision**, ordered by the **AD-12 comparator**:
  1. safety applicability;
  2. explicit policy;
  3. other hard constraint;
  4. lifecycle continuity;
  5. verified event state;
  6. temporal relevance;
  7. human intent;
  8. expected-event proximity;
  9. mode fit;
  10. persistence;
  11. calibration;
  12. recency;
  13. stable order.

No universal score replaces it. Calibration never weakens policy (AD-8). Preserved exactly as signed:

| Element | Signed behaviour |
|---|---|
| MUTE | NOT_SURFACE for ordinary messages; a qualifying DD-4 floor event from a muted sender stays visible through the protected path (OWNER-M-A-RES 2) |
| QUIET | ordinary communication quiet and visible (COUNT), never NOW or relay interruption; a qualifying real event follows its own lifecycle and may reach NOW (OWNER-M-A-RES 5) |
| ALWAYS_REACHABLE | reach-outs and calls reach the user in every mode (NOW + REACH where the relay is on); not every message (PMC §3) |
| ALWAYS_SURFACE | every message surfaces in Riyo in every mode; no forced alert (PMC §3) |
| EXCLUDE | left alone in Pull mode (OWNER-M-A-RES 1) |
| Protected path | DD-4 list exactly: stays on the phone as posted, never relayed; may appear in NOW on Home (AD-2) |
| Unknown-sender ceiling | UNKNOWN ⇒ ≤ COUNT unless safety, explicit trust or a later identity change (#48 §12.3) |
| Safety floor | never calibrated, never moded, never routed through ordinary factors (AD-2) |
| Mode | context per attention type, with the exceptions above protected (#48 §12.5; NMF §8 table, ND-11) |

## 15. Emergency and safety model

Riyo **never infers an emergency from words** ("ASAP", "urgent", "please", "help"):
- "urgent" is a modifier (urgencyWords, counted, never trusted alone);
- EMERGENCY_CANDIDATE is not an intent (#48 §5, AD-4).

| Level | What it is | Allowed action |
|---|---|---|
| Concern | urgency words or a single ask | ordinary decision; an UNKNOWN sender stays ≤ COUNT (row 20) |
| Potentially important | a KNOWN person's reach-out, mention, or a policy scope | NOW where the decision says so (human_reach_out, policy) |
| Escalating communication | PERSISTENT CI (asks / ask + missed call) | stronger position in the comparator; still bounded by policy, ceiling and mode. **Not** an emergency; persistence alone never creates one |
| Verified critical / safety event | the DD-4 floor list, **exactly and unchanged** (OWNER-AD-2): HoldProtection (codes, money, security, alarms, reminders, calendar, pinned, hidden content) + calls (R1c) + protected-content handling (PD-2) | PROTECTED (protected path; never moded, never calibrated) |

"Possible but unverified emergency" stays under HoldProtection rules (#48 §12.1). Changing the floor list is a separate
owner decision (Phase 3 R1).

## 16. User settings (structure approved; wording pending Phase 3)

The settings structure below is a **product proposal** (OD-A5). Every control writes into the **signed policy
vocabulary** (PMC) or an existing preference. No control exposes thresholds, comparator logic, lifecycle internals,
confidence, precedence, scores or engine names.

| Area | The user controls | Writes to |
|---|---|---|
| Attention | what may reach me now vs later; digest times | PMC semantics; existing digest preference |
| People | who matters: "Always let {name} reach me", "Show everything from {name}", Quiet, Mute | ALWAYS_REACHABLE / ALWAYS_SURFACE / QUIET / MUTE (sender / conversation scope) |
| Modes | when interruption is allowed: Focus / Sleep exceptions | ALLOW_DURING_FOCUS / ALLOW_DURING_SLEEP; mode × Space settings (existing) |
| Domains | what matters by category (e.g. banking visible) | ALLOW_CATEGORY; Space treatments (existing) |
| Delivery | which apps Riyo relays; Pull mode; Pull exceptions | existing relay settings; EXCLUDE = Pull exceptions |
| Privacy | hide names, recognition of saved contacts, what Riyo may collect | existing privacy settings; the never-store control (renamed later, OWNER-M-A-RES 1) |
| Learning | see and undo what Riyo learned; reset | Learned (AD-8: "Show as before"); Reset |
| Advanced | diagnostics, coverage, data | existing Diagnostics (no scores, no rule numbers) |

**Precedence (unchanged):** a setting can never weaken the safety floor or the protected path, nor grant reach to an
UNKNOWN sender beyond the ceiling except by an explicit trust policy (#48 §12). Most specific scope wins; the most
protective wins on a tie (PMC §2, AD-11 A).

## 17. Preview and simulation (approved in principle; three limits; wording pending Phase 3)

**Requirement (product; OD-A6):** "What will Riyo do differently if I change this?"

**Constraint:** a preview must run **the same guarded plan** (AD-16) on described situations. There is no second
planner. It shows **actions and reasons in plain words**, never scores, rule numbers or engine names (AD-13).

**Semantic boundaries (verbatim from OWNER-OD-A6):** "Dad calls during Sleep" = NOW + reach where the relay permits, no
implication that Riyo controls native ringing; "unknown sender calls" = call stays on the phone, later chat under the
unknown-sender ceiling; "OTP arrives" = PROTECTED, untouched.

The brief's examples, corrected to signed semantics:

| Brief example | Signed outcome |
|---|---|
| Dad calls during Sleep → "PHONE" | **No PHONE action** (AD-1). A ringing call always stays on the phone (Riyo never touches a call in progress). With ALWAYS_REACHABLE on Dad, his reach-outs and missed calls are **NOW + REACH** in Sleep. Preview wording (illustrative; product wording is Phase 3's to approve under AD-13 and the Freeze list): "Dad can reach you during Sleep" |
| Unknown sender calls → "HOLD" | The ringing call stays on the phone. Afterwards the CI is UNKNOWN, so the action is ≤ **COUNT** (ceiling), not HOLD. HOLD is a mode / policy hold |
| OTP arrives → protected path | **PROTECTED**: stays on the phone exactly as posted |

## 18. Explainability

- **Every decision carries machine-readable reason codes** (the codes that fired, #48 §17).
- **One Explainer** renders them for Home, shade, detail and Diagnostics (AD-13).
- **Users see plain, hedged language.** The signed form is **"Rahul appears to be trying to reach you."** (#48 §17,
  §18 as corrected). The brief's unhedged "Rahul is trying to reach you" is recorded as C-4.
- **Never shown:** scores, weights, bands, rule numbers, engine names, "Riyo thinks this is important" (#48 §1).
- **Reasons may restate the user's own instruction** ("Because you asked Riyo to always let Dad reach you."). They may
  not state an inferred cause about the user, intent, emotion or relationship (OWNER-M-A-RES 3).
- **Lock-screen public copies carry no reason and no type line** (AD-13).

## 19. Domain ownership

The Attention OS is the **orchestration layer**. It reads domain facts and owns only attention.

| Domain | Owns | Attention OS uses | Never |
|---|---|---|---|
| DIO | digital communication observation and evidence; intents; CI matching and persistence (spec; code after approval) | CIs, intents, persistence | re-interpret text; read the user's text |
| LIO | life-event candidates and their lifecycle (X-13); expected events where contractually owned (M-i) | expected-event proximity (later) | show candidates on Home or the lock screen (X-13 (10)); treat guesses as evidence |
| Core | identity (UNKNOWN / KNOWN / CONFIRMED / CONFLICT), including the Core-owned sender↔Person link record (OWNER-SIGNOFF-SPL); policy; safety; lifecycle; the single guarded plan | all of these | treat CONFIRMED as more than KNOWN: CONFIRMED allows display in that Person's own records only (#48 §4, DP-7) and has **no attention effect beyond KNOWN**, so a Person link never becomes a relationship → attention route (OWNER-RULE-RIO-PRIORITY) |
| RIO | user-authored relationship context (MC #38, #41); RIO consumes nothing from Dio | **only** a policy scope the user named; never RIO data | infer relationship class; use relationship context as a factor (#48 §10: "not a factor"; MC #47: RIO "not attention inputs") |
| TIO | no person data (#43, P3-D19); links only under the Tio-relationship contract (DP-13) | nothing for the decision | receive or provide person data for attention |
| MIO | financial evidence and obligation ownership (DP-12; PD-4 / OD-1 code in Dio until then) | obligation windows; PAYMENT intents | own or alter money facts |
| FIO | only contractually approved capabilities: receives reach-outs as context; never informs the decision (#47; Freeze §7) | nothing for the decision | feed attention decisions |

## 20. Testing architecture

The device cases validate observation and orchestration. **They are not the product.** The goal is generalisation
across unseen combinations: tests are **generated from primitives** (actor class × identity × intent × mode × channel
× policy × lifecycle), per #48 §28.

"Actor class" carries the DP-20 conditions (PMC §6):
- Riyo sets only entity kinds and KNOWN / UNKNOWN;
- scopes are user-assigned;
- everything is sender-level.

A test never assumes an inferred relationship class.

| Layer | What | Examples |
|---|---|---|
| Unit | comparator (13 steps, determinism); lifecycle transitions (A/B/C); merge rules; threshold parameters as parameters; policy semantics; the re-push trigger set (a change triggers; time alone never does) | "same inputs, same order"; "time alone never raises the action" |
| Contract | AD-1…AD-16, #48 invariants, #49 boundaries, PMC, X-13, V4 D2/D3, Freeze §9 | no PHONE; UNKNOWN ≤ COUNT; safety never calibrated; policy beats learning and mode; constraints never points; one object per CI; silence never evidence; user text never parsed; reasons = codes fired; no score on any surface |
| Scenario family | Human Reach-Out, Persistent Reach-Out, Mention, Group, Payment, Security, Delivery, Renewal, Appointment, Informational (NMF §5 families), plus the #48 §27 acceptance matrix (64 + row 65) | per family × mode × actor class |
| Device | DIO observation correctness on the owner phone (single driver, verified taps, foreground check) | DIO Cases; #48 §28 item 8 rows |
| End-to-end | signal → observation → situation → decision → Home and shade agree (AD-16) | a reach-out from a KNOWN contact in Focus is HOLD on Home and not REACHed |

## 21. Initial situation catalogue (15 candidates; no implementation)

Status column:
- **SIGNED**: the situation maps to a signed attention type / family.
- **PARTIAL**: it maps through intents only.
- **GATED**: contract-only until a gate opens.
- **CONFLICT**: see §23.

| # | Situation | Definition | Evidence | Lifecycle | Meaningful changes | Possible actions | Closes when | Reopens when | Status |
|---|---|---|---|---|---|---|---|---|---|
| 1 | Human Reach-Out | a person (KNOWN) asks to get in touch | REACH_OUT intent; CALL (same app) | CI A + episodes B | new ask; missed call; RESPONDED | NOW / NEXT / HOLD / COUNT (UNKNOWN ≤ COUNT) | RESPONDED → RESOLVED; Handled / Not important; expiry | related signal inside the reopen window | SIGNED (HUMAN_REACH_OUT) |
| 2 | Persistent Reach-Out | the reach-out CI reached PERSISTENT | ≥2 asks in W; ask + missed call; DD-1 volume (state only) | CI A (PERSISTENT) | new route; RESPONDED resets | as 1; volume alone → COUNT (AD-7a) | as 1 | as 1 | SIGNED (PERSISTENT_REACH_OUT) |
| 3 | Mention | the user is mentioned in a group by a KNOWN participant | MENTION intent (Mentions; P6 input fix) | group CI + episode | new mention (distinct ask) | NOW / NEXT / HOLD | Handled; expiry | new mention | SIGNED (MENTION) |
| 4 | Group Attention | group activity without a mention | GROUP_DISCUSSION | group CI | — (volume is not meaningful) | COUNT | expiry | — | SIGNED (GROUP_ACTIVITY, COUNT only) |
| 5 | Invitation | someone proposes a time or plan | INVITATION (NONE today; a read-time derivation) | CI | proposal → acceptance (from the other party only) | NEXT / NOW by proximity | cancelled; passed | reschedule | PARTIAL / GATED (DP-5, M-f) |
| 6 | Expected Event | an agreed future event | invitation + counterpart confirmation (the other party's messages only); calendar (Lio) | PROPOSED → AGREED → DUE → PASSED (#48 §19) | proximity; cancellation intent | NEXT → NOW near time | passed; cancelled | reschedule | GATED (M-i). X-13 decided (OWNER-SIGNOFF-X13; P3-D73); Lio candidate-source contract approved (OWNER-SIGNOFF-LIO-CSC; P3-D74); the DIO bridge needs a gate and the §6 Data Source Card conditions (`BRIDGE:DIO->LIO:CANDIDATE` default OFF); OD-F5; DP-8 |
| 7 | Commitment | the other party commits to something (incl. money) | COMMITMENT (NONE today; derivation) | CI | completion; cancellation | NEXT | completion | follow-up | PARTIAL / GATED (DP-16 for money) |
| 8 | Payment Due | a dated obligation | PAYMENT / RENEWAL; obligation (PD-4) | obligation (OD-1 windows) | window entry; amount / date change (in place, Decision 4 (e)) | NEXT (T-3…T-1), NOW (T-0 / overdue), PROTECTED where DD-4 applies | Handled / paid by user; window ends | new due date | SIGNED (PAYMENT_DUE); "paid closes" is an open gap, already an owner item (existing: PD-4 L2 / OD-1 §8) |
| 9 | Security Event | code, fraud, authentication | SECURITY | single signal | — (never merged or updated across messages) | PROTECTED | code window (10 min); expiry | — | SIGNED (SECURITY) |
| 10 | Travel Event | a trip or plan change | RESCHEDULE / APPOINTMENT; travel event stages | event instance | stage change; delay / cancel (Decision 4 (a)/(b)) | NOW / NEXT per the decision (no signed time threshold; the code's 12 h plan-change rule is listed under C-1 / OD-A4) | completed; expiry | new stage | PARTIAL (no TRAVEL attention type; C-5) |
| 11 | Delivery Event | an order, delivery or ride | DELIVERY; event stages | event instance | out for delivery / arriving / failed | NOW (arriving) / NEXT / COUNT | settled (EVENT_SETTLED) | new problem stage | SIGNED (DELIVERY_UPDATE) |
| 12 | Work Request | someone needs something at work | REQUEST (the AD-4 primitive; `WORK_REQUEST` is an `EventType` observation kind, not a primitive) | CI / event | new distinct ask | NEXT / NOW per decision; Work mode BRING_FORWARD → NEXT | Handled; expiry | new ask | PARTIAL (no WORK attention type; C-5) |
| 13 | Relationship Reconnection | renewing contact with someone | — (no permitted evidence defines it; relationship class is never inferred) | — | — | — | — | — | CONFLICT (C-6), determined by signed text: P3-D60 (X19: no RECONNECT category or wording), P3-D12, MC #44. Not authorised as an attention situation |
| 14 | Life Moment Candidate | a possible moment (Lio) | X-13 candidate evidence | candidate lifecycle C | — | **none on Home or the shade.** Lio's own single question flow (one per day) | CONFIRMED / REJECTED / IGNORED / EXPIRED | — | CONFLICT (C-7): Lio-only by X-13 (10) |
| 15 | System Critical Event | Riyo cannot observe (access off, disconnected), or a storage failure | Visibility / coverage states (Decision 9) | blind period | gap opens / closes | trust notice per the Decision 9 ladder (RECORD_ONLY / NOTICE / NOTICE_AND_NOTIFY) | observing again | a new gap | SIGNED as Decision 9 (not an AD-1 attention situation; C-8) |

## 22. Migration mapping (onto the M-a fourteen stages; no competing sequence)

| Attention OS component | Exists / new / superseded / unchanged | Owning M-a stage |
|---|---|---|
| Five-layer naming, aliases | NEW (docs) | 1 (M-a, documentation) and owner OD-A1 |
| L1 observation, P6 normalisation | exists; P6 lands with DIO V1 | 2 |
| Identity (KNOWN, P1) | exists [dio]; corrected | 2, 4 |
| Rollback safety | exists (wrong default) | 3 |
| Situation type (attention type), one Explainer, type line | NEW (derived) | 5 (M-b) |
| L4 single action, guarded plan for Home and shade, constraint pass | exists split → unified | 6 (M-c, AD-16) |
| Re-push presentation (UPDATE inside the gap, same notification after it) | partly exists | 7 (M-d, B29) |
| Calibration bounds, Learned reversal | exists unbounded → bounded | 8 (M-g) |
| Significance = comparator | partial → 13 steps | 9 (M-h) |
| Intents (Invitation, Commitment, Follow-up derivations) | partial | 10 (M-f) |
| Situation identity windows (continue / reopen) | partial | 11 (M-f) |
| Persistence routes | exists [dio] → AD-7a | 12 (M-f) |
| User text boundary (inline replies) | missing guard | 13 (AD-15) |
| Expected events | absent | 14 (M-i, last) |
| Saturation rule, settings areas, preview, cross-app merge | NEW proposals | none until owner decisions OD-A3 / A5 / A6 / OD-6a |
| Unchanged | PD-4 / OD-1, protected path, policy semantics, provenance, X-13 lifecycle, domain ownership | — |
| Superseded | universal `AttentionValue.score` ordering; Home score sort; relevance-only NOW demotion; PHONE; SILENT | 6, 8, 9; X-13 / OWNER-M-A-RES |

M-e stays **CLOSED**; nothing here opens a stage.

## 23. Conflict register

| # | Proposed Attention OS concept | Existing contract | Conflict? | Resolution | Authority |
|---|---|---|---|---|---|
| C-1 | Thresholds "2 / 3 messages, 5 interactions, 2 / 3 missed calls"; the code's "plan change ≤ 12 h → NOW" | DD-1 (N = 3, W = 15), DD-1a / AD-7a (asks; ask + missed call), AD-8 (≥5 episodes is calibration); no signed source for the 12 h rule | **Yes** (partly) | **retired (owner, OWNER-OD-A4):** the brief's thresholds are not adopted and are never carried as active hypotheses; only signed or established values apply; the 12 h value stays an uncited implementation parameter pending the M-a audit | OWNER-OD-A4 |
| C-2 | Cooldowns 30 min / 15 min for re-push | 5-min chat gap, 15-min stale, 12 per hour (G5); re-push is change-driven (#48 §13) | **Yes** | **retired (owner, OWNER-OD-A4):** not adopted; re-evaluation stays change-driven | OWNER-OD-A4 |
| C-3 | One situation across WhatsApp + Phone + Signal | #48 §4 (never merged across apps without a user action, OD-6a later); NMF §7 MERGE only by confirmation | **Yes** | **determined (owner, OWNER-OD-A7) — route confirmed; OD-6a / OD-F5 remain open.** Separate situations until a user-made link; a link applies only to later signals, with no retroactive merge | OWNER-OD-A7 |
| C-4 | "Rahul is trying to reach you" | #48 §17 hedged "appears to be trying to reach you" | **Yes** | **determined by signed text:** use the hedged form | AD-13; #48 §17 / §18 (as corrected) |
| C-5 | Situations Travel Event, Work Request, Commitment, Invitation | NMF §5 twelve types (no TRAVEL, WORK, COMMITMENT, INVITATION types) | **Yes** | **deferred to the M-f intent spec (owner, OWNER-OD-A2):** they stay compositions of existing attention types and intents; no catalogue change, no #48 change; the ≤ 12 h value stays under C-1 / OD-A4 | OWNER-OD-A2 |
| C-6 | Relationship Reconnection as an attention situation | #48 §10 (relationship context not a factor), DP-6 / DP-20, DP-7, OD-F5 | **Yes** | **determined by signed text:** not authorised (P3-D60, X19: "no RECONNECT category or RIO-generated 'reconnect' wording"; P3-D12: never triggered by silence or decreased communication; MC #44: "silence is not a problem"); only explicit policy scopes may express "who matters" | P3-D60 / P3-D12 / MC #44 |
| C-7 | Life Moment Candidate as an attention situation | X-13 (7), (10): Lio-only, one question, never on Home or the lock screen | **Yes** | **determined by signed text:** stays inside Lio's flow | X-13 (7), (10); Lio candidate-source contract §7, §11 |
| C-8 | System Critical Event as an attention situation | Decision 9 (visibility ladder, trust notification) | **Partial** | **determined by signed text:** expressed through Decision 9, not the AD-1 action set | V4 Decision 9 |
| C-9 | Saturation | none signed; adopting it would amend #48 §13 and the Decision 4 (d) consequence; the hourly budget is not a ceiling for ALWAYS_REACHABLE | **Open** | proposal only (§9.4); needs a Phase 3 amendment text and the owner's signature | owner (OD-A3) |
| C-10 | "Digest" as a presentation channel | AD-1 (COUNT); the existing V4 Decision 1 "calm summary" feature; M6 + AD-13 ban the stem *calm-* in attention wording | **Partial** | **determined (owner, OWNER-OD-A8):** no "digest"; "summary" is the COUNT presentation term; "calm summary" → "summary" at M-b under Phase 3 wording approval, grandfathered until then; *calm-* is banned in new wording | M6 + AD-13; OWNER-OD-A8 |
| C-11 | Significance bands | AD-9 (internal bands, non-overlapping, never shown, hypotheses) | **No** if internal | internal only; no user surface | AD-9 |
| C-12 | Attention levels (important / can wait / now / interruption / held / never) | AD-1 action set | **No** | mapped (§4.3) | AD-1 |
| C-13 | PHONE (phone-level alert) | AD-1: no PHONE action in V1 | **Yes** | **determined by signed text:** excluded; a ringing call stays on the phone; ALWAYS_REACHABLE = NOW + REACH | AD-1 |
| C-14 | OVERRIDE (a setting overriding decisions) | #48 §12 (constraints first; settings cannot weaken safety); PMC precedence | **Yes** if it means bypass | **determined by signed text:** no OVERRIDE concept; only PMC semantics with the most-specific / most-protective rules | #48 §12; PMC §2 / §3 |
| C-15 | Scoring (any universal score) | #48 header; AD-12 (no score); AD-16 (Home stops score sort) | **Yes** | **determined by signed text:** excluded; the comparator only | #48 header; AD-12; AD-16 |
| C-16 | Confidence | DP-9 HIGH / MEDIUM / LOW / UNKNOWN; DETECTED / WEAK / NONE is detectability (C-8 disposition); never multiplies (#48 §8) | **No** | used as signed | DP-9 / #48 §8 |
| C-17 | SILENT | OWNER-M-A-RES 6 (dropped) | **Yes** (if proposed) | **determined by signed text:** not used | OWNER-M-A-RES 6; X-13 (7) |
| C-18 | Lifecycle states ESCALATED, SATURATED | #48 §7 states | **Yes** | **ESCALATED determined by signed text:** not a state; the action changes on re-evaluation (#48 §7 / §13). **SATURATED: not a state (owner, OWNER-OD-A3)**; the saturation rule itself stays C-9 OPEN | #48 §7 / §13; OWNER-OD-A3 |
| C-19 | "Re-push" terminology | #48 §13 (re-evaluate; UPDATE; re-alert as the same notification), NMF verbs | **Partial** (word only) | **determined (owner, OWNER-OD-A1):** an alias for product writing only; Re-push defines no independent trigger (change-driven under #48 §13 and Decision 4; no cooldown or elapsed-time trigger; C-2 stays not adopted) | OWNER-OD-A1 |
| C-20 | Calibration (learning raises / lowers) | AD-8 / AD-10 / V4 D3 amendment | **No** if bounded | one step, never across a constraint, sender × intent, reversible | AD-8 / AD-10 |
| C-21 | Settings precedence | PMC §2; #48 §12 | **No** if settings write PMC semantics | settings never weaken the floor or the ceiling | PMC / #48 |
| C-22 | Unknown-sender ceiling | #48 §12.3 | **No** | preserved | #48 |
| C-23 | Safety floor | AD-2 / DD-4 | **No** | preserved; list unchanged | AD-2 |
| C-24 | Policy precedence vs mode | #48 §12; PMC §3 | **No** | preserved | PMC |
| C-25 | Home / shade presentation | AD-16 (one guarded plan), #48 §13 (NOW ≠ alert) | **No** | two views of one decision | AD-16 |
| C-26 | New canonical words (Situation, Attention Object, Significance, Attention Need) | #48 §1 closed vocabulary | **Yes** (vocabulary closure) | **determined (owner, OWNER-OD-A1):** product-writing aliases only. Attention Object stays a reading of #48 §6 / §18 (no store, contract, class or schema; §7's table remains a proposal). No code, tests, contracts or user copy adopt the words without Phase 3 wording approval | OWNER-OD-A1 |
| C-27 | Settings areas (8) and Preview | no signed text | **Determined** (owner, OWNER-OD-A5 / OWNER-OD-A6; wording pending Phase 3) | **(a) settings structure: determined (owner, OWNER-OD-A5);** wording deferred to Phase 3. **(b) preview: determined in principle (owner, OWNER-OD-A6)**, with three limits; wording pending Phase 3 | OWNER-OD-A5; OWNER-OD-A6 |
| C-28 | Escalating "emergency" from persistence | #48 §5 (EMERGENCY_CANDIDATE is not an intent; urgency is a modifier) | **Yes** (if implied) | **determined by signed text:** excluded (§15) | AD-4; AD-2 |

**Tally (28 entries):**

| Verdict | Count | Entries |
|---|---|---|
| Yes | 14 | C-1, C-2, C-3, C-4, C-5, C-6, C-7, C-13, C-14, C-15, C-17, C-18, C-26, C-28 |
| Partial | 3 | C-8, C-10, C-19 |
| Determined (owner) | 1 | C-27 |
| Open | 1 | C-9 |
| No | 9 | C-11, C-12, C-16, C-20, C-21, C-22, C-23, C-24, C-25 |

**Resolution (OWNER-OD-A-GATE-CLOSED):** Open = **C-9 only**.
- Owner rulings (8): C-1, C-2 retired (OWNER-OD-A4); C-3 (OWNER-OD-A7), C-10 (OWNER-OD-A8), C-19 and C-26 (OWNER-OD-A1),
  C-27 (OWNER-OD-A5 / OWNER-OD-A6) determined; C-5 deferred to the M-f intent spec (OWNER-OD-A2).
- Determined by signed text (10): C-4, C-6, C-7, C-8, C-13, C-14, C-15, C-17, C-18, C-28.
- No conflict (9): as in the "No" row.

## 24. Explicit non-goals

- No implementation, code, schema, runtime or string change; M-e stays closed.
- No new engine, planner, scorer, state machine, permission or data source (#49).
- No universal numeric score; no PHONE action; no SILENT state; no new candidate state.
- No change to AD-1…AD-16, #48, #49, X-13, PMC, V4 D2 / D3, Freeze, M-a or the M-a gate.
- No emergency inference from words or persistence.
- No relationship inference; no cross-app identity merge without user confirmation.
- No analysis of the user's own text.
- No exposure of thresholds, comparator, lifecycle internals, confidence, precedence or engine names to users.

## 25. Open decisions requiring OWNER approval

All eight OD-A decisions ruled 2026-10-09 (OWNER-OD-A-GATE-CLOSED); register Open = C-9 only.

| Id | Decision |
|---|---|
| OD-A1 | **APPROVED WITH BOTH LIMITS (OWNER-OD-A1, 2026-10-09).** Aliases (Situation, Situation type, Significance, Attention Need, Attention Object, Re-push) for product writing only. Limit 1: Attention Object is a reading of #48 §6 / §18, not a stored object, contract, class or schema. Limit 2: Re-push defines no independent trigger; no cooldown or elapsed-time trigger. No code, tests, contracts or user copy without Phase 3 wording approval. Does not authorise P6 (C-19, C-26) |
| OD-A2 | **REJECTED FOR NOW (owner, 2026-10-09; OWNER-OD-A2).** Travel, Work Request, Invitation / Expected Event and Commitment stay intent compositions; the NMF §5 catalogue and #48 §18 are not amended; revisit only when the DIO intent spec supplies detection, precedence and wording evidence (C-5) |
| OD-A3 | **DEFERRED (owner, 2026-10-09; OWNER-OD-A3; return after M-d device validation; "same kind" must be defined by intent family; deferral is not approval).** Name "saturation" as a decision rule (no constant). This is an amendment to #48 §13 (and the Decision 4 (d) consequence) requiring a Phase 3 text and the owner's signature (C-9, C-18) |
| OD-A4 | **RETIRED (owner, 2026-10-09; OWNER-OD-A4).** The brief's experimental thresholds and re-push cooldowns are retired; §§10–11 keep only signed or established values; the G5 time constants remain owner parameters (ND-10) (C-1, C-2) |
| OD-A5 | **STRUCTURE APPROVED (owner, 2026-10-09; OWNER-OD-A5); all control wording deferred to Phase 3 under AD-13 and the Freeze list.** The settings information architecture (8 areas) and the wording of each control (C-27) |
| OD-A6 | **APPROVED IN PRINCIPLE (owner, 2026-10-09; OWNER-OD-A6):** production planner only on synthetic user-chosen inputs, never real stored messages; no persistence or learning; wording under Phase 3 / AD-13; not a guarantee; behind its own gate after M-c; release validation = AD-16 parity, no persistence, synthetic-only, copy approval. The Preview / simulation feature: scope and wording (C-27) |
| OD-A7 | **CONFIRMED (owner, 2026-10-09; OWNER-OD-A7):** a user-made cross-app link is the only route; it applies only to signals after the link; it never merges past situations or rewrites history; OD-F5 / OD-6a stay open; OD-6a sequencing needs its own decision. Cross-app situation grouping: OD-6a (user-confirmed sender grouping, no Person) as the only route to one situation across apps. OD-6b (sender↔Person link outline, OWNER-SIGNOFF-SPL; OD-F5) is display in a Person's records only (DP-7), never attention (C-3) |
| OD-A8 | **APPROVED (owner, 2026-10-09; OWNER-OD-A8):** no "digest"; "summary" is the COUNT presentation term; "calm summary" → "summary" at M-b via Phase 3 wording approval; grandfathered until then; eleven audited strings in scope; no behaviour change. Whether the existing V4 Decision 1 feature name "calm summary" is renamed, and the "digest" wording. New attention wording never uses *calm-* (M6 + AD-13) (C-10) |
| — | Already pending elsewhere and unchanged: H1 (rollback hazard), the remaining G5 parameter values, the DP-14 question budget |

---

**Status:** COMPLETE as a documentation draft. No production code changed. Next authorised action: Master and Phase 3
review of this document. M-e stays CLOSED.
