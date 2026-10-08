# PD-4 AutoPay addendum: diagnosis and correction (2026-10-08)

Addendum to PD-4 "One bill, many apps" (`CONTRACT_V4_OPEN_DECISIONS.md`, approved 2026-10-04). Owner decisions
**OWNER-PD4-AUTOPAY** (the correction) and **OWNER-PD4-VERSION** (0.51.1 / build 87). All financial digits are masked.
The rest of PD-4 is unchanged.

## 1. Real-device failure (8 Oct 2026, 00:27–00:30 IST, owner phone on 0.51.0 / 86)

One Jio mobile-recharge AutoPay to Amazon India, due Sat 10 Oct, appeared as **three** NEXT rows and Riyo asked nothing:

| Row | Source | Text (masked) |
|---|---|---|
| "Amazon · Auto-debit · Sat" | Amazon app | "Your AutoPay for Mobile Recharge will happen in the next 24 hours." / "Your payment of INR ## towards Mobile Recharge is due on 10 October #### and will be automatically paid from the UPI ending in ####." |
| "Messages · Auto-debit · Sat" | SMS, IDFC FIRST Bank | "Your account will be debited with Rs ## towards Amazon India for the Jio on 10/10/####. Pause mandate to stop execution." |
| "Messages · Auto-debit · Sat" | SMS, RBL Bank | "your A/C will be debited for Rs ## for the Jio mandate to Amazon India on 10-10-26." |

The three amounts were compared for equality without displaying them: identical. Same due date, same payee, same
purpose. PD-4's fail rule ("any real bill shown twice without an UNSURE question") applied: **FAIL**.

## 2. Diagnosis (read-only, reproduced with the real ingestion)

The duplication does not come from ingestion, notification identity or the Home UI. Each alert is stored once and
extracted correctly (AUTOPAY, same amount, due 10 Oct). The obligation index (`Obligations.Index`) compared every pair and
`Obligations.match` returned **DIFFERENT** for all three, before its UNSURE path:

| Pair | Rule that fired | Why it was wrong for AutoPay |
|---|---|---|
| IDFC × RBL | "two issuers" (`idfc` ≠ `rbl`) | Both banks are participants in one payment chain, not issuers of two bills |
| Amazon × IDFC, Amazon × RBL | counterparty mismatch ("mobile recharge" ≠ "amazon india") | The parser's first "to/towards" phrase is the purpose in one alert and the payee in the other |

With every pair DIFFERENT there were three groups, nothing superseded and no "Same bill?" question. The existing
UNSURE / "Same bill?" mechanism (asked once in the Centre, answer remembered hashed and sealed) was correct but never
reached. A second guard in the group merge (no group may name two issuers) would also have stopped a confirmed "Same
bill" from grouping the IDFC and RBL alerts.

## 3. Correction (0.51.1 / 87)

