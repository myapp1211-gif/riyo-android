# Lio: architecture

Status: this document was written 2026-10-01. The slice built from it (Lio 1A–1C, plus a minimal 1D) shipped in 0.20.0.

## 1. Product definition
**Lio is Riyo's passive real-life experience layer.**
- It detects *possibly* meaningful real-world moments from signals the user has permitted.
- It cross-checks the evidence.
- It asks one light question when needed, and remembers only what the user confirms.
- Over time it learns what this person values.

> Riyo does the remembering work. The user provides the meaning.

**The three systems** (they are not to be confused):
| | Domain | In code today |
|---|---|---|
| **Srio** | Digital behaviour and attention | `domain/behaviour/*`, `BehaviourRepository`, the Srio tab |
| **Lio** | Real-life experiences, memory and values | **new**: `domain/lio/*`, `LioRepository`, `ui/lio/*` |
| **Trio** | The visual layer that joins Spio, Srio and Lio | formerly Life Tree: `ui/life/TrioScreen.kt` and the `domain/life/*` engine. **Renamed in 0.21.0.** |

Lio is not:
- social media, a photo or video album (one photo on a Moment is allowed, Contract v2.3 #55), or a diary;
- a location-history viewer, a fitness tracker, or a review platform;
- a score of any kind.

It has no likes, followers, feeds, leaderboards or streaks.

## 2. What already existed (audit)
| Capability | Where | Use for Lio |
|---|---|---|
| Payment understanding: DEBIT events with a counterparty (merchant) and a time | `FinancialParser`, `EventExtractor`, `RiyoNotification.event` | **Primary place signal in 1A** |
| Phone activity: screen periods and unlocks, 14 days | `usage_sessions` (Srio, needs Usage access) | **"Phone mostly idle" window and presence** |
| Ride and trip lifecycle | `event_ledger` (Phase 5A) | Later: arrival and travel context |
| Coarse place (rounded to 0.1°, about 11 km) | `PlaceFinder` (Life Tree, optional) | Too coarse for places; not used |
| People and moments | `domain/people` (Life 4A) | Later: a moment *with someone* the user named (no detection) |
| Language policy (no judging or diagnosis) | `HealthLanguagePolicy` | Every Lio sentence passes it |
| One-tap with undo, hashed "not now" keys | `noticedDeclined`, `LifeMoments.key` | Ignore, mute and suppression |
| Room v13 with additive migrations | `RiyoDatabase` | v14 adds `lio_candidates` and `lio_memories` |

## 3. Architecture
```
 Signal sources (Android, permission-gated)          Pure engines (domain/lio, no Android)
 ─────────────────────────────────────────          ─────────────────────────────────────
 Notifications → payment at a merchant  ──┐
 Srio usage_sessions → phone-idle window ─┼──► Evidence ─► MeaningModel ─► MomentCandidate ─► Prompt
 Calendar (READ_CALENDAR, opt-in) ────────┘     (typed,       (transparent    (lifecycle)       (one tap)
 [Location: documented, not in 1.0]             provenance)    points)                             │
                                                                                                    ▼
                                    Srio presence ◄── LioMemory ◄── confirm / chips ◄──────────── user
                                    UnseenReturn  ◄──     │
                                    Trio (1G)     ◄──     ▼  rating / repeat / tags (value loop)
```
- **Engines are pure Kotlin** and deterministic: they take the current time and data in, so they're fully unit-testable.
- **`LioRepository`** reads the sources, runs the engines, stores candidates and memories, and enforces retention.
- **The UI** has a Home micro-prompt (one at a time) and the **Lio tab** (possible moments, remembered moments, signals and forgetting). Since 0.21.0 Lio is a top-level tab beside Srio.

## 4. Evidence model
```kotlin
MomentEvidence(
  type: SignalType,          // PAYMENT, PHONE_IDLE, CALENDAR, LOCATION_DWELL, TIME_CONTEXT
  source: String,            // "notification:<app>", "srio:usage", "calendar"
  start: Long, end: Long,    // when the signal applies
  reliability: Reliability,  // HIGH | MEDIUM | LOW: how much this kind of signal can be trusted
  observed: String,          // what was literally observed: "Payment to Blue Tokai Coffee"; never an amount
  placeKey: String?, placeLabel: String?, category: PlaceCategory?,
)
```
**Three levels of truth are always kept apart:**
1. **Observed:** "Payment to Blue Tokai Coffee at 7:42 PM", "phone mostly idle 6:50–8:10".
2. **Inferred:** "this may have been a coffee break". That's the candidate's `guess`.
3. **Confirmed:** the user said yes, or picked a chip. That's a `LioMemory` with `confirmationSource`.

The UI words each level differently: "Paid at…", "may have been…", "You remembered…".

## 5. The meaningfulness model (transparent points, no fake percentages)
Each factor adds named points. The candidate shows its reasons in its "Why am I seeing this?" panel.

| Factor | Points |
|---|---|
| Idle window of 45 min or more around the payment | +2 |
| Idle window of 20–45 min | +1 |
| Idle window under 15 min | −1 |
| Leisure place (café, restaurant, cinema, park, gym, culture) | +1 |
| Errand place (grocery, fuel, pharmacy) | −2 |
| Calendar event overlapping, with a matching kind | +2 |
| Calendar event conflicting (e.g. "standup" during "dinner") | −1, and the prompt becomes an open question |
| First time at this place in 90 days (only for a leisure place, or with a quiet stretch or calendar event) | +1 |
| A routine (same place, same weekday ±1 h, 3 or more times in 4 weeks) | −1 |
| User confirmed this place before | +1 |
| User rejected or ignored this place before | −2 |
| Weekend or evening | +1 |

**Result:**
- **4 or more points: STRONG.** A yes/no question with the best guess.
- **2–3 points: MODERATE.** "What were you doing?" with chips.
- **1 point or fewer: filtered.** No prompt at all.

**Hard filters, regardless of points:**
- Online merchants (Amazon, Swiggy, Zomato, recharges…).
- Payments to people (UPI to a person's name).
- **Sensitive places:** medical, pharmacy, hospital, clinic, lab. These are never prompted.
- Muted places and categories turned off by the user.
- Anything that ended less than 60 minutes ago, or more than 48 hours ago.

Duration is one signal, not the definition: a 15-minute payment with a matching calendar event can still prompt.

## 6. Candidate lifecycle
`CANDIDATE → CONFIRMED (→ LioMemory) | REJECTED | IGNORED | EXPIRED`
- **Dedupe key:** `place|day|hour-bucket`. Overlapping evidence merges into one candidate.
- **Expires** 72 hours after the moment ended if unanswered.
- **REJECTED** means "No, not that". The candidate is closed, and the place gets −2 next time.
- **IGNORED** means "don't ask about this". It is never re-asked. After two ignores at the same place, the place is muted (stored as a hashed key).
- Evidence is cleared from a candidate when it closes. Closed and silent candidates keep only the place, the time and the outcome, for **90 days** (to learn routines, novelty and what was declined), then they are deleted.

## 7. Memory model
```
LioMemory(id, start, end, placeKey, placeLabel, experienceType, category,
          valueTags, rating?, repeatIntent?, notes?, evidenceSummary,
          confirmationSource, phoneActiveMin?, unlocks?, createdAt, updatedAt)
```
**The experience is stored, not the telemetry.**
- `evidenceSummary` is a short list of signal *kinds*, e.g. "a payment notification · phone idle window · a calendar event". It never holds amounts, account numbers or calendar titles.
- Presence (Srio) is stored as two derived numbers: phone-active minutes and unlocks during the moment.

## 8. Privacy model and retention
| Data | Kept | Never kept |
|---|---|---|
| Payment signal | Merchant label, time and category, inside an open candidate only | Amount, account, UPI ID, bank, message text |
| Idle window | Start, end and minutes | App names |
| Calendar | A derived kind (dinner, meeting, workout…) and time | The title, attendees and location of the event |
| Candidates | With evidence until answered or expired; then place, time and outcome only, for 90 days | Raw evidence after closing |
| Memories | Until the user forgets them | Raw traces |

**Controls and guarantees:**
- **"Forget this moment"**, plus **"Forget all Lio moments"**. Clearing the Behaviour history doesn't touch Lio, but **Erase everything** does.
- Signals can be turned off one by one: payments, phone-idle, calendar.
- Lio is off until the user turns it on (one tap).
- Diagnostics are **counts only**: candidates by state, memories, and signals on.
- Nothing is uploaded. Riyo has no INTERNET permission in its store build.
- The Home card never shows an amount, and never shows a sensitive place.

## 9. Permission requirements and Android reality
| Signal | Permission | How it's granted | Notes |
|---|---|---|---|
| Payment notifications | Notification listener (already held) | Settings screen | Only what the bank or UPI app puts in its notification. **Android 15+** may redact *sensitive* notifications (OTPs) from listeners without the system's trusted role; ordinary payment confirmations are normally visible. **Riyo can't access bank apps or statements**, and SMS needs READ_SMS, which Play allows only for default SMS apps, so it's not used. |
| Phone-idle window, presence | Usage access (`PACKAGE_USAGE_STATS`, already used by Srio) | Settings screen | Android keeps about a week of usage records (varies by phone maker). |
| Calendar | `READ_CALENDAR` (runtime pop-up) | Asked only when the user turns on the calendar signal | Reads instances in the moment's time window, on demand. |
| Coarse location | `ACCESS_COARSE_LOCATION` | Pop-up | About 1–3 km accuracy. Can't tell a café from its street. |
| Precise visits | `ACCESS_FINE_LOCATION` **and** `ACCESS_BACKGROUND_LOCATION` | Pop-up, then **a separate "Allow all the time" Settings step** (Android 11+) | Play requires a background-location declaration and review. It costs battery. Without Google Play services there's no Geofencing or Activity Recognition API, so we'd need our own sampling. **Not in Lio 1.0.** |
| Place names from coordinates | None offline | n/a | `android.location.Geocoder` gives addresses, not businesses, and needs a provider. Places APIs need the internet and a key. **Not used.** |
| Contacts | `READ_CONTACTS` (Life 4A) | Pop-up | Lio 1.0 doesn't detect people. |

**Background execution:**
- Lio doesn't run continuously. It scans when Riyo's process is alive: at app start, when Home or Lio is open, and after Srio's usage collection.
- Android **Doze, app standby buckets** and OEM killers (**ColorOS/Oppo, Realme, Vivo, MIUI** need "Auto-launch" and "Allow background activity" on) can delay scans. Candidates still appear the next time Riyo opens, for up to 48 hours.
- **Android 14+** requires a typed foreground service for continuous location. **Android 15** restricts starting some foreground-service types from `BOOT_COMPLETED`. Lio uses neither.

**Google Maps Timeline** moved to on-device storage (2024) and has **no third-party API**. A user's only route out is a manual export. Lio doesn't use it.

## 10. Future integration points
- **Location dwell (opt-in, Lio 2):** fine plus background location, sampled sparsely, clustered into the user's own places, which the user names ("Name this place?").
- **Ledger rides:** a ride ending is evidence of arrival.
- **Health Connect** (exercise sessions), with explicit consent.
- **People (Life 4A):** "With Mom?" as an optional tag, chosen by the user and never detected.

## 11. Testing strategy
- **Domain tests:** deterministic and synthetic, with no real merchants, places or amounts. They cover:
  - filters and the points model;
  - fusion and conflict;
  - dedupe and expiry;
  - confirm, reject and ignore, including repeated ignores;
  - unseen return;
  - provenance and the observed/inferred/confirmed wording;
  - presence and the language policy.
- **Repository tests:** Room v14 migration, persistence, retention, forget and erase.
- **UI test:** the Home micro-prompt goes to Yes, then to a memory, and the Lio page lists it.
- **Real device:** the procedure is in the plan §7.
