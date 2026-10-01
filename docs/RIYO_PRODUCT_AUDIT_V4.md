# Riyo Product Audit V4: what is missing and what makes Riyo worth keeping

Mantra: **Less noise. More life.** The user is the core. Every screen should either
**give attention back** (less noise) or **help the user live the day they want** (more life).

## 1. The honest verdict

The engines are strong, but the product doesn't show it yet. Riyo already has:
- a 9-factor priority engine with a safety floor;
- event extraction (dues, debits, deliveries, rides, trips, meetings);
- live event threads with stages ("Driver arriving", "Out for delivery", "Gate changed");
- sender threads;
- behaviour rollups, baselines, patterns, experiments and hold windows.

The UI shows almost none of that intelligence. It shows **counts and lists**, so it feels flat.

Three root causes:

1. **Nothing on screen moves with real time.** Home reads the same at 7 AM and 11 PM, and the same
   before and after a parcel arrives. Riyo knows the time of day, what is in progress and what is due,
   and says none of it.
2. **The three tabs are silos.**
   - Srio notices "WhatsApp pulled you in 14 times tonight".
   - Home never offers to protect that time.
   - Spaces never shows it.
   - The loop *Notice → Understand → Protect → Reflect → Adjust* exists in the code but not in the experience.
3. **Every interaction is a tap-through or a button.** There are no gestures, no undo, no
   "catch up" flow, no moment of completion, no widget and no glanceable surface outside the app.

## 2. Screen by screen

### Home

| Finding | Why it matters to the user |
|---|---|
| Live event threads (ride, delivery, trip, payment being sorted) are computed but never shown on Home | This is the most "live" data Riyo has, and it is invisible |
| Due dates (bill, card, EMI, auto-debit) are extracted but only shown inside cards | No "what's coming" view, so the user still has to remember |
| The sunrise is static: same sun, same waves at noon and midnight | The hero could *be* the clock and the mood |
| No "since you last looked" | The user can't tell what changed, so they re-scan everything |
| Actions are two text buttons per card, with no swipe and no undo | Triage feels like work; it should take seconds |
| Reason lines are truncated ("Deadline …", "Require…") | The one line that explains *why* gets cut |
| No completion moment when everything is handled | There's no emotional reward for "all clear" (the aim is calm, not gamification) |

### Spaces

| Finding | Why it matters |
|---|---|
| 9 identical count cards, same size and weight whether a Space needs you or is silent | Reads as a dashboard, which the brand guide says to avoid |
| Subtitle: "counts, never message text" | Explains the privacy model instead of the value |
| Every Space shows the same kind of number, although Money, Travel and Work mean different things | No Space feels purpose-built |
| No per-Space control on screen (mute exists deep in settings) | The user sees noise but can't turn it down where they see it |
| Space detail repeats the counts card before the threads | Repetition, and the threads are pushed below the fold |

### Srio

| Finding | Why it matters |
|---|---|
| **Bug:** the same suggestion appears twice ("Fewer checks, 8–10 AM"). `Suggestions.from` doesn't de-duplicate patterns that share a type and window | Looks broken |
| "0 unlocks · off · 0 context switches" when data is missing | Zeros look like a failure, not "not enough data yet" |
| Text-heavy suggestion cards ("What we noticed / The idea / Medium confidence") | Reads like a report, not a mirror |
| Hour chart is a thin line and a strip | Hard to feel your own day in it |
| No link from insight to action | Srio notices, but protecting the user means going elsewhere |
| No sense of progress during an experiment | The user starts it and forgets it |

### Store readiness (outside the three tabs)

- **First-day value:** Srio needs days of history, and Home is empty until notifications arrive.
  A new user must get value in the first 10 minutes.
- **Release basics:**
  - release signing and R8 minification;
  - a privacy policy URL;
  - the Play Data safety form;
  - a declaration for the Usage Access permission;
  - check Play's current target-SDK requirement (the app targets 35).
- **Accessibility:** a TalkBack pass, 200 % font scale and touch targets.
- **Robustness:**
  - OEM listener killing (Oppo/Xiaomi): a health card exists, and needs a guided fix;
  - a crash log the user can export (there is no network, so no crash service).

## 3. The core algorithm: Attention Value

Today priority is a **static score at arrival**. Real attention value **changes with time and with the person**.
One engine should decide every item's place, continuously:

```
AV(item, now) = Importance × Urgency(now) × Relevance(user) − InterruptionCost(now)
```

- **Importance:** the existing factor score, normalised 0–1. The safety floor still overrides everything.
- **Urgency(now):** rises or falls with the clock.
  - **Dues:** a sigmoid on the hours left. Low at 5 days, high at under 24 h, maximum when overdue.
  - **Live events:** by stage. "Driver arriving" or "Boarding" is highest, "Shipped" is low,
    and the event expires on its terminal stage or its window (`EventKind.windowMs`).
  - **Messages:** decay with age at the *sender's own* pace, learned from how fast this user usually opens that sender.
- **Relevance(user):** learned implicitly, per sender, app and event kind.
  - Evidence: quick opens, ✓ Handled, 👍, and never-opened or swiped-away items.
  - Model: a Beta posterior with exponential recency decay (14-day half-life). It gives a value and a
    confidence, so new senders stay neutral instead of swinging.
  - It replaces today's raw counters and stays visible and resettable in Learning.
- **InterruptionCost(now):**
  - active mode (Focus, Sleep);
  - approved hold windows;
  - whether this hour is one the user usually protects;
  - how fragmented the last hour already was (many checks means a higher cost).
- **Decision:**
  - **Now:** the result is at least θ, capped at 3, and the safety floor always applies.
  - **Next break:** batched to the next natural break (the screen comes on after 20+ min off) or to chosen digest times.
  - **Held quietly:** everything else low-value.
  - **Done:** handled, expired, or a completed live event.
