# Riyo Phase 4 — LIFE: architecture audit and plan

Status: audit and plan written 2026-10-01. **Life 4A (Foundation) is implemented in 0.19.0.** Life 4B–4E are planned, not built.

> **Naming.** The repository already used "Phase 4A–4H" for the attention work: the Attention Value engine, live Home, Spaces lenses, the outside-the-app surfaces and Home moments. Those shipped in 0.15–0.16.
> To avoid two different "4A"s, this document and the code call the new phases **Life 4A … Life 4E**. Contract v1.3 records this.

---

## 1. Phase 4 architecture audit (what Riyo is today)

| Layer | What exists | Where |
|---|---|---|
| **Ingest (Phase 1)** | NotificationListener → RawNotification → ingest policy → text signals → classifier → Space | `service/RiyoNotificationListener.kt`, `domain/engine/*` |
| **Attention (Phase 2)** | Priority engine, lifecycle (OPEN, HANDLED, DISMISSED, EXPIRED), threads, Attention Value engine, NOW flood guard, modes, rules with precedence, learning | `domain/engine/Attention*.kt`, `PriorityEngine.kt`, `Threads.kt`, `ModePolicy.kt` |
| **Events** | Event extractor (rides, parcels, trips, payments, dues, OTP), event threads, event ledger (content-free, outlives retention) | `EventExtractor.kt`, `EventThreads.kt`, `Ledger.kt`, `LedgerRepository.kt` |
| **Behaviour (Phase 3, Srio)** | Usage sessions → days → rollups, personal baseline, pattern engine, insights, goals and experiments (Phase 3C), Life minutes, forecast, Flow Guard | `domain/behaviour/*`, `BehaviourRepository.kt`, `ChangeRepository.kt` |
| **Home** | Living sky hero, Happening now, People waiting, Waiting (Coming up and Open asks), Quietly held, one proposal slot, Impact, Controls | `ui/screens/HomeScreen.kt`, `HomeLive.kt`, `ui/HomeUiState.kt`, `domain/engine/HomeMoments.kt` |
| **Life Tree** | Life days, baseline, patterns, state engine, recognition, deterministic render model, luminous canvas, zoom (Day, Week, Month, Year rings, Life path) | `domain/life/*`, `LifeRepository.kt`, `ui/life/*` |
| **Outside the app** | Widget, calm summary, reminder alerts, Focus nudge, quick-settings tile | `service/Outside.kt`, `ModeTileService.kt` |
| **Storage** | Room **v12**, 20 tables, additive migrations 1→12, optional SQLCipher at rest, excluded from backup. DataStore for settings. | `data/local/*`, `data/prefs/SettingsRepository.kt` |
| **Navigation** | Bottom bar: Home, Spaces, Srio, Life Tree. Settings is at the top right (contract v1.2). | `ui/RiyoApp.kt` |
| **Privacy** | Collapsed UI never shows content. Privacy centre, diagnostics are counts only. "Erase everything" exists. Contacts are used only as a yes/no "is this a saved contact?", off by default and never stored. | `PrivacyCenterScreen.kt`, `AndroidContactLookup.kt` |
| **Permissions** | Notification listener, usage access, READ_CONTACTS (optional), POST_NOTIFICATIONS, ACTIVITY_RECOGNITION (optional), coarse location (optional). **No INTERNET permission.** | `AndroidManifest.xml` |
| **Tests** | 626 JVM tests (Robolectric and Compose UI), migration tests for every version, opt-in screenshot renders | `app/src/test` |

**Gaps relative to the Life OS vision:**
- Riyo has no notion of a *person* beyond a notification sender or conversation name. The existing PRIORITIZE rules are attention rules, not relationships.
- There are no dates that matter outside notifications: birthdays, anniversaries and remembrance days.
- Srio goals (`behaviour_goals`) are metric goals ("fewer checks"). They are not life goals ("learn AI").
- There are no commitments: "call parents every Sunday".
- The Life Tree reflects behaviour only.

