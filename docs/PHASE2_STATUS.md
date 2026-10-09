# Phase 2 status and dependency graph (updated 2026-10-08 16:50 IST; first issued 2026-10-05)

Status words:
- **BUILT**: code exists.
- **BUILD READY**: all owner decisions made; can be coded.
- **INTERNAL TESTED**: automated and emulator tests pass.
- **VALIDATION READY**: installed; waiting for real-world evidence.
- **VALIDATED**: its gate passed with real evidence.
- **BLOCKED**: a dependency or decision is missing.
- **SPEC DRAFT**: a specification with open owner decisions (not BUILD READY).
- **HOLD**: consistent so far; dated checks remain.
- **INCOMPLETE**: a validation run did not observe every required behaviour.

**Code baseline:** `main` = `6d3eb51`, 0.51.1 / build 87 (landed 8 Oct by Master Fable). The owner phone (OnePlus
CPH2691) runs this build; it was installed 8 Oct at 09:02 IST from the audited APK. There is no remote and nothing is
pushed.

## Dependency graph

```
Phase 1 (CLOSED 2026-10-04)
  └─ 2A Trustworthy Evidence ............ VALIDATED (closed 2026-10-05, PHASE2A_EXIT_AUDIT.md)
       └─ 2B-lite Human Context ......... VALIDATED (device PASS 2026-10-05, PHASE2B_LITE_PLAN §13)
            └─ 2C-1 Life Mirror ......... BUILT · INTERNAL TESTED · VALIDATION READY (on device since 0.40.0; now 0.51.1)
                 │   needs: first complete week (pilot Mirror Mon 12 Oct 06:00) + Q8 product test
                 │   risk: phone coverage below the 80%/day rule (see side tracks)
                 └─ 2C-2 Deeper Understanding .. SPEC DRAFT · BLOCKED (2C-1 product gate; owner decisions)
                      └─ Mio ..................... SPEC DRAFT · BLOCKED (2C-1/2C-2; K1–K4 decided 6 Oct, after Phase 2)
                           └─ 2D Protecting ...... SPEC DRAFT · BLOCKED (2C-1 gate; safety floor; §24 gate)
Side tracks
  Q8 validation design ............. DECIDED 6 Oct (8 testers × 2 weeks; owner's 12 Oct Mirror = pilot; Q8_MODERATOR_KIT.md)
  OD-1 real bill observation ....... HOLD (OD1_OBSERVATION_2026-10-08.md §1–§6); dated checks 9, 10, 11 Oct
  PD-4 one bill, many apps ......... AutoPay correction BUILT (0.51.1/87, landed) · device validation INCOMPLETE
                                     (PD4_AUTOPAY_ADDENDUM_2026-10-08.md §6–§6.3); clean run waits for precondition P3
  Phone reliability ................ RE-MEASURED 6 Oct: 41% → 65% coverage after owner settings; 80%/day rule NOT YET met
  iOS reference pack ............... Sections 1–5 done and accepted; handoff IOS_HANDOFF_2026-10-06.md; fixtures BLOCKED
```

## OD-1, dated payment obligations: HOLD

Observed:
- The 7 Oct card bill appeared **once** in NOW on T-0 (7 Oct) and on T+1 (8 Oct: 00:05–00:54 on 0.51.0, and 16:28 on
  0.51.1).
- It was never duplicated, and "Overdue" was never shown.

Not yet established:
- The card item's due date (its row has not been opened).
- **9 Oct:** the card bill has left NOW and does not resurface; the Amazon AutoPay shows at T-1.
- **10 Oct:** the AutoPay is in NOW on its due day.
- **11 Oct:** the overdue display has ended.

All of these checks are read-only.

**Next code gate item (owner ruling 2026-10-09, ledger OWNER-OD1-EXPIRY; recorded, not patched):**
- 9 Oct (T+2) the card bill was still in NOW, labelled "Overdue" (`OD1_OBSERVATION_2026-10-08.md` §7, §7.1). Ruled a
  **DEFECT** (option 2, late-alert floor).