Semantic rule: several notifications can be different observations of, or participants in, the same payment chain. An
institution or payee-wording mismatch cannot by itself prove two different AutoPay obligations. (This is not "one
AutoPay debited from several banks".)

`domain/engine/Obligations.kt`, AutoPay only:
1. `match`: two **AUTOPAY** alerts that agree on the **due day** and the **amount** and differ **only** in institution
   (issuer) and/or extracted counterparty are **UNSURE**: kept apart, asked "Same bill?", never merged automatically.
   Differing card or account digits are still checked first and still mean DIFFERENT.
2. Group merge: a "Same bill" the **user confirmed** may join all-AutoPay groups that name different banks. Digits still
   never mix; confirmed card, bill and EMI groups keep the existing issuer guard.

Unchanged: card, bill and EMI matching; ingestion; notification identity and lifecycle; the Home and Centre UI; "Also
in …"; answer storage; no mandate or UMN inference and no payment-chain identity is invented.

## 4. Evidence

`BillAutopayChainTest` runs the three alerts' exact wording, with placeholder digits, through the real ingestion
(classifier + `FinancialParser`):

| Check | Before (0.51.0 code) | After (0.51.1) |
|---|---|---|
| Extraction: AUTOPAY, same amount, due 10 Oct; issuers idfc / rbl; payees "mobile recharge" / "amazon india" | as listed | as listed |
| Pair classification | DIFFERENT ×3 | UNSURE ×3 |
| "Same bill?" asked | no (0 questions) | yes |
| "Same bill" answered | n/a | one obligation, one Home entry, "Also in …", "you said it's the same bill" |
| "Different bills" answered | n/a | three obligations; each pair asked once; nothing left to ask |
| Guards (different digits, another due day, another amount; card / bill / EMI issuer and payee rules) | DIFFERENT | DIFFERENT |

`BillAcrossAppsTest` (10) and `Od1ObligationTest` (13) pass unchanged.

## 5. Status

0.51.1 / 87 (`6d3eb51`) landed on `main` 2026-10-08 09:01 IST and was installed on the owner phone 09:02 IST (owner
decision "DECISION — PD-4 BUILD 87"). Device validation of the real AutoPay case: **INCOMPLETE** (owner ruling
"PD-4 RECOVERY — ACKNOWLEDGE INCOMPLETE STATE", 2026-10-08; §6). PD-4 on 0.51.0 / 86 remains recorded as FAIL (§1).

## 6. Device validation on 0.51.1 / 87 (2026-10-08, owner-directed, performed by Master Claude; digits masked)

Owner instruction "RIYO — PD-4 FINAL DEVICE VALIDATION". Device: OnePlus CPH2691 (`a5bce632`), Riyo 0.51.1 / build 87 =
`6d3eb51`, installed `base.apk` SHA-256 identical to the audited local APK. Method: accessibility-tree dumps and
screenshots; in-app navigation taps; two "Same bill?" taps were authorised, one was needed. No row was opened, no setting
or stored answer was changed, nothing was cleared or reinstalled. Deferred owner items L1 (pairwise questions vs
whole-cluster confirmation), L2 (amount change) and L3 ("Also in …" names the app, not the sender) are not treated as
defects. Observed behaviour only; times IST.

| Step | Observed |
|---|---|
| Before (09:07) | Home NEXT: three Auto-debit rows for Sat (Messages, Amazon, Messages). Riyo Centre → SUGGESTIONS "1": **"Same bill?"** · Why: "Inferred from the two alerts' text: the same due date, the same amount. Riyo can't be sure, so it asks." · actions "Same bill" / "Different" |
| Step 1, first question (09:15–09:16) | Pair line (after "Why"): **"an auto-debit due Sat in Messages and an auto-debit due Sat in Amazon. If they are one bill, Riyo shows it once; if not, it keeps both."** Intended AutoPay pair (Amazon app × one bank SMS). Tapped **Same bill** at 09:16:11 |
| Step 2, next question | For a few seconds a card with the identical Why and pair line was still rendered; on every later read of the Centre (09:17, 09:19, 09:40, 13:51) **no "Same bill?" question and no SUGGESTIONS section** existed. No second answer was given. Total questions answered: **1** |
| Step 3, Home (09:19) | NEXT 50. **Two** Auto-debit rows: **"Amazon, Auto-debit, Also in Messages · you said it's the same bill, Sat"** and **"Messages, Auto-debit, Sat"**. Representative of the grouped row: Amazon. "Also in …" value: **"Also in Messages"**. Reason shown: **"you said it's the same bill"**. NOW (4 items) and LATER (4) unchanged; no unrelated alert merged |
| Underlying records (Diagnostics → Events by type, 09:40) | Scheduled auto-debit **8** (was 6 at 00:56: two more AutoPay SMS arrived on 8 Oct, the first at 09:13 while the test ran), Bill due **5**, Card payment due **4**. Nothing removed; the grouping is a derived relationship over separate records |
| Step 4, restart (09:40:52) | `am force-stop com.riyo.app` (pid 350 ended); a new process (pid 15126) started within 2 s (listener rebind); relaunched; 0 entries in the crash buffer; listener bound |
| After restart (13:50–13:51, after the phone had been locked for hours) | Home NEXT 49: **the same two rows**, "Amazon, Auto-debit, Also in Messages · you said it's the same bill, Sat" and "Messages, Auto-debit, Sat". Centre: **no "Same bill?" question**, no SUGGESTIONS section |

Unexpected behaviour: the third AutoPay alert (the second bank SMS) was never offered as a question after the first
confirmation, so the obligation is grouped two of three. Classification: **CONTRACT AMBIGUITY (L1, deferred)**, not an
implementation defect. Facts on record: the question rule asks only about the newest member of a confirmed group (an older
member is "superseded" inside its group); a stored "Same bill?" answer from an earlier validation session exists on this
phone and was left untouched by owner instruction; two further AutoPay SMS arrived during the test. Which of these kept the
remaining pair out of the question list was not determined (answers are stored hashed and were not inspected).

**Verdict (Master Claude, 13:55): PASS. Overruled by the owner the same day: INCOMPLETE.** Owner-verified facts: question 1
read, verified and answered "Same bill"; Home went from three AutoPay rows to two with one merged representative row
("Amazon · Auto-debit · Also in Messages · you said it's the same bill · Sat") and the remaining Messages row separate;
question 2 (the remaining Messages × Amazon pair) was visible at 09:16:13 and was **not** tapped; by 09:17:43 the Centre
showed no question; no answer action was intentionally taken in between; the accidental 09:05 answer remains untouched
and unidentified. **The disappearance of question 2 is UNEXPLAINED and is not to be read as an answer of "Different".**
Open: question-2 lifecycle (UNVERIFIED), the remaining merge (OPEN), restart persistence as a PD-4 criterion (OPEN; the
observed post-restart state above is recorded as evidence only). L1–L3 remain owner decisions.

### 6.1 Agreed observation step 1 (2026-10-08 14:19–14:30 IST): posting order of the three alerts (History, read-only)

Owner-agreed single step. Riyo Centre → History, filtered through its search box; no alert row was opened; no answer
control was touched. Rows show app · time · event label. Digits masked.

| Search | Matching AutoPay rows | Day / time |
|---|---|---|
| "Jio" (only the two bank SMS contain it) | Messages · Scheduled auto-debit (×2, both "Cleared with your other notifications") | **Today 8 Oct, 12:00 am** and **12:00 am** |
| "Recharge" (only the Amazon alert contains it) | Amazon · Scheduled auto-debit | **Today 8 Oct, 12:17 am** |

Also seen, not part of the case: further Messages · Scheduled auto-debit rows today at 8:03 am and 8:10 am (they match
neither "Jio" nor "Recharge"), consistent with the Diagnostics count rising from 6 to 8. Home at 14:29 still shows exactly
two Auto-debit rows: "Amazon, Auto-debit, Also in Messages · you said it's the same bill, Sat" and "Messages, Auto-debit,
Sat".

**Reading against the landed rule (pre-stated):** the Amazon alert is the **newest** of the three. After question 1
grouped Amazon with one SMS, Amazon is therefore the group's latest member and is **not** superseded; the pair
Amazon × other SMS stays askable **unless an answer is already stored for that pair**. So the supersession rule alone
does **not** explain the disappearance of question 2. What remains: an answer stored for the Amazon × second-SMS pair,
which can only be (a) the accidental 09:05 answer (then the card seen at 09:16:13 was a stale render of question 1 and the
value was "Different", since the two rows stayed apart), or (b) an answer action not observed between 09:16 and 09:18.
Stored answers are sealed and cannot be read, so (a) and (b) cannot be told apart from this phone's state. Master Claude's
own input log for that window: "Same bill" at (174,1327) 09:16:11; one tap on the card's "Why" button (the next dump
showed "Less", i.e. Why expanded); at 09:17 one tap on the Centre's back arrow (112,202) and list swipes. No tap landed on
"Different". Status unchanged: INCOMPLETE; question-2 lifecycle UNVERIFIED; nothing inferred as an answer.

