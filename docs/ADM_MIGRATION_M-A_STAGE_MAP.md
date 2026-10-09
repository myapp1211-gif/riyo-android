# ADM migration step M-a: stage map, closed vocabularies, out-of-vocabulary audit and branch plan (DRAFT, 2026-10-09)

**Status: DRAFT for review.** M-a is open (ledger `OWNER-M-A-OPEN`). This file follows the owner's execution brief
`OWNER-M-A-SPEC` (`riyo-ios/docs/master/DECISION_LEDGER.md`, both rows read on disk).

- **Type:** documentation only. No code, schema, runtime, string or config change. No new vocabulary, parameter or
  state machine. No reinterpretation of AD-1…AD-16.
- **Author:** Phase 2 Engineering.
- **Reviewers:** DIO Phase (observation and collection stages), then Phase 3 (vocabulary and contract conformity).
  Master approves.
- **M-e stays CLOSED** until M-a is complete, reviewed and approved, and DIO V1 has landed after Cases 3–7.

**Sources (cited as):**
- **spec §n**: `riyo-ios/docs/master/RIYO_ATTENTION_DECISION_MODEL_CANONICAL_SPEC_DRAFT.md` v0.5 (MC #48);
- **PMC §n**: `riyo-ios/docs/phase3/DRAFT_POLICY_MODEL_CONTRACT_OUTLINE.md` (OWNER-SIGNOFF-POLICY);
- **Freeze §n**: `riyo-ios/contracts/PHASE2_ENGINEERING_FREEZE_V1.0.md`;
- **NMF §5**: `riyo-ios/docs/master/NMF_MODEL_DRAFT.md` §5, the attention-type catalogue that spec §13/§18 refers to;
- **X-13**: ledger `OWNER-SIGNOFF-X13`;
- **PKG**: ledger `OWNER-DIO-PACKAGE`;
- **ADM-A**: `docs/ADM_ENGINE_MAP_PHASE2_2026-10-09.md`;
- **NMF-A1**: `docs/NMF_CORE_INVENTORY_2026-10-08.md`.

**Code baseline:** `main` = `0f01d62` (code `6d3eb51`). **[dio]** = `dio-v1` `640f5ca`. Paths are relative to
`app/src/main/java/com/riyo/app/`.

**Conventions:**
- Where the code disagrees with the spec, the row records it, and the stage that addresses it is named.
- Where a signed text appears to disagree with another signed text, or with the owner's sequence, it is listed under
  **Conflicts for Master** (§5) and **not resolved**.
- "NEW" = no code symbol exists today. "—" = not applicable.

---

## Part 1. Stage map (the owner's fourteen-stage order)

| # | Stage | Kind | Purpose | Current code home | Behaviour replaced (R) / preserved (P) | Dependencies | Blocking gate | Validation family | Owner / reviewer |
|---|---|---|---|---|---|---|---|---|---|
| 1 | Vocabulary and contract closure (M-a) | DOCUMENTATION | Name every stage, close the vocabularies, list the out-of-vocabulary words, plan the branches | this file; ADM-A; NMF-A1 | P: everything (docs only) | MC #48 in force; PMC, X-13, V4 D3 amendment, DD-1a signed | OWNER-M-A-OPEN / -SPEC; DIO + Phase 3 review; Master approval | review only (no tests) | Phase 2 Eng / DIO, Phase 3; Master approves |
| 2 | DIO V1 landing | CODE (merge decision) | Land `dio-v1` (E1–E4, DD-1…DD-4, U-a ceiling, KNOWN, Not a person) on `main`, **plus P6** (OWNER-DIO-CASE4-FIX: the listener pseudo-label rule; for a known pseudo-person such as WhatsApp's "📣 Mentioned you" with text starting `<name>: `, take `<name>` as the sender and strip the prefix, from an explicit closed list) | branch `dio-v1` (code = `640f5ca`; head `21273ff` adds docs only): `Asks.kt` `ReachOutLexicon`; `Mentions.kt`; `Threads.kt` `CommunicationThreads`; `Attention.kt` `reachEligible` (:47 [dio]); `RelayPolicy.kt` ceiling; `Senders.kt` `Known` (:110-120 [dio]); P6 in `RiyoNotificationListener.toRaw` | R: main's chat attention (no reach rule). P: PD-4, OD-1, relay order, levels | Device evidence `Riyo-dio-v1/docs/DIO_V1_DEVICE_VALIDATION_2026-10-09.md`: Case 3 NT, Case 4 → P6, Case 5 PASS, Case 6 PASS, Case 7 INCOMPLETE; PKG items P2 and P1/P3 follow the landing (OWNER-M-A-RES item 4). **H1 resolved: OWNER-H1** (stages 2 and 3 in one release window; no device install between them) | DIO V1 landing decision after Cases 3–7 (spec §28 item 9) **including P6**; Phase 2 delta review (PKG) | full gate; DIO V1 tests (`CommunicationThreadTest`, `ReachEligibilityTest`, `UnknownCeilingTest`, `KnownPredicateTest`, `MentionTest`, `ReachOutLexiconTest`, `NotAPersonRuleTest`, `ClassifierSeamTest`, `DioV1MatrixTest`); PD-4 / OD-1 tests | DIO Phase / Phase 2 (delta review); Master |
| 3 | DIO package P2: rollback safety (M-e, part 1) | CODE | An unknown stored `RuleAction` parses to "no action", not MUTE | `NotificationRepository.kt:1380` (`RuleEntity.toDomain`: `runCatching { RuleAction.valueOf(action) }.getOrDefault(RuleAction.MUTE)`) | R: the MUTE fallback. P: every known RuleAction | stage 2 (OWNER-M-A-RES item 4: landing → P2 → P1/P3) | Master approval of M-a; landing decision | rule-parse rollback test (an unknown action string reads as no action; NOT_A_PERSON readable) | DIO Phase / Phase 2 |
| 4 | DIO package P1 / P3 (M-e, part 2) | CODE | P1: KNOWN = contact-with-recognition or a positive rule only (MUTE/QUIET/EXCLUDE never grant). P3: anchor "pick up" (and keep the DUE renewal terms with a promotion test) | [dio] `Senders.kt` `Known.of` (:110-120 [dio]); `Asks.kt` `AskDetector.EN` ("pick up\\b"); `TextSignals.kt` `DUE` | R: KNOWN from any non-EXCLUDE rule; the unanchored "pick up". P: ReachOutLexicon ⊂ AskDetector; DUE renewal terms; P6 pseudo-label list | stages 2–3 (OWNER-M-A-RES item 4) | Master approval; landing | `KnownPredicateTest` (MUTE/QUIET/EXCLUDE false), `ReachEligibilityTest`, AskDetector anchoring, promotion-not-obligation for "renewal", PD-4 tests; device evidence per `Riyo-dio-v1/docs/DIO_V1_DEVICE_VALIDATION_2026-10-09.md` | DIO Phase / Phase 2 |
| 5 | Type line + single Explainer (M-b) | CODE | Derive one attention type per CI (NMF §5); one reasoner renders reasons (AD-13); Home and the shade carry the type line | `Explainer.kt` (`explain`, `whyImportant`); `AttentionValue.kt:206-222` (`reason`); `HomeUiState.kt:160` (overwrite); `Threads.kt:70-100` (`ThreadSummary`); `ui/HomeFlow.kt` (`thread()` object: title / detail / meta); `RelayPoster.kt:244-268` (`alert` text) | R: AttentionValue's why as the user reason; count-only alert text; the level label as the NOW meta (see audit). P: AttentionValue as ordering input until stage 9 | stage 4 | Master approval; RelayPoster unfrozen (OD-3) for the shade text | type per family (12 NMF §5 types); "reasons equal the codes that fired"; no banned words (spec §1, AD-13) | Phase 2 + DIO / Phase 3 (wording) |
| 6 | Single guarded plan (M-c, AD-16) | CODE | One decision from the guarded plan for Home and the relay; one pre-score constraint pass (safety → policy → ceiling → privacy/permission → mode); policy and safety out of the points; AD-1 actions; PRIORITIZE = ALWAYS_REACHABLE + ALWAYS_SURFACE (PMC §5) | `NotificationRepository.kt:449-485` (`relayDecision`, `surfacedNow` :462 uses the unguarded `bucket`); `Attention.kt` `planWithGuard` / `bucket` / `NOW_LIMIT` (:182); `RelayPolicy.kt:89-122`; `ModePolicy.kt`; `PriorityEngine.kt:128-190` (rule step, safety floor) | R: `surfacedNow` from `bucket`; policy and safety as points; the ceiling only in the relay; priority before mode. P: protected path (HoldProtection), Pull mode, PM-13 ads counted, OD-1 windows, post-before-cancel | stage 5 | Master approval; AD-3 effective with #48 after #47 | constraint order; UNKNOWN ≤ COUNT; policy beats mode; flood-guard consistency; Pull dashboard; PM-10 / PM-13; Sleep priority; OD-1 T-0 / overdue NOW; levels of bill alerts | Phase 2 / DIO, Phase 3 |
| 7 | UPDATE inside the chat gap (M-d, B29) | CODE | A new attention episode inside the 5-min chat gap of an alerted chat updates the existing alert; one object per CI | `RelayPolicy.kt:103-110, :117` (ALREADY_RELAYED, chat gap); `RelayPoster.kt:90-161` (`deliver`, `refreshLocked`, tags); listener `relay` / `takeAway` (`RiyoNotificationListener.kt:219-262`) | R: BUNDLE-and-keep inside the gap (the B29 defect). P: once per instance, post-before-cancel, `OwnRemovals`, orphan summaries | stage 6 | Master approval; RelayPoster / RelayPolicy unfrozen (OD-3) | same-tag update; no duplicate shade notification; originals taken only after confirmation; bundle excludes alerted sources | Phase 2 / DIO |
| 8 | Bounded calibration (M-g) | CODE | Calibration after the decision, ±1 step, sender × intent, policy senders excluded, safety never down, reset on policy removal, explicit feedback decays, daily cap; "Not useful" never dismisses (AD-8, AD-10) | `PriorityEngine.kt:349-355, :407-416` (LearnedBehavior); `NotificationRepository.kt:637-652` (`setFeedback`), `:1234-1244` (`bumpBehavior`), `:1372-1378` (`decayed`); `AttentionValue.kt:36-80` (`RelevanceModel`); `HomeUiState.kt:164-169` (relevance demotion); `ui/screens/LearningScreen.kt`, `ViewModels.kt:1209` (`forgetPerson`) | R: ±15 inside the sum; non-decaying explicit feedback; the dismiss side effect; Forget not resetting relevance. P: V4 D3 evidence set (no new signal); 180-day retention; Reset | stage 7 | Master approval; V4 D3 amendment (signed) | "safety never calibrated"; "policy beats learning"; one-step bound; reversibility in Learned; bill-alert levels | Phase 2 / Phase 3 |
| 9 | Comparator (M-h) | CODE | The 13-step pairwise comparator replaces `leadOrder` / `defaultOrder` and the Home score sort (AD-12, AD-16) | `Attention.kt:141-143` (`leadOrder`), `:191-193` (`defaultOrder`), `:166-171` (flood guard); `HomeUiState.kt:164-169` (`sortedByDescending { score.value }`) | R: score-based Home order; missing steps 4/5/7–10/13. P: NOW_LIMIT = 3 (AD-12) | stage 8 | Master approval | "comparator deterministic"; slot competition (rows 60–62) | Phase 2 |
| 10 | Intent extension (M-f, part 1) | CODE | The closed 18-primitive vocabulary with DETECTED / WEAK / NONE; FOLLOW_UP / INVITATION / COMMITMENT / COMPLETION as read-time derivations (AD-4) | `Asks.kt`, [dio] `ReachOutLexicon`, `Mentions`, `TextSignals.kt`, `FinancialParser.kt`, `EventThreads` | R: ad-hoc intent signals. P: no LLM; never the user's own text | stage 9; DP-5 / INT-DIO spec | Master approval | intent detection per primitive (DIO's list); promotion confounds | DIO Phase / Phase 2 |
| 11 | Instance windows (M-f, part 2; AD-5 / AD-6) | CODE | CI matching: continuation window (owner values: 6 h direct, same local day for groups), intent-family continuation bounded by 48 h expiry; reopen window = continuation window | `Instances.kt:20-84` (`decide`, `meaningful`, `ended`); `NotificationRepository.kt:250-275` (`linkInstance`); `ThreadResolver.threadId` (`Threads.kt:30-41`); `AttentionLifecycle.expiresAt` (`NO_DEADLINE_WINDOW = 2 days`) | R: matching by conversation id + Decision 4 only. P: 48 h expiry; OTP 10 min; DEADLINE_GRACE; Decision 4 (e) | stage 10 | Master approval; AD-5/AD-6 owner values | continuation inside / outside the window; reopen with history; expiry | DIO Phase / Phase 2 |
| 12 | Persistence routes (M-f, part 3; AD-7 / AD-7a) | CODE | Plain-message persistence (N = 3 / W = 15) gives PERSISTENT *state*, attention COUNT unless an ask or a policy applies; PERSISTENT also from ≥2 ask-family rows within W, or 1 ask + 1 missed call | [dio] `CommunicationThreads.persistentFrom` / `becomesPersistent` / `persistentIds`; `Instances.meaningful` (f); `Attention.kt` `reachEligible` | R: persistence from volume granting NOW. P: N = 3, W = 15 (DD-1); "never (d)" | stage 11; DD-1a (signed) | Master approval | DIO's ten AD-7a tests (ADM-DIO item 4); "persistence from volume gives state, not attention" | DIO Phase / Phase 2 |
| 13 | Listener guard (AD-15) | CODE | A MessagingStyle message whose Person is the user (inline reply) is never analysed or stored as a sender row. The guard keys on the MessagingStyle Person being the user (self), **never** on text containing the user's name (mention rows carry it) | `RiyoNotificationListener.kt` `toRaw` (~:390-410: MessagingStyle sender / conversation extraction) | R: ingestion of the user's own inline replies. P: everything else the listener captures, **including the P6 pseudo-label rule** | stage 12 (owner order; spec AD-15 lists it under M-f) | Master approval; Freeze §33 (listener change) | an inline reply produces no row; other MessagingStyle rows unchanged | DIO Phase / Phase 2 |
| 14 | Expected events (M-i), LAST | CODE (after a contract) | The expected-event bridge: CI → expected event → evidence → LIO / MIO / RIO → TIO | **ABSENT**. Nearest: Lio `CandidateEngine` (`domain/lio/LioEngine.kt:194-246`, payment-led), `LioRepository.scan` (:107-131) | — (no bridge exists). P: X-13 rules for candidates | stages 1–13; X-13 Lio candidate-source contract; OD-F5; DP-8 | a gate opened by the owner after the contract | contract rows 42–44 (spec §27), contract-only until DP-8 | Lio / Phase 3 (contract); Master |

## Part 1b. Runtime pipeline (spec §0 order) mapped to the current code

| # | Spec §0 stage | Current code home | Status |
|---|---|---|---|
| 1 | SIGNAL | `RawNotification` (`Models.kt:133`); listener `onNotificationPosted` (:164), `shouldCapture` (:381-382); repost dedupe (`NotificationRepository.kt:178-191`, `REPOST_WINDOW = 6 h` :1259); `IngestPolicy` (`Policies.kt:10-11`); coverage `VisibilityState` / `BlindPeriod` | EXISTS (inline replies ingested: stage 13) |
| 2 | OBSERVATION | `TextSignals`; `RuleBasedClassifier` / `PACKAGE_MAP`; `EventType`; `FinancialParser` (:39-98); `Senders.kind` / `EntityKind` (`Senders.kt:103`); `GroupSummaries`; `TextSignals.isHidden` | EXISTS (spread; no single observation record) |
| 3 | IDENTITY | Identity input: `RiyoNotificationListener.toRaw` (MessagingStyle sender, group flag, title) with P6's closed pseudo-label list; then [dio] `Known.of` (`Senders.kt:110-120` [dio]); `AndroidContactLookup`; `senderIsContact`; sender / conversation rules | EXISTS [dio] (P1 fix: stage 4). Case 4 (DIO device validation 2026-10-09) proved identity breaks at the listener input (pseudo-person "📣 Mentioned you"), not in `Known.of` |
| 4 | INTENT | `AskDetector` / `Asks` / `OpenAsks`; [dio] `ReachOutLexicon`, `Mentions`; `EventType`; `EventThreads` stages; reason codes | PARTIAL (stage 10) |
| 5 | COMMUNICATION INSTANCE (match or create) | [dio] `CommunicationThreads` (key `ThreadResolver.threadId`, `Threads.kt:30-41`); episode `Instances.decide` + `linkInstance` (`Instances.kt:20-84`; `NotificationRepository.kt:250-275`) | EXISTS (two objects; three thread identities; no AD-5 window: stage 11) |
| 6 | LIFECYCLE UPDATE | `AttentionLifecycle` (`AttentionAction`, `expiresAt`, `effectiveState`, `SourceDisposition`); `AttentionState` / `InstanceEnd`; `Transition`; [dio] `ThreadState` | EXISTS (CI states in §2.5) |
| 7 | DOMAIN ROUTING | implicit: `LioRepository.scan`; `Obligations`; People / RIO tables | NEW (table, spec §9) |
| 8 | CANDIDATE GENERATION | implicit: open rows in `planWithGuard` (`Attention.kt:110-160`); per-row `relayDecision` (:449) | EXISTS (per row, not per CI) |
| 9 | HARD CONSTRAINTS | safety: `HoldProtection.isProtected`, `isSafetyCritical`, `ALWAYS_NOW`, ModePolicy SAFETY, points `SAFETY_FLOOR = 65`; policy: PriorityEngine rule step (:128-173), `RelayPolicy.isPriority` (:75-79), ModePolicy RULE_PRIORITIZE; ceiling: [dio] relay only; privacy: `PrivacyPresentationPolicy`, `IngestPolicy`, Visibility; mode: `ModePolicy.decide` | EXISTS (scattered, partly points: stage 6) |
| 10 | ORDINARY EVALUATION | `RuleBasedPriorityEngine` factors (:243-395); `PriorityLevel` bands; `AttentionPlanner.bucket` (:41-69) | EXISTS |
| 11 | CALIBRATION | `LearnedBehavior` (±15 in the sum); `bumpBehavior`; `BehaviorEntity.decayed`; `RelevanceModel` / `relevance.low`; Home demotion (`HomeUiState.kt:166`) | EXISTS (unbounded: stage 8) |
| 12 | CONFLICT RESOLUTION | PD-4 `Obligations.Match` / `Index` / `Question` (K); `Rule.specificity` (A); supersession (E/H) | FRAGMENTS (§2.7) |
| 13 | TIE-BREAKING | `leadOrder` (:141-143), `defaultOrder` (:191-193), `NOW_LIMIT = 3` (:182); Home sort by `AttentionValue.score.value` (`HomeUiState.kt:164-169`) | PARTIAL (stage 9) |
| 14 | ONE ATTENTION ACTION | `AttentionBucket` + `RelayKind` (+ `ModeTreatment`, `FlowZone`, `AttentionDecision`); `surfacedNow` from the unguarded `bucket` (`NotificationRepository.kt:462`) | SPLIT (stage 6) |
| 15 | REASONING | `Explainer`; `AttentionValue.reason` (overwrites on Home, `HomeUiState.kt:160`); `RelayDecision.why` | TWO REASONERS (stage 5) |
| 16 | PRESENTATION | `ThreadSummary`; `HomeFlow` (`FlowZone`); `RelayPoster`; `RelayBundle`; `Glance` | EXISTS (no type carried: stage 5) |
| 17 | USER ACTION → LIFECYCLE | repository actions (`NotificationRepository.kt:544-724`); dispositions | EXISTS (`setFeedback(-1)` dismisses: stage 8) |
| side | EXPECTED EVENT bridge | Lio `CandidateEngine` (payment-led) only | ABSENT (stage 14) |

---

## Part 2. Closed vocabularies

"Allowed surfaces":
- **Internal** means code, tests and Diagnostics only. The spec bans engine words on user surfaces (spec §1).
- **User** means a user-visible line the spec or a signed text gives verbatim.
- No value is added here.

### 2.1 Attention actions (AD-1, spec §13)

| Canonical term | Exact meaning (spec §13) | Code symbol today | Allowed surfaces | Superseded terms | Source | Alias (product writing; OWNER-OD-A1) |
|---|---|---|---|---|---|---|
| NOT_SURFACE | not surfaced as attention (QUIET) | `PriorityLevel.NOISE`; `RelayPolicy.isQuiet` → `RelayKind.KEEP_ON_PHONE` "kept quiet"; `RuleAction.MUTE` | Internal | "kept quiet", "Filtered", `keptQuiet`, `isQuiet` | AD-1 | Attention Need (one value) |
| COUNT | counted in the bundle / dashboard (1-A) | `RelayKind.BUNDLE`; Pull dashboard | Internal | BUNDLE (in part) | AD-1; V4 D1-A | Attention Need (one value) |
| HOLD | held | `ModeTreatment.DEFER` / `QUIET` (mode hold; `ModeTreatment.QUIET` maps here only); `heldBack`; `heldByMode`; `AttentionDecision.HOLD` | Internal | DEFER, "held", "Held quietly" | AD-1 | Attention Need (one value) |
| NEXT | surfaced in Riyo at the next attention opportunity, no alert (TODAY / LATER buckets; Home zone NEXT) | `AttentionBucket.TODAY` / `LATER`; `FlowZone.NEXT`; `AttentionDecision.NEXT_BREAK`; `ModeTreatment.BRING_FORWARD` | Internal; Home zone NEXT | TODAY, LATER (bucket), NEXT_BREAK, BRING_FORWARD | AD-1 | Attention Need (one value) |
| NOW | in NOW on Home now; REACH only where the relay is on for that app | `AttentionBucket.NOW` (guarded); `FlowZone.NOW`; `AttentionDecision.NOW`; delivery `RelayKind.ALERT` | Internal; Home zone NOW | `surfacedNow`, `reach` / `reached` [dio], ALERT (as an action) | AD-1, AD-16 | Attention Need (one value) |
| PROTECTED | stays on the phone exactly as posted, never relayed; may appear in NOW on Home | `HoldProtection.isProtected` → `RelayKind.KEEP_ON_PHONE` "protected" | Internal | "protected", "at the safety floor" | AD-1, AD-2; DD-4; PM-7 | Attention Need (one value) |
| *(no PHONE)* | no escalation beyond a heads-up exists | — (confirmed: no full-screen intent, insistent flag, DND bypass) | — | PHONE | AD-1 | — |

**Relay mechanism outcomes, not attention vocabulary** (spec §13; the AD-1 row: "mapping to REACH/COUNT/HOLD/QUIET/
LEAVE"): REACH, COUNT, HOLD, QUIET, LEAVE.

| Delivery outcome | Code symbol today |
|---|---|
| REACH | `RelayKind.ALERT` |
| COUNT | `BUNDLE` / dashboard |
| LEAVE | `KEEP_ON_PHONE` (non-protected causes) |
| HOLD, QUIET | (as above) |

### 2.2 Policy vocabulary (AD-3, PMC §2–§5)

| Canonical term | Exact meaning (PMC §3) | Code symbol today | Allowed surfaces | Superseded terms | Source |
|---|---|---|---|---|---|
| ALWAYS_REACHABLE | reach-outs and calls from the scope reach the user in every mode; not every message | `RuleAction.PRIORITIZE` (half of it) | User: "Always let {name} reach me" (spec §12.2, PMC §3); reason line "Because you asked Riyo to always let {name} reach you." (spec §17; see C-4) | PRIORITIZE, "priority", "your priority" | AD-3; PMC §3, §5 |
| ALWAYS_SURFACE | every message from the scope surfaces in Riyo in every mode; no forced alert | `RuleAction.PRIORITIZE` (other half) | not given verbatim | PRIORITIZE | AD-3; PMC §3, §5 |
| ALLOW_DURING_FOCUS | the scope is not held by Focus | NEW (nearest: per-Space `SpaceTreatment.LET_THROUGH`) | not given | — | PMC §3 |
| ALLOW_DURING_SLEEP | the scope is not held by Sleep | NEW | not given | — | PMC §3 |
| QUIET | kept quiet unless it carries a real event; COUNT; never NOW, never a relay alert. QUIET keeps ordinary communication quiet / visible and prevents NOW / relay interruption; a qualifying real event follows its own lifecycle and may reach NOW. QUIET is not an absolute block on event lifecycle (OWNER-M-A-RES item 5) | `RuleAction.QUIET` (see C-10) | Settings "Quiet" (existing) | — | PMC §3, §5 |
| MUTE | never surfaced (NOT_SURFACE). DD-4 safety-floor applicability wins over MUTE: a qualifying floor event from a muted sender stays visible through the safety / protected path; MUTE still suppresses ordinary messages; DD-4 not expanded (OWNER-M-A-RES item 2) | `RuleAction.MUTE` (see C-11) | Settings "Ignore" (existing) | "Ignore" (UI word) | PMC §3, §5 |
| EXCLUDE | left alone by Riyo (Pull-mode exception list), outside relay | `pullExceptions` (canonical home). `RuleAction.EXCLUDE` ("never store") is non-canonical pending the vocabulary review (OWNER-M-A-RES item 1) | — | — | PMC §3, §5 |
| ALLOW_CATEGORY | a category the user wants visible; NEXT / NOW eligibility; never lowers PROTECTED | NEW | — | — | PMC §3 |

**Scopes:**

| Scope | Code symbol |
|---|---|
| SENDER | `RuleScope.SENDER` |
| CONVERSATION / GROUP | `RuleScope.CONVERSATION` |
| APP | `RuleScope.APP` |
| CATEGORY (an existing Space) | `RuleScope.CATEGORY` (+ `APP_CATEGORY`, no PMC counterpart) |
| MODE | NEW |

Precedence: most specific wins; on equal specificity the most protective wins (PMC §2, AD-11 A). Not policy semantics
(PMC §5): `RuleAction.NORMAL` (keeps its meaning), `MOVE_TO_SPACE` (filing), [dio] `NOT_A_PERSON` (DIO-NAP, a sender
kind).

### 2.3 Reason codes (spec §17: "existing codes, extended")

| Canonical code | Meaning | Code symbol today | Allowed surfaces | Superseded | Source |
|---|---|---|---|---|---|
| human_reach_out | a KNOWN person's reach-out ask | [dio] `Reason.REACH_OUT_ASK` | Diagnostics; user line "{Name} appears to be trying to reach you." | "They're trying to reach you" [dio] | spec §17 |
| persistent_contact | the CI is PERSISTENT | [dio] `Reason.THREAD_PERSISTENT` (reserved, never stored) | Diagnostics; type line "{n} messages · {m} min" (NMF §5), when surfaced; DD-1a | "Several messages from them in a short time" [dio] | spec §17; NMF §5 |
| known_person | identity KNOWN | `Reason.KNOWN_CONTACT` (contact path only) | Diagnostics | — | spec §17 |
| unresolved | the CI has an unresolved ask | NEW | Diagnostics | — | spec §17 |
| policy_always_reach | ALWAYS_REACHABLE applied | `Reason.RULE_PRIORITIZE` + `PRIORITY_SENDER` / `CONVERSATION` / `APP` | Diagnostics; user line "Because you asked Riyo to always let {name} reach you." | "Prioritized by your rule" | spec §17; PMC §4 |
| mode_focus_hold | held by Focus | NEW (`ModeWhy.SPACE_IN_MODE`, `heldByMode` are not codes) | Diagnostics; user line "Riyo kept this quiet because you asked it to during Focus." | "Kept quiet: you're in {mode}" | spec §17 |
| unknown_ceiling | the unknown-sender ceiling applied | NEW ([dio] relay reason strings only) | Diagnostics; user line "Someone Riyo doesn't recognise appears to be trying to reach you. Riyo kept it quiet." | [dio] "…Riyo alerts for this only from saved contacts or people you set a rule for" | spec §17 |
| safety_floor | the protected path applied | `Reason.SAFETY_FLOOR` | Diagnostics; type line "Possible security or payment problem" / "Code" (NMF §5) | "Kept visible: this may affect your money or account" | spec §17; NMF §5 |
| expected_event_soon | an expected event is near | NEW | Diagnostics | — | spec §17 (M-i) |
| calibration_lowered | calibration lowered one step | `Reason.LEARNED_DOWN` | Diagnostics; Learned line "Riyo keeps this quieter because you marked three of these Not useful" | "You often mark X not important" | spec §14, §17 |

All other existing `Reason` values stay as factor reasons. `LEARNED_UP` has no named spec counterpart (C-12).

### 2.4 Provenance (Freeze §9; X-13 item 4)

| Canonical term | Meaning | Code symbol | Allowed surfaces | Superseded | Source |
|---|---|---|---|---|---|
| OBSERVED | read directly (aggregates of observed counts too) | `evidence.Provenance.OBSERVED`; Lio `Evidence.OBSERVED` | User (e.g. "Inferred ·" style labels exist for INFERRED) | — | Freeze §9 |
| INFERRED | comparisons, rankings, classifications; confidence cap MEDIUM | `evidence.Provenance.INFERRED`; Lio `Evidence.INFERRED` | User label "Inferred" (existing) | — | Freeze §9; X-13 (4) |
| CONFIRMED + `source_kind` USER_CREATED / USER_CONFIRMED / USER_CORRECTED | the user's own act; lineage kept | `evidence.Provenance.CONFIRMED` + `SourceKind`; Lio `Evidence.USER_CONFIRMED` (C-6) | — | Lio "USER_CONFIRMED" as a provenance value | Freeze §9; X-13 (4) |

UNKNOWN is never provenance (Freeze §9).

### 2.5 Lifecycle terms

**Communication Instance states** (AD-6, spec §7):

| Term | Meaning | Code symbol today | Superseded |
|---|---|---|---|
| NEW | first signal | `Transition.NEW`; [dio] `ThreadState.NEW` | — |
| ACTIVE | continued signals | `Transition.IN_PLACE`; [dio] `ThreadState.ACTIVE` | — |
| PERSISTENT | persistence reached (§8, AD-7 / AD-7a) | [dio] `ThreadState.PERSISTENT`; `Transition.MEANINGFUL` (f) | — |
| ATTENTION | attention required | NEW as a state (plan NOW membership) | [dio] `ThreadState.REACHED` (C-13) |
| RESPONDED | the user engaged (V4 D2 dispositions: reply via the app's notification action, open-and-act, Handled) | PARTIAL: Handled (`markHandled`) and the reply-via-notification-action disposition (not detected today); no RESPONDED state symbol. `SOURCE_OPENED` / `APP_VISITED` alone never mean RESPONDED (spec §7: "Opening never means RESPONDED") | — |
| RESOLVED | counterpart acknowledged / no further ask, or Handled / Not important | `AttentionState.HANDLED` / `DISMISSED`; `InstanceEnd.HANDLED` / `NOT_IMPORTANT` / `EVENT_SETTLED`; [dio] `ThreadState.SETTLED` | SETTLED |
| CANCELLED | counterpart cancels | `EventPhase.CANCELLED` (events only) | — |
| EXPIRED | no activity for 48 h (AD-6) | `AttentionState.EXPIRED` (derived); `InstanceEnd.EXPIRED`; [dio] `ThreadState.LAPSED` | LAPSED |
| REOPENED | a new related signal inside the reopen window (= ACTIVE with history) | `AttentionAction.REOPEN` (user only) | — |
| WAITING | ACTIVE where the last signal is the user's own (via disposition only) | NEW | — |

Surfaces: Internal, except that existing user labels "Handled", "Not important" and "Expired" stay (V4 D2/D3).
Source: spec §7, AD-6.

**Identity states** (spec §4; CANDIDATE is not a runtime state):

| Term | Code symbol today |
|---|---|
| UNKNOWN | [dio] `!Known.of` |
| KNOWN | [dio] `Known.of`, P1 corrected in stage 4 |
| CONFIRMED | NEW |
| CONFLICT | NEW |

CANDIDATE is not a runtime state. Surfaces: Internal; Diagnostics for CONFLICT.

**Dispositions** (V4 D2; unchanged): the `SourceDisposition` values SOURCE_OPENED, SOURCE_SWIPED, SOURCE_CLEARED_BULK,
SOURCE_CLEARED_BY_APP, APP_VISITED, RELAY_DISMISSED. A disposition never resolves a CI (spec §7, conflict type M).

### 2.6 Surface terms

| Canonical term | Meaning | Code symbol | Allowed surfaces | Superseded | Source | Alias (product writing; OWNER-OD-A1) |
|---|---|---|---|---|---|---|
| Home zone NOW | Home's NOW band | `FlowZone.NOW` ("Now" / "Needs you now") | User | — | spec §13 | — |
| Home zone NEXT | Home's next-opportunity band | `FlowZone.NEXT` ("Coming up") | User | — | spec §13 | — |
| Attention type and type line | why, carried from the decision; 12 types with fixed lines and precedence | NEW symbol (derived in stage 5); inputs per NMF §5 | User (type lines, hedged) | counter-only cards; "{Level} · from {app}" (allowed only as the INFORMATIONAL line) | spec §13 / §18; NMF §5 | Situation type |
| One object per CI | one evolving card per CI ("Rahul appears to be trying to reach you · 3 messages · 1 missed call · last 2 min ago", spec §18 as corrected) | NEW (today: `AttentionThread` / `ThreadSummary` per conversation) | User | "1 new message" counter cards | spec §18 | Attention Object (a reading of #48 §6 / §18; not a stored object, contract, class or schema) |
| Banned on user surfaces | score, weight, threshold, band, engine, policy, ceiling, floor, instance, E1–E4, PERSISTENT, rule numbers, "Riyo thinks this is important"; the stem *interrupt-* (M6); the Freeze §18/§20 list (as extended by AD-13) | — | never | — | spec §1, §17; AD-13; Freeze §18/§20 | — |

**The 12 attention types** (NMF §5): SECURITY · PRIORITY_PERSON · HUMAN_REACH_OUT · MISSED_CALL · PERSISTENT_REACH_OUT ·
MENTION · GROUP_ACTIVITY · PAYMENT_DUE · DELIVERY_UPDATE · RENEWAL · APPOINTMENT / REMINDER · INFORMATIONAL.

Precedence: SECURITY > PRIORITY_PERSON > HUMAN_REACH_OUT > MISSED_CALL > PERSISTENT_REACH_OUT > MENTION > PAYMENT_DUE >
RENEWAL > DELIVERY_UPDATE > APPOINTMENT > GROUP_ACTIVITY > INFORMATIONAL. See C-5 (LEVEL vs INFORMATIONAL).

### 2.7 Communication and instance terms (spec §1, §4–§6, §8)

| Canonical term | Exact meaning | Code symbol today | Superseded | Alias (product writing; OWNER-OD-A1) |
|---|---|---|---|---|
| Signal | one raw input with provenance | `RawNotification` | "notification" (as the unit) | — |
| Observation | what is observable, never importance | `TextSignals`, `EventType`, `EntityKind` | — | — |
| Identity state | §2.5 | [dio] `Known` | "known contact" | — |
| Intent (18 primitives) | INFORMATIONAL · QUESTION · REQUEST · REACH_OUT · FOLLOW_UP · INVITATION · COMMITMENT · CANCELLATION · RESCHEDULE · COMPLETION · MENTION · GROUP_DISCUSSION · CALL · PAYMENT · SECURITY · DELIVERY · RENEWAL · APPOINTMENT / REMINDER (code mapping in §3.1) | `AskDetector`, [dio] `ReachOutLexicon`, `Mentions`, `EventType` | "E1", "E4", "ask", "reach-out ask" (as names) | — |
| Communication Instance (CI) | the evolving interaction between an actor and the user on one channel / conversation | [dio] `CommunicationThread` (key `ThreadResolver.threadId`) | "Communication Thread", "thread" (as identity) | Situation |
| Attention episode | the attention state inside a CI | `Instances` / `instanceId` / `InstanceEnd` | "attention instance" | Re-push (re-evaluation that UPDATEs / CREATEs the episode; change-driven only, no independent trigger, no cooldown) |
| Attention candidate | a CI or event instance the decision evaluates | NEW (today: open rows) | — | — |
| Persistence | NONE · ACTIVE · PERSISTENT | [dio] `CommunicationThreads` | "E2", "THREAD_PERSISTENT" (as a user term) | — |
| Confidence (per dimension) | HIGH · MEDIUM · LOW · UNKNOWN (DP-9); for signals DETECTED · WEAK · NONE (spec §5 / §8; see C-8) | `evidence.Confidence` HIGH / MEDIUM / LOW (UNKNOWN NEW) | Lio `Strength` (not confidence, X-13 (4)) | — |
| Factor / constraint | an input to the decision / a rule bounding the action | PriorityEngine factors / constraint code spread (Part 1, stage 6) | "points" for constraints | — |
| Priority level | internal normalisation; never shown as a number | `PriorityLevel` | "score", "band" (on surfaces) | Significance (with the comparator position, §2.10) |

Sources: spec §1, §2, §4–§8; AD-4, AD-5, AD-6, AD-9.

### 2.8 Calibration terms (AD-8, AD-10, spec §14)

| Canonical term | Exact meaning | Code symbol today | Allowed surfaces | Superseded | Source |
|---|---|---|---|---|---|
| Calibration | bounded personal evidence; after the decision, below constraints, ±1 step | `LearnedBehavior` (inside the sum), `relevance.low` | Learned screen | "learned behaviour" as points | AD-8 |
| Episode (observation unit) | one outcome per attention episode; a burst is one | NEW | Internal | per-notification counting | spec §14 |
| Scope sender × intent (≥5 episodes) | lookup order sender × intent → sender → intent → global | NEW (today per app / sender / conversation, `bumpBehavior`) | Internal | app-scope learning | AD-8 |
| Useful / Not useful | explicit feedback; one step on sender × intent; never dismisses; reversible by toggle; shown in Learned | `feedback` ±1 (`setFeedback`) | User chips (existing) | "Riyo will rank {who} a little lower" | AD-10 |
| Not important | the explicit end (V4 D2); records no calibration step | `markNotImportant` | User | — | AD-10 |
| Decay | monthly: sender 2 %, group / channel 5 %; explicit feedback decays | `BehaviorEntity.decayed` (passive counts only), `RelevanceModel.HALF_LIFE_DAYS = 14` | Internal | — | AD-8 |
| Daily cap | 2 steps per dimension per day | NEW | Internal | — | AD-8 |
| Step | one band step: the maximum calibration movement (up or down), never across a constraint | NEW (today ±15 points) | Internal | "points" adjustment | AD-8, AD-9 |
| Pin | explicit positive feedback; bounded to one step (signed V4 Decision 3 amendment) | `isPinned` / `BehaviorEntity.pinned` / `RelevanceModel.signal` | User (pin action, existing) | — | V4 D3 amendment (OWNER-SIGNOFF-V4D3); AD-8 |
| Mute is a policy, not a learning signal | MUTE belongs to the policy vocabulary (§2.2), not to calibration evidence | `RuleAction.MUTE` | — | Mute as negative learning | AD-8 (ledger OWNER-AD-8: "Mute is a policy (AD-3), not a learning signal") |
| Learned | the screen where every learned change is explained and reversible | `ui/screens/LearningScreen.kt` ("What Riyo learned"), `ViewModels.kt:1192-1209` | User | — | spec §14; AD-8 |
| Reset on policy removal | removing a policy resets that sender's learned state | NEW | Internal | — | AD-8 / AD-10 |
| "Show as before" | the reversal action in Learned | NEW (nearest: `forgetPerson`) | User | "Forget" (people) | spec §14 |
| calibration_lowered | §2.3 | `LEARNED_DOWN` | Diagnostics | — | spec §17 |

### 2.9 Candidate terms (X-13, DP-8; Lio)

| Canonical term | Exact meaning (X-13) | Code symbol today | Allowed surfaces | Superseded | Source |
|---|---|---|---|---|---|
| CANDIDATE | an open candidate; one question after the event's time, never on Home or the lock screen | `CandidateState.CANDIDATE` | Lio only (X-13 item 10) | Home / Trio reads | X-13 (7), (10) |
| CONFIRMED | the user confirmed, giving a Moment (user content) | `CandidateState.CONFIRMED` | Lio | — | X-13 (7) |
| REJECTED | the user said no; teaches nothing | `CandidateState.REJECTED` | Lio | — | X-13 (7) |
| IGNORED | NOT SURE; no re-ask | `CandidateState.IGNORED` | Lio | — | X-13 (7) |
| EXPIRED | unanswered | `CandidateState.EXPIRED` (`EXPIRE_MS = 72 h`) | Lio | — | X-13 (7) |
| Strength STRONG / MODERATE / FILTERED | strength, not DP-9 confidence | `domain/lio/Lio.kt:72` `Strength` | Internal | "confidence" (for strength) | X-13 (4) |
| Evidence OBSERVED / guess INFERRED (cap MEDIUM) / confirmed CONFIRMED + USER_CONFIRMED | candidate provenance | Lio `Evidence` (C-6) | Lio | — | X-13 (4) |
| Daily question cap = 1 | owner number | NEW (today: `IGNORES_TO_MUTE = 2`, no daily cap) | Internal | — | X-13 (7) |

| SILENT | **DROPPED (owner, OWNER-M-A-RES item 6).** Not a candidate state; X-13 is the only candidate lifecycle | `CandidateState.SILENT` (removal: §3.1, stage 14 / Lio candidate-source contract) | none | — | OWNER-M-A-RES (6); X-13 (7) |
| Lio-only visibility | candidates are visible in Lio only; the Home and Trio reads are removed | Lio candidate reads in Home / Trio (current) | Lio | Home / Trio candidate surfaces | X-13 (10) |

### 2.10 Comparator terminology (AD-12, spec §16; pairwise, deterministic, no score)

| Step | Canonical term | Exact meaning | Code symbol today | Allowed surfaces | Superseded | Source |
|---|---|---|---|---|---|---|
| 1 | safety applicability | the protected path applies | `isSafetyCritical` / `id in due` in `leadOrder` (`Attention.kt:141`) | Internal | — | AD-12 |
| 2 | explicit applicable policy | a policy scope applies | `isPinned` (−1) in `leadOrder`; PRIORITIZE only via its level | Internal | — | AD-12 |
| 3 | other hard constraint | e.g. a due reminder | `id in due` | Internal | — | AD-12 |
| 4 | existing attention / lifecycle continuity | an already-active attention keeps its place | NEW | Internal | — | AD-12 |
| 5 | verified event state | a verified event stage | bucket rules only (not a sort key) | Internal | — | AD-12 |
| 6 | temporal relevance | event proximity, due state | `defaultOrder` by `dueAt` (:191) | Internal | — | AD-12 |
| 7 | unresolved human intent | REACH_OUT / CALL / FOLLOW_UP over INFORMATIONAL | NEW | Internal | — | AD-12 |
| 8 | expected-event proximity | an expected event near | NEW | Internal | — | AD-12 |
| 9 | mode fit | fits the current mode | NEW (mode filters earlier) | Internal | — | AD-12 |
| 10 | persistence | the CI's persistence | NEW (as a sort key) | Internal | — | AD-12 |
| 11 | calibration (one step) | bounded calibration | indirect via level / `relevance.low` | Internal | — | AD-12 |
| 12 | recency | newer first | `thenByDescending { postedAt }` | Internal | — | AD-12 |
| 13 | stable order | existing active attention, earliest unresolved, domain order, local id | NEW (no id tie-break) | Internal | — | AD-12 |
| — | NOW limit | an engineering parameter, 3 | `NOW_LIMIT = 3` (`Attention.kt:182`) | Internal | — | AD-12 |
| — | (superseded) | — | `leadOrder`, `defaultOrder`, Home `sortedByDescending { score.value }` | — | "score order" | AD-12, AD-16 |

### 2.11 Surface terminology (spec §13, §18; NMF §11 as referenced)

| Surface | Exact meaning in the model | Code home | What may appear | Superseded | Source |
|---|---|---|---|---|---|
| Home | NOW and NEXT zones; one object per CI; type line | `ui/HomeFlow.kt`, `ui/HomeUiState.kt`, `ui/screens/HomeFlowUi.kt` | type lines; no score, band or level number | counter-only cards; level label as NOW meta | spec §13, §18 |
| Shade (Riyo's notifications) | delivery of NOW as REACH where the relay is on; COUNT in the bundle or dashboard | `service/RelayPoster.kt` (alert / bundle / dashboard) | type line (stage 5); counts | "N new messages" only | spec §13; AD-1 |
| Relay | per-app delivery outcome, separate from the action (NOW ≠ alert) | `RelayPolicy`, `RelayPoster`, listener `relay` | — (mechanism) | relay kind as decision | spec §13 (Phase 3 R2) |
| Lock screen | public copies carry no reason | `setPublicVersion` (`RelayPoster.kt` alert / bundle / dashboard) | counts only; no type line | — | AD-13 ("no reason in lock-screen public copies") |
| Widget | out-of-app counts; "all clear" only while observing | `domain/engine/Glance.kt`, `service/RiyoWidget` | counts | — | Decision 9; spec §20 |
| Learned | calibration explanations and reversal | `ui/screens/LearningScreen.kt` | "Riyo keeps this quieter because…" / "Show as before" | — | spec §14 |
| Detail | one reasoner's reasons; feedback chips | `ui/screens/NotificationDetailScreen.kt` | reasons per spec §17; Useful / Not useful | "Noted. Riyo will rank…" | spec §17; AD-10 |
| Diagnostics | developer view of reason codes | Settings → Diagnostics; `DecisionTrace` (derived at read time, never stored) | codes | — | spec §17; AD-11 (OWNER-SIGNOFF-DT) |

---

## Part 3. Out-of-vocabulary audit (current state; nothing changed)

### 3.1 Code symbols and engine words

| Current term | Location | Why out of vocabulary | Canonical replacement | Contract source | Migration stage |
|---|---|---|---|---|---|
| `AttentionBucket.TODAY`, `LATER` | `Attention.kt:18-22` | buckets, not actions | NEXT | AD-1 | 6 |
| `FlowZone.LATER` "Further ahead" | `ui/HomeFlow.kt:31, :75` | no action counterpart | no replacement given (C-9) | spec §13 / §18 | 5 |
| `AttentionDecision.NOW` / `NEXT_BREAK` / `HOLD` | `AttentionValue.kt:123-127` | a second action enum | NOW / NEXT / HOLD | AD-1 | 6 |
| `RelayKind.ALERT` | `RelayPolicy.kt:26` | delivery outcome named as a decision | NOW (+ delivery REACH) | AD-1 | 6 |
| `RelayKind.BUNDLE` | same | also carries NEXT and HOLD items | COUNT | AD-1 | 6 |
| `RelayKind.KEEP_ON_PHONE` | same | merges PROTECTED with LEAVE | PROTECTED / delivery LEAVE | AD-1, AD-2 | 6 |
| `RelayKind.ALREADY_RELAYED` | same | dedupe outcome | UPDATE (structural dedupe) | spec §13; B29 | 7 |
| `ModeTreatment.SURFACE` / `DEFER` / `QUIET` / `BRING_FORWARD` | `ModePolicy.kt:13-22` | mode outcomes named as actions | mode as context: HOLD / NEXT | spec §12.5; AD-1 | 6 |
| `surfacedNow`, "surfaced" | `NotificationRepository.kt:462`; `ThreadSummary.of(surfaced=)` [dio] | ad-hoc NOW predicate | NOW (from the guarded plan) | AD-16 | 6 |
| `reach`, `reachEligible`, `plan.reached` [dio] | `Attention.kt` :47 (`reachEligible`), :193 / :261 (`reached`) [dio] | "reach" is the delivery outcome word | NOW eligibility | AD-1 | 6 |
| `heldBack`, `heldByMode`, "held" | `Attention.kt`, rows | — | HOLD | AD-1 | 6 |
| `keptQuiet()`, `isQuiet`, "kept quiet" | `RelayPolicy.kt:82`, repository | — | NOT_SURFACE | AD-1 | 6 |
| `RuleAction.PRIORITIZE`, "priority" | `Models.kt:234`; `RelayPolicy.kt:75-79` | collapses two semantics | ALWAYS_REACHABLE + ALWAYS_SURFACE | AD-3; PMC §5 | 6 |
| `RuleAction.EXCLUDE` ("never store") | `Models.kt:234`; `Policies.kt` (`IngestPolicy.SKIP_EXCLUDED_APP`) | non-canonical: EXCLUDE means "left alone in Pull mode" (canonical home `pullExceptions`) | no replacement symbol now; renamed at the later vocabulary review | AD-3; PMC §3; OWNER-M-A-RES (1) | later vocabulary review |
| `NoticedKind.ALWAYS_THROUGH` / `HOLD_QUIETLY` | `LiveLayer.kt:170` | offer names outside the policy vocabulary | ALWAYS_* / QUIET offers | PMC §3 | 6 |
| [dio] `ThreadState.REACHED` / `SETTLED` / `LAPSED` | `Threads.kt` [dio] :44 | not spec states | ATTENTION (+ delivery) / RESOLVED / EXPIRED | AD-6 | 11 |
| [dio] "Communication Thread", `CommunicationThread` | `Threads.kt` [dio] | the spec term is CI | Communication Instance | spec §6 | 11 (naming is not a code change in M-a) |
| "attention instance", `Instances`, `instanceId` | `Instances.kt`; repository | the spec term is the CI's attention episode | attention episode | spec §6 | 11 |
| `InstanceEnd.SUPERSEDED` | `Models.kt:66` | an episode end, not a CI state | UPDATE (episode) | spec §6, §13 | 7 / 11 |
| `Transition.MEANINGFUL` / `SETTLES` / `NONE` | `Instances.kt:20` | episode transitions | engineering terms under CI §7 | spec §7 | 11 |
| `PriorityLevel` labels Critical / Important / Useful / Low / Filtered | `Models.kt:105-110`; Home NOW meta (`HomeFlow.thread`, `levelLabel`) | the level shown on NOW rows | internal; the INFORMATIONAL line only | AD-9; NMF §5 | 5 |
| `EntityKind` BRAND / SERVICE; `EntityKind.UNKNOWN` | `Senders.kt:103` | actor kinds differ from spec §2; UNKNOWN collides with identity UNKNOWN | actor kind person / group / business / app / system / broadcast | spec §2 | 10 |
| [dio] E1 / E2 / E3 / E4, "PERSISTENT", "THREAD_PERSISTENT" (as names) | DIO docs and code comments | banned on user surfaces (fine internally) | intent / persistence terms | spec §1 | 5 (surfaces) |
| "score" in `AttentionValue.score` / `AttentionScore`; Home sort by `score.value` | `AttentionValue.kt:129-202`; `HomeUiState.kt:164-169` | an old score-based ordering | comparator (13 steps) | AD-12, AD-16 | 9 |
| `PriorityEngine` constraint points: security +40, `SAFETY_FLOOR = 65`, PRIORITIZE ≥ 65, QUIET ≤ 30, MUTE → NOISE | `PriorityEngine.kt:128-190, :244` | constraints carried as points | constraint pass | spec §11–§12; AD-9 | 6 |
| `LearnedBehavior` ±15 in the sum; `behaviorAdjustment` | `PriorityEngine.kt:349-355, :407-416` | calibration inside the score | bounded calibration | AD-8 | 8 |
| `InterruptionPolicy` / `InterruptionDecision` | `Foundations.kt:115-180` (no production caller; `FoundationsTest`) | a further "interrupt" decider; banned stem | none (C-14) | spec §0 "no second engine"; M6 | — (Master) |
| `CandidateState.SILENT` and the FILTERED → SILENT path | `domain/lio/Lio.kt:74`; `LioEngine.kt` `detect` (FILTERED → SILENT) | not in X-13's lifecycle; dropped by the owner | removed (no replacement); X-13 is the only candidate lifecycle | X-13 (7); OWNER-M-A-RES (6) | 14 / Lio candidate-source contract |
| `IGNORES_TO_MUTE = 2` (auto-mute a place after two ignored candidates) | `domain/lio/LioEngine.kt:247` | outside X-13 (7) and the V4 D3 amendment | none (retired under the Lio candidate-source contract) | X-13 (7); V4 D3 amendment | 14 |
| Lio `Evidence.USER_CONFIRMED` as a provenance value | `domain/lio/Lio.kt:184` | provenance spelling | CONFIRMED + source_kind USER_CONFIRMED | Freeze §9; X-13 (4) | 14 |
| Lio `returnAfterDays` / `returnNote` | `LioEngine.kt` (candidate) | off every surface (X-13 (3)) | — | X-13 (3) | 14 |
| `EventType` DEBIT / CREDIT / REFUND / STATEMENT / PAYMENT_FAILED | `domain/model/Event.kt:10` | no intent primitive | observation kinds (C-16) | spec §2, §5 | 10 |
| "Plan change ≤ 12 h → NOW" (`PLAN_CHANGES` = TRAVEL_CHANGE / MEETING_CHANGE) | `domain/engine/Attention.kt:59` (`AttentionPlanner.bucket`: `type in PLAN_CHANGES && age <= 12 * HOUR -> NOW`); `domain/engine/ModePolicy.kt:86` (`isTimeSensitive`) | uncited threshold: no signed source; not a product rule or owner parameter | owner decision required (AD-7 parameter route) or removal | OWNER-OD-A4 | 6 |

**Intent mapping** (from Part 2; DETECTED / WEAK / NONE per spec §28 item 3):

| Primitive | Code today | Detectability |
|---|---|---|
| INFORMATIONAL | default / `MESSAGE` / SMALL_TALK / ROUTINE_INFO | — |
| QUESTION | `AskDetector` (YOU_QUESTION) | WEAK |
| REQUEST | `AskDetector.isAsk`, `WORK_REQUEST` | DETECTED |
| REACH_OUT | [dio] `ReachOutLexicon` | DETECTED |
| FOLLOW_UP | — | NONE, derived |
| INVITATION | — | NONE, derived |
| COMMITMENT | — | NONE, derived |
| CANCELLATION | `EventPhase.CANCELLED` | WEAK in chats |
| RESCHEDULE | TRAVEL_CHANGE / MEETING_CHANGE / scheduleChange | WEAK in chats |
| COMPLETION | `EventPhase.COMPLETED` | NONE in chats |
| MENTION | [dio] `Mentions` | DETECTED |
| GROUP_DISCUSSION | GROUP_CHAT | DETECTED |
| CALL | isMissedCall / [dio] E3 | DETECTED |
| PAYMENT | UPI_REQUEST, BILL_DUE, CARD_DUE, EMI_DUE, AUTOPAY | DETECTED app / WEAK chat |
| SECURITY | OTP, SUSPICIOUS, securityAlert | DETECTED |
| DELIVERY | DELIVERY, RIDE | DETECTED |
| RENEWAL | [dio] DUE terms | DETECTED, promo-confounded |
| APPOINTMENT / REMINDER | APPOINTMENT, ReminderKind | DETECTED app / WEAK chat |

### 3.2 Stale HCA / NMF / DIO terminology

| Current term | Location | Why | Canonical replacement | Source | Stage |
|---|---|---|---|---|---|
| "delivery state" NOW / NEXT / HOLD / COUNT / QUIET / PHONE (owner's NMF proposal) | NMF / HCA drafts; NMF-A1 §1.12 | superseded by AD-1 | the AD-1 action set + delivery outcomes | AD-1, AD-14 | 1 |
| "PHONE" | NMF, HCA | no PHONE action | — | AD-1 | 1 |
| HCA "type line" O1 "AttentionType" carrier | `docs/HUMAN_COMM_ATTENTION_AUDIT_2026-10-08.md` §4 | adopted as NMF §5 / spec §18 | attention type (12) | AD-13, AD-14 | 5 |
| "E1 / E2 / E3 / E4", "U-a", "DD-1…DD-4" | DIO docs | internal labels | intents / persistence / ceiling terms | spec §1 | 1 (docs) |
| "reach-out ask", "KNOWN predicate" | DIO docs, [dio] code | — | REACH_OUT; identity state KNOWN | spec §4, §5 | 4 / 10 |
| "relevance.low demotion", "learned wait" | `HomeUiState.kt`; ADM-A | old calibration effect | bounded calibration | AD-8 | 8 |
| "level", "band", "points" as product terms | ADM-A, NMF-A1, docs | internal only | priority level (internal) | AD-9 | 1 (docs) |
| "NMF Phase A + B", "DELIVERY STATE" (as a pipeline stage), "SOURCE SIGNAL → DIGITAL EVENT → … → DELIVERY STATE" | `docs/NMF_CORE_INVENTORY_2026-10-08.md:1, :242, :435, :443`; `docs/NMF_DIO_INVENTORY_2026-10-08.md:184, :193` | the NMF pipeline is superseded by spec §0 | spec §0 stage names; AD-1 actions + delivery outcomes | AD-14 | 1 (docs) |
| `AttentionType` (SAFETY · PRIORITY · REACH_OUT · MENTION · PERSISTENT · EVENT · LEVEL), HCA option names O1–O4 | `docs/HUMAN_COMM_ATTENTION_AUDIT_2026-10-08.md:140-147` | the HCA draft list is superseded | NMF §5 twelve types | AD-13, AD-14 | 1 (docs) / 5 |
| HCA OD references (e.g. "HCA OD-6b") | `docs/ADM_DIO_FEASIBILITY_2026-10-09.md:168` | HCA ODs folded into NMF / spec | spec §4 (CONFIRMED, future contract) | AD-14 | 1 (docs) |
| "No second attention engine" | `docs/PHASE2D_SPEC_DRAFT.md:14` | "engine" (allowed in docs; banned on surfaces) | — (consistent with spec §0) | spec §0, §1 | — |
| "priority score capped at 55" | `docs/PHASE_2_BASELINE.md:72` | score vocabulary in docs | OTP is PROTECTED (safety path), not a capped score | AD-2, AD-9 | 1 (docs) |
| "relevance", `AttentionScore` / `AttentionValue` "value" | `AttentionValue.kt`; ADM-A | score-based ordering vocabulary | comparator + bounded calibration | AD-8, AD-12 | 8 / 9 |

### 3.3 User-visible strings (current wording; no string changed)

**Replacement texts are taken from the spec only.** "No spec text" = the spec gives none; changing the string is a
later stage's work, with wording approved by Phase 3.

| Current term | Location | Why | Canonical replacement | Source | Stage |
|---|---|---|---|---|---|
| "They're trying to reach you" | [dio] `Explainer.kt:77` | not hedged | "{Name} appears to be trying to reach you." | spec §17 | 5 |
| "Several messages from them in a short time" | [dio] `Explainer.kt:79` | type line | "{n} messages · {m} min" | NMF §5 | 5 |
| "You were mentioned" | [dio] `Explainer.kt:78` | type line | "Mentioned you" | NMF §5 | 5 |
| "They're trying to reach you. Riyo alerts for this only from saved contacts or people you set a rule for" | [dio] `Explainer.kt:167-168` | ceiling explanation | "Someone Riyo doesn't recognise appears to be trying to reach you. Riyo kept it quiet." | spec §17 | 5 |
| "From a saved contact" on group rows | [dio] `Explainer.kt:137` | PKG P4 | (removed per P4) | PKG | 4 |
| "Noted. Riyo will rank {who} a little lower. Want it gone for good?" | `ui/screens/NotificationDetailScreen.kt:402` | "Not useful" re-ranks and dismisses | Learned line "Riyo keeps this quieter because you marked three of these Not useful" / "Show as before" | spec §14; AD-10 | 8 |
| "Kept visible because it may affect your money or account"; "Came through your Quiet setting because it needs you" | `Explainer.kt:101, :104` | causal *because* | no spec text (C-4) | Freeze §18/§20 + AD-13 | 5 |
| "Moved to {Space} because you asked Riyo to always move {app} here." | `SpaceLearning.kt:94-96` | causal *because* | no spec text (C-4) | same | — (outside attention) |
| "A calm summary instead of checking?" (`HomeLive.kt:133, :142`); "Calm summary" (`SettingsScreen.kt:225`; `service/Outside.kt:133`); "Calm summary on…" (`NotificationCentreScreen.kt:197`; `SettingsScreen.kt:228`); "keep the shade calm…" (`SettingsScreen.kt:232`; `SrioLive.kt:211`); "Your calm stretch is starting" / "Plan Focus for my calm stretch." (`Outside.kt:242, :269`); "Calmest stretch" (`SrioLive.kt:182`) | as listed | stem *calm-* (OD-F10, "to confirm") | summary (OWNER-OD-A8; Phase 3 wording at M-b) | Freeze OD-F10 | 5 |
| "Fewer interruptions…" (`SrioChange.kt:323-329`); "~{n} interruptions" (`SrioLive.kt:175`); "…turned off or interrupted" (`service/TrustNotice.kt:36`) | as listed | stem *interrupt-* (M6) | no spec text | spec §17 (M6); OD-F10 | — (Master) |
| "Already interrupted for this", "Not worth an interruption", "{mode}: only safety interrupts" | `Foundations.kt:161-173` | stem *interrupt-*; unused in production | none (C-14) | M6 | — |
| "Productivity app" | `NotificationClassifier.kt:88` | stem *product-* | no spec text | OD-F10 | — |
| "not a label, a score or a diagnosis" (`SrioScreen.kt:726`); "it never keeps score" (`ui/people/RitualsUi.kt:97`) | as listed | the word *score* (in negation) | no spec text | spec §1 | — |
| "Important" (and other level labels) as the NOW row meta | `HomeFlow.thread()` meta = `ThreadSummary.levelLabel` | the level shown | type line (NMF §5) | AD-9, AD-13 | 5 |
| "1 new message" / "{n} new messages" | `Threads.kt:87`; `RelayPoster.kt:248` | counter-only card | one object per CI line (spec §18) | spec §18 | 5 |
| relay reasons "in Now", "at the safety floor", [dio] "urgent wording from someone Riyo doesn't know: counted, not alerted" | `RelayPolicy.kt:120`; [dio] :128-129 | *floor* / *ceiling* concepts | Diagnostics only [I: logged via PilotLog / Diagnostics, not on Home] | spec §1 | 6 |

---

## Part 4. Branch plan (approved order; expected events never pulled forward)

**Common to every code stage:**
- **Branch:** a single branch from current `main`, after the previous stage has landed.
- **Commits:** one concern per commit. The version bump goes in the last commit at the owner's rule (next 0.52.0 / 88
  per spec §28 item 9 and PKG P5).
- **Gate:** full gate (unit suite incl. native SQLite, lint, assembleDebug, assembleRelease).
- **Device validation:**
  - on the owner phone under the single-driver slot, with verified taps;
  - a foreground check (`com.riyo.app`) before every tap; in-app Back only, never hardware BACK;
  - detail reads only via Home rows or Centre → History;
  - before/after readings recorded in Android `docs/`;
  - protocol and the latest case outcomes: `Riyo-dio-v1/docs/DIO_V1_DEVICE_VALIDATION_2026-10-09.md` (Case 3 NT,
    Case 4 → P6, Case 5 PASS, Case 6 PASS, Case 7 INCOMPLETE).
- **Rollback:** revert that branch's merge (no schema anywhere, so no data migration to undo).
  - **Stage 2 exception (OWNER-H1):** rollback of stage 2 alone is not safe once NOT_A_PERSON rules exist.
    Stages 2 + 3 are one release window: revert both or neither. The first device install after the landing carries
    P2.
  - **Operator rule:** "roll forward with P2; never revert the stage 2 landing once Not-a-person rules exist".
- **Must remain untouched by every stage unless named:**
  - PD-4 / OD-1 seams: `Obligations.*`, the planner obligation branch, `ComingUp`, `HomeFlow` window placement,
    `billLinks` / `linkBills`, `billQuestion`, Decision 4 (e), `DEADLINE_GRACE`;
  - the DD-4 floor list (`HoldProtection`);
  - schema and migrations;
  - permissions;
  - iOS;
  - RIO / FIO / LIO / MIO / TIO domains;
  - **the DIO fence:**
    - `ReachOutLexicon` (stage 10 only);
    - `CommunicationThreads` N / W (owner only);
    - `ThreadResolver.threadId` (stage 11 only);
    - `Mentions` rules (stage 10 only);
    - the P6 pseudo-label list (evidence-only additions).
- **Regression set kept green throughout:**
  - `BillAcrossAppsTest` (10), `BillAutopayChainTest` (6), `Od1ObligationTest` (13);
  - `RelayPolicyTest`, `ContractV4FixesTest`, `ModeLifecycleTest`, `SourceLifecycleTest`, `AttentionLifecycleTest`,
    `OtpLifecycleTest`;
  - the Pull dashboard, PM-10, the Sleep priority path, OD-1 T-0 NOW, relay tags, bill-alert levels (ADM-A §8).

| Stage | Exact code areas | Prerequisites | Files expected to change | Tests required | Device validation (spec §27 rows; §28 item 8) | Rollback point | Branch / commit boundary | Must remain untouched |
|---|---|---|---|---|---|---|---|---|
| 3 · M-e P2 | rule action parsing | M-a approved; same release window as stage 2 (OWNER-H1) | `data/repository/NotificationRepository.kt` (`RuleEntity.toDomain`); tests | unknown-action parse; rollback read of NOT_A_PERSON | none required (no behaviour change for known values); smoke | revert the P2 commit | `adm-m-e-p2` (one commit) | everything else |
| 4 · M-e P1 / P3 | KNOWN predicate; AskDetector "pick up"; DUE promo test | stage 3 | `domain/engine/Senders.kt` (`Known`); `domain/engine/Asks.kt`; tests | `KnownPredicateTest` (MUTE/QUIET/EXCLUDE false); anchoring; renewal promotion; PD-4 | 19, 20, 21, 23, 49; DIO Cases 1–7 re-run (Case 3 only under OD-9; Case 7 only with a natural SMS) | revert the branch | `adm-m-e-p1p3` (P1, P3 separate commits) | relay, planner, PriorityEngine |
| 5 · M-b | type derivation; one reasoner; the Home type line; the shade type line | stage 4; OD-3 (RelayPoster) for the shade | `domain/engine/Attention.kt` (type on the plan); `Explainer.kt`; `Threads.kt` (`ThreadSummary`); `ui/HomeUiState.kt`; `ui/HomeFlow.kt`; `service/RelayPoster.kt` (if OD-3); tests | one type per family (12); reasons = codes fired; banned-word scan | 1, 26, 31, 40 | revert | `adm-m-b-type-reasoner` | decision logic (buckets, relay kinds) |
| 6 · M-c | the shared constraint pass; the guarded plan feeds the relay; policy/safety out of the points; AD-1 actions; PMC §5 split | stage 5; AD-3 effective with #48 | `domain/engine/Attention.kt`; `RelayPolicy.kt`; `ModePolicy.kt`; `PriorityEngine.kt` (rule step, floor); `data/repository/NotificationRepository.kt` (`relayDecision`); `ui/HomeUiState.kt`; tests | constraint order; UNKNOWN ≤ COUNT; policy beats mode; ALWAYS_REACHABLE vs ALWAYS_SURFACE; Pull; PM-10 / PM-13; Sleep; OD-1 T-0; bill levels | 1, 2, 19, 20, 22, 34, 40, 41, 47, 61 | revert | `adm-m-c-single-decision` | RelayPoster wording; calibration; comparator |
| 7 · M-d | UPDATE inside the 5-min gap | stage 6; OD-3 | `domain/engine/RelayPolicy.kt`; `service/RelayPoster.kt`; possibly `service/RiyoNotificationListener.kt` (`relay`); tests (+ instrumented relay test) | same-tag update; no duplicate; post-before-cancel; bundle exclusion | 32, 33, 53 | revert | `adm-m-d-update-b29` | planner; scoring |
| 8 · M-g | calibration bounds and reversibility | stage 7; V4 D3 amendment | `PriorityEngine.kt` (LearnedBehavior out of the sum); `data/repository/NotificationRepository.kt` (`setFeedback`, `bumpBehavior`, `decayed`, `forgetBehavior`); `AttentionValue.kt` (`RelevanceModel`); `ui/HomeUiState.kt`; `ui/screens/LearningScreen.kt`; `ui/screens/NotificationDetailScreen.kt` (chip effect); tests | safety never calibrated; policy beats learning; one-step bound; decay; daily cap; reset on policy removal; reversibility; bill levels | 49, 50 | revert | `adm-m-g-calibration` | constraint pass; comparator |
| 9 · M-h | comparator | stage 8 | `domain/engine/Attention.kt` (`leadOrder`, `defaultOrder`, flood guard); `ui/HomeUiState.kt` (sort); tests | comparator determinism; slot rows | 60, 61, 62 | revert | `adm-m-h-comparator` | NOW_LIMIT value (3) |
| 10 · M-f intents | intent vocabulary | stage 9; DP-5 / INT-DIO | `domain/engine/Asks.kt`, `TextSignals.kt`, `FinancialParser.kt`, `Mentions.kt` [dio], `EventThreads.kt`; tests | per-primitive detection; promotion confounds; never the user's text | 26, 31 | revert | `adm-m-f-intents` | windows; persistence |
| 11 · M-f windows | CI matching window; reopen with history | stage 10; AD-5 / AD-6 values | `domain/engine/Instances.kt`; `data/repository/NotificationRepository.kt` (`linkInstance`); `domain/engine/Threads.kt`; tests | inside / outside the window; reopen; expiry 48 h; Decision 4 (e) unchanged | 57 | revert | `adm-m-f-windows` | intents; persistence |
| 12 · M-f persistence | AD-7 / AD-7a routes | stage 11; DD-1a | [dio] `domain/engine/Threads.kt` (`CommunicationThreads`); `Attention.kt` (`reachEligible`); tests | DIO's ten AD-7a tests; volume → state not attention | 21, 32, 33 | revert | `adm-m-f-persistence` | windows |
| 13 · AD-15 | listener inline-reply guard | stage 12; Freeze §33 | `service/RiyoNotificationListener.kt` (`toRaw` MessagingStyle); tests | an inline reply gives no row (keyed on Person = self, never on name-in-text); mention rows carrying the user's name unchanged; P6 preserved; other rows unchanged | a device row recording an inline reply from WhatsApp (not in spec §27; C-17) | revert | `adm-ad15-listener-guard` | everything outside the listener |
| 14 · M-i | expected-event bridge | stages 1–13; X-13 Lio candidate-source contract; OD-F5; DP-8; an owner gate | per contract (not planned here) | contract rows 42–44 | none until DP-8 | revert | `adm-m-i-expected-events` | — (not planned) |

---

## 5. Conflicts for Master (flagged, not resolved)

| Id | Texts in tension | Detail |
|---|---|---|
| C-1 | PMC §3/§5 vs existing V4 behaviour and `RuleAction.EXCLUDE` | PMC: EXCLUDE = "left alone by Riyo (Pull-mode exception list), outside relay"; "Pull-mode exclusions = EXCLUDE". Code and settings: `RuleAction.EXCLUDE` = "never store notifications from this app" (privacy, `IngestPolicy.SKIP_EXCLUDED_APP`), while Pull exceptions are a separate `pullExceptions` set. One word, two existing meanings **Status: RESOLVED (owner, OWNER-M-A-RES).** |
| C-2 | PMC §2 / AD-11 type A "most protective wins on equal specificity" vs the PM-10 implementation | `RelayPolicy.isPriority` (:75-79): on an equal-specificity tie, PRIORITIZE wins. Code vs signed text; recorded for stage 6 |
| C-3 | spec §12.1 / conflict type B "floor beats anything" vs `PriorityEngine` "only muting that exact sender can [bury a safety item]" (:180-184) | Is a sender MUTE allowed to lower a safety-floor item in Riyo? (The relay keeps it on the phone either way, through HoldProtection) **Status: RESOLVED (owner, OWNER-M-A-RES).** |
| C-4 | spec §17 approved lines ("Because you asked Riyo to always let Dad reach you."; "Riyo kept this quiet because you asked it to during Focus.") vs Freeze §18/§20's banned causal verbs ("because"), which AD-13 extends to attention wording | Signed text vs signed text **Status: RESOLVED (owner, OWNER-M-A-RES).** |
| C-5 | spec §27 row 2 attention type **LEVEL** vs NMF §5 catalogue **INFORMATIONAL** | Which name is canonical? (AD-14 says the spec wins on overlap; NMF §5 is the catalogue the spec cites) |
| C-6 | Freeze §9 (three provenance values; "no second provenance state machine") vs Lio `Evidence { OBSERVED, INFERRED, USER_CONFIRMED }` and `AttentionLifecycle.Basis { CONFIRMED, TIME, NONE }` | X-13 (4) restates the Freeze mapping; the code enums remain |
| C-7 | Sequencing: PKG (P1–P5 implemented *before* the merge decision) vs FABLE-NMF-SEQ (P1 and P3 HELD; only P2 and P5 pre-merge) vs OWNER-M-A-SPEC order (stage 2 landing, then stage 3 P2, then stage 4 P1/P3) | Which order governs P1–P3 relative to the landing? **Status: RESOLVED (owner, OWNER-M-A-RES).** |
| C-8 | Confidence scales | DP-9 HIGH / MEDIUM / LOW / UNKNOWN vs spec §5/§8 DETECTED / WEAK / NONE for signals. Both appear in the spec; the brief names DP-9's |
| C-9 | AD-1 action set vs the Home zone LATER ("Further ahead") | Spec §13 maps NEXT to "TODAY / LATER buckets; Home zone NEXT" but names no LATER zone. Is LATER a presentation sub-zone of NEXT? |
| C-10 | PMC §3 QUIET "never NOW, never a relay alert; real events follow their lifecycle" vs the 2C V2 Quiet rule (`THROUGH_QUIET`: a real event comes through on its own merit) | Can a real event under a QUIET scope be NOW (e.g. a due-today bill)? **Status: RESOLVED (owner, OWNER-M-A-RES).** |
| C-11 | PMC §3 MUTE = NOT_SURFACE vs DD-4 / spec §12.1 (protected items may appear in NOW on Home) | A muted sender's protected item: NOT_SURFACE or PROTECTED-in-NOW? (overlaps C-3) **Status: RESOLVED (owner, OWNER-M-A-RES).** |
| C-12 | spec §17 lists `calibration_lowered` only | `LEARNED_UP` exists; AD-8 allows a one-step raise. Is "calibration_raised" an implied code? (no value invented here) |
| C-13 | AD-6 state list vs [dio] `ThreadState.REACHED` (shipped in `dio-v1`, used by `CommunicationThreads.derive`) | REACHED has no spec state; it is set for any relayed member (B02 review) |
| C-14 | spec §0 "no second engine" vs `InterruptionPolicy` (`Foundations.kt:115-180`, tested, no production caller) | Keep, retire, or fold into the decision? (also the banned stem *interrupt-*) |
| C-15 | X-13 (7) candidate lifecycle CANDIDATE / CONFIRMED / REJECTED / IGNORED / EXPIRED vs code `CandidateState.SILENT` (FILTERED strength → SILENT) | SILENT is not in the signed lifecycle **Status: RESOLVED (owner, OWNER-M-A-RES).** |
| C-16 | the spec §5 intent set vs `EventType` PAYMENT_FAILED (`ALWAYS_NOW` in the planner; financial, so protected by HoldProtection) and DEBIT / CREDIT / REFUND / STATEMENT | Which primitive, if any, do they map to (spec §2 calls `EventType` the observation kind)? **Status: RESOLVED (owner, OWNER-M-A-RES).** |
| C-17 | AD-15 (listener guard) vs spec §27 | No acceptance row covers an inline reply; the stage has no device row to validate against |

**Needing a Master or owner text decision** (Master's list, against the ids of the first draft):

| First-draft id | Id in this file | Topic |
|---|---|---|
| D-16 | C-1 | EXCLUDE: two meanings |
| D-18 | C-16 | EventTypes with no intent primitive (PAYMENT_FAILED, DEBIT, CREDIT, REFUND, STATEMENT) |
| D-20 | C-5 | LEVEL vs INFORMATIONAL |
| D-22 | C-8 | two confidence scales |
| D-28 | C-14 | `InterruptionPolicy` |
| D-29 | C-4 | causal *because* in the spec §17 lines vs the Freeze ban |

The remaining items (C-2, C-3, C-6, C-7, C-9 to C-13, C-15, C-17) are recorded for Master's review. C-2, C-3 and C-10
also have code consequences at stage 6.

## 5a. Owner resolutions (2026-10-09, OWNER-M-A-RES)

| Id | Owner resolution | Consequence in this plan |
|---|---|---|
| C-1 | AD-3 authoritative: EXCLUDE = left alone in Pull mode. Never used to mean "never store". The conflicting implementation concept is renamed at a later vocabulary review; no replacement symbol invented now | audit row stays; stage: later vocabulary review |
| C-3 / C-11 | DD-4 safety-floor applicability wins over MUTE: a qualifying floor event from a muted sender stays visible through the safety/protected path; MUTE still suppresses ordinary messages; DD-4 not expanded | stage 6 (constraint pass); test "muted sender, floor item visible via protected path" |
| C-4 | Approved AD-13 reason wording is valid when it restates an explicit user instruction; the ban applies to inferred causal claims about the user, intent, emotion or relationship. Wording clarification only | §3.3 "because" rows: the "you asked" lines are valid; the Explainer "because it may affect…" / "because it needs you" lines remain out of vocabulary (inferred cause) |
| C-7 | The M-a order governs: DIO V1 landing → P2 rollback safety → P1/P3. The earlier package note does not override it | Part 1 stages 2–4 and Part 4 rows 3–4: remove "or pre-merge" |
| C-10 | QUIET keeps ordinary communication quiet/visible and prevents NOW/relay interruption; a qualifying real event follows its own lifecycle and may reach NOW. QUIET is not an absolute block on event lifecycle | stage 6; §2.2 QUIET meaning gains this sentence |
| C-15 | Drop the code-only CandidateState.SILENT. X-13 is the only candidate lifecycle: CANDIDATE → question → CONFIRMED / REJECTED / IGNORED → EXPIRED. No second candidate state machine | §2.9 SILENT row → "DROPPED (owner)"; audit row stage 14 (or an earlier Lio gate): remove SILENT and the FILTERED → SILENT path |
| C-16 | PAYMENT_FAILED stays outside the DD-4 floor unless separately approved by an owner contract amendment; its current always-NOW behaviour is not authority | new audit row: AttentionPlanner ALWAYS_NOW for PAYMENT_FAILED → removed at stage 6; DEBIT/CREDIT/REFUND/STATEMENT = observation kinds, intent INFORMATIONAL by default |
| C-8 / C-5 / C-9 / C-12 / C-13 / C-17 / C-2 / C-6 | Master text and engineering dispositions (ledger FABLE-M-A-VERIFY-2): **C-2** the signed PMC tie rule (most protective) governs; code fix at stage 6. **C-5** fixed in the spec: INFORMATIONAL. **C-6** X-13 (4) mapping; Lio enum rename at stage 14. **C-8** fixed in the spec: DETECTED / WEAK / NONE is detectability, not confidence. **C-9** Home LATER is a presentation sub-zone of NEXT; no action. **C-12** calibration_raised = the extension of the existing LEARNED_UP code under spec §17; no new semantic. **C-13** REACHED = ATTENTION + delivery outcome; renamed at stage 11; dio-v1 may land with it. **C-17** fixed: acceptance row 65 added to spec §27 for AD-15 | — |
| C-14 | Retire the unused InterruptionPolicy at its approved stage (6) after confirming no runtime, reflection, serialization, generated-code or test dependency (FoundationsTest covers it: the test goes with the class) | stage 6 files: Foundations.kt, FoundationsTest |

---

**Completion:** the four parts and §5 are on disk at this path. No code, schema, runtime, string or config change was
made. The report goes to Master.