- Contract rule: received before or on the due date → expires at due date + 1 day. First received on or after the due
  date → at least 48 h from its latest alert. An alert on the due date never extends the ordinary overdue period.
- Defect: `AttentionLifecycle.expiresAt` (`domain/engine/AttentionLifecycle.kt:61-66`) applies the later-of rule
  `maxOf(posted + 48 h, due + DEADLINE_GRACE)` to every obligation; that general rule is not accepted.
- Fix at the next authorised code gate, inside the OD-1 seam (`expiresAt` / `DEADLINE_GRACE`) only. Tests: an alert
  received on the due date expires at due + 1 day; an alert received the day after due stays visible 48 h.
- Verify at that gate: the Coming-up "Overdue" display stays bounded to at most three days (OD-1 item 8).
- Unchanged: T-3…T-0 windows, PD-4, the installed build, DIO V1 and `dio-v1`. No code now; no gate opened.

## PD-4, one bill across apps (AutoPay): INCOMPLETE

- **Failure:** on 8 Oct, build 0.51.0 showed one Jio AutoPay (Amazon app, IDFC SMS, RBL SMS) as three rows and asked
  nothing (FAIL).
- **Correction:** 0.51.1 makes these alerts UNSURE, so Riyo asks "Same bill?". This is diagnosed, tested and landed.
- **Device run of 8 Oct, archived as contaminated:**
  - Question 1 was verified and answered "Same bill" (09:15:40). Home went from three rows to two, with "Also in
    Messages · you said it's the same bill".
  - Question 2 disappeared without a confirmed answer, and the cause is **UNVERIFIED**.
  - Two sessions were driving the phone at once.
  - A tap-helper fault caused about ten misplaced taps.
  - An accidental "Not useful" dismissed the RBL alert; the owner reversed it.
  - Owner decision: the run is not used for any verdict.
- **Harness reproduction** (§6.2): two genuine "Same bill" answers would give one row. The leading explanation is
  supersession of the bank SMS by a newer SMS from the same sender (F1). The RBL sender is excluded; the IDFC sender has
  not been checked (§6.3).
- **Clean validation:** the protocol CP0–CP10 is approved. Its precondition **P3** is not met. P3 needs a new
  multi-app AutoPay with no stored "Same bill?" answer for any of its pairs. The Jio / Amazon-India chain is already
  answered, and answers are kept per alert signature for 180 days. The run starts only on the owner's "GO".
- **Deferred owner decisions:**
  - L1: pairwise questions or whole-cluster confirmation.
  - L2: amount change.
  - L3: "Also in …" names the app, not the sender.

## Other open items (not Phase 2 gates)

- `valley-living` (Home living motion, 0.50.1/85) is built and gated but not merged. When it lands it must be numbered
  above build 87.
- The Dio/Tio redraw needs a new approach. The settle fix was rejected (tag `rejected/dio-tio-settle`).
- DIO V1 is not started.
- Uncommitted docs in the main checkout:
  - `OD1_OBSERVATION_2026-10-08.md` §6;
  - `PD4_AUTOPAY_ADDENDUM_2026-10-08.md` §6–§6.3;
  - this file.
- Scratch, untracked: `Pd4Repro1ScratchTest.kt` in the `riyo-pd4-wt` worktree. It is not for main.

## Next dated actions

| When | What |
|---|---|
| Fri 9 Oct | OD-1 read: the card bill leaves NOW; the AutoPay at T-1 |
| Sat 10 Oct | OD-1 read: the AutoPay is in NOW on its due day |
| Sun 11 Oct | OD-1 read: the overdue display has ended |
| Mon 12 Oct 06:00 | The first real Life Mirror (Q8 pilot) |

## Rules in force

- No gate is declared PASS without its real-world evidence.
- Validation criteria are not changed after results are seen.
- No Android system setting is changed by Riyo's engineer.
- No evidence or tester result is fabricated.
- "Insufficient evidence" is stated wherever it applies.

Added 8 Oct:
- Only one session drives the owner phone at a time.
- Every state-changing tap needs a target verified immediately beforehand.
- If anything unexpected happens, stop.
- An unexplained change is never read as a user answer.
