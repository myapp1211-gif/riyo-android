# Riyo behaviour learning — test plan

Status: 0.28.0. Every case below has an automated test unless it is marked **device**, which means it was not validated on a real phone. All data is synthetic.

## Relay (`docs/RIYO_RELAY_ALGORITHM.md`)

| Id | Case | Expected | Test |
|---|---|---|---|
| R0 | relay off for an app | stays on the phone | `RelayPolicyTest.r0_*`, `RelayRepositoryTest.relayOff_*` |
| R1 | code in a WhatsApp message; pinned | stays | `r1_otp*`, `r1_pinned*` |
| R1 | a chat whose notification also shows a code | stays | `r1_shares*`, `RelayRepositoryTest.aChatWhoseNotification*` |
| R1c | incoming or ongoing call, any settings | stays | `r1c_*` |
| R1m | missed call: kept / opt-in bundle / priority alert | as stated | `r1m_*` |
| R2 | Riyo can't notify | stays | `r2_*`, lifecycle test |
| R4 | demo data | stays | `r4_*` |
| A1 | priority person; priority group; @mention | ALERT | `priorityPerson_*`, `priorityGroup_*`, `mentioned*` |
| A2 | important direct message vs group | ALERT vs BUNDLE | `importantDirect*` |
| A3 | noise / routine update | QUIET | `noiseAndRoutine*` |
| L1 | 30 messages from a priority person | 1 alert, then quiet updates | `priorityPersonWrites30Times*` |
| L2 | 12 alerts this hour | bundles | `hourlyBudget*` |
| L3 | arrived > 15 min ago | never pings | `somethingThatArrived*` |
| M1 | Focus / Sleep | as §7 | `focus_*`, `sleep_*` |
| P1 | app re-posts something already in Riyo | QUIET, no ping | `appReposts*` (policy and repository) |
| P2 | Riyo can't post | original kept, marks undone | `postFailed_*` |
| S1 | opened or handled in Riyo | leaves Riyo's notifications | `handledOrOpenedInRiyo*` |
| S2 | opened the app (relay all) | seen, refresh | `relayedIsNotHandled*` |
| S3 | tap / swipe Riyo's notification | OPENED / DISMISSED, only what waited | `tappingRiyosAlert*` |
| B | 200 messages in a group | one bundle line, counts-only lock screen | `busyGroup*` |
| Q | priority ticks are rules; untick | ALERT ↔ BUNDLE | `priorityTicks*` |
| D1 | **device**: sound and pop-up of an alert, silent when the app pinged | | not yet validated on a real phone |
| D2 | **device**: tapping an alert opens the exact WhatsApp chat | | not yet validated on a real phone |
| D3 | **device**: reconnect after a crash finishes cancelling | | not yet validated on a real phone |

## Habits (`Habits`)

| Id | Case | Expected | Test |
|---|---|---|---|
| H1 | game most nights at 10 PM | DAILY, 22, "Most days, you open Clash around 10 PM" | `h1_*` |
| H2 | Swiggy two Fridays at 8 PM | WEEKLY Friday 20 | `h2_*` |
| H3 | glances under a minute; a one-off | nothing | `h3_*` |
| H4 | < 7 measured days | nothing yet | `h4_*` |
| H5 | hour varies | DAILY, no hour | `h5_*` |
| H6 | forgotten; today's partial day | never returns; not counted | `h6_*` |

## Boundary (`LearningBoundary`)

| Id | Case | Expected | Test |
|---|---|---|---|
| B1 | dating or password-manager app used daily | never a habit | `b1_*` |
| B2 | intimate / secret / hidden / health text, dating app | not learnable; ordinary words not caught | `b2_*` |
| B3 | intimate message opened and handled | still stored and shown; no behaviour row | `b3_*` |
| B4 | forget one person | gone; others intact | `b4_*` |

## Invariants re-checked by the full suite

- The existing algorithm is unchanged: classifier, priority, attention, event threads, lifecycles, Home, Spio, Srio, Lio and Trio tests all pass.
- No new permission (`t13_noNewPermission`).
- Relayed ≠ handled ≠ event completed (`relayedIsNotHandled*`, `AttentionLifecycle`).