- **Self-check (no telemetry, all on device):**
  - *Surfaced precision*: the share of "Now" items the user acted on within 30 min.
  - *Miss rate*: the share of held items opened quickly later.
  - θ adjusts slowly within guard rails.
  - Both figures are shown to the user in plain words, e.g. "Riyo held 40 items this week; you went looking for 1".
- **Every decision gets one sentence**, e.g. "Due tomorrow", "You usually reply to Asha within 10 min" or
  "Held: you're in Focus". It must fit on one line, so there are no truncated reasons.

This is what makes Riyo *worth it*. It learns **this user's** attention, not a generic rule, and it proves itself with the user's own numbers.

## 4. Ideas, per screen

### Home: a live command center

1. **Living sky:** the sunrise hero follows the real clock.
   - Dawn → day → dusk → night, with the moon and a few stars; the sun's height is the time.
   - Calm water when all clear, gentle swell when something needs you.
   - Slow Canvas animation that honours "reduce motion".
2. **Happening now:** live event tracks such as Ride · Driver arriving (●●●○) or Parcel · Out for delivery.
   - A stage stepper, updated as notifications arrive; it vanishes when complete.
   - Uses stage labels only, never order ids or text.
3. **Coming up:** the next 7 days of dues and appointments as a timeline, e.g. "Card payment · due Thu", "EMI · in 5 days".
   - Amounts are hidden; they're revealed on tap only if the user turns that on.
4. **Since you last looked:** e.g. "2 new since 3:40 PM · 1 needs you". New items get a soft marker.
5. **Swipe triage with undo:** swipe right = Handled, swipe left = Not important, long-press = Later, with a snackbar undo.
6. **Catch up:** one card at a time, full screen, with a progress ring. It ends on the sky clearing to "All clear". Calm, not gamified.
7. **Morning brief and evening close:** Home's top card changes by time of day.
   - Morning: "Overnight: 14 held, 1 due today."
   - Evening: "3 can wait till tomorrow. Wind down?"
8. **Outside the app:**
   - a home-screen widget ("All clear" / "2 need you" plus the sky);
   - a Quick Settings tile for Focus;
   - an optional single digest notification at the user's chosen times. It is opt-in, never more than 2 a day, and has no streaks.

### Spaces: lenses, not counters

1. **Order by what needs you.** Active Spaces are large cards. Quiet Spaces collapse into one row
   ("Social, Entertainment, News: quiet today").
2. **A purpose-built lens per Space:**

   | Space | What it shows first |
   |---|---|
   | Money | Dues timeline; "3 debits, 1 credit today" (amounts behind a reveal); anything unusual |
   | Travel | Live trips, rides and deliveries with their stages |
   | Work | "2 requests waiting on you", meetings that changed |
   | Personal | "3 people waiting on you, the oldest for 2 h" |
   | Shopping | Orders in transit vs offers, e.g. "82 % offers: hold offers?" |
   | Social / Entertainment | Volume vs usual, with a one-tap "Hold quietly" |

3. **Volume dial on every Space:** Always through / Smart / Quiet. It maps to the existing
   Space mute and routing, visible where the noise is.
4. **7-day pulse:** a small bar row per Space. It shows the Space's rhythm without any content.
5. **Space detail:** no repeated counts card; threads first; the Space's lens pinned at the top.

### Srio: a mirror you want to look into

1. **Day ring:** a 24-hour radial clock laid out like the sun's path.
   - It shows screen time arcs, notification dots, pull-ins, sleep and the Focus windows.
   - Tap an arc to see that hour. This replaces the thin line chart.
2. **One line about your day,** at the top, from InsightEngine's strongest finding, e.g.
   "A calmer evening than your usual Tuesday."
3. **Pulls map (the core loop):** which apps' notifications pulled you in.
   - Example: "WhatsApp pulled you in 14 times; 9 were from 2 groups."
   - The Protect button creates a hold rule, and Home then shows "held quietly".
   - Srio measures the change the next week, so the loop closes across all three tabs.
4. **Honest empty states:** metrics without data show "Needs usage access" or
   "Learning your rhythm: 3 more days", never 0.
5. **Experiments as a living card:** "Day 3 of 7", a mini chart against the baseline, one line of the result so far.
6. **Weekly reflection** (Sunday, in-app only): 3 swipeable cards (rhythm, biggest pull, a change against your usual)
   and one question, "Was this week how you wanted it?", which feeds goals. No scores, no streaks.

## 5. Proposed order of work

| Phase | Deliverable | Why first |
|---|---|---|
| **4A** | Bug fixes: duplicate suggestions, honest zeros, one-line reasons, Space detail repetition | Cheap; removes "looks broken" |
| **4B** | **Attention Value engine**: urgency curves, Beta relevance, interruption cost, self-check, one-line explanations, tests | The core; everything else reads from it |
| **4C** | **Home live**: living sky, Happening now, Coming up, since-last-look, swipe + undo, Catch up | Biggest felt change |
| **4D** | **Spaces lenses**: ordering, per-Space lens, volume dial, 7-day pulse | Turns counts into meaning |
| **4E** | **Srio**: day ring, one line, pulls map with Protect, living experiments, weekly reflection | Closes the loop |
| **4F** | Outside the app: widget, Quick Settings tile, opt-in digest | Riyo becomes glanceable |
| **4G** | Play readiness: release build, first-day value, accessibility, OEM guide, policy and Data safety | Ship |

All of it keeps the existing rules:
- no internet;
- no message text in collapsed views;
- no automatic system control;
- no gamification;
- "mirror, not judge";
- the lifecycle stays OPEN / HANDLED / DISMISSED / EXPIRED.
