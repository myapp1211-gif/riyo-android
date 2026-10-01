# Pilot monitoring (0.19.1)

**Owner decision (2026-10-01):** option A. Testers share a counts-only report themselves. There is no backend and no INTERNET permission.

## How it works
1. **On the phone**
   - Riyo keeps a small health log: app starts, listener connects and disconnects, alerts posted, and crashes. Crashes record exception types and Riyo code locations only, never the error message.
   - It also keeps usage counters: opens, minutes in Riyo, and screen visits by route pattern.
   - Both stay in app-private files (`files/pilot/`).
2. **Settings › Pilot report**
   - "See what's in it" shows the exact JSON.
   - "Share report" opens the share sheet, so the tester sends it themselves.
   - An optional name can go on the reports; otherwise a random install ID is used.
3. **You** add the files to the Riyo Pilot Console (`tools/pilot-console.html`, also published as a private Artifact). It runs entirely in your browser, and nothing is uploaded.

## What the console shows
- Number of testers: one per install that shared a report.
- Active in the last 7 days.
- Minutes and opens per day in Riyo.
- Days opened (a stickiness signal).
- Most-visited screens.
- "Riyo got it right": handled vs. Not important / less-like-this.
- Missed-item candidates.
- Notifications per day, and the share surfaced.
- Phone screen time.
- Listener health and crashes.
- Permissions and app versions.

## Never in a report
- Message text, titles, sender or chat names, phone numbers, amounts or OTPs.
- Contacts, people's names, notes or moment dates.
- Location, or exception messages.

`PilotReportTest` feeds the real pipeline synthetic notifications and source labels, then checks that none of them appear in the report.
