# DIO intent and agreement detection: specification (DRAFT FOR OWNER SIGN-OFF, 2026-10-09)

**Status:** specification only (DP-5). No code, no stage opened, no signed contract changed. Weekend item W3
(OWNER-WEEKEND-PROGRESS). Input for ADM stage M-f (Part 1 stages 10–12 of `ADM_MIGRATION_M-A_STAGE_MAP.md`) and for the
OD-A2 revisit (OWNER-OD-A2: "revisit only when the DIO intent specification supplies evidence").

**Author:** DIO Phase. **Authorities, in force:** AD-4 (OWNER-AD-4: 18 primitives, one primary intent per signal,
lexicon-and-structure rules EN + Hinglish, DIO-owned, no LLM, never the user's own text, DETECTED / WEAK / NONE, four
read-time derivations, RENEWAL promotion guard); AD-5 (OWNER-AD-5: continuation by primitive family; 6 h direct, same
local day for groups; topic never judged, text similarity never used); AD-15 (OWNER-AD-15: the user's own MessagingStyle
messages are dropped before classification; RESPONDED only from dispositions; DP-19 unconditional); DD-1 / DD-1a
(persistence N = 3 / W = 15 min, ask route); DD-2 / DD-3 (reach eligibility from REACH_OUT and MENTION, KNOWN only);
DP-1…DP-16 (OWNER-INTEL-DP1-16; DP-9 confidence vocabulary, DP-16 money requests are intent only); OD-A2 (rejected for
now); Freeze §3 / §29 and B7 (user-written text is never analysed); Freeze §10 (absence is never evidence).

**Code baseline:** `dio-v1` `c5b0122` (0.52.0 / 88). Paths relative to `app/src/main/java/com/riyo/app/domain/engine/`
unless stated.

