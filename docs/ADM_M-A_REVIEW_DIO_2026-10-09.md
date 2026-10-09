# M-a stage map: DIO Phase review (2026-10-09)

Reviewed artifact: `docs/ADM_MIGRATION_M-A_STAGE_MAP.md` (498 lines, Parts 1, 1b, 2, 3, 4, §5, §5a; read in full on
disk 2026-10-09; owner resolutions OWNER-M-A-RES present in §5a). Reviewer: DIO Phase. Scope as routed by Riyo Master
(DIO_PENDING item 4 and the owner's routing brief): observation stages; collection boundaries (listener, MessagingStyle,
AD-15); DIO V1 contract alignment (E1–E4, DD-1…DD-4 incl. DD-1a, U-a); device-validation dependencies (Cases 3–7, spec
§27 rows incl. row 65); P2 rollback safety; P1/P3 sequencing per OWNER-M-A-RES item 4; code-home boundaries; DIO-specific
protected areas. Not reopened: AD-1…AD-16. No new semantics or symbols proposed. Code checked against `dio-v1` `640f5ca`
(plus docs `7fbb429`) and `main` `0f01d62` by direct read, not by recollection.

## Verdict

**PASS** for the DIO scope. No defect that invalidates the stage order, the vocabularies or the branch plan. Four text
amendments (A1–A4) are required so that the map carries facts established after it was written (device Cases 3–7 and the
approved fix P6); none changes a vocabulary, a stage, an AD or an owner resolution. One owner-visible hazard (H1) is
recorded for Master; it concerns the rollback statement, not the order the owner set.

## 1. Observation stages (Part 1b stages 1–4, 10–13; Part 1 stages 2–4, 10–13)

| Check | Result |
|---|---|
| Stage 1 SIGNAL code home (`RawNotification`, listener `onNotificationPosted` / `shouldCapture`, repost dedupe 6 h, `IngestPolicy`, coverage) | Correct. Device fact for the record (O5, Case 5): the 6-hour repost dedupe folds two WhatsApp missed calls with identical text into one row; an owner question for Phase 2, not a map defect. |
| Stage 2 OBSERVATION (`TextSignals`, classifier, `EventType`, `FinancialParser`, `Senders.kind`, hidden content) | Correct; "no single observation record" is accurate. |
| Stage 3 IDENTITY (`Known.of`, `AndroidContactLookup`, `senderIsContact`, sender / conversation rules) | Symbols correct. **Incomplete code home (A2):** the sender string that identity is computed on comes from `RiyoNotificationListener.toRaw` (MessagingStyle last-message `person.name`, `isGroupConversation`, `conversationTitle`). Device Case 4 showed identity breaking there, not in `Known.of`: WhatsApp Business posts mention notifications with the pseudo-person "📣 Mentioned you" and the member as a `<name>: ` text prefix, so the member is never KNOWN. The owner approved the listener pseudo-label rule (OWNER-DIO-CASE4-FIX, package item P6). The IDENTITY row must name `toRaw` as an input and P6 as part of the dio-v1 content. |
| Stage 4 INTENT (`AskDetector`, `ReachOutLexicon`, `Mentions`, `EventType`, `EventThreads`) | Correct. `Mentions` verified on device: matches the full profile name inside U+2068/U+2069 isolates. |
| Stage 5 CI (two objects, three identities, no AD-5 window) | Correct statement of today's code. |
| Stage 6 LIFECYCLE (incl. [dio] `ThreadState`) | Correct; C-13 (REACHED) dispositioned by Master. |
| Stage 10 M-f intents, 11 windows, 12 persistence, 13 AD-15 | Order, kinds and code homes correct. Stage 12 carries DD-1a correctly (volume → PERSISTENT state, COUNT unless an ask or policy; ask route 2 asks or 1 ask + 1 missed call within W). |

## 2. Collection boundaries (listener, MessagingStyle, AD-15)

- The map places every listener change in stage 13 and names Freeze §33 as its gate. Correct for AD-15. **A1/A2:** P6
  (approved) also changes `toRaw`, on `dio-v1`, before stage 2 lands. Stage 2's content list and stage 13's "preserved"
  column must both carry it, so that the AD-15 work does not undo the pseudo-label rule and the rule does not pre-empt
  the AD-15 guard.
