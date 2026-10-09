# DIO V1 pre-merge package, update after device Cases 1–7 (2026-10-09)

Status: DIO Phase record for Riyo Master; **no code**. Baseline: ledger OWNER-DIO-PACKAGE (P1–P5, H1–H4), amended by
OWNER-M-A-RES item 4 (order: DIO V1 landing → P2 → P1/P3), FABLE-RAHUL-DECISION-1 item 4 (P4 superseded by the Human
Communication Attention Contract), FABLE-NMF-SEQ item 1 (P1/P3/P4 held until the NMF model; P2 and P5 remain pre-merge
mechanics). Evidence: `DIO_V1_DEVICE_VALIDATION_2026-10-09.md`.

## 1. Package items, current state

| Item | Content | State after the device series |
|---|---|---|
| P1 | KNOWN = contact-with-recognition or a positive rule only; MUTE / QUIET / EXCLUDE never grant reach; tests | HELD (NMF); **new input from Case 4 (§3)**: KNOWN for a group member depends on the sender identity the listener extracts, which WhatsApp does not supply on mention notifications. P1 must say what KNOWN means when the member identity is only in the text. |
| P2 | unknown `RuleAction` defaults to no action, not MUTE (rollback safety) | pre-merge mechanics, unchanged; first after landing per OWNER-M-A-RES 4 |
| P3 | anchor "pick up"; keep DUE renewal terms with a promotion-not-obligation test; PD-4 tests green | HELD (NMF). Case 7 INCOMPLETE adds no device evidence for the DUE terms; unit coverage stands. |
| P4 | Explainer wording | SUPERSEDED by the HCA contract (Master). Case 2 and Case 4 presentation facts recorded in §4. |
| P5 | version 0.52.0 / build 88 in the last commit, no install until authorised | unchanged; the phone still runs 0.51.1 / 87 = `640f5ca` under the PD-4 number (see validation §A) |
| H1–H4 | Phase 3 hygiene | unchanged |
| **P6 (new)** | Listener pseudo-label sender rule for chat-app mention notifications (§3), with its two-branch regression test | **APPROVED** by the owner (OWNER-DIO-CASE4-FIX, 2026-10-09); code only on Master's explicit go, after the M-a review |

## 2. Gap G1: U-a has no device evidence (Case 3 NOT TESTABLE)

- Fact: on this phone every relayed chat app carried an app-scope Prioritize rule and the only "unknown" sender available
  was a saved contact. The narrow unknown-sender ceiling (DD-3, U-a) was therefore never exercised on device.
- Evidence standing: `UnknownCeilingTest`, `DioV1MatrixTest` (unit, green at `640f5ca`).
- Owner decision OWNER-DIO-CASE3 (option c): accepted; device check moves to the **M-c validation window** under the OD-9
  rule-removal procedure (spec §28 item 8). Pre-merge requirement: none beyond recording the gap here.

## 3. Finding F1: WhatsApp mention notifications carry a pseudo-sender (Case 4)

- Observed (detail of the 11:10 row, exact bytes): sender `📣 Mentioned you`; text `R Shaik: @⁨Riyaz Shaik⁩ hey bro`;
  conversation "Family group" (group flag true); reason codes include MENTIONED_YOU (quiet Explainer line present); level
  Low; relay BUNDLE; never NOW. Reproduced three times (10:48, 11:03, 11:10) with no app rule on WhatsApp Business.
- Mechanism: `RiyoNotificationListener.toRaw` takes `sender` from the MessagingStyle last message's person name; WhatsApp
  Business sets that person to the label "📣 Mentioned you" and puts the real member as a `<name>: ` prefix in the text.
  `contacts.isContact("📣 Mentioned you")` is false → no KNOWN_CONTACT → `Known.of` false → `reachEligible` false → not NOW →
  `RelayPolicy` BUNDLE "a group chat". The matcher, the group flag and the profile-name plumbing are correct.
- Impact: E4 cannot reach the user on WhatsApp Business (very likely WhatsApp as well). Identity side effect: History and
  any sender-keyed surface attribute the row to "📣 Mentioned you".
- Owner options (sent 2026-10-09): (a) listener rule: when the person name is one of an explicit list of app
  pseudo-labels and the text starts with `<name>: `, use `<name>` as sender and strip the prefix; (b) same derivation for
  the KNOWN lookup only, stored sender unchanged; (c) record as a known limitation.