### 6.2 Harness reproduction (2026-10-08 14:45–15:05 IST, PD4-REPRO-1, Phase 2 Engineering)

Task PD4-REPRO-1 (owner-authorised, issued by Riyo Master). Off-phone only: no phone, no production code, no commit.
Scratch test `app/src/test/java/com/riyo/app/domain/Pd4Repro1ScratchTest.kt`, **untracked**, in the worktree
`Desktop\Riyo\riyo-pd4-wt` (branch `pd4-autopay-0.51.1` = `6d3eb51` = `main`). It uses BillAutopayChainTest's three
real-wording alerts with placeholder digits and the real ingestion. Posting order is the one observed in §6.1: SMS-1
(IDFC) and SMS-2 (RBL) at 8 Oct 00:00, ingested in that order, then Amazon at 00:17. "Now" is 8 Oct 09:10.

Answers are held in an in-memory map with the stored answers' exact semantics (pair key → same?), so the runs cannot leak
into each other. Test counts: scratch 1/1, BillAutopayChainTest 6/6, BillAcrossAppsTest 10/10 and Od1ObligationTest
13/13 (all pass).

**Input-log correction to §6 (both sessions' logs).** Two "Same bill" taps reached the phone, 31 s apart, from two
sessions driving the device at the same time:
- 09:15:40, Phase 2 Engineering, after reading the card (reason "the same due date, the same amount"; pair line
  "Messages … Amazon");
- 09:16:11, Master Claude, at (174,1327), using a position read at 09:15:42.

The card at 09:16:13–14 was rendered after both taps. The 09:05:04 accidental answer was "Same bill" on a card whose
reason was "the same app" only. That reason can arise only for two alerts from the same app, so it can **not** be the
Amazon × SMS-2 pair. Hypothesis (a) in its "accidental 09:05 answer" form is therefore excluded.

| Run | Sequence observed (question pair → answer → state) | End state |
|---|---|---|
| D. First pick, no answers | Rows sorted SMS-1, SMS-2 (both 0 min), Amazon (17 min). All three pairs UNSURE. Evidence digits: SMS-1 none, SMS-2 none, Amazon "####" (UPI). Question 1 = **SMS-1 × Amazon** (the two Amazon pairs tie on "newest"; the first in row order wins). Card line "… in Messages and … in Amazon" | 3 rows, 3 groups |
| A. Control | Q1 SMS-1 × Amazon → Same → 2 rows (Amazon "Also in Messages · you said it's the same bill" + Messages/SMS-2). Q2 **SMS-2 × Amazon** (same reason) → Same → no question | **1 row**, one group of three |
| B. "Different" pre-stored on Amazon × SMS-2 | Q1 SMS-1 × Amazon → Same → **no question** | 2 rows: Amazon grouped with SMS-1 ("Also in Messages · you said it's the same bill") + Messages/SMS-2 separate |
| C. "Different" pre-stored on SMS-1 × SMS-2 | Q1 SMS-1 × Amazon → Same → **Q2 SMS-2 × Amazon remains** → Same → no question | 1 row, one group of three |
| E. Both Amazon pairs answered "Same bill" (the two taps above, if both registered as intended) | no question | **1 row**, one group of three |
| F1 (additional, hypothetical SMS wording). After Q1, a newer AutoPay SMS from **SMS-2's sender** arrives (09:17) for the **same due day**, another amount | match(SMS-2, new SMS) = SAME (same app, same sender title). The new SMS joins SMS-2's group and supersedes it. **Q2 disappears with no answer stored** | 2 rows: "Messages" (lead = the new SMS) + Amazon grouped with SMS-1 ("Also in Messages · you said it's the same bill") |
| F2 (additional). As F1, but the new SMS is due on another day | UNSURE with SMS-2. Q2 changes to SMS-2 × new SMS ("the same issuer, the same app") | 2 rows |

**Findings (harness only; nothing on the phone was read or changed):**
1. Hypothesis (a), a stored "Different" on Amazon × SMS-2, reproduces the phone's **end state** exactly. It does not
   explain the Q2 card that was still visible at 09:16:13–14, and its "accidental 09:05" source is excluded (see above).
2. Two genuine "Same bill" answers (A, E) give one row, **not** the phone's two rows. So at most one of the two taps
   registered as an answer.
3. F1 reproduces **both** the vanishing question (no answer needed) and the two-row end state. It requires a newer AutoPay
   SMS from the same sender as the separate bank SMS, for the same due day, arriving between 09:16:14 and 09:17:43. This
   is consistent with §6's "two further AutoPay SMS arrived during the test, the first at 09:13", but **not verified**:
   the arrival time and sender of the 8 Oct 08:03 / 08:10 / 09:13+ AutoPay SMS have not been checked against SMS-2's
   sender.
4. Confirming or excluding F1 needs no stored answer: one read-only check of those SMS's sender and time (History search,
   or the Diagnostics timeline). That needs the owner's go.

