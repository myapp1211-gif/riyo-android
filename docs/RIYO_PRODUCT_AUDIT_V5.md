# Riyo Product Audit V5: the whole build, what's missing, and what nobody has built

Riyo 0.16.0 is about 21,300 lines of Kotlin, with 24 screens, 80 test classes and 579 tests. It is checked here against `RIYO_MASTER_CONTRACT.md` (v1.1).

## 1. What is built (by contract phase)

| Phase | Status | Notes |
|---|---|---|
| 1 SEE | Done | Capture, classification, Spaces, events, privacy. |
| 2 ATTENTION | Done | NOW/TODAY/LATER, flood guard, lifecycle, reasons, History. |
| 2B PERSONALIZATION | Done | Custom Spaces, Move to Space, app/sender/conversation rules, learned suggestions with confirmation. |
| 2C CONTEXT | Done | Modes, conversation and message intelligence, basic Hinglish signals (`TextSignals`: "kal", "3 baje", "bhej dena"). |
| 2D EVENTS | Mostly | Event threads (ride, parcel, trip, payment, meeting, cross-app transaction). **No persistent event ledger**: events are recomputed and vanish with retention (7 days by default). |
| 3A–3C BEHAVIOUR | Done | Usage measurement, rollups, baselines, patterns, insights, experiments, goals, day ring, pulls. |
| 4 ASSISTANCE | Partly | Attention Value, live layer, Coming up, Catch up, Riyo noticed, calm summary, widget, Home moments. **Reminders don't notify** (see below). |
| 5 ACTION | Minimal | "Open the app" from an active notification only. |

## 2. Problems found (fix before adding)

1. **Reminders never reach you.**
   - "Remind me at 6 PM" only moves the item to the top of Now *inside* Riyo. Nothing appears on the phone at 6 PM.
   - This breaks the user's trust (contract §58).
   - Fix: when a reminder is due, post one silent Riyo notification with masked content, through the same channel machinery as the calm summary.
2. **Home and Spaces do heavy work on the main thread.**
   - The planner, event linking, relevance learning and Space lenses re-run on every database change and every minute, without `flowOn(Default)`.
   - Home builds the Dashboard twice and links events four or more times per pass.
   - This will lag with real history (thousands of notifications).
   - Fix: one shared snapshot per tick, computed off the main thread and memoized.
3. **Retention makes long-term features impossible.**
   - With 7-day retention, monthly views, "this month: 4 trips", and long-term relevance all disappear.
   - Fix: a small content-free **ledger** table (event kind, stage, app, time, counts; never text) that survives retention.
4. **"Clear until" only knows events Riyo saw in notifications.**
   - Your calendar's meetings are invisible unless an app notified about them.
   - Fix: optional, off-by-default READ_CALENDAR (times and titles stay on the phone).
5. **Nothing has been validated on a real device since Phase 4.**
   - A guided 10-minute owner checklist (screens, counts only, no screenshots of private content) would close this.
6. **Riyo's accuracy has never been measured on the owner's real data.**
   - `ValidationMetrics` and the accuracy labels (v7) exist, but no counts-only report has been run on the device.
   - We don't know Riyo's real precision.

## 3. What nobody has built: six ideas that are Riyo's own

Each idea was checked against contract §70/§72.

### A. Attention Forecast: a weather report for your attention
- **What it is:** tomorrow's interruption load by hour, predicted from *your* history by weekday plus known events (meetings, deliveries, dues).
  - Example: "Tomorrow: stormy 9–11 AM (work bursts + a delivery), calm after 7 PM."
  - It offers one tap to protect the calm stretch.
- **Why it's new:** apps report the past. Nobody forecasts attention.
- **Contract:** Srio + Assistance (§46, §52). Fits (B).
- **Data:** it has hourly notification and pull counts (rollups) and the event layer. No new permission.

### B. Open Asks: what people are waiting for *from you*
- **What it is:** across all apps, Riyo detects requests made to you ("can you send…", "please review", "bhej dena", "call me") and keeps a quiet list.
  - Example: "3 people asked you for something this week. Oldest: 2 days."
  - It shows who, the app and how old the request is. The words appear only when you open it.
  - Handled closes it, and it auto-closes if you reply in that app (Riyo sees the conversation go quiet or you open it).
- **Why it's new:** inboxes show messages. Nobody shows the *obligations* hidden inside them.
- **Contract:** Message and Event intelligence (§34, §39). Fits (B).
- **Privacy:** collapsed view is safe (§10).

### C. Life Minutes: reclaimed time with real evidence
- **What it is:** measures your phone-free stretches during waking hours from Android's screen-on/off records.
  - Example: "Longest phone-free stretch today: 2h 10m (4–6 PM)."
  - Reclaimed time is defined honestly as *phone-free waking minutes above your own baseline*. That finally makes the contract's "reclaimed time" metric (§54) evidence-based.
- **Why it's new:** screen-time apps count usage. Nobody celebrates the time *away* and proves it.
- **Contract:** §54, §56 (phone is input, life is output). Fits (B). No fake metrics.

### D. Worth-it ledger: signal-to-noise per source
- **What it is:** for each app, person and group, how many of its notifications actually mattered to you.
  - Example: "College group: 140 this week, 2 mattered. WhatsApp · Mom: 6 of 6 mattered."
  - It offers one tap: hold the noisy ones quietly, and let the always-worth-it ones through.
- **Why it's new:** "mattered" is measured from what you did (Attention Value relevance). It isn't a guess or a raw count.
- **Contract:** Learning and personal profile (§42, §43). Fits (B). No permanent rule without your tap.

### E. Flow Guard: protect the focus you already have
- **What it is:** Riyo learns your real deep-work stretches (long single-app sessions with no pull-ins).
  - When you're in one and a low-value notification arrives, Riyo moves it out of your shade until the stretch ends, using the existing approved-hold mechanism.
  - Example: "You were in flow in Docs for 48 min; 6 notifications waited."
- **Why it's new:** focus modes are manual. This one follows what you're actually doing.
- **Contract:** Context (§36), with explicit one-time approval. **Android limits (§62):**
  - The sound or vibration has already happened by the time Riyo sees the notification.
  - Only the visual pile is protected.
  - We must say so plainly.

### F. Life Ledger: your digital life as a timeline of real events
- **What it is:** the persistent, content-free event ledger from problem 3, shown as a month view.
  - Example: "October: 6 deliveries, 3 rides, 2 trips, 4 bills paid on time, 1 payment failed and resolved."
  - Tap an event to see its stages.
- **Why it's new:** cross-app life events, with no message text, kept on the device.
- **Contract:** the Event Ledger (§39). An existing roadmap item.

## 4. Recommended order

| Step | What | Why first |
|---|---|---|
| 5A | Fix problems 1–3 (reminder notifications, off-main-thread snapshot, content-free ledger table) | Trust, speed, and the foundation C, D and F need |
| 5B | **B. Open Asks** + **D. Worth-it ledger** | Biggest everyday value; built on the engine we have |
| 5C | **C. Life Minutes** + **A. Attention Forecast** | Makes "reclaim your time" real and forward-looking |
| 5D | **F. Life Ledger** + **E. Flow Guard** (with honest Android limits) | Long-term depth |
| Later | Calendar (optional), owner validation run, Play readiness | |

The database needs one additive migration (v10 → v11, for the ledger). Everything stays on the device with no INTERNET permission, and every new automatic behaviour needs one explicit tap.
