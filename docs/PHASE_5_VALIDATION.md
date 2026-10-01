# Phase 5 — Foundation fixes and six new capabilities (0.17.0)

The plan is in `RIYO_PRODUCT_AUDIT_V5.md`. The owner asked for all of it.

**Contract check (§70/§72):** every item is class B (fits), or an existing roadmap item:
- the event ledger (§39);
- evidence-based reclaimed time (§54);
- reminders (§58).

**Rules kept:**
- No INTERNET permission, and nothing leaves the phone.
- Collapsed views carry no message text.
- No new lifecycle states.
- Every automatic behaviour is off until one tap (calm summary, Flow Guard, Plan Focus, Hold quietly, Always let through).
- Every change has an undo.

## What was built
| Phase | Delivered |
|---|---|
| 5A | See the details below the table. |
| 5B | See the details below the table. |
| 5C | See the details below the table. |
| 5D | See the details below the table. |

### 5A: Foundation fixes
- **Reminders reach the user.**
  - A REMIND posts one Riyo notification at its time. It shows the source (masked) and the kind, never the message, and the lock screen sees only "Riyo reminder".
  - The permission is asked when the user sets a reminder.
  - Snoozes stay quiet.
- **Screen state is computed off the main thread** (`flowOn(Default)`) for all screen view-models.
- **The ledger:**
  - two tables, `event_ledger` and `source_days` (Room v11, additive migration, tested);
  - kept in step from the notification stream;
  - cleared by "delete history" and "erase everything".
- **The background scope logs and contains failures** instead of crashing the app.

### 5B: Open asks and Worth it
- **Open asks:**
  - direct conversations whose message asks something of the user, in English or Hinglish;
  - open until handled or dismissed, or 7 days;
  - shown in "Waiting, not urgent" with who, app and age only, plus Done and undo.
- **Worth it** (Spaces → Worth it):
  - per person, chat and app over 7 days, "N of M mattered";
  - proposes Hold quietly at 5% or less (with at least 15 received) and Always let through at 80% or more (with at least 4);
  - shows what the user already chose, with one tap and undo.

### 5C: Life minutes and the forecast
- **Life minutes:**
  - phone-free waking time (7 AM–11 PM, gaps of at least 5 min between screen-on periods) and the longest stretch;
  - "reclaimed" only above the user's own usual by this time, from at least 3 comparable measured days;
  - shown in Srio Today and on Home.
- **Attention forecast:**
  - tomorrow by part of day, from the user's own surfaced notifications per hour on similar days (at least 3) plus known moments;
  - calm, busy or stormy relative to the user's own mean;
  - the calmest stretch has "Plan Focus", a notification whose button starts Focus.

### 5D: Life ledger and Flow Guard
- **Life ledger** (Spaces → Life ledger): the month as parcels, rides, trips, payment problems and how they ended, meeting changes and money movements, plus a list with stages, apps and dates.
- **Flow Guard:**
  - off by default; offered in Srio once the user has 30-minute stretches, and switchable in Settings;
  - a "stretch" is the same app in the foreground with the screen on for at least 20 min, read from UsageEvents;
  - during a stretch, a Low/Noise notification from another app is snoozed for 25 minutes;
  - protected items (calls, alarms, money, security, codes, pinned) and the current app are never held;
  - Android has already played the sound, and the UI says so plainly.

## Tests
New test classes:
- `LedgerRepositoryTest` (4), including the v10 → v11 migration and no text in ledger rows;
- `AsksWorthTest` (5);
- `LifeForecastTest` (5);
- `LedgerFlowTest` (3).

Full suite: 596 tests, 0 failures. Screenshots reviewed: Home shows Open asks and Life minutes with sample data.

## Limits and honest notes
- **Open asks** use phrase patterns, so some requests will be missed and some casual questions caught.
- **Life minutes** count screen-off and idle gaps. A phone face-down on a desk counts as "away", which is what it is.
- **The forecast** needs at least 3 days of the user's own history, otherwise it doesn't show.
- **Flow Guard** depends on Usage access and on Android's usage events arriving promptly. Some OEMs delay them.
- **Not yet verified on device:** reminder notifications at the set time, Flow Guard holding, the forecast and life minutes on real data, the ledger filling over days.