- **Owner decision OWNER-DIO-CASE4-FIX (2026-10-09): option (a) APPROVED.** Approved item **P6** of this package:
  - Rule: when the MessagingStyle last-message person name is in the closed pseudo-label list below AND the message text
    starts with `<name>: ` (a non-empty name, a colon, a space), the listener takes `<name>` as the sender and stores the
    text without that prefix. No inference beyond those two facts. No new permission, store or schema. History and every
    sender-keyed surface follow the corrected sender.
  - **Closed pseudo-label list (owner-visible; additions only with evidence from a real notification):**
    `📣 Mentioned you` for `com.whatsapp` and `com.whatsapp.w4b` (observed 2026-10-09 on WhatsApp Business, Android 16).
    Localisations: none yet; each is added only when observed on a device, with the app, locale and date recorded here.
  - Sequencing: one commit, test first, on `dio-v1`, **only on Master's explicit go** after the M-a review; not pre-merge
    mechanics; lands before the DIO V1 landing decision is taken against the NMF model.
- **Regression test (approved with the fix; both branches):**
  `ListenerSenderTest` / new `DioV1MatrixTest` row. Given a `RawNotification` with `packageName = com.whatsapp.w4b`,
  `isGroupConversation = true`, `title = "Family group"`, `sender = "📣 Mentioned you"`, `text = "R Shaik: @⁨Riyaz
  Shaik⁩ hey bro"`, `profileName = "Riyaz Shaik"`, contacts containing "R Shaik":
  assert sender resolves to `R Shaik`; text to `@⁨Riyaz Shaik⁩ hey bro`; codes contain MENTIONED_YOU and
  KNOWN_CONTACT; `Known.of` true; `reachEligible` true; bucket NOW; relay ALERT once (second message in the instance
  ALREADY_RELAYED). With contacts not containing "R Shaik": `Known.of` false; bucket not NOW; relay BUNDLE. Today the
  first branch fails at the sender step; the test documents the gap until the owner's option lands.
- Leg 2 (Focus treatment of a recognised mention) is held: with the current sender it would repeat the COUNT.

## 4. Presentation facts for the HCA contract (Case 2, Case 4)

- Home overwrites the DIO explanation with the AttentionValue reason (`HomeUiState.kt:160`); the detail calls the
  Explainer without the surfaced/persistent arguments. On device the DIO lines appear only in the detail's quiet form
  ("You were mentioned. Riyo alerts for mentions only from saved contacts or people you set a rule for").
- Riyo's relay alert text is a counter ("1 new message"); the attention type is not visible in the shade.
- A chat with a priority app rule shows three presentations for one conversation inside the 5-minute gap (Case 2; Phase 2
  B29, Master policy O4). Pre-existing, outside DIO V1; it must be fixed before DIO V1 reaches users (FABLE-RAHUL-DECISION-1).

## 5. Observation O5 for Phase 2 (owner question, no DIO V1 change)

Two WhatsApp Business missed calls from the same person within the 6-hour dedupe window collapse into one row, because
WhatsApp re-posts notification id 4 with the identical text "Missed voice call" (Case 5 leg 2: History shows one 11:24 entry,
postedAt unchanged, after a second call at 11:32). The thread join (E3) is unaffected. Owner question: one row per
missed-call burst (current), or calls exempt from text dedupe (changes what Riyo retains). A Phase 2 test could pin the
current behaviour until decided.

## 6. Protocol lessons for the next device window

- Riyo detail for rows not on Home: Centre → History (rows open the detail). Centre → IN RIYO rows open the source app
  (stop condition on 2026-10-09 11:06; owner recovered the phone).
- The owner's shade use interrupts sequences several times an hour; every sequence must re-verify the foreground before
  each tap (done) and tolerate stopping mid-way.
- Any case that depends on a sender being KNOWN must first confirm, read-only, which app and sender rules exist; on this
  phone the app-scope Prioritize rule on the relayed chat app masked E1/E3/E4 until the owner removed it for Cases 4–7.

## 7. Sequencing (unchanged, restated)

Documentation (this file and the device-validation record) → DD-1a docs on `dio-v1` (done: `7fbb429`) → M-a review (DIO
scope) → **P6 code commit on `dio-v1` on Master's explicit go** (one commit, test first) → DIO V1 landing decision (Master,
after the NMF review of DIO V1 against the model) → P2 → P1/P3 (with §3 as input to P1) → P5 in the last commit. P4
replaced by HCA T1.
