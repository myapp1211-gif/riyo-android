# Mio: Money domain (SPEC DRAFT)

**Status: SPEC DRAFT — OWNER DECISIONS REQUIRED (including authority conflicts) — VALIDATION BLOCKED (2C-1 product
gate, then 2C-2).** Not labelled "BUILD READY": the authorities conflict on Mio's scope (below), and Mio needs a new
class of sensitive evidence that Phase 2A's contract forbids today.

Authority: Master Plan v1.0 §9, §38 and 2C-3 (owner-ratified); Freeze v1.0 §35 (lists **"Mio implementation" as out of
scope for Phase 2**) and §34 (Mio vocabulary deferred); owner D1 (no location), D9 (keep the architecture open for Mio).

## Authority conflicts (must be resolved first)

| # | Conflict | Sources |
|---|---|---|
| K1 | Mio is **in** Phase 2 (Master Plan 2C-3) vs **out of scope** for Phase 2 (Freeze §35) | The Master Plan is owner-ratified and later. The owner must confirm it overrides the Freeze for Mio |
| K2 | Mio needs **amounts, merchants, counterparties** as evidence vs the 2A contract: "a notification carrying text, a name and an amount yields evidence containing none of them" (Freeze §26) | Mio needs a new, separately consented sensitive evidence class with its own retention and masking |
| K3 | Mio context includes **location** vs D1: no location reads or location evidence in Phase 2 | Location context must stay excluded unless D1 is revisited |
| K4 | Mio spec asks for **notifications** vs Mio safety (no default spend alerts, no overspending, no fraud claims) and no-push rules | Phase 1 already surfaces bills (OD-1, PD-4). Any new Mio notification is an owner decision; default proposal: **none** |

## 1. Purpose

Answer "What is happening with my money?" as a first-class domain, **not a finance dashboard**, with no judgment
(Master Plan §9).

## 2. Sub-gates (Master Plan §38 / 2C-3)

Mio 1 Money evidence → Mio 2 Money context → Mio 3 Money + Life (governed bridge to Lio) → Mio 4 Money Mirror → Mio 5
Financial life understanding. Each is separately gated.

## 3. Inputs, outputs, data model (Mio 1 proposal, subject to K2)

- **Inputs:** Phase 1's existing money detection (event ledger kinds/stages, Obligations from OD-1/PD-4). No new
  permission, no SMS read beyond what Phase 1 already receives as notifications, no bank access, no location (K3).
- **Model:** MoneyEvent (type: payment, salary, refund, bill, EMI, subscription, transfer, withdrawal; state: received,
  committed, spent, pending, settled, refunded, failed, cancelled, overdue), linked to the Dio digital event (neither
  overwrites the other, Master Plan §9). Amounts stored only if K2 is decided, sealed in SQLCipher, never in 2A
  evidence; masked account digits only (last 4, as Phase 1).
- **Outputs:** Mio evidence for a future Money Mirror (Mio 4). No scores, no budgets, no alerts by default.

## 4. Processing logic

Deterministic extraction from Phase 1 events; dedupe through the existing PD-4 obligation matching; lifecycle
transitions from observed updates only. Meaning is **user-confirmed only** (a transaction never means enjoyment,
waste, value…).

## 5. UI, notifications, failure states

UI inside a future Mio surface (location in the app: owner decision). Notifications: none new by default (K4).
Failure: unparsed or ambiguous money events stay unclassified and are never guessed; coverage gaps are disclosed as in
2A.

## 6. Privacy, security, logging

Sensitive financial categories never cross domains by default (OD-F8). No raw sender identifiers. Erase Everything and
retention cover all Mio data. Counts-only logs; never amounts or merchants in logs.

## 7. Tests and edge cases (to be finalised once K1–K4 are decided)

Masking; no amounts in 2A evidence; dedupe across apps (PD-4 cases); refunds and reversals; partial payments; currency
formats; duplicated SMS plus app alerts; failed payments; Erase; consent revocation; no location reads (static check).

## 8. Integration points and dependencies

Phase 1 ledger and Obligations → Mio 1. Mio ↔ Dio link. Mio ↔ Lio only through an explicit consented bridge (2C-4).
Dependency: 2C-1 PASS → 2C-2 (per the owner's chain) → Mio.

## Owner decisions required

K1–K4; Mio surface location; amount retention period; which Mio sub-gate first; validation design for Mio.

## Authority conflicts resolved (owner, 2026-10-06)

| # | Ruling |
|---|---|
| K1 | **Mio is built after Phase 2**, in its own phase and plan, once 2C-1 passes and Phase 2 closes. Until then Mio is shown **locked** (contract v1.6 #22) |
| K2 | **A separate, explicitly consented money evidence class:** amounts, merchants and counterparties sealed (encrypted) on the phone, hidden by default behind "Show amounts", their own retention and Erase, never mixed into other evidence, never in logs |
| K3 | **No location**, ever, for Mio (D1 stands). Merchant names under K2 give the context |
| K4 | **No Mio notifications by default**, no spending or budget alerts. Bills keep reaching the user through Phase 1 obligations and priority rules |

Still open for the Mio plan: amount retention period, which Mio sub-gate first, Mio validation design.
