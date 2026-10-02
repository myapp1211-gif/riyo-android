# Phase 1: product architecture audit and proposal

Status: audit only, inspected against `RIYO_ALGORITHM.md` (0.30.0). **No implementation code changed.** Phases 2–8 wait for your go-ahead.

---

## A. Current architecture

### A1. Navigation map (`ui/RiyoApp.kt`)

**Primary (bottom bar, `RiyoBottomNav`):** HOME · SPIO · SRIO · LIO · TRIO. These already exist as five persistent tabs with saved and restored state (`Nav.tab`), using Riyo's own bar, not a stock Material bar.

**Secondary routes (31):**

| Route | Reached from | Note |
|---|---|---|
| `centre` | Home bell; Riyo's bundle notification | new in 0.30 |
| `settings`, `settings/{NOTIFICATIONS, SYSTEM, PRIORITY}` | Home avatar | |
| `learned` | Settings | What Riyo has learned |
| `learning` (rules, suggestions, undo) | Settings, Profile | |
| `apps` (app rules) | Settings, Privacy, Profile | |
| `modes` | Settings | |
| `privacy` | Settings, Home (paused card) | |
| `access` | 12 places (contextual "turn on") | correct: the one place for permissions |
| `profile`, `insights` | Settings only | overlap with Learning and Srio, see A4 |
| `history` | Spio → Explore only | buried; search was only here |
| `spio/signal` | Spio, the signal sheet | |
| `worth`, `ledger` | Spio → Explore | |
| `space/{key}`, `notification/{id}`, `thread/{tid}` | many | |
| `srio/experiments`, `srio/noticed`, `behaviour` | Srio | |
| `lio/settings`, `trio/settings` | Settings, plus one contextual link each | |
| `people` | Home (life moment), Trio | |
| `diagnostics` | Settings (debug builds only) | |
| `catchup` | **nothing** | **dead route** |
| `onboarding` | first run | |

### A2. Screen map (what each world shows today)

