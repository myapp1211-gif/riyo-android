# Phase 4H — Home moments (0.16.0)

**Request:** the owner felt Home was flat and asked for all six of the proposed hero ideas.

**Contract check (§70/§72):** this is classed as B, a new requirement that fits.

| Principle | How this phase meets it |
|---|---|
| §3 "need Riyo less" (superseded by v1.7 #27) | "Clear until…" gives permission to put the phone down. |
| §23 the hero should feel alive | Everything is drawn from real data. |
| §10 privacy | Masked names only; no message text, amounts or links. |
| §12 lifecycle | No new states. |
| Database | No schema change. One preference key set records which once-a-day moments were shown. |
| §55 rewards | No streaks or points. The rituals show real counts, once per day. |
| §63 no fake metrics | Every visual maps to a defined count or a known time. |

## What was built
- **The tide** (`HomeMoments.tide`): the water rises with what is waiting. Urgent items weigh 1 and waiting items 0.35, on a saturating scale. When everything is clear the water is calm and flat, and it falls as items are handled.
- **Lanterns:** what is held quietly (open Low/Noise items plus items held by the current mode) shows as up to 7 lanterns on the horizon. The real count is in the Held card and the accessibility label.
- **Day line:** today's timed, open moments are drawn along the bottom of the sky with the current time on it, for example "4:30 PM · Meeting". Dues known only by date (stored at 23:59) are excluded.
- **Clear until:** shown only when nothing needs you. It uses known timed moments only, for example "You're clear until your 3 PM meeting." or "Nothing scheduled for the rest of today." It is not shown when something is due today without a time.
- **Waiting on you:** conversations waiting on you, never money. Each shows masked initials and a ring that fills with the wait, measured against 3× the user's own reply pace for that source (2 h when unknown). Tapping opens the thread.
- **Boats and lights:** parcels show as boats and rides or trips as lights. Each sits on the water at its stage along the event's path and fades when complete.
- **Morning and evening rituals:**
  - Morning: on the first look between 5 and 11 AM, the sky rises from dawn and the hero says "While you slept: N held quietly, nothing urgent".
  - Evening: after 9 PM the sky sets, the hero says "You handled N today; M stayed out of your way.", and a Wind down pill appears.
  - Each ritual is shown once a day and marked seen when the user leaves Home. Nothing is shown when nothing happened.
  - The animation is skipped when the phone's animations are turned off.

## Tests
- `HomeMomentsTest` (6 tests): day marks are timed, open and today only; "clear until" uses known moments only; tide behaviour; people waiting are masked, conversation-only and use the user's pace; the morning ritual appears once with real numbers; the evening ritual appears only when something happened.
- **Full suite:** 579 tests, 0 failures.
- **Screenshots:** light and dark were reviewed. That review led to two layout fixes: lanterns moved clear of the Catch up pill, boats moved onto the front wave, and the subline kept clear of the sun.

## Not verified on device
- How the animated sky and the rituals feel at real times of day.
- The people ring with real conversations.
- Boats with a real delivery or ride.
