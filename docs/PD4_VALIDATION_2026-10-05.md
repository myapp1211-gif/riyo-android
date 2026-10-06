# PD-4 normal-use validation: review of available evidence (2026-10-05)

PD-4 ("one bill, many apps") was **decided and implemented** in Phase 1 (0.35.0; CONTRACT_V4_OPEN_DECISIONS.md).
The rule is not re-opened here. Only its normal-use validation moved to Phase 2. Data read-only, counts only, digits
masked.

## 1. Findings

| Item | Value | Source |
|---|---|---|
| Bill-type notifications in Riyo's retained window (7 days) | Bill due **6**, Card payment due **4**, Scheduled auto-debit **3** (13 total) | Diagnostics → Events by type |
| Dated obligations shown on Home "Coming up" | **1** ("PhonePe, Card payment, Wed") | Home, read via the accessibility tree |
| "Also in …" visible on that row | none in the collapsed row | Home |
| Duplicate-bill cases (the same real bill shown twice) | **Insufficient evidence** | — |
| Unique bills / duplicate rate | **Insufficient evidence** | — |
| True duplicates vs expected repeated reminders | **Insufficient evidence** | — |

Why insufficient: the counts-only log and Diagnostics give notification counts per type, not which app announced
which bill or which notifications Riyo merged. Opening the bill's detail screen would show its sources but would mark it
as seen (a Phase 1 state change) and expose bill content, so it was not done. 13 bill-type notifications and 1 dated
obligation do **not** by themselves show duplicates or misses: undated bills, past or handled bills, and repeated
reminders from one app are not dated obligations in Coming up by design (OD-1 window).

## 2. Wording

The Invariant-8 audit item #6 ("Also in PhonePe, Paytm" shown as fact) is already addressed in code:
`ui/HomeFlow.kt:129` renders **"Also in {apps} · {match reason}"**. No new wording is proposed. The owner may confirm
it on the device when a multi-app bill appears.

## 3. Duplicate detection rule

Unchanged: PD-4 as approved (SAME / DIFFERENT / UNSURE with "Same bill?" in the Centre).

## 4. Pass/fail criteria for normal-use validation (proposal, owner to confirm)

Over at least 2 real billing cycles (or 3 multi-app bills, whichever comes first):
- each real bill appears **once** in Coming up;
- every merge shows its match reason;
- no two different cards are ever merged;
- every UNSURE pair produces exactly one "Same bill?" question;
- completing or snoozing applies to the whole obligation.

**Fail:** any wrong merge of different cards; any real bill shown twice without an UNSURE question.

## 5. Open questions (owner)

1. Approve a one-time **owner-observed** check: when a bill arrives from 2+ apps, the owner opens the row, and the
   engineer reads the sources with digits masked. Opening marks it seen, which is acceptable for a test bill.
2. Or a counts-only debug readout of merges (count of obligations, sources per obligation, match reasons). That is new
   debug code and needs approval.
3. Confirm the §4 criteria.
4. **OD-1** (card payment due Wed 7 Oct) is the next real observation and may also exercise PD-4.

## Owner decisions (2026-10-06)

1. **Method:** owner-observed check. When a bill arrives from 2+ apps, the owner opens that row and the engineer reads the
   sources with digits masked. No new code. Opening marks it seen; accepted for the test. First chance: the card bill due
   Wed 7 Oct (OD-1).
2. **Criteria §4 accepted as written** (2 billing cycles or 3 multi-app bills), fixed before any result is seen.