Status unchanged: **INCOMPLETE**; question-2 lifecycle **UNVERIFIED** (F1 leading, not proven). No fix proposed.

### 6.3 Accidental dismissal and reversal (2026-10-08, Phase 2 Engineering; digits masked)

**Run:** PD-4 F1 sender check (History search), 14:55–15:08 IST, with Phase 2 Engineering as the only driver of the
phone.

**Tap-helper fault.** From about 14:27 to 15:00, the tap helper took the wrong fields from each element's bounds, so it
computed the wrong centre point. About ten taps landed away from their intended targets:
- No other app was opened (usage events show only Riyo and the launcher).
- No AutoPay question was answered.
- One of these taps selected the History "Handled" filter. That changes only what is displayed.

The helper has since been corrected.

**15:08, the accidental change:**
1. After a History search had scrolled the result list, a tap meant for the search box opened the detail of the **RBL
   AutoPay SMS** (sender JD-RBLBNK-S, Scheduled auto-debit, due 10 Oct, with Amazon India). This is one of the three
   PD-4 alerts. Opening it marked it **seen**.
2. The inputs that followed ran on that detail screen. The screen then read "Noted. Riyo will rank JD-RBLBNK-S a
   little lower. Want it gone for good?", meaning **"Not useful"** was recorded.