| World | Today | File |
|---|---|---|
| **Home** | Header (greeting, date, mode) · bell → Centre · avatar → Settings · horizon path over the living sky · NOW / NEXT / LATER selector · one layer at a time · glimpses (Spio / Srio / Lio / Trio) · one habit observation | `HomeScreen.kt`, `HomeSurface.kt` |
| **Spio** | Orbit of areas with counts · today's signal · **"Needs you"** · active now · your areas · quiet · Explore (held quietly, Worth it, Life ledger, History, Add an area) | `SpioScreen.kt`, `SpioMapUi.kt`, `SignalUi.kt` |
| **Srio** | Today / 7 Days / 30 Days (one selector) · 24-hour orbit (tap an hour → panel) · signals · what stood out · your day · experiment · deeper | `SrioScreen.kt`, `SrioGlanceUi.kt`, `SrioViews.kt` |
| **Lio** | Log a moment (icon-based) · possible moments (your yes) · moment constellation · link to Lio settings | `lio/LioScreen.kt` |
| **Trio** | Living tree, sheets with how / people / Lio, no controls on the page (they're in Settings → Trio) | `life/TrioScreen.kt` |
| **Centre** | In Riyo (relayed, unseen, by app) · Today · Search | `NotificationCentreScreen.kt` |
| **Settings** | Your Riyo (name, theme, Attention & modes, What Riyo has learned) · Digital life (Notifications) · System · About | `SettingsScreen.kt` |

### A3. Home data flow (as built)

```
Room (notifications) ─┬─ HomeViewModel.state ─ HomeUiModel ─ ui: urgent, waiting, people, upcoming, asks, live, held…
                      │                         └ AttentionPlanner (NOW/TODAY/LATER) + ModePolicy + lifecycles
                      ├─ glimpses (HomeGlimpses: Spio/Srio/Lio/Trio + Habits observation)
                      ├─ inRiyo (NotificationCentre.waitingInRiyo)
                      └─ priorityOffer, riyoOnlyOffer, lifeMoment, Lio candidates
HomeScreen: Horizon.of(...) → pulse + counts → AttentionSurface (path + sky) → layer content
```

The domain logic is consumed, not duplicated: `Horizon`, `AttentionPlanner`, `LiveEvents`, `ComingUp`, `OpenAsks`, `HomeMoments`, `NotificationSignal`, `HomeGlimpses` and `NotificationCentre` are all pure engines.

### A4. Problems found

**Contradictions with your brief, or between the code and the algorithm:**

1. **Home LATER holds controls** (priority offer, Straight to Riyo offer, shade offer, "Riyo noticed", summary offer). Algorithm §13 currently says this, and your brief §14 says it is wrong. This is a real conceptual bug: offers are product configuration.
2. **The planner's LATER bucket shows under Home NEXT.** `HomeUiModel` puts planner TODAY and LATER threads into `waiting`, shown as NEXT "Waiting · no rush". So "Friday · flight" can sit in NEXT while LATER holds settings offers.
3. **App identity is inconsistent:**
   - NOW live events show a *kind* glyph (car, parcel) with the app name in small text, not the app's icon, although `LiveEvent` has `packageName`.
   - Thread cards, Centre, History, Spio rows and Settings use `AppIcon` (PackageManager, cached).
   - App *labels* are resolved in three places (`AndroidAppInfo.label`, the listener's `getApplicationLabel`, the stored `appName`).
   - There is no single `AppIdentityResolver`.
4. **Spio shows "Needs you"**, which duplicates Home ("Home has the details"). Spio should explore sources, not repeat attention.
5. **Centre is reached from a bell; Settings from the avatar.** Your brief wants the Centre reached from the **Riyo identity/glyph**, with Settings inside it. History, Learned and Rules are scattered (Spio → History; Settings → Learned / Learning / Apps).
6. **Seen in app (§29).** Opening an app marks that app's waiting items `SEEN_IN_APP`, and they leave Attention as an inferred HANDLED.
   - **Learning is already safe:** `SEEN_IN_APP` never teaches (`AttentionLifecycle.teaches` is only OPENED or DISMISSED).
   - **The overclaim is in presentation:** it reads as handled for every chat in the app.
7. **Mentions:** detected only by "mentioned you" or "@you", which misses "@YourName" (algorithm §19.1).

**Structural issues:**

8. **Dead route:** `catchup` (CatchUpScreen) has no way in.
9. **Overlapping screens:**
   - `profile` and `insights` overlap with Learning, Learned and Srio.
   - `worth` and `ledger` are Spio sub-pages that no other surface reaches.
10. **Settings structure** has 3 groups; your brief proposes 6 (Your Riyo, Digital life, Real life, Life, Privacy, System). Lio and Trio settings exist but sit under Settings rows, not grouped.

**Correct already (keep):**

- five-tab shell;
- one selector in Srio;
- no settings icons on pages;
- access through one screen;
- privacy-masked collapsed rows;
- event freshness (STALE ≠ COMPLETED, tested);
- promotional notifications not becoming events (tested);
- quiet Home wording ("Nothing needs you.").

---

## B. Proposed navigation architecture

```
                    RIYO glyph (Home header, top right) ──► RIYO CENTRE
                                                             ├─ Notifications   (in Riyo · today)        [exists]
                                                             ├─ Search          (everything kept)         [exists]
                                                             ├─ History         (handled · expired · quiet) [exists: move entry here]
                                                             ├─ Suggestions     (Riyo noticed, offers)    [exists: moved from Home LATER]
                                                             ├─ What Riyo learned                         [exists]
                                                             ├─ Rules & undo    (Learning screen)         [exists]
                                                             ├─ Modes                                     [exists]
                                                             └─ Settings ───────► grouped (C2)            [exists]
 Bottom bar:  HOME   SPIO   SRIO   LIO   TRIO      (unchanged routes and state saving)
```

- **The Centre is not a sixth tab.** It is one tap from Riyo's glyph on Home, which carries a small dot when something waits in Riyo. That replaces both the bell and the avatar: one entry instead of two.
- **On Spio, Srio, Lio and Trio**, the same glyph sits top-right, so the Centre and Settings are always one tap away and no page needs its own settings icon.
- **No new screens are invented.** Every Centre entry already exists; this is regrouping.
- **Dead and duplicate routes:**
  - `catchup`: remove (its function is covered by Home + Centre).
  - `profile`, `insights`: keep the routes, reached from Centre → What Riyo learned. Merging them is a later phase.

### B2. Settings structure (single source of truth, regrouped)

| Group | Rows (all existing) |
|---|---|
| **Your Riyo** | Name & theme · Attention & modes |
| **Digital life** | Notifications (relay, priority people, shade, summary, Flow Guard) · Spaces & app rules · Behaviour (Srio measurement) |
| **Real life** | Lio · Moments & people |
| **Life** | Trio |
| **Privacy** | Data & privacy · Permissions (Riyo access) |
| **System** | Keep Riyo running, backup, samples, pilot · Diagnostics (debug) · About |

---

## C. Page responsibility matrix

| Page | Question | Owns | Must not show |
|---|---|---|---|
| Home | What matters right now? | the attention flow (NOW / NEXT / LATER), pulse, kept count, glimpses, ≤ 1 observation | lists of all notifications, analytics, settings, offers |
| Spio | What entered my digital world? | sources (apps with icon and count), areas, signal volume, surfaced vs quiet, events by source, Worth it, Life ledger | "Needs you" (Home's), attention judgements |
| Srio | What did I do with my attention? | time, checks, switches, quiet time, 24-h rhythm (scrub), patterns, experiments (one row) | notification lists |
| Lio | What happened in my real life? | moments, places, log a moment, confirmations, memory | notifications, feeds, scores |
| Trio | What is my life becoming? | synthesis (tree), seasons, explanations | scores, controls |
| Centre | Control and history | notifications in Riyo, search, history, suggestions, learned, rules, modes, settings | glance content |

---

## D. Home redesign (Phase 3, mapped to existing domain logic, no new semantics)

**Top:** day and date (time of day in the greeting) · mode only when not Normal · the Riyo glyph (→ Centre).

**Attention Flow** (the existing horizon path over the living sky):

- **Pulse** (STILL / GENTLE / PRESENT / STRONG) drives the environment, never a label:
  - glow depth;
  - breath speed;
  - path brightness;
  - STILL = no motion and a sparse screen.
- **One list under the flow, in three short bands**, not one layer at a time, so the 5-second glance needs no tapping.

| Band | Content (existing sources) | Cap |
|---|---|---|
| **NOW** | events in motion (`LiveEvents` + `Horizon.isNow`) · "N waiting on you" · urgent threads (planner NOW) · a life moment / Lio question | 3 objects + "N more" |
| **NEXT** | approaching events · `ComingUp` today/tomorrow · open asks · planner TODAY threads | 3 + "N more" |
| **LATER** | **future things only:** `ComingUp` beyond tomorrow · planner LATER threads (due later) · a weekly routine from `Habits` that falls in the next 7 days ("Sunday · Swiggy, usually around 8 PM") | 3 + "N more" |

- **Every object shows source identity:** the app icon and app name (PackageManager), the event in Riyo's words, and when. Never message text (`PrivacyPresentationPolicy` unchanged).
- **Actions only where real:**
  - Open *App* (the cached tap action, else its launcher);
  - Handled / Not important (threads);
  - Open in Calendar only when the event came from a calendar app.

  No invented buttons.
- **Signal line** (compact, taps → Spio): "481 notifications · 37 surfaced · 444 kept out of your way". These are received / surfaced / kept, kept separate exactly as `NotificationSignal` defines them.
- **Glimpses:** one slim row, Spio · Srio · Lio · Trio (existing `HomeGlimpses`), hidden when there is no data.
- **≤ 1 observation:** the existing habit observation only (evidence-gated). Nothing else.
- **Quiet Home:** when the pulse is STILL and the bands are empty, show "Nothing needs you." and the signal line. Nothing else; no filler.
- **Offers leave Home:**
  - the priority list, Straight to Riyo, shade, summary and "Riyo noticed" move to Centre → Suggestions;
  - Home shows at most a one-line "1 suggestion in Riyo" under the glyph dot, never a card.

## E. Components (create or reuse)

- **Reuse:**
  - `AttentionSurface` (path + sky);
  - `RiyoThreadCard`;
  - `NowEvent` (switched to the app icon);
  - `WaitingObject`;
  - `HomeGlimpseRow`;
  - `RiyoBottomNav`;
  - `RiyoScaffold`;
  - `AppIcon`.
- **Create:**
  - `AppIdentityResolver` (domain-facing interface + Android implementation; label + icon, one cache; package name is the identity). `AppIcon`, `AndroidAppInfo` and the listener all use it.
  - `FlowBand` (a NOW / NEXT / LATER section with a cap and "N more").
  - `RiyoGlyphButton` (header entry to the Centre, with a dot).
  - `CentreHub` (the Centre's index rows).

## F. Routes (Phase 2)

- **Add:** none required. Existing routes are regrouped behind the Centre.
- **Remove:** `catchup` (dead).
- **Change:**
  - the Home header bell + avatar become one Riyo glyph → `centre`;
  - the Centre gains index rows → `history`, `learned`, `learning`, `modes`, `settings`, and a "Suggestions" section;
  - Settings regrouped into 6 sections.

## G. State and data flow changes

- **`HomeUiModel`:**
  - expose planner TODAY and LATER separately (today both are merged into `waiting`);
  - build LATER from `ComingUp` (beyond tomorrow) + planner LATER + next-7-days weekly habits.

  The planner's rules are untouched.
- **Suggestions** (offers + `Noticed`) move from Home state to a Centre state (same sources).
- **`HomeGlimpses`:** unchanged.
- **`Horizon.of(worth=…)`:** `worth` becomes the LATER future count (algorithm §13 text updated).

## H. Algorithm changes proposed (presentation semantics only; flagged for your yes)

1. **§13: Home LATER = future things.** Offers move to the Centre. *Presentation only:* no ranking, bucket or lifecycle rule changes.
2. **§7 / §10, seen in app:**
   - rename the presentation to "You opened *App* after this arrived" (already the History note);
   - keep it out of learning (already true);
   - optionally keep these items in the Centre's "Today" (already true).

   Smallest safe change: none to the logic. Your earlier request ("once I open WhatsApp it disappears in Riyo") stands. *Alternative if you prefer:* stop treating `SEEN_IN_APP` as inferred HANDLED for **group** chats only.
3. **§7 mentions:** also match "@*your name*" from Settings, so a group mention alerts.

None of these touch capture, dedupe, priority, safety floor, modes, the planner rules, event freshness or the learning precedence.

## I–K. Tests and validation plan

- **Every phase:** a full unit and UI suite (857 today), lint, assembleDebug, and screenshots (light and dark).
- **New tests:**
  - navigation: 5 tabs, back, state preservation, Centre and Settings entry, deep links from glimpses;
  - LATER contains no offers;
  - LATER future items;
  - completed and stale events never in NOW (existing, kept);
  - promotional ≠ event (existing, kept);
  - app identity on NOW events and Centre rows;
  - quiet Home renders only the quiet state;
  - privacy masking on every new row.
- **Real device:** after Phase 3, install and walk Home, Spio, Srio, Lio, Trio, Centre and Settings. Real notifications from Amazon, WhatsApp, Uber, Swiggy, Gmail, a bank and a calendar need **you** to trigger them; I'll check icons, states and privacy read-only through adb (package names and keys only). Nothing is called validated until that is done.

## L. Remaining product issues (after Phase 3)

- Spio is still an orbit of areas; your brief §24 wants sources (apps with icon and count) inside areas: Phase 4.
- Srio has no app-switch count per scrubbed range in the hour panel yet (check in Phase 5).
- Lio log categories versus your list (coffee/reset, connection, outdoors, achievement, learning, health, explore, celebration): the mapping needs checking in Phase 6.
- `profile` / `insights` merging.

## M. Recommended next step

Approve (or edit) **B, D and H**. Then Phase 2 (navigation shell, Centre hub, Settings regrouping, dead route) and Phase 3 (Home bands, LATER fix, app identity) go together, as one tested and screenshotted build. Install only when you say "install".