## 2. Existing capabilities Phase 4 can reuse

| Need | Reuse |
|---|---|
| Contacts access | `READ_CONTACTS` is already declared, and Settings already asks for it in place. Its privacy promise has to be rewritten (§11). |
| "Don't ask again" | `SettingsRepository.declineNoticed` / `noticedDeclined`, the same mechanism "Riyo noticed" uses. Life 4A stores only *hashed* keys there. |
| Reminders that reach you | The `ReminderAlerts` pattern: one inexact alarm, a private notification with a public version, and rescheduling at app start. The listener restarts the process at boot. |
| People Riyo already sees | `source_days` (`isPerson`, `label`, `received`, per day, counts only) feeds "You hear from Rahul often; who is Rahul to you?" and "heard from on 5 of the last 14 days". |
| One-tap accept with undo | The "Riyo noticed" interaction model and the Snackbar undo used everywhere. |
| Shoulder-safe presentation | `PrivacyPresentationPolicy`, and the collapsed-surface rules in `RIYO_PRIVACY_UI_SPEC.md` |
| Visual world | Tokens, `RiyoSky` (day part), `reducedMotion()`, the Life Tree palettes and glow language, `RiyoAmbient` |
| Recognition, not points | `domain/life/Recognition.kt`, `HealthLanguagePolicy` (deny-list), `EvidenceRegistry` |
| Goals and experiments | `ChangeRepository` (Phase 3C) is where a life goal will later *borrow* a measurable metric. |
| Calendar handoff | Not built yet. The Android `Intent.ACTION_INSERT` on `CalendarContract.Events` needs no permission, and the user confirms in their calendar app. |

## 3. Proposed Phase 4 architecture

```
                 ┌────────────── existing ──────────────┐
 Notifications → Attention → Events/Ledger → Behaviour(Srio) → Life Tree
                                 │              │
                                 ▼              ▼
 Contacts (on request) ─┐   source_days    life_days / patterns
 User words ("Mom's     ├─► PEOPLE ◄──────── (who you hear from)
  birthday is Nov 14") ─┘     │
                              ▼
                        LIFE MOMENTS ──► Home "A moment" slot ──► Call / Message / Plan / Later
                              │           Moment alert (once, private)
                              ▼
          Life 4B: GOALS ◄─► COMMITMENTS ◄─► Behaviour metrics (Srio)
                              │
                              ▼
          Life 4C: Life Tree blooms/rings · Life 4D: What matters now · Life 4E: Life Replay, Life Graph
```

**Principles:**
1. **New package, shared spine.**
   - `domain/people` holds pure Kotlin with no Android: models, the recurrence calendar, the parser, discovery and Home selection.
   - `data/repository/PeopleRepository` holds Room plus the contacts source.
   - The UI lives in `ui/people`. It plugs into the existing Home ViewModel, the Life Tree header, the Privacy centre and Diagnostics. It is not a parallel app.
2. **Every memory carries provenance.** That means source, confidence, confirmation state, created and updated times, privacy scope, and an optional expiry (spec §36).
3. **Nothing is remembered from uncertain data without a tap.** Candidates from Contacts and from Riyo's own observations live *in memory only* until the user taps Remember. A "Not now" is stored as a salted hash, never the contact.
4. **Riyo suggests; the user decides.**
   - Call opens the dialler with the number filled in, read from Contacts at tap time and never stored. The user presses call.
   - Message opens the SMS composer, empty.
   - Plan opens the calendar's "new event" screen, prefilled.
   - Riyo never sends, calls or schedules by itself.

## 4. Data model changes (Room v12 → v13, additive)