3. In code (`NotificationRepository.setFeedback`), recording "Not useful" does three things:
   - sets feedback −1 on the alert;
   - adds 1 to the sender's not-useful count;
   - applies **DISMISS** to the alert (Not important), which closes it in `Obligations`.
4. "Mute" and "Ignore" were offered on screen but not selected.

**Reversal.** The change is not a rule, so it never appears in Rules → Recent changes. The owner reversed it **on the
phone** by toggling the "Not useful" chip off, before 15:4x IST. In code, that toggle:
- sets feedback to 0;
- takes the 1 back off the sender's count;
- **REOPENs** the alert, because it was DISMISSED.

The alert stays **seen**; opening cannot be undone. Phase 2 Engineering made no input for the reversal. Its one guarded
attempt, at 15:37:45, stopped untouched because the detail screen was no longer showing.

**Not available:** before/after Home and Centre readings around the reversal. It was done by the owner, and no reading
was taken, under the owner's instruction to leave the phone untouched. The next readings are from the OD-1 interim
read, 16:28 IST (`OD1_OBSERVATION_2026-10-08.md` §6). Home NEXT showed two Auto-debit rows:
- "Messages, Auto-debit, Sat";
- "Amazon, Auto-debit, Also in Messages · you said it's the same bill, Sat".

The Centre's question list was not read in that run.

**Partial F1 data from before the incident** (All filter, 14:57 and 15:04): the search "RBL" matched exactly **one**
Messages · Scheduled auto-debit on 8 Oct, at 12:00 am. No later SMS from the RBL sender exists that day, so F1 is
excluded for the RBL sender. The IDFC sender has **not** been checked.

Status: **INCOMPLETE**. The 8 Oct device run is archived as contaminated (owner decision) and is not used for any
verdict.
