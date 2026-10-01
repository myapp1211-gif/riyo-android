# Riyo: system architecture (0.21.0)

Riyo is a **Personal Life OS**: local-first, private, and designed to help a person live more intentionally. This document maps the product to the code.

## The five experiences (contract v1.5)
```
                        RIYO · PERSONAL LIFE OS
                                  │
        ┌─────────────────────────┼─────────────────────────┐
      HOME                       SPIO                       SRIO
   Attention               Life activity / areas      Digital behaviour
        └─────────────────────────┼─────────────────────────┘
                                  │
                                 LIO
                       Real-life experience & memory
                                  │
                                  ▼
                                 TRIO
                       Life view (the living tree)
```
| Tab | Question | What it is | Code |
|---|---|---|---|
| **Home** | What needs my attention? | NOW, TODAY and LATER; the living sky; the life moment; one Lio prompt. Shoulder-safe. | `ui/screens/HomeScreen.kt`, `HomeLive.kt`, `ui/HomeUiState.kt`, `domain/engine/*` |
| **Spio** *(formerly Spaces)* | What is happening across the areas of my life? | Each area (Money, Work, Personal, Social, Shopping, Travel, Calendar, Entertainment, plus the user's own areas), stats first, from real notification and ledger data | `ui/screens/SpioScreen.kt`, `SpacesLens.kt`, `SpaceEditor.kt`; `domain/engine/SpaceLens.kt`, `SpaceStats.kt`, `SpaceResolver.kt`, `domain/model/CustomSpace.kt` |
| **Srio** | How am I using my digital attention? | Screen time, checks, unlocks, switching, intentional vs unplanned use, baselines, insights, experiments | `ui/screens/SrioScreen.kt`, `domain/behaviour/*`, `BehaviourRepository`, `ChangeRepository` |
| **Lio** | What am I experiencing in real life? | Possible moments, then one-tap confirmation, then memories, the value loop and presence. Opt-in. | `ui/lio/*`, `ui/LioViewModel.kt`, `domain/lio/*`, `LioRepository` |
| **Trio** *(formerly Life Tree)* | What does my life look like when it all comes together? | The living tree: roots (rest), trunk (rhythm), branches (life domains), one leaf per day, seasons and atmosphere. People and moments open from its header. | `ui/life/TrioScreen.kt`, `LifeTreeCanvas.kt`, `ui/TrioViewModel.kt`, `domain/life/*`, `LifeRepository` |

**Settings** is the control surface. It opens from the top-right icon on every main screen.

**Internal names kept on purpose.** These are stable, tested engines, so only what users see was renamed:
- the `Space*` data model (`Category`, `SpaceCatalog`, the `spaces` table);
- the `domain/life` engine (`LifeStateEngine`, `LifeTreeRenderer`, `LifeTreeCanvas`).

The route names are now `spio`, `srio`, `lio` and `trio`.

## Data flow
```
Android notifications ─► NotificationListener ─► Ingest policy ─► Classifier ─► Area (Spio)
                                                    │                      └─► Event extractor ─► Ledger
                                                    ▼
                                           Priority / Attention ─► HOME
UsageStats (Usage access) ─► Sessions ─► Days / Rollups ─► SRIO ─┐
Payments (from notifications) + Srio idle + Calendar* ─► LIO ────┤ derived signals only
People & Life Moments (Life 4A) ─────────────────────────────────┤
                                                                  ▼
                                               TRIO (render model; no data collection of its own)
```
\* The calendar is opt-in.

**Rules for how the layers connect:**
- **Srio ↔ Lio** exchange only *derived* signals. Srio gives Lio a phone-idle window and presence (active minutes and unlocks); Lio never reads app names.
- **Trio collects nothing.** It renders state derived from Srio (and, from Lio 1G, Lio and Spio).

## Storage
| Layer | Tables (Room **v14**, additive migrations 1→14, optional SQLCipher) |
|---|---|
| Attention / Spio | `notifications`, `rules`, `behavior`, `corrections`, `daily_stats`, `spaces`, `reminders`, `rule_log`, `event_ledger`, `source_days` |
| Srio | `usage_sessions` (14 days), `usage_days`, `usage_app_days`, `behaviour_days`, `behaviour_goals`, `behaviour_experiments` |
| Trio | `life_days`, `life_snapshots`, `life_recognitions`, `step_hours` |
| People (Life 4A) | `people`, `life_moments` |
| Lio | `lio_candidates`, `lio_memories` |

Settings live in DataStore. The pilot health log and usage counters live in `files/pilot/`; they are counts only.

## Permissions (all optional except the listener)
| Permission | Used by | Requested |
|---|---|---|
| Notification listener | Home, Spio, Lio (payments) | Onboarding (Settings screen) |
| Usage access | Srio, Trio, Lio (idle and presence) | Srio (Settings screen) |
| POST_NOTIFICATIONS | Reminders, moment alerts, calm summary | When first needed |
| READ_CONTACTS | "Is this a saved contact?", People birthdays | When turned on |
| READ_CALENDAR | Lio calendar signal | When turned on in Lio |
| ACTIVITY_RECOGNITION | Trio steps | When turned on |
| ACCESS_COARSE_LOCATION | Trio's sun and sky (rounded to 0.1°) | When turned on |
| **INTERNET** | **None.** The store build fails if the manifest gains it. | — |

## Privacy invariants
- **Local-first.** Nothing is uploaded, and there is no cloud AI.
- **Collapsed UI never shows** message text, OTPs, amounts, links or full numbers.
- **Every inference is labelled.** It is worded as observed, inferred or confirmed, and passes the language policy (no diagnosis, no judging).
- **The user can see, correct and delete everything:** Forget this moment, clear per layer, and Erase everything.
- **Diagnostics and the pilot report are counts only,** and tests check that they hold no content.

## Android reality (summary; the details are in LIO_ARCHITECTURE §9)
- **Notifications:** only what apps post. Android 15+ can redact sensitive notifications (OTPs) from listeners.
- **Usage records:** Android keeps about a week of them, depending on the phone maker.
- **Background work:** Doze, app standby and OEM killers (ColorOS/Oppo, MIUI, Vivo) delay work. Riyo does work when its process runs, and the listener restarts it.
- **Location:** precise visits need fine plus background location ("Allow all the time", Play review); not used. Coarse location is about 1–3 km.
- **No third-party access** to Google Maps Timeline (stored on the device), banking apps, or SMS (restricted by Play policy).