```
people
  id INTEGER PK AUTOINCREMENT
  name TEXT                -- what the user calls them ("Mom", "Rahul")
  relationship TEXT        -- PARTNER, FAMILY, CLOSE_FRIEND, FRIEND, COLLEAGUE, MANAGER, MENTOR, ACQUAINTANCE, NEIGHBOUR, SERVICE, OTHER
  label TEXT NULL          -- the user's own word ("Sister", "Manager at work")
  important INTEGER        -- user-set; never inferred
  note TEXT NULL           -- user-written; never on Home, never in diagnostics
  contactKey TEXT NULL     -- Android LOOKUP_KEY, used only to open the contact or dial at tap time; no number or email stored
  senderLabel TEXT NULL    -- the name Riyo sees in notifications, when the user linked it (for "heard from")
  source TEXT              -- USER | CONTACTS | SEEN
  confidence TEXT          -- HIGH (user said) | MEDIUM (from a source, confirmed)
  privacy TEXT             -- NORMAL | DISCREET (Home shows the relationship, not the name)
  createdAt, updatedAt INTEGER

life_moments
  id INTEGER PK AUTOINCREMENT
  personId INTEGER NULL    -- moments can be the user's own ("Our anniversary")
  kind TEXT                -- BIRTHDAY, ANNIVERSARY, WORK_ANNIVERSARY, GRADUATION, HOUSEWARMING, MILESTONE, REMEMBRANCE, OCCASION, CUSTOM
  title TEXT NULL          -- for CUSTOM / OCCASION
  month INTEGER, day INTEGER, year INTEGER NULL   -- year only when actually known (then, and only then, "12 years")
  recurring INTEGER        -- yearly, or a one-off date
  source TEXT, confidence TEXT, confirmedAt INTEGER
  remind INTEGER           -- a gentle alert on the day (default on)
  handledFor TEXT NULL     -- ISO date of the occurrence the user already acted on
  snoozedUntil INTEGER NULL
  expiresAt INTEGER NULL   -- optional; one-off moments may expire
  createdAt, updatedAt INTEGER
```

- **Indices:** `life_moments(personId)`.
- **Deletion:** deleting a person deletes their moments, in one transaction.
- **Deliberately absent from 4A:**
  - goals, commitments, life events, preferences and assistance items (these come in Life 4B and 4D);
  - money and payday (Life 4B/4D; detection needs a confidence model over the ledger first);
  - health integrations (Life 4E, and only through explicit Health Connect consent).

## 5. UI/UX architecture

**No new tab** (spec §42; contract v1.2). Phase 4A surfaces:

| Surface | Purpose |
|---|---|
| **Home: Life Moment slot** | Sits directly under the hero, and only when a confirmed moment is today, tomorrow or within 3 days and not yet acted on. It shows one moment at a time and is never a notification card. |
| **Life Tree → People** | A glyph in the Life Tree header opens **People in your life**: the constellation, the year of moments, what Riyo found, and "Tell Riyo". |
| **Person sheet** | Relationship (one tap to change), "someone important to me", moments, heard-from counts, the discreet-on-Home toggle, a note, and remove. |
| **Moment alert** | One private Riyo notification on the day at 9:00. The lock screen shows "A moment worth remembering"; the person's name is visible only once unlocked. The alert can be switched off per moment and globally. |
| **Privacy centre** | "People and moments": counts, what is stored and what is not, and "Clear people and moments". |
| **Settings** | The contacts toggle text is updated, and a "Moment reminders" toggle is added. |

**Interaction rules:**
- Every save is one tap and undoable.
- Riyo only *proposes* a relationship for kinship words, for example "Mom" proposes Family. The proposal is visible and changeable, and is never saved silently.

## 6. Visual design system (Phase 4 additions)

The visual world stays the same, with a warmer register for human moments:
- **Moment light.** A warm radial bloom (sun 0xF5A451 to sand to transparent) behind the moment, with slowly drifting motes. It is static with reduced motion. Kinds have their own accent:
  - Birthday: sun;
  - Anniversary: rose (0xFF9DB5, already the Life Tree "connected" leaf);
  - Remembrance: moonlight (0xC9D6F2), with no celebration language and no confetti, ever.