- **A4 (clarification, no semantics):** the AD-15 guard identifies "the user" by the MessagingStyle `Person` (the
  self flag or the user's own name), never by the message text. Device evidence: the user's full name appears inside
  group message text whenever someone mentions them; a text-based guard would drop exactly the mention rows E4 needs.
- MessagingStyle `extractMessagingStyleFromNotification` is the single extraction point today (one `runCatching` block);
  the map's "~:390-410" range is right at `640f5ca` (lines 395–427 read).

## 3. DIO V1 contract alignment (E1–E4, DD-1…DD-4, DD-1a, U-a)

| Item | Map statement | Code at `640f5ca` | Device (Cases 1–7) |
|---|---|---|---|
| E1 reach-out (DD-2) | `ReachOutLexicon` ⊂ `AskDetector`; NOW without a level change | `Asks.kt`, `PriorityEngine` zero-point code, `reachEligible` | Case 1 PASS (trigger ambiguous: app-scope Prioritize rule) |
| E2 persistence (DD-1, DD-1a) | N = 3 / W = 15, state not attention unless ask or policy | `CommunicationThreads` constants; `reachEligible(known, persistent)`; Decision 4 (f) | Case 2 transition PASS; presentation INCOMPLETE (Home overwrite `HomeUiState.kt:160`, stage 5 territory, correctly placed) |
| E3 missed-call identity | call-category sender mapping | `toRaw` `"missed_call"` branch | Case 5 PASS both legs; row joins the person's thread |
| E4 mention (DD-2) | `Mentions`, KNOWN participant | correct | Case 4: recognition PASS, identity FAIL (pseudo-sender) → P6 approved |
| DD-3 KNOWN / U-a ceiling | `Known.of`; relay ceiling [dio] :128-129 | correct; planner gates on KNOWN first, relay clause is the second guard | Case 3 NOT TESTABLE on this phone (saved contact; app rule); device check moves to the M-c window under OD-9 (spec §28 item 8) |
| DD-4 safety floor | PROTECTED path, DD-4 list untouched | `HoldProtection`, `CODE` regex; no DIO change (git diff checked) | Case 6 PASS ×3 |
| DD-1a | stage 12 | docs `7fbb429` on dio-v1 | — |

Part 3.1's rows for the DIO symbols (`ThreadState.REACHED/SETTLED/LAPSED`, "Communication Thread", `reach`,
`surfacedNow`) and Part 3.3's DIO strings (Explainer lines 77–79, 167–168) are accurate against the code read today.

**Line-reference corrections (non-substantive, navigation only):** `Known` object is at `Senders.kt:110-120` (map:
104-119); `reachEligible` is at `Attention.kt:47`, `planWithGuard` at :103, `isSafetyCritical` at :212 (map cites
:213-221 and :272 for the reach symbols, which point at the safety-critical block instead); `RelayPolicy.isPriority` is
at :84 on dio-v1 (map :75-79 is the `main` position). Symbol names are right in every case.

## 4. Device-validation dependencies

- Stage 2's gate reads "Cases 3–7 evidence". Actual outcome (`Riyo-dio-v1/docs/DIO_V1_DEVICE_VALIDATION_2026-10-09.md`):
  Case 3 NOT TESTABLE (owner option c), Case 4 FAIL with root cause and approved fix P6, Case 5 PASS, Case 6 PASS, Case 7
  INCOMPLETE by the owner's rule (no legitimate renewal SMS). **A1:** stage 2's row must cite this record and P6, and its
  "Dependencies" must read "Cases 3–7 evidence as recorded; P6 landed with its two-branch test".
- Stage 4's device column "DIO Cases 1–7 re-run" must add: Case 3 only under the OD-9 rule-removal procedure (the phone's
  relayed chat app carries an app-scope Prioritize rule that masks E1/E3/E4 and makes U-a untestable); Case 7 only if a
  natural renewal SMS exists. (A1)
- Spec §27 row 65 (AD-15 acceptance, C-17) is present in the spec (read) and the map's stage 13 device column refers to
  it correctly. The other §27 row numbers quoted in Part 4 were not re-verified row by row in this review.
