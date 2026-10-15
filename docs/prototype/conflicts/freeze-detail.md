# DIO freeze conflicts: situation detail screen (`dio-w-detail`, FD-1…)

Same authorities as [`../PROTOTYPE_CONFLICTS.md`](../PROTOTYPE_CONFLICTS.md) and the component rows in
[`freeze-ui.md`](freeze-ui.md) (FU-*) and model rows in [`freeze.md`](freeze.md) (F1-*). Owner decisions
OWNER-DIO-DESIGN-FREEZE-1015 / OWNER-DIO-FINAL-IMPL-1015. **No copy below is approved** (M-b). Recorded, not resolved.

| # | Surface / line | Marker | Conflicts with | Amendment candidate / new copy |
|---|---|---|---|---|
| FD-1 | Status pill "Needs me" on a NEEDS_ME situation's detail | Prototype marker in the top bar (every state of the screen) | rev 2.6/2.7, V4:340, AC-A5 (Dio shows no needs-you) | AM-freeze-1 (FU-1) |
| FD-2 | Pill words "Happening", "Settled", "Not sure yet" | top bar | none signed | FU-2 copy reused |
| FD-3 | "Next: {stage}" (DioSituation.expectedNext; a stage label only, never a time; a time-like value is dropped) | top bar | mockup "Expected by 4:20 PM", "Check-in opens in 8 hours", "Your package is nearby" (no source, F1-7…F1-13): not built | new copy "Next: " |
| FD-4 | One interpretation line (DioSituation.interpretation, e.g. "Your package: out for delivery.") in a glass card | top bar | the line itself is Stream 1 copy (F1 rows) | none new here |
| FD-5 | Change callout: overline "Changed" / "Moved forward" / "Settled" + line (the change's line since lastLooked, else the status line); time only when the change is in changesSince | top bar | AM-6 | FU-3 labels reused |
| FD-6 | Details: "Details", "Source", "Started", "Updated", "Evidence", "Based on {n} notification(s)", "Coverage", "Observed throughout" / "Riyo could observe only part of this time. Some updates may be missing." / "Riyo isn't observing notifications right now. New updates can't appear here.", "Confidence", "Recognised" / "Riyo isn't sure what this is", "Not known" | top bar | "Confidence" is a new user-facing concept (never a number); coverage wording is new | new copy (M-b); AM-freeze-2 for the UNKNOWN wording |
| FD-7 | Actions "Open in {app}", "Open in Riyo", "Handled", "Not important" | top bar | "Open in Riyo" is Stream 1 prototype copy; the others are the item detail's existing labels and calls | none new |
| FD-8 | Open-source result lines "Opened the app. The exact screen isn't available once a notification leaves the shade." / "That app can't be opened from here." | — | the item detail says the same with the app's name; here without it | new copy |
| FD-9 | UNKNOWN: UnknownCard on top; "Was this useful?" → "Thanks. Nothing was saved." (callback only, nothing stored) | top bar | FU-4: storing answers would be a new operational key (owner decision, not built) | new copy |
| FD-10 | Not found: "Riyo no longer has this" / "It may have ended and passed the time Riyo keeps things, or what it was based on was removed." + "Back" | top bar | none signed | new copy |
| FD-11 | Mockup elements NOT built: "Track on Amazon", order id / item / courier / address rows, flight number, route, seat, terminal, QR / boarding pass, "View full details", ETA lines, "Typing…", "Awaiting your reply" | — | message content and unobservable facts (F1-7…F1-13, #49/AD-15) | not built |
