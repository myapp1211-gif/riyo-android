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

PD-4 on the device stays **FAIL** for 0.51.0 / 86 (the build on the owner phone). 0.51.1 / 87 is built and tested, not
installed and not landed. Real-device re-validation needs the owner's install decision and a new multi-app AutoPay.
