# Phase 4 — Home, Spaces and Srio, live (0.15.0): Validation

The plan and the reasoning are in `RIYO_PRODUCT_AUDIT_V4.md`. Play Store readiness (4G) was deferred by the owner.

Owner principle for this phase: **Riyo does it for the user.** It infers what it can and proposes one change at a time,
which the user accepts with one tap (and can undo). It doesn't ask the user to configure things.

## What was built

| Phase | Delivered |
|---|---|
| 4A | Duplicate Srio suggestions removed (de-duplicated by type and window). Srio no longer shows "0 · off · –". One-line reasons are no longer cut off. The Space page no longer repeats the counts card. |
| 4B | **Attention Value engine** (`domain/engine/AttentionValue.kt`). See the details below the table. |
| 4C | **Home, live.** See the details below the table. |
| 4D | **Spaces as lenses** (`SpaceLens.kt`). See the details below the table. |
| 4E | **Srio.** See the details below the table. |
| 4F | **Outside the app.** See the details below the table. |

### 4B: Attention Value engine
- **Urgency curves:**
  - dues rise as the deadline approaches;
  - live events peak at their decisive stage;
  - messages fade at the pace this user usually opens that source.
- **Relevance** is learned from what the user did (Beta posterior with a 14-day half-life):
  - opened quickly, ✓ Handled, 👍, pinned;
  - "Not important", 👎, swiped away, untouched.
- **Interruption cost** comes from the mode, hold windows and how fragmented the last hour was.
- **Safety floor:** safety items always go to Now.
- **One-line reasons** contain no content.
- **Weekly self-check:** "kept N out of your way; you went looking for M".

### 4C: Home, live
- **Living sky:** follows the clock with a sun arc, the moon and stars at night, and ambient waves. It stays still when the phone's animations are off.
- **Since you last looked.**
- **Morning brief and evening close.**
- **Happening now:** event tracks such as ride, parcel or trip, with a stage stepper.
- **Coming up:** dues and appointments by day, with no amounts.
- **Swipe actions:** right = Handled, left = Not important, with undo and TalkBack actions.
- **Catch up:** one card at a time, ending on a clear sky.
- **Riyo noticed:** proposes "always let through" for people you always open, and "hold quietly" for apps you never open. This replaces the manual "tell Riyo who matters" prompt.
- **Learned demotion:** sources you reliably let wait move out of Now. This never applies to safety items or reminders.

### 4D: Spaces as lenses
- **Each Space answers its own question:**
  - Money: what's due;
  - Travel: live trips;
  - Work: requests waiting;
  - Personal: "N people waiting on you, oldest N h";
  - Shopping: orders on the way and the share of offers;
  - others: busier or quieter than usual.
- **7-day pulse** for each Space.
- **Ordering by need:** active Spaces large and first, calm ones two by two, quiet ones in a single row.
- **Volume dial** (Always / Smart / Quiet) using the existing Space rules, with undo.
- **One-tap "Hold quietly?"** when a Space is mostly noise. Never offered for Money.

### 4E: Srio
- **Day ring** you can tap:
  - 24 hour rays;
  - pull-in dots;
  - a Focus arc;
  - a night band;
  - the sun at the current time.
- **One line about the day,** with "See why".
- **Only real stats.**
- **"What pulled you in":** apps whose own notifications were followed by opening them within 2 minutes. One-tap Protect (Quiet app rule, with undo).
- **One-tap enable** of notification-timing analysis.
- **Weekly question:** "Not quite" turns the best evidence into a one-tap experiment.
- **Lighter suggestion cards;** starting your own experiment or goal is de-emphasised.

### 4F: Outside the app
- **Home-screen widget** (counts only, sky colour by time of day).
- **Optional calm summary:**
  - off until the user turns it on;
  - at the hours the user already picks up the phone, inferred from their unlocks (fallback 1 PM and 8 PM);
  - silent, counts only;
  - posted only when there is something to say;
  - an inexact alarm, so no exact-alarm permission;
  - POST_NOTIFICATIONS is requested only when it is turned on.
- **Quick Settings mode tile:** already existed, unchanged.

## Rules kept
- No INTERNET permission, backend, telemetry or AI services.
- Collapsed surfaces show no message text, names (masked), amounts, OTPs or links. This covers Home, Catch up, Spaces, the widget and the summary. Tests check it.
- Nothing silences the phone, changes Do Not Disturb or blocks apps.
  - "Hold quietly" and "Protect" are Riyo ranking rules (Quiet: real events still come through).
  - Every one-tap change has an undo.
- No streaks, scores or engagement loops. The summary is opt-in, at most twice a day, and only sent when there's something to say.
- The lifecycle is unchanged (OPEN / HANDLED / DISMISSED / EXPIRED). The database schema is unchanged (new preferences only).

## Automated evidence
- **New test classes:**
  - `AttentionValueTest` (16): urgency curves, relevance learning and decay, reply pace, safety in Sleep, content-free reasons, live events, Coming up, Noticing, self-check.
  - `SpaceLensTest` (6): Money dues, people waiting without names, pulse, the "Hold quietly" offer (never Money), the volume dial from rules, tiers and overview.
  - `GlanceTest` (4): summary counts without content, "nothing to say" means no notification, inferred summary times, next-alarm calculation.
- **Existing suites** pass, including `HomeV3Test` privacy and thread tests and the Robolectric UI tests (ambient motion is disabled in tests).
- **Full suite:** 573 tests, 0 failures.
- **Robolectric screenshots** were reviewed for Home, Spaces, Space detail and Srio.
  - Fixes from that review: meeting reason wording, dial labels, the night band, the ring's labels.

## Real device
| Item | Result |
|---|---|
| Install 0.15.0 | See the commit report; installed only if the phone was idle |
| Everything visual and interactive on the device (sky, swipe, Catch up, widget, summary) | **Not verified on device yet.** Needs a hands-on pass by the owner. |
