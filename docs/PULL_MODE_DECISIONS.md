# Pull mode: Riyo's notification model (owner decisions, 2026-10-05)

Mantra: **less noise, more life.** Riyo pulls notifications in and pushes only what matters. This changes the Phase 1
relay (docs/RIYO_RELAY_ALGORITHM.md) for the owner's own use.

| # | Decision |
|---|---|
| PM-1 | **Every app is pulled into Riyo**, including apps installed later; an exceptions list in Settings leaves chosen apps alone. Non-important notifications leave the shade and wait in Riyo. **No per-app or per-chat lines** (today's BUNDLE lines are replaced) |
| PM-2 | **One persistent dashboard notification** in the shade: a row of **app icons with a count badge on each** (e.g. WhatsApp icon with "30"), plus what needs you. Updated silently, never sounds |
| PM-3 | Dashboard content: counts, app icons and app names only. **No message text and no people's names** (lock-screen privacy) |
| PM-4 | If swiped away, the dashboard **returns on its next update**. No foreground service |
| PM-5 | **One evening summary pushed daily at 20:00** (what came in today, what still needs you). Reuses Phase 1's daily summary scheduling |
| PM-6 | **Priority = one notification, not one per message**: a priority person or chat, or something needing you now, gets one alert; later messages update it silently (existing relay ALERT rules and budgets) |
| PM-7 | **Safety rule unchanged:** calls, one-time codes, money, security and alarms stay on the phone exactly as posted |
| PM-8 | The dashboard and evening summary **never mention the Life Mirror** ("Your week"); the 2C-1 no-push rule stands |
| PM-10 | **Your priority list always alerts** (owner, 2026-10-05; Contract V4 amendment 1-B APPROVED): anything from a priority person, chat or app alerts, whatever Riyo judges, in any mode **including Sleep**, casual chatter too, past the hourly budget and however late it reached Riyo. Still one alert per chat (later messages within 5 minutes update it silently). The most specific rule wins (a muted sender inside a priority app does not alert). PM-7 safety is unchanged. Riyo's own judgement (Now, safety floor) still alerts for everything else |
| PM-11 | **Counts go down: "All seen"** (owner, 2026-10-05): the dashboard has one "All seen" button. It marks what the dashboard counted as read in Riyo (like opening each one): nothing is learned, nothing is Handled, items that arrived after it stay counted |
| PM-12 | **Periodic recount** (owner, 2026-10-05): every 5 minutes (the listener heartbeat) the dashboard is recounted, so items that expired or were seen in their app drop off. It re-posts only when a count changes, silently; a swiped-away dashboard stays away until then |
| PM-13 | **A priority app's ads are counted, not alerted** (owner, 2026-10-05, option 1): promotions from an app on the priority list go to the dashboard; everything else from it still alerts (PM-10) |
| PM-9 | Build and test now; **install only after the 24-hour reliability re-measurement ends** (after 2026-10-06 16:49 IST) |

## Contract amendment V4 Decision 1-A: Pull mode (APPROVED by the owner, 2026-10-05)

Amends Contract V4 Decision 1 (Relay), which permits other Riyo-originated notifications only "by a later contract":

1. A user may turn on **Pull mode**: every app is relayed except those the user excludes. Off by default; one explicit
   switch.
2. In Pull mode, non-ALERT items, **including kept-quiet ones**, leave the shade and are presented **only as counts** in
   one Riyo **dashboard notification**. The dashboard is posted and confirmed before any original is cleared.
3. The dashboard is a permitted Riyo-originated notification: silent; app icons, app names and counts only (no message
   text, no people's names); it returns on its next update if swiped away; **tapping it opens Riyo** (the exception to
   "no open Riyo").
4. ALERT, safety and protected items are unchanged (calls, codes, money, security and alarms stay on the phone; one
   alert per priority person or chat, later messages update it silently).

Everything else in Decision 1 stands: net-neutral presentation, post-and-confirm before clearing, never re-posting a
removed instance's relay, no launcher badges (the counts drawn inside the dashboard are not launcher badges).
