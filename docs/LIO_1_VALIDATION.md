# Lio 1A–1C (+ minimal 1D, presence from 1F): build report (0.20.0)

## 1. What was already present
- Payment understanding (DEBIT with merchant) from notifications.
- Srio screen periods and unlocks (14 days).
- The ledger.
- Coarse location (too coarse for places).
- People and moments (Life 4A).
- The language policy.
- Hashed "not now" keys.
- Room v13.
- The Life Tree (the future **Trio**).

## 2. What changed
| Area | Files |
|---|---|
| Engines (pure) | `domain/lio/Lio.kt` (models), `domain/lio/LioEngine.kt` (places, signals, meaning model, candidates, presence, unseen return, prompts, words) |
| Storage | Room **v14**: `lio_candidates`, `lio_memories` (`MIGRATION_13_14`, additive) |
| Repository | `data/repository/LioRepository.kt`: scan, answers, value loop, forget, counts. Includes `AndroidCalendarSource` (on demand; titles reduced to a kind and dropped). |
| Settings | `lioEnabled` (off by default), and the `lioPayments`, `lioIdle` and `lioCalendar` switches; `clearNoticed(prefix)` |
| UI | Home: one Lio card under the Life Moment, or a one-time invitation, then "How was it?" after Yes. The Lio page has possible moments, Remembered, the "Why Lio asked" sheet, the memory sheet (type, rating, again?, value tags, presence, forget) and the signals. It opens from the Life Tree header. |
| Privacy | Erase everything clears Lio; Forget all Lio moments; diagnostics and the pilot report carry counts only |
| Manifest | `READ_CALENDAR`, asked only when the calendar signal is turned on |
| Contract | v1.4 (§12–15) |

## 3. Technically verified (automated, synthetic data)
- **`LioEngineTest` (19 tests):**
  - Merchant categories; people, online and sensitive merchants never become candidates.
  - Short errands stay silent; an unknown shop with nothing else stays silent.
  - A long quiet café evening is STRONG; a 15-minute visit with a calendar dinner still asks.
  - Restaurant with and without a payment.
  - A conflicting calendar event asks with choices instead of guessing.
  - Lio off or a signal off; unmeasured time is not "idle"; candidates appear only once the moment is over and while fresh.
  - Duplicates; expiry drops evidence.
  - A confirmed memory has its provenance and presence.
  - Rejects and ignores count against the place, and two ignores mute it (by hash).
  - A weekly routine is not counted as new.
  - Unseen return appears only for valued places, and only after a long gap.
  - Observed, inferred and confirmed are kept apart; the language policy passes; no amounts.
- **`LioRepositoryTest` (6 tests):**
  - **A real bank-style notification goes through Riyo's own extractor** to a candidate and then a memory, with the rating and tags kept.
  - Lio stays off until it is turned on.
  - Ignoring twice mutes; Forget all un-mutes.
  - Forget and undo; Erase everything.
  - Answers close the candidate and drop its evidence.
  - **Migration v13 → v14** keeps existing data.
- **`LioUiTest` (1 test):** in the real app, Home asks "Was this a coffee break?" (no amount shown); Yes, then "How was it?", then Loved stores the memory.
- **Full suite: 687 tests, 0 failures.** `assembleDebug` succeeds.
- **Visual QA:** the `home_light` (Lio card under the Life Moment) and `lio_light` renders were reviewed.

## 4. What remains
- 1D in full (optional tags right after rating).
- 1E patterns: rhythm, Quiet Favorites, Life Drift, experience chains.
- 1F reclaimed-time destination.
- 1G Trio (rename and blooms).
- Lio 2 (location dwell).

## 5. Android limitations (details in LIO_ARCHITECTURE §9)
- **Payments:** Lio sees only what bank and UPI apps show in notifications. It has no access to banking apps or SMS.
- **Location:** precise place visits need fine plus background location ("Allow all the time"), Play review and battery; this is not in 1.0. Coarse location can't tell places apart.
- **Background:** Lio scans only while Riyo's process runs (app start, Home or Lio open). Doze and OEM killers (ColorOS, MIUI, Vivo) can delay scans; candidates still appear on the next open, within 48 hours.
- **Google Maps Timeline:** no third-party access.

## 6. Real-device validation: not done yet
The steps are in `LIO_IMPLEMENTATION_PLAN.md` §7. None of the device steps have been carried out; only the build and the automated tests have.