**What this document decides:** nothing. It specifies how each of the 18 approved primitives is detected, graded and
derived, using only the closed vocabularies already signed. Every lexicon entry that is not in today's code is marked
**PROPOSED** and needs owner sign-off before M-f implements it (AD-4: "a missing primitive returns to the owner as a
separate decision"; lexicon additions follow the ReachOutLexicon precedent of owner approval).

---

## 1. The boundary (what detection may read)

| Rule | Source | Consequence for detection |
|---|---|---|
| **B1. Other party only.** Only text the counterpart wrote is analysed. | DP-19; AD-15; Freeze §3 / §29; B7 | A MessagingStyle message whose Person is the user is dropped by the listener before any detector runs (AD-15, stage 13). No detector reads `style.user` messages, quick replies, drafts or the user's typed text anywhere. |
| **B2. Agreement only from the other party.** COMMITMENT and COMPLETION in chats are the counterpart's acceptance or report. | DP-19 (unconditional per AD-15) | The user's "yes", "ok", "done" are never read. The user's engagement exists only as a V4 Decision 2 disposition (RESPONDED, AD-15 (2)). |
| **B3. Silence is never evidence.** | Freeze §10; DP-1 | No primitive, derivation or state is inferred from the absence of a message ("no reply = declined" is forbidden). FOLLOW_UP needs a counterpart message; RESOLVED by "no further ask" is forbidden. |
| **B4. Redacted or hidden content gives NONE.** | `TextSignals.isHidden` (`HIDDEN`, TextSignals.kt:93) | Android 15+ "Sensitive notification content hidden" and similar: every text primitive is NONE; structural primitives (CALL, GROUP_DISCUSSION) and protected classification still apply. |
| **B5. Group summaries never reach detection.** | listener `shouldCapture` (`FLAG_GROUP_SUMMARY`); `GroupSummaries` | "3 new messages" wrappers carry no intent. |
| **B6. Moment text and labels are never analysed.** | CLAUDE.md non-negotiables; B7 | Out of scope by construction: detection reads notification rows only. |
| **B7. Pseudo-senders are resolved first.** | P6 (OWNER-P6-AUTH; `PseudoSenders`, RiyoNotificationListener.kt) | Mention notifications carrying "📣 Mentioned you" are re-attributed to the member before detection; the stored text no longer carries the `<name>: ` prefix. Detection never sees the pseudo-label as a person. |
| **B8. No identity from text.** | DP-6; DP-20 | Detection never sets KNOWN, actor class or relationship. A detected intent is a signal only; reaching the user is the planner's and the relay's decision (DD-2, DD-3). |

## 2. Grades (detectability, not confidence)

| Grade | Meaning | Not to be confused with |
|---|---|---|
| **DETECTED** | a closed lexicon rule fired together with its required structure (scope, position, companion token) | DP-9 confidence HIGH / MEDIUM / LOW / UNKNOWN (a property of a claim shown to the user) |
| **WEAK** | a partial rule fired: a marker without its structure, or a structure without its marker | Lio strength STRONG / MODERATE / FILTERED (X-13 item 4) |
| **NONE** | nothing fired; the signal is INFORMATIONAL by residual | UNKNOWN (never a grade; content hidden is NONE with `contentHidden`) |

Grades are per signal and per primitive. They are internal (Diagnostics only, spec §1). A WEAK grade never makes a
signal NOW-eligible on its own; eligibility stays with DD-2 (REACH_OUT and MENTION, both DETECTED, from a KNOWN sender)
and DD-1a (persistence with an ask in the sequence).

## 3. Two layers and one primary intent

**Layer 1, per signal (scoring time or read time, pure):** rules over `title`, `text`, `androidCategory`, `event`,
`conversation` kind and `contentHidden`. Fourteen primitives live here.

**Layer 2, per Communication Instance (read time only, over the CI's ordered members):** FOLLOW_UP, INVITATION,
COMMITMENT and chat COMPLETION (AD-4). They need the previous counterpart intent in the same CI, so they can never be
computed from one row alone and are never stored (ADM-DIO §7: no storage; the thread model is derived).

**Primary intent per signal (PROPOSED precedence; deterministic):** when several Layer 1 rules fire on one signal, the
primary is the first in this order:

SECURITY > CALL > PAYMENT > CANCELLATION > RESCHEDULE > MENTION (groups only) > REACH_OUT > REQUEST > QUESTION >
DELIVERY > RENEWAL > APPOINTMENT / REMINDER > GROUP_DISCUSSION > INFORMATIONAL.

Rationale: safety-relevant and structurally certain primitives first; a group mention outranks the ask family because
in groups the ask family is not a reach signal (DD-2: REACH_OUT is a direct-chat signal); among asks, the narrower
primitive wins (REACH_OUT ⊂ REQUEST-family, the subset law of ReachOutLexicon v1). Layer 2 derivations replace a
Layer 1 primary only where §5 says so. Secondary detections stay available as reason codes for explanation, never for
importance.

**Urgency is a modifier, never an intent** (AD-4): `URGENT` / `HI_URGENT` (TextSignals.kt:75, :117) is counted on the
signal; it changes no primitive and no grade. EMERGENCY_CANDIDATE is the safety-floor evaluation (AD-2), not an intent.

## 4. The eighteen primitives (Layer 1 rules; Layer 2 marked)

Legend: **Code today** = what exists on `c5b0122`. **Rule** = the detection rule M-f implements (existing parts cited,
new parts PROPOSED). **Scope** = where it may fire. EN / HI = English / Hinglish.

| # | Primitive | Grade (target) | Code today | Rule | Scope | Known negatives and confounds |
|---|---|---|---|---|---|---|
| 1 | INFORMATIONAL | residual | `SMALL_TALK` (TextSignals.kt:96), `ROUTINE` (:103) | fires when no other primitive fires; never "detected" positively | all | — |
| 2 | QUESTION | WEAK | `AskDetector` YOU_QUESTION: ends "?" + a you-word (Asks.kt:37) | text ends with "?" AND contains a you-word (EN you/u; HI tum/aap/tu) → WEAK. PROPOSED HI question words (kya, kab, kahan, kaise, kaun, kyun) + "?" → WEAK | direct chats; groups only with MENTION | rhetorical questions; questions about third parties ("did Ravi call?"); never DETECTED (no structure distinguishes a real question) |
| 3 | REQUEST | DETECTED | `AskDetector.EN` / `.HI` (Asks.kt:25–36), `WORK_ACTION` (:87), `HI_ACTION` (:119) | an imperative or ask verb from the closed lists at clause start, or "can/could/will you" + verb → DETECTED. PROPOSED verbs: send, share, bring, forward; HI bhej, le aana, de dena, karo (as clause-final imperative) | direct chats; groups only with MENTION; work apps | "please find attached", newsletters ("check out"), promotions ("shop now": `PROMO` guard) |
| 4 | REACH_OUT | DETECTED | `ReachOutLexicon` v1 (Asks.kt:55–70; EN :61, HI :65), `Reason.REACH_OUT_ASK` | as v1, unchanged. Any addition ("where r u", "reply", "online?") only by owner lexicon decision | direct chats only (DD-2) | "call me later" (still REACH_OUT, pinned in ReachOutLexiconTest); missed-call wording is CALL, not REACH_OUT |
| 5 | FOLLOW_UP | **Layer 2**, WEAK at best | none | a counterpart signal in an open CI whose previous counterpart primary is in the ask family (QUESTION, REQUEST, REACH_OUT, FOLLOW_UP), not separated by a disposition, AND (a) PROPOSED nudge lexicon: EN "did you see", "any update", "still waiting", "gentle reminder", "??", "hello?"; HI "dekha?", "kuch pata chala?", "reply karo", "bolo na" → WEAK; or (b) a repeat of the ask family inside W = 15 min → WEAK | direct chats | a new, different ask (that is the ask primitive itself, Decision 4 (d)); never from time passing (B3) |
| 6 | INVITATION | **Layer 2**, NONE today, WEAK at best | partial: "are you (free\|coming\|available\|around)" is REQUEST (Asks.kt:27) | PROPOSED: a counterpart signal with a proposal marker (EN "join us", "come over", "let's meet", "lunch?", "dinner?", "coffee?", "you coming?"; HI "chalein?", "aa rahe ho?", "milte hain?", "plan?") AND a time or place token (`DateReader`, Parsing.kt:32; `HI_TIME`, TextSignals.kt:116; `OCCASION`, :104) → WEAK. Without the token → INFORMATIONAL | direct chats; groups only with MENTION | event announcements in groups ("party at Rahul's Sunday" is GROUP_DISCUSSION); promotions ("join our sale": `PROMO` guard); social apps (`SOCIAL_LOW`, :88) |
| 7 | COMMITMENT | **Layer 2**, NONE for acceptance; WEAK at best for self-commitment | none; "yes / ok / sure / haan / theek hai" are `SMALL_TALK` (:96) | **Acceptance of a proposal is NONE by construction:** the proposal being accepted is usually the user's own message, which B1 forbids reading, so "ok" can never be tied to it. Only the narrow form is specifiable: the counterpart commits unprompted with a time. PROPOSED marker EN "I'll / I will … " + time token; HI "main … (unga\|ungi\|ga\|gi)" + time token ("kal 10 baje aa jaunga") → WEAK | direct chats | "ok" alone stays INFORMATIONAL; the counterpart's "ok" to the counterpart's own question; any reading of the user's text |
| 8 | CANCELLATION | WEAK (chats), DETECTED (event apps) | `SCHEDULE` cancel(l)ed (:80), `HI_SCHEDULE` (:118), `EventPhase.CANCELLED` | event apps: existing event stages → DETECTED. Chats: PROPOSED EN "can't make it", "not coming", "won't be able to", "never mind", "drop it", "call off"; HI "nahi aa paunga", "cancel karte hain", "rehne do", "chhodo" → WEAK | all; chats WEAK only | "cancel" inside a promotion ("cancel anytime": `PROMO` guard); "cancelled" for a refund (`REFUND` / `CREDIT`, PAYMENT family) |
| 9 | RESCHEDULE | WEAK (chats), DETECTED (event apps) | `SCHEDULE` rescheduled / moved to / postponed (:80), `HI_SCHEDULE` shift / postpone / prepone (:118) | event apps: existing → DETECTED. Chats: a reschedule marker (existing + PROPOSED "can we do", "instead", "push to", "shift to", HI "kal karein?", "baad mein karte hain") AND a time token → WEAK | all | delivery delays ("delayed": DELIVERY family when `ORDER_EVIDENCE` fires) |
| 10 | COMPLETION | DETECTED (events) / **Layer 2** WEAK (chats) | `EventThreads` terminal stages, `EventPhase.closes`, `RIDE_COMPLETED` (:106) | events: existing. Chats (Layer 2): a counterpart report word (EN done, sent, paid, reached, finished, booked; HI ho gaya, bhej diya, pahunch gaya, kar diya) in a CI whose previous counterpart primary is REQUEST or REACH_OUT **made by the counterpart** → **cannot be "completion of the user's request"** (B1: the user's request is unread). PROPOSED narrow form: completion of an **event** the counterpart reported earlier in the CI (counterpart said "I'll send it", later "sent") → WEAK | direct chats | "done" as small talk; "paid" in bank SMS is PAYMENT (DEBIT), not COMPLETION |
| 11 | MENTION | DETECTED | `Mentions` (Mentions.kt:23), `Reason.MENTIONED_YOU`; P6 sender resolution | as is (full profile name ≥ 3 chars, isolates stripped, "@you", "mentioned you") | groups | partial names, other names (pinned in MentionTest) |
| 12 | GROUP_DISCUSSION | DETECTED (structural) | `conversation.isGroup` | a group signal with no MENTION and no event | groups | — |
| 13 | CALL (incoming / missed) | DETECTED (structural) | `androidCategory` call / missed_call; `RelayPolicy.isMissedCall`, `isCallWording`; E3 sender mapping | as is. Incoming calls are never relayed (protected path); missed calls join the person's CI (E3) | all | O5: repeated missed calls with identical text dedupe to one row (Phase 2 owner question) |
| 14 | PAYMENT (request or due) | DETECTED (apps) / WEAK (chats) | `FinancialParser`; `EventType` UPI_REQUEST, BILL_DUE, CARD_DUE, EMI_DUE, AUTOPAY; `DUE` (:73), `AMOUNT` (:68) | apps: existing events. Chats: an amount (`AMOUNT`) AND an ask (REQUEST or REACH_OUT rule) → WEAK. DP-16: intent only; Mio owns transactions; never "who owes whom" | all | promotions with prices (`PROMO`); DEBIT / CREDIT / REFUND / STATEMENT are observation kinds, intent INFORMATIONAL by default (OWNER-M-A-RES C-16) |
| 15 | SECURITY (code, fraud, authentication) | DETECTED | `OTP` (:78), `SECURITY` (:76), `DISPUTE` (:90), SUSPICIOUS event | as is; redacted codes stay protected with intent NONE (B4) | all | marketing "secure checkout" (no rule fires) |
| 16 | DELIVERY | DETECTED | `DELIVERY` (:81) + `ORDER_EVIDENCE` (:83) / `CARRIER` (:84), `EventThreads` stages | as is: a delivery word needs order evidence or a carrier | apps | `MARKETING_DELIVERY` (:86) guard ("free delivery", "delivered in 10 min") |
| 17 | RENEWAL | DETECTED, promotion-confounded | `DUE` terms renewal / renew by / expires on (:73, DIO V1) | a renewal term AND not `PROMO` AND (an amount or a date or a known service sender) → DETECTED; renewal term with `PROMO` → INFORMATIONAL. The promotion guard is mandatory (AD-4; P3) | apps, SMS | "renew your membership and save 20%", "expires on" in offers |
| 18 | APPOINTMENT / REMINDER | DETECTED (apps) / WEAK (chats) | calendar category, APPOINTMENT event, `OCCASION` (:104), `DateReader`, `ReminderKind` | apps: existing. Chats: an occasion word AND a time / date token → WEAK | all | exam results, newsletters with dates (`ROUTINE`, `PROMO` guards) |

**Consequences that stand out (evidence for OD-A2, §8):**
- COMMITMENT and chat COMPLETION, in the sense "the counterpart accepted / completed what the user asked", are
  **undetectable by construction** under DP-19 and AD-15: the user's half of the exchange is never read. Only their
  self-contained, counterpart-initiated forms are specifiable, at WEAK.
- INVITATION has a WEAK rule at best; no structure distinguishes an invitation from an announcement or a plan mention.
- FOLLOW_UP is WEAK and strictly CI-bound; it never arises from time passing.

## 5. Read-time derivations (Layer 2)

Computed over the CI's members (oldest first), after AD-15 removal and P6 resolution, never stored. Inputs per member:
Layer 1 primary, grade, `postedAt`, disposition state, conversation kind. Determinism: the same members in the same
order give the same result (no clock other than the members' `postedAt` and the injected `now`).

| Derivation | Fires on member *m* when | Effect | Never |
|---|---|---|---|
| FOLLOW_UP | §4 row 5; the previous counterpart primary in the same open CI is in the ask family; no disposition between them | *m*'s primary becomes FOLLOW_UP (WEAK); the ask family continues (AD-5 continuation) | from silence; across a disposition; across apps |
| INVITATION | §4 row 6 marker + time / place token on *m* | primary INVITATION (WEAK) | from group announcements without MENTION; from promotions |
| COMMITMENT | §4 row 7 narrow form only (counterpart self-commitment with a time) | primary COMMITMENT (WEAK) | from the user's text; from "ok" alone; as an answer to the user's proposal (unreadable, B1) |
| COMPLETION (chat) | §4 row 10 narrow form (counterpart reports completing what the counterpart earlier said they would do) | primary COMPLETION (WEAK); may support RESOLVED only together with a user disposition, never alone | as "the user's request was done" (unreadable, B1) |

**Relation to persistence (DD-1a):** the ask family for the ask route is {QUESTION, REQUEST, REACH_OUT, FOLLOW_UP};
two ask-family members within W, or one ask + one missed call within W, reach PERSISTENT. Only DETECTED REQUEST /
REACH_OUT and WEAK QUESTION / FOLLOW_UP count; INVITATION, COMMITMENT and COMPLETION do not.

**Relation to CI continuation (AD-5):** primitive families for "same family" continuation (PROPOSED grouping, no new
symbol): ask family {QUESTION, REQUEST, REACH_OUT, FOLLOW_UP}; plan family {INVITATION, RESCHEDULE, CANCELLATION,
COMMITMENT, APPOINTMENT / REMINDER}; money family {PAYMENT, RENEWAL}; call family {CALL}; each other primitive its own
family. AD-5's named continuations (FOLLOW_UP, REACH_OUT after QUESTION, CALL after messages) are already inside these.

## 6. Promotion and other confounds (closed guard list)

| Guard | Rule | Primitives it suppresses |
|---|---|---|
| `PROMO` (TextSignals.kt:79) | any match → the promotional reading wins | REQUEST, INVITATION, CANCELLATION, PAYMENT (chat), RENEWAL, APPOINTMENT (chat) |
| `MARKETING_DELIVERY` (:86) | delivery marketing phrases | DELIVERY |
| `SOCIAL_LOW` (:88) | social-app activity | INVITATION, MENTION (non-profile) |
| `ROUTINE` (:103) | balances, statements | PAYMENT, APPOINTMENT |
| `HIDDEN` (:93) | content hidden | every text primitive → NONE |
| business / app senders (`Senders.kind` BUSINESS, APP, SYSTEM; NOT_A_PERSON rule) | not a person | REACH_OUT, QUESTION, FOLLOW_UP, INVITATION, COMMITMENT (person-only primitives) |

Guards never raise a primitive; they only stop one. A guarded signal is INFORMATIONAL unless a structural primitive
(CALL, SECURITY, DELIVERY with order evidence) applies.

## 7. Integration points (M-f; no change outside them)

| Where | What M-f does | What stays |
|---|---|---|
| `Asks.kt` | REQUEST / QUESTION lexicon additions after sign-off; ReachOutLexicon untouched unless the owner adds terms (DIO fence) | subset law REACH_OUT ⊂ REQUEST-family |
| `TextSignals.kt` | chat CANCELLATION / RESCHEDULE / INVITATION / FOLLOW_UP markers after sign-off | existing regexes, PD-4 signals, `DUE` terms |
| a read-time classifier (new pure function over a row) | Layer 1 primary + grade | no storage, no schema |
| `Threads.kt` (`CommunicationThreads`) | Layer 2 derivations over members | N = 3 / W = 15 (owner only), `ThreadResolver.threadId` (stage 11 only) |
| reason codes | primaries may be exposed as Diagnostics codes; no new user string without Phase 3 wording | AD-13 banned words; type lines per NMF §5 |
| listener | AD-15 guard keyed on MessagingStyle Person = self (stage 13); P6 preserved | everything else |

## 8. OD-A2 revisit: what this specification supplies

OD-A2 asked for "evidence for detection, precedence and wording" before Invitation, Commitment, Work Request or Travel
become attention types. From §4–§5:

| Candidate type | Detection evidence | Assessment |
|---|---|---|
| Invitation | WEAK only (marker + time / place token); no structural distinction from announcements | **does not meet** "reliable detection evidence"; keep as a composition (REQUEST / APPOINTMENT) |
| Commitment | NONE by construction for acceptance (DP-19); WEAK only for unprompted self-commitments with a time | **does not meet**; and a Commitment type would invite reading the user's half, which B1 forbids |
| Work Request | REQUEST is DETECTED; work context is `WORK_CONTEXT` / `WORK_ACTION` | already covered by REQUEST + the work Space; no new type needed |
| Travel Event | RESCHEDULE / CANCELLATION DETECTED in event apps; ride / flight stages exist | already covered by intents + event stages, as OWNER-OD-A2 said |

**Recommendation for the revisit: no change to OD-A2 (keep rejected).** No candidate type gains reliable detection from
this specification. C-5 (LEVEL vs INFORMATIONAL) is unaffected: INFORMATIONAL is the residual primitive here, which
supports INFORMATIONAL as the catalogue name.

## 9. Test families (required before M-f lands; spec §27 mapping)

| Family | What it pins |
|---|---|
| T-I1 per primitive, per language | for each of the 18: EN and HI positives at the stated grade, and negatives (one table per primitive, synthetic text only) |
| T-I2 subset and precedence | REACH_OUT ⊂ REQUEST-family; the §3 precedence on multi-match signals; MENTION outranks asks in groups only |
| T-I3 guards | each §6 guard suppresses exactly its primitives; a guarded signal falls back to INFORMATIONAL or a structural primitive |
| T-I4 urgency is not intent | urgent words change no primitive and no grade (AD-4 negative urgency tests) |
| T-I5 boundary | an AD-15 self message yields no row and no primitive; P6 resolution precedes detection; hidden content → NONE; group summaries never classified |
| T-I6 Layer 2 derivations | FOLLOW_UP only after an ask-family counterpart member with no disposition between; INVITATION needs the token; COMMITMENT and chat COMPLETION only in their narrow forms; none from silence; determinism under member order |
| T-I7 persistence interplay | DD-1a ask route counts only the ask family at the stated grades; volume-only gives PERSISTENT state, COUNT attention |
| T-I8 continuation families | AD-5 continuation by §5 families; never across apps; topic and text similarity never used |
| T-I9 device mapping | Cases 1 (REACH_OUT), 2 (persistence), 4 (MENTION after P6), 5 (CALL), 6 (SECURITY), 7 (RENEWAL, when a natural SMS exists) |

## 10. Items for owner sign-off (recommend, not decide)

1. The PROPOSED lexicon entries in §4 (rows 2, 3, 5, 6, 7, 8, 9, 10), per language, as a closed list.
2. The §3 primary-intent precedence.
3. The §5 primitive families used for AD-5 continuation.
4. The narrow forms of COMMITMENT and chat COMPLETION (counterpart-initiated only), or dropping both to NONE.
5. The OD-A2 revisit recommendation in §8 (no change).

## 11. Not in scope

Attention types, type lines and user wording (NMF §5, Phase 3); importance, points or levels (intents are signals);
identity, actor class or relationship (DP-6, DP-20); expected events (M-i, X-13, OD-F5); any storage or schema;
iOS (Dio is SOURCE_UNAVAILABLE there).
