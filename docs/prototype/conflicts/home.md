# Conflict rows — S-HOME (Home boundary, calm NOW) — C-80+

Same columns as `PROTOTYPE_CONFLICTS.md`. Nothing here is decided; each row is a SPEC AMENDMENT CANDIDATE for the owner
(rev 2.7 + wording review M-b). Spec rev 2.6 sha256 `e5b9b59d…7fbd65c7` untouched.

| # | Surface / line | Marker on screen | Conflicts with (rev 2.6 / signed lines) | Amendment candidate (wording PROPOSED) | New copy |
|---|---|---|---|---|---|
| C-80 | Calm Home: Home shows header, coverage, Valley, NOW (planner NOW + any needs-you object) as compact lines, personal life signal, observation; NEXT/LATER bands removed from Home | "Prototype · Home (NOW only)" under the header | MC #3 (MC:15-18, Home order: "Coming up" lives inside "Waiting, not urgent"); OD:60-62 (implemented placement note: T-3…T-1 in "Coming up", earlier in "Further ahead" on Home); MC #25 (MC:116-118, layout below the Valley "to be redesigned later": needs a design approval); SPEC:295-299 (no new surfaces, D4) | **AM-4**: "Home shows only what the planner places in NOW (safety, explicit priority, DD-2 reach, OD-1 T-0/overdue), as compact name-only lines, and Home's quiet state. NEXT/LATER objects (Coming up, Further ahead, open requests, events not in NOW) move from Home to Dio › Situations, unlabelled as "needs you". Home's count, the widget and the summary stay one plan (AD-16)." Plus OD-1 note amendment: "T-3…T-1 and earlier are shown in Dio, not on Home." | "Prototype · Home (NOW only)" |
| C-81 | Needs-you objects outside NOW stay on Home (Inv 1 guard) | (C-80) | none (keeps V4:340, SPEC:510 AC-A5, Inv 1 V4:369) | part of AM-4: "Anything Home counts as needing you stays on Home." | — |
| C-82 | People waiting ("{name} is waiting on you") kept in NOW | (C-80) | owner direction OWNER-DIO-PROTOTYPE-1015 ("waiting-on-you … move to DIO") vs #49 / AD-15 (replies can't be observed) and V4:340 (no needs-you in Dio); AM-4 text lists "people waiting" among moving objects | OPEN owner decision: AM-4 (stays on Home, as built) vs AM-4′ (needs MC #48, ADM §13, V4 D4/D9/Inv 1, OD-1, widget-parity amendments) | — |
| C-83 | NOW objects open one tap deeper (no inline Open app / Handled / Not important / menu; Life Moment and Lio prompts as lines) | (C-80) | MC #3 Home order (actions on NOW objects); Ruling C3 (Moment Call/Message on Home) | part of AM-4 ("compact name-only lines"); actions unchanged on detail / thread / Rio / Lio | — |
| C-84 | Signal line and the Dio glimpse (notification count) removed from Home; one entry "More in Dio" → Dio tab | (C-80) | MC:1138-1150 / :2300-2304 roles are satisfied; conflicts only with the shipped Home layout (MC #25) and W-01/O-1 (count line wording) | AM-4 extension: "Home links to Dio with one entry; Riyo's notification signal lives in Dio." | "More in Dio"; "What's coming up and what's in progress is in Dio."; "Your digital world and today's signal are in Dio." |
| C-85 | "Riyo noticed" weekly routines removed from Home's LATER (not moved to Dio) | (C-80) | MC #3 / Fio Inv 8 placement of routines on Home LATER | AM-4 extension: "Routines are shown in Fio, not on Home." (owner) | — |
| C-86 | Prototype review toggles: "Show the signed Home (rev 2.6)" and "Prototype · back to the prototype Home" | is itself the marker | review aid only; would not ship | none (remove before any production use) | "Show the signed Home (rev 2.6)"; "Prototype · back to the prototype Home" |

Wording notes: no new string contains Freeze §18 / M6 stems (busy-, calm-, peace-, interrupt-, "needed", "because"),
"needs you" (the only "Needs you now" on the calm Home is Home's shipped `HomeFlow.hint`, not new copy), "waiting on
you" (only Home's shipped WAITING title, unchanged), "quiet", scores, streaks, badges or "AI". Checked by
`CalmHomeModelTest.newCopyAvoidsBannedWords`.