- **Constellation.** People are soft orbs on three orbits around "you":
  - inner: Family and partner;
  - middle: friends;
  - outer: work and others.
  - The orbit is a *circle of life*, not a ranking. Important people have a halo, and a person with a moment soon has a warm spark.
  - The orbs drift very slowly; with reduced motion they are still.
- **Year of moments.** A thin ring of 12 months (the same language as the Life Tree growth rings). Today is a bright tick, and each moment is a bead in its kind's colour. Tapping a bead opens that moment.
- **Typography.** Kickers use small caps with wide tracking ("A MOMENT WORTH REMEMBERING"). The name is display-sized. Any count is quiet body text.
- **No cards-everywhere.** Lists are calm rows on the surface; the "Riyo found" proposals are the only card-like objects.

## 7. Wow-factor concepts

| Concept | Functional | Emotional | Visual | Phase |
|---|---|---|---|---|
| Home "A moment worth remembering" | Never miss it | This person matters | Warm bloom under the sky | **4A** |
| People constellation | See who's in your life | "These are my people" | Orbits around you | **4A** |
| Year of moments ring | Know what's coming | Life has a rhythm | Ring of beads | **4A** |
| "Riyo found a birthday for Mom" | Zero typing | Riyo remembers | Soft card that blooms in | **4A** |
| "Tell Riyo" in your own words | One sentence, not a form | Being understood | Live parse preview | **4A** |
| Moment blooms on the Life Tree | History of moments | My life is alive | A bloom on its branch, rings for anniversaries | 4C |
| Commitments as continuity ("7 of the last 8 Sundays") | Follow-through | Recognition, not pressure | A thread of light | 4B |
| What matters now? | One calm suggestion | Clarity | Hero line | 4D |
| Payday, "A new month begins" | Live / Commit / Future split | Calm about money | Flow diagram, amount hidden on Home | 4B/4D |
| Life Replay | Month as a story | "What changed?" | Data → patterns → narrative | 4E |

## 8. Feature dependency map

```
People ─┬─► Life Moments ─┬─► Home moment slot (4A)
        │                 ├─► Moment alert (4A)
        │                 └─► Life Tree blooms/rings (4C) ─► Life Replay (4E)
        ├─► Commitments (4B) ◄── Goals (4B) ◄── Srio metrics (exists)
        └─► heard-from counts (4A, from source_days)  ─► Life Graph (4E)
Ledger CREDIT events ─► Payday detector (needs recurrence + confidence) ─► Payday moment (4B/4D)
Moments + Goals + Attention + Calendar ─► What matters now? (4D)
```

## 9. Implementation phases

- **Life 4A (built in 0.19.0)**
  - People, relationships and Life Moments, with Room v13.
  - Recurrence calendar, including leap days and time-zone day boundaries.
  - The "Tell Riyo" parser (English plus common Hinglish words).
  - Contacts discovery (birthdays and anniversaries) with confirmation.
  - People seen often, proposed for a relationship.
  - Home moment slot, moment alert, the People screen (constellation, year ring, found, tell), person sheet.
  - Privacy centre, Settings, diagnostics counts, erase paths, tests and a contract amendment.
- **Life 4B: goals, commitments, the Life Timeline ("Next 14 days"), Person ↔ Moment ↔ Commitment, and Payday detection.**
- **Life 4C: the Life Tree integration.**
  - Moments, people, goals.
  - The 100y → 10y → year → month → day → moment zoom with continuous transitions.
- **Life 4D: assistance.** What matters now, plus prepared plans and user-approved actions.
- **Life 4E: Life Replay, Life Graph, longitudinal cross-domain patterns, and opt-in external integrations.**

## 10. Migration strategy