- Protocol facts from the device series that the branch plan's "Device validation" paragraph should state (A1): detail
  reads of rows not on Home go through Centre → History (Centre's IN RIYO rows open the source app); every tap is
  preceded by a foreground check; the owner's shade use interrupts sequences, so each sequence must be restartable.

## 5. P2 rollback safety and P1/P3 sequencing

- Sequencing: the map applies OWNER-M-A-RES item 4 (landing → P2 → P1/P3) in §5a and names it in stages 3–4. **Residual
  text:** stage 3's "Dependencies" and Part 4 row 3 still carry "or pre-merge per PKG, C-7"; §5a C-7 says to remove it.
  Mechanical, Master's edit.
- **H1 (owner-visible hazard, recorded, not a reopening):** `dio-v1` adds `RuleAction.NOT_A_PERSON` and stores it in rule
  rows. On `main` today `RuleEntity.toDomain` maps an unknown action string to MUTE (`getOrDefault(RuleAction.MUTE)`,
  the P2 target). The common rollback statement ("revert that branch's merge; no schema anywhere, so no data migration to
  undo") is therefore incomplete for stage 2: a revert of the DIO V1 landing *before* P2 has landed would read every
  "Not a person" rule the user created as MUTE and silently mute those senders. No schema is involved, but data semantics
  are. Options for Master/owner: (i) land P2 in the same release window as stage 2 with no device install between (keeps
  the owner's order, removes the hazard); (ii) keep the order and record the caveat in Part 4 with an operator note
  ("do not revert stage 2 after users have created Not-a-person rules; roll forward with P2 instead"). No DIO
  recommendation beyond recording it: the order is the owner's.
- P2 itself is correctly scoped: one file, one commit, the rollback-read test of `NOT_A_PERSON` is the right test.

## 6. Code-home boundaries and DIO-specific protected areas

- Code homes for stages 2–4 and 10–13 match the files on `dio-v1`. Stage 4's `Asks.kt` edit (anchor "pick up") must keep
  the invariant `ReachOutLexicon` ⊂ `AskDetector` (`ReachOutLexiconTest` enforces it); the map's "P" column says so.
- **A3:** the common "must remain untouched unless named" list has no DIO entry. Add: `ReachOutLexicon` (VERSION and
  entries; stage 10 only), `CommunicationThreads.PERSISTENCE_N` / `PERSISTENCE_W_MS` (DD-1 values; owner only),
  `ThreadResolver.threadId` identity (stage 11 only), `Mentions` matching rules (stage 10 only), the listener pseudo-label
  list (P6; additions only with device evidence, owner-visible). Stages 5–9 touch neighbouring files (`Attention.kt`,
  `Threads.kt`, `Asks.kt` adjacent) and need the explicit fence.

## 7. Amendments required (text only; for Master to apply or route to Phase 2)

| Id | Where | Change |
|---|---|---|
| A1 | Part 1 stage 2 and stage 4; Part 4 "Device validation" paragraph | Cite `DIO_V1_DEVICE_VALIDATION_2026-10-09.md`; record Case outcomes (3 NT, 4 → P6, 5 PASS, 6 PASS, 7 INCOMPLETE); add P6 to stage 2's content and gate; qualify "Cases 1–7 re-run" (OD-9 for Case 3; Case 7 natural SMS only); add the History-route and foreground-check protocol facts |
| A2 | Part 1b stage 3 IDENTITY | Add `RiyoNotificationListener.toRaw` (sender / `isGroupConversation` / title from MessagingStyle) as the identity input and name P6 (closed pseudo-label list) |
| A3 | Part 4 common "must remain untouched" list | Add the DIO fences listed in §6 |
| A4 | Part 1 stage 13 | Clarify: the AD-15 guard keys on the MessagingStyle `Person` (self), never on text containing the user's name; preserve P6 |
| — | Stage 3 / Part 4 row 3 | Remove the residual "or pre-merge" per §5a C-7 (already decided) |
| — | §3 line references | Optional corrections listed in §3 |

## 8. Not found

No contradiction with DD-1…DD-4, DD-1a, U-a or the Freeze in the DIO scope. No DIO vocabulary invented by the map beyond
the spec's. No stage pulls expected events forward. No DIO code path is assigned to a stage that would need a permission,
table, store or network change.

## 9. Revision 3 check (2026-10-09, direct read of the 510-line file)

A1 (stage 2 content + gate incl. P6, device record cited, stage 4 re-run qualified, Part 4 protocol facts), A2 (IDENTITY row names `toRaw` and the P6 list), A3 (DIO fences in the common untouched list), A4 (stage 13 keys on Person = self, P6 preserved), the "See H1" note and the [dio] line references are all applied as intended; the "or pre-merge" residue is gone from the stage rows. **PASS confirmed; no residual defect.**