- `MIGRATION_12_13` only creates `people` and `life_moments`. No existing table changes.
- A migration test (`v12ToV13`) proves that existing data survives and the new tables start empty.
- `exportSchema` writes `13.json`.
- Downgrades keep the existing destructive-on-downgrade behaviour; a normal user cannot downgrade.

## 11. Privacy and security implications

**The old promise changes.** The old text said contacts were "never copied or stored". It becomes:
> "Riyo reads Contacts only when you ask it to look for birthdays, or to check whether a sender is a saved contact. It keeps only the people and dates you confirm: a name, your relationship, the date, and a link to open the contact. It never stores phone numbers or email addresses."

**Controls and guarantees:**
- **Inspect, correct, delete.** You can see everything about each person, change any field, remove a person (which removes their moments), or clear all people and moments. "Erase everything" also clears them.
- **Home stays shoulder-safe.**
  - It shows a name and a kind ("Mom · Birthday · Tomorrow"), or the relationship only for discreet people ("Family · Birthday").
  - It never shows ages, notes or numbers. An anniversary may show its years ("12 years today") only when the year is known, and never for a discreet person.
  - The moment alert's lock-screen version contains no name.
- **Diagnostics** contain counts only: people, moments and candidates. They contain no names, dates or notes.
- **No network.** INTERNET is still absent, and the data is still covered by the optional SQLCipher encryption and excluded from backup.
- **Declines are hashed.** "Not now" stores a hash of contact key + kind. Without the contact, the hash identifies nobody.
- **Sensitive relationships are never inferred.** Kinship words only *pre-select* a chip in a visible preview.

## 12. Test strategy

| Area | Tests |
|---|---|
| Calendar | Next occurrence; today vs tomorrow across a time-zone midnight; Feb 29 in non-leap years falls on Feb 28; years only when the year is known; one-off moments pass and don't recur |
| Parser | "Mom's birthday is November 14", "14 Nov", "14/11/1990" (day/month), "2014-06-12", "our anniversary is 12 June 2014", "Dad ka birthday 3 March", "barsi"/remembrance, "remind me about Dad's birthday every year" (needs a date), nonsense (nothing) |
| Discovery | Contacts "--11-14" and "1990-11-14"; duplicate contacts merge; existing moments and declined ones are not proposed; denied permission gives nothing and no crash |
| People seen | Only person sources seen on ≥3 days in 30; never someone already linked; at most 3 |
| Home selection | Today > tomorrow > ≤3 days; handled or snoozed hides it; discreet shows the relationship; no years or notes on Home |
| Repository | Create, edit, correct, delete person → moments removed; clear all; resetEverything clears them |
| Migration | v12 → v13 keeps every table and creates empty new ones |
| Language | Every Phase 4 sentence passes `HealthLanguagePolicy`; remembrance never says "celebrate" or "happy" |
| UI | The People screen renders; the Home moment shows and "Later" hides it; screenshots are opt-in |

## 13. Real-device validation strategy

1. Upgrade an existing install (0.18.x → 0.19.0). Check that Home, Spaces, Srio and Life Tree are unchanged, and that no data is lost.
2. In People, tap "Look in Contacts":
   - with the permission denied: a calm explanation, and no crash;
   - granted: birthdays saved in Contacts appear as "Riyo found".
3. Remember one, and dismiss one with Not now. Reopen and check that the dismissed one does not return.
4. Tell Riyo "<name>'s birthday is <tomorrow's date>":
   - Home shows the moment;
   - Call opens the dialler, prefilled only if the person is linked to a contact;
   - Later hides it.
5. Moment alert:
   - set a moment for today before 9:00, or force the alarm with `adb shell cmd alarm`;
   - check that the lock screen shows no name.
6. Check performance with a large contact list (500+): discovery is one query and runs on request only, never in the background.
7. Battery: no new background work beyond one daily alarm.

*Real-device results are recorded in `LIFE_OS_4A_VALIDATION.md`. The real-device checks are not done until they are written there.*
