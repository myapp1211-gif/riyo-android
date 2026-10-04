# Riyo Phase 2A — Trustworthy Evidence: implementation plan (for owner review)

Base: Phase 1 closed on **0.37.7** (versionCode 64, commit `cda62e0`). Authority: *Riyo Phase 2 — Final Engineering
Handoff* (owner-ratified, 2026-10-04). Supporting outline: `Riyo_Phase_2_Logical_Sophisticated_Plan.docx` §4 (2A).
**Not available to Engineering: "Phase 2 Engineering Freeze v1.0"** (see §10).

No production code has been changed. Nothing in 2B, 2C-1, 2C-2 or 2D is planned here.

---

## 1. Current architecture map (Phase 1, 0.37.7)

Single Android app, Kotlin + Compose, one SQLCipher-encrypted Room database (`riyo.db`, schema **v17**, 26 tables), sealed
DataStore settings, no INTERNET permission, no accounts.

| Phase 2 owner | What exists today | Where |
|---|---|---|
| **Dio** (digital world) | Notification capture (`RiyoNotificationListener`), ingest/classify/priority (`NotificationRepository`, `NotificationProcessor`, `EventExtractor`), event threads, relay, shade tidy, obligations, People/entity boundary (`Senders`, `EntityKind`), content-free ledger: `event_ledger` (kind/stage only), `source_days` (per app; per person hashed `h:`) | `service/`, `domain/engine/`, `data/repository/NotificationRepository`, `LedgerRepository` |
| **Fio** (attention) | Usage-stats sessions and screen periods (`AndroidUsageSource`, `SessionBuilder`, `DailyAggregator`), `usage_sessions` (14 d), `usage_days`/`usage_app_days` (180 d; `measuredFrom`, `complete`), Srio habits/patterns/forecast, Flow Guard | `domain/behaviour/`, `data/repository/BehaviourRepository` |
| **Lio** (real life) | Lio moments: *candidates* inferred from signals (incl. `LOCATION_DWELL`) that the user confirms into `lio_memories`; People and user-authored `life_moments` (birthdays, anniversaries) | `domain/lio/`, `domain/people/`, `data/repository/LioRepository`, `PeopleRepository` |
| **Tio** (synthesis) | Nothing. (Phase 1 **Trio**, the life tree, is a different, existing world: `life_days`, snapshots, recognitions, its own `Provenance` enum) | `domain/life/` (Trio) |
| **Riyo Core** | Encryption and key handling (`DatabaseStorage`, `Secrets`, `IdHash` salted HMAC), retention (`Retention`), Erase Everything (`EraseEverything`, deletes the database files), consent/permissions (`AccessReader`, `Access`, settings switches), liveness and blind periods (`liveness`, `blind_periods`), Attention Engine (`AttentionPlanner`, `PriorityEngine`, `ModePolicy`), content-free audit log (`files/pilot/health.log`) | `data/local/`, `service/`, `domain/engine/` |
| **Shared Life Event Layer** | Nothing | — |
| Durable background work | **None.** No WorkManager; `AlarmManager` only for the widget and summaries; work runs in listener callbacks and an app-scope collector (`observeAll().debounce → ledger.sync`) | `RiyoApplication`, `service/Outside` |

## 2. Phase 1 components 2A will reuse (not redesign)

- **Encrypted storage and migrations:** new tables live in the same SQLCipher database; one Room migration 17 → 18.
- **`IdHash`** (device-local salted HMAC) to make **opaque, deterministic evidence IDs** without raw identifiers.
- **Provenance:** the existing `Provenance { OBSERVED, INFERRED, CONFIRMED }` (`domain/life/TrioView.kt`) moves to a shared
  model package and is reused; `CONFIRMED` gets a `sourceKind` (USER_CREATED / USER_CONFIRMED / USER_CORRECTED).
- **Dio coverage inputs:** `liveness` + `blind_periods` (Phase 1 Decision 9) already say when notifications were unobserved.
- **Fio coverage inputs:** Usage-access permission state, `usage_days.measuredFrom` / `complete`.
- **Content-free Dio inputs:** `notifications` (counts per hour, surfaced vs held, never text), `event_ledger` (kind/stage).
- **Entity boundary:** `Senders.kind` so no Dio evidence names a person (counts by app/Space only in 2A).
- **Erase Everything:** deletes the database files, so new tables are erased by construction; its verification list is extended.
- **Pattern for idempotent sync:** `LedgerRepository.sync` (merge, never shrink, locked) is the model for the evidence builders.

## 3. Phase 2A implementation plan

Goal (plan §4 exit criterion): **Riyo can ingest, link, invalidate and explain evidence without violating ownership,
provenance or consent.** No user-visible Mirror, no statements, no templates.

1. **Evidence envelope** (`core/evidence/Evidence.kt`): opaque `id` (HMAC of domain | type | source reference | window),
   `domain` (DIO / FIO / LIO), `type`, `windowStart`/`windowEnd` (60-minute aligned for aggregates, P12; exact for
   user-created moments), `provenance` + `sourceKind`, typed content-free `payload` (counts, durations), `ruleVersion`,
   `version`, `supersedes`, `tombstone` (reason, at), `consentScope`, `createdAt`. Append-only: a change writes a new
   version; nothing is updated in place.
2. **Minimum vocabulary** (plan §4.3; to be confirmed against the Freeze):
   - Dio: `NotificationSummary` (per hour × app/Space: received, surfaced, held; held quietly still counts as received);
     `DigitalEvent` (from `event_ledger`, kind/stage only).
   - Fio: `AttentionWindow` (per hour: foreground minutes, sessions); `PhoneCheck` (per hour: unlocks/short checks);
     `QuietPeriod` (≥ 30 min, P9, with no qualifying interaction, **only inside COVERED hours**).
   - Lio: `LifeMoment` from user-created/confirmed moments only. **No candidates, no `PlaceStay`, no location.**
3. **Coverage** (`core/evidence/Coverage.kt`): per domain × source × 60-minute window, one of COVERED, NOT_OBSERVED,
   NOT_PERMITTED, SOURCE_UNAVAILABLE, DELAYED, UNKNOWN, with reason and rule version. Never inferred as quiet. Lio
   user-created content is not coverage-gated (OD-F14). **Precedence when several states apply is defined in the Freeze,
   which Engineering does not have (§10).**
4. **Links** (`evidence_links`): `DERIVED_FROM` only (statement → evidence). 2A builds the table, invariants and
   invalidation propagation; no statements exist yet, so it is exercised by tests only.
5. **Durable work** (`evidence_outbox`): a Room-backed queue (no new library). Domain changes enqueue idempotent work
   items keyed by (domain, source, window); a single processor drains it on app start, after the existing ledger sync, and
   from the listener's existing triggers; an item is acknowledged only after its evidence is committed (one transaction).
   Survives process death; replay produces the same rows and IDs.
6. **Invalidation and deletion propagation:** source deleted, retention removal, permission revoked, Delete history, Forget
   → evidence version tombstoned; every `DERIVED_FROM` dependant marked unavailable (R2: a statement never outlives its
   evidence). Erase Everything removes all of it.
7. **Rebuild:** the layer can be dropped and rebuilt deterministically from the domain stores still retained
   (`EvidenceRebuild`), and must equal the incrementally built layer (test).
8. **Consent and bridges (OD-F8):** per-domain evidence collection follows the existing Phase 1 permissions/switches;
   cross-domain bridges exist as a policy table, all OFF; nothing in 2A reads across domains.
9. **Explain (debug only):** a developer-only Diagnostics view listing evidence counts, coverage per day and link states
   (debug builds only, like today's Diagnostics), so the exit criterion "explain" is checkable on the device. No user UI.

Exit gate for 2A (proposed): automated suite green; replay/process-death tests green; on the OnePlus, one week of real
evidence built incrementally equals a full rebuild; coverage shows the phone's known OEM freeze gaps as NOT_OBSERVED
(not quiet); revoking Usage access turns new Fio windows NOT_PERMITTED; Erase leaves no Phase 2 rows.

## 4. Schema/storage changes (Room v17 → v18)

| Table | Purpose | Key columns |
|---|---|---|
| `evidence_items` | Append-only, versioned evidence index | `id` (opaque), `version`, `domain`, `type`, `windowStart`, `windowEnd`, `provenance`, `sourceKind`, `payload` (content-free JSON), `ruleVersion`, `supersedes`, `tombstoneReason`, `tombstonedAt`, `consentScope`, `createdAt`; PK (`id`, `version`) |
| `coverage_windows` | Coverage per domain × source × hour | `domain`, `source`, `hourStart`, `state`, `reason`, `ruleVersion`, `computedAt`; PK (`domain`, `source`, `hourStart`) |
| `evidence_links` | `DERIVED_FROM` links | `fromId`, `fromVersion`, `toId`, `toVersion`, `type`, `ruleVersion`, `state` (LIVE / UNAVAILABLE), `createdAt` |
| `evidence_outbox` | Durable, idempotent work queue | `workKey` (PK), `kind`, `enqueuedAt`, `attempts`, `lastError` (content-free) |
| `bridge_policy` | OD-F8 bridges (all OFF) | `source`, `destination`, `purpose`, `consent`, `revokedAt` |

No raw names, numbers, message text, amounts or counterparties in any of them. Settings: one sealed key for the evidence
rule version.

## 5. Migration plan

- `MIGRATION_17_18`: create the five tables and indexes; no change to any Phase 1 table; no data copied.
- First run after upgrade: the outbox is seeded with a rebuild of the retained window; the layer fills in the background.
  Phase 1 behaviour is unchanged if the layer is empty or fails (domains keep working; evidence work defers).
- Tests: `MigrationTest` chain v2 → v18 on real Room; 17 → 18 schema check; downgrade is not supported (as today).

## 6. Tests

- Envelope: deterministic opaque IDs (same input → same ID; no raw identifier recoverable); append-only versioning.
- Each producer: Dio counts (held still received), Fio windows, QuietPeriod only in COVERED hours and ≥ 30 min, Lio only
  user-created/confirmed, no candidates, no location.
- Coverage: every state reachable from Phase 1 inputs; UNKNOWN / NOT_OBSERVED / NOT_PERMITTED / SOURCE_UNAVAILABLE never
  produce QuietPeriod; DELAYED becomes final after late evidence.
- Links: DERIVED_FROM only; tombstoned evidence makes dependants UNAVAILABLE.
- Privacy: scan of every new table for raw names/numbers/text (like I4); Erase leaves zero Phase 2 rows.
- Regression: the full Phase 1 suite (1021 tests) stays green.

## 7. Failure and replay tests

- Process death between "work dequeued" and "evidence committed" → the item is redone; no duplicates, same IDs.
- Duplicate triggers (two listener bindings, as seen on the OnePlus) → idempotent.
- Rebuild from scratch == incremental build (byte-equal rows, same IDs).
- Late evidence after a window closed → DELAYED → re-derived deterministically.
- Time zone change and day boundaries (local time; India has no DST, a DST zone is tested anyway).
- Permission revoked mid-week → NOT_PERMITTED forward, existing evidence untouched until its retention.
- Source row deleted by Phase 1 retention / Delete history → tombstone + link invalidation.
- Database locked / storage error at startup (Phase 1 SD states) → evidence work defers, never runs on plaintext.

## 8. Privacy and security

No new permissions; no INTERNET; same encrypted database and key. Evidence is content-free (counts and durations by
hour, app/Space, kind/stage); no sender, name, number, amount, counterparty or text. Opaque IDs via the device-local
salted HMAC. Location is not read by any Phase 2 code. User-authored Lio text is referenced by ID, never analysed (OD-F6).
Bridges off (OD-F8). Erase Everything covers all new tables. Diagnostics view is debug-only and content-free.

## 9. Files/modules expected to change

- New: `core/evidence/` (`Evidence`, `Coverage`, `Links`, `Outbox`, `EvidenceProcessor`, `EvidenceRebuild`),
  `domain/evidence/` (`DioEvidence`, `FioEvidence`, `LioEvidence`, `CoverageRules`), `data/repository/EvidenceRepository`.
- Changed: `data/local/Entities.kt`, `Daos.kt`, `RiyoDatabase.kt` (v18, migration); `RiyoApplication.kt` (start the
  processor after the ledger sync); `data/repository/Retention.kt` (evidence retention, pending §10); `service/EraseEverything`
  (verification list); `domain/life/TrioView.kt` (Provenance moved, re-exported); `ui/screens/DiagnosticsScreen.kt` (debug).
- Tests: new `evidence/*` suites, `MigrationTest`, `StoragePrivacyTest` extensions.

## 10. Conflicts and ambiguities (need owner answers)

**Blocking for parts of 2A:**

1. **The Phase 2 Engineering Freeze v1.0 is not available to Engineering.** The handoff defers to it for coverage
   precedence and failure semantics, the original P1–P15 definitions, the 2A event vocabulary and the C1–C5 templates. I
   found only the "Logical & Sophisticated Plan" (`Downloads`), whose 2A section differs from the handoff (8 provenance
   values incl. OBSERVED_DERIVED / UNKNOWN; coverage includes CONTRADICTED but not COVERED). I follow the handoff where they
   differ. **Needed:** the Freeze file, or the coverage precedence/failure rules and the 2A vocabulary stated directly.
2. **Retention of evidence: R1 vs Contract V4.** R1 says evidence is kept "until user deletes/revokes applicable
   retention"; Contract V4's retention table (still in force) limits the sources: usage sessions 14 days, usage days 180,
   `event_ledger` 90, notification content ≤ 30, per-sender data no longer than content. 60-minute evidence aggregates are a
   new data class. **Needed:** their retention class and period (e.g. "same as the source they come from" vs "kept until
   the user deletes"), and whether past Mirrors may outlive the 14-day session data via the hourly aggregates.

**Non-blocking (2A excludes the item until decided):**

3. **Phase 1 already reads coarse location.** `ACCESS_COARSE_LOCATION` and Lio `LOCATION_DWELL` candidates exist (V4: "one
   value only while enabled; replaced, never accumulated"). Phase 2 code will not read or index location. Whether the
   Phase 1 behaviour stays is outside 2A; flagged because the handoff says "do not collect location".
4. **Which Phase 1 records are a Phase 2 "LifeMoment"?** Lio memories (inferred candidate → user-confirmed: CONFIRMED with
   INFERRED lineage) and People `life_moments` (user-authored birthdays/anniversaries). 2A will index confirmed Lio memories
   only, as CONFIRMED / USER_CONFIRMED, and leave People moments out until decided.
5. **"Identity" in Riyo Core.** The handoff lists identity; Phase 1 has no accounts and 2A adds none. Confirm 2A needs none.
6. **Trio vs Tio.** Phase 1's Trio uses fields named `restMs`, `awayMs` and "focus stretches". Phase 2 forbids "rest" or
   "focus" semantics for quiet time; 2A will not read Trio's fields as evidence. No change to Trio proposed.

**No other conflicts found.** 2A as planned needs no product decision beyond items 1–2; I will not start implementation
until the plan is accepted and items 1–2 are answered (or you tell me to implement the unaffected parts first).

---

## 11. Owner answers (2026-10-04) — plan ACCEPTED

1. **Authority:** the owner-ratified Phase 2 Engineering Handoff; where it incorporates Freeze v1.0 rules, those rules.
   The "Logical & Sophisticated Plan" is not an authority where it conflicts. The complete Freeze v1.0 will be provided
   separately. **Gate: production implementation starts only once the complete Freeze is in the repository/context**; any
   Freeze rule that conflicts with these answers → stop and report.
2. **Retention (decided):** a Phase 2 evidence record derived from a Phase 1 source **never outlives that source's
   retention** (Contract V4 table stays the ceiling): Fio from usage sessions ≤ 14 days, from usage days ≤ 180 (2 if history
   is off), Dio from notification content ≤ the user's content retention (1/3/7/30), Dio from `event_ledger` ≤ 90, and so
   on. User-created/confirmed Lio Moments stay until the user deletes them (Erase overrides). Derived statements never
   outlive their evidence (unavailable/suppressed when it expires, is deleted or revoked). **No permanent behavioural
   aggregate.** A new independently retained class needs a new owner decision. → Each evidence record carries its source
   retention class and expiry; `Retention` deletes it no later than its source.
3. **Location:** not read or indexed in 2A; Phase 1 location behaviour unchanged; collection is a separate decision.
4. **LifeMoment:** confirmed/user-created Lio Moments only; no candidates, no `LOCATION_DWELL`, nothing location-derived;
   People-originated moments excluded until decided.
5. **Identity:** none in 2A; device-local; no accounts, cloud identity or authentication.
6. **Trio vs Tio:** separate; Trio not renamed or redesigned; its "rest", "away", "focus" fields are never Phase 2 evidence.
7. **Scope:** Phase 2A only; 2B, 2C-1, 2C-2, 2D not started.

**Status: waiting for the Freeze v1.0 file before production code.**

---

## 12. Comparison with the Master Plan v1.0 (received 2026-10-04)

The Master Plan (owner-ratified roadmap) was received in chat. It states it does **not** replace
`PHASE2_ENGINEERING_FREEZE_V1.0.md`, which is still **not available** to Engineering. Changes to this 2A plan:

| # | Master Plan says | Change to the 2A plan |
|---|---|---|
| 1 | Coverage precedence: NOT_PERMITTED → SOURCE_UNAVAILABLE → NOT_OBSERVED → DELAYED → UNKNOWN; anything but COVERED is never quiet/absent/zero (§13) | Resolves §10 item 1 for coverage. Coverage rules use this order; COVERED only when none applies |
| 2 | "A PhoneCheck is not durable evidence in Phase 2A. Raw checks remain in Fio's existing short-lived structures. Riyo uses aggregated evidence." Exit: "no durable PhoneCheck" (§7, §48) | `PhoneCheck` removed as an evidence type. Hourly check **counts** go into the `AttentionWindow` aggregate (needed later by C5 "phone checks normalised by covered hour"). **To confirm:** an hourly count is "aggregated evidence", not a "durable PhoneCheck" |
| 3 | Consent registry scoped by source, purpose, retention, cross-domain linkage; revocation stops processing, suppresses dependants, purges cache, survives replay (§14) | Adds `consent_registry` (replaces the narrower `bridge_policy`); every evidence record carries its consent scope; revocation is replay-safe |
| 4 | Retention inheritance; no permanent behavioural aggregate (§15) | As in §11 |
| 5 | Erase covers evidence, coverage, links, consent registry, replay queue, logs, learned associations (§47) | All in the encrypted database (deleted with its files) plus pilot logs; Erase verification extended to each new table |
| 6 | 2A deliverables and exit (§48): envelope, coverage registry, consent registry, retention inheritance, layer, durable outbox, replay/rebuild, Dio evidence, Fio aggregated evidence, Lio confirmed Moments, deletion propagation, deterministic IDs, diagnostics, full failure injection; exit adds "no location", "no durable PhoneCheck" | Matches the plan with rows 2–3 applied |
| 7 | Domain set will grow (Mio, Life Spaces, Zones…) without new stores or engines (§50) | `domain` is an open enum (DIO, FIO, LIO now; MIO reserved, unused); no Mio code |

### New conflict found (affects 2C-1, decides a 2A source choice)

**Dio evidence vs the weekly Mirror.** Under the retention answer, Dio evidence derived from the `notifications` table
expires with notification content (user-chosen 1/3/7/30 days, default 7). The weekly Mirror (Monday → Sunday, settled 6 h
after the week ends, P7/P8) needs Dio evidence for all seven days at Monday 06:00. With the default 7 days, Monday's
early notifications are already gone by then; with 1 or 3 days most of the week is gone. C1–C3 would then be
below coverage or wrong. Content-free hourly counts with their own retention would be a **new independently retained
class**, which the answer says needs an owner decision. **Needed (before 2C-1, ideally now since it decides what 2A
stores):** either (a) Dio Mirror evidence inherits notification-content retention, and the Mirror discloses the gap, or
(b) a content-free hourly notification-count class with its own retention (owner to set the period). 2A will build (a)
unless told otherwise.

**Status:** still waiting for the Freeze v1.0 file before production code (owner gate, §11).

---

## 13. Freeze v1.0 received (2026-10-04): comparison and gate check

The Freeze was received in chat (not yet as a file in the repository). Its own verdict: **2A not ready to freeze**, for
four reasons. Status of each against later owner decisions:

| Freeze 2A blocker | Status |
|---|---|
| (1) Phase 1 F4 (unobserved-interval recording) and encryption/migration gates GREEN | **Resolved:** Phase 1 closed on 0.37.7; Decision 9 (B1–B5) and Decision 7 (A1–A6, gate A 9/9) PASS in `PHASE1_EXIT_AUDIT.md` |
| (2) P12 evidence window granularity | **Resolved:** owner P12 = 60 minutes (divides the hour) |
| (3) Retention R1–R3 for the new classes | **Partly resolved.** Freeze R1 (windowed evidence) = owner answer: inherits its source's V4 ceiling. **Freeze R2 (coverage intervals) and R3 (replay queue, reconciliation logs) have no owner value.** |
| (4) OD-F8 bridge defaults | **Resolved:** owner OD-F8 = all bridges OFF by default |

### Conflicts with owner answers (stop and surface)

1. **Location.** Freeze §11 "Location: non-grantable in Phase 2" and §26 2A exit "**Manifest check: no location
   permission**". Phase 1 (closed) ships `ACCESS_COARSE_LOCATION` (Lio `LOCATION_DWELL`, one value while enabled, per V4).
   Owner answer 3: "Do not modify existing Phase 1 location behaviour." The 2A exit cannot pass both. **Owner choice:**
   (a) waive the manifest part of the 2A exit for Phase 1's existing permission, keeping the other location exits (no
   PlaceStay emitter, no Phase 2 code reads location, location non-grantable in the Phase 2 consent registry, negative
   tests); or (b) remove Phase 1's location use (a Phase 1 change the owner has ruled out so far).
2. **Naming collision R1–R3.** The Handoff's R1–R3 (evidence / derived statements / user content) are not the Freeze's
   R1–R3 (windowed evidence / coverage intervals / replay queue and logs). Engineering reads them as: Handoff R1 + owner
   answer → Freeze R1; Handoff R2 → Freeze §12 statement rule; Handoff R3 → Freeze §12 user content. **Owner to confirm.**

### Still open from §12 (carried)

3. Dio Mirror evidence vs the 7-day content ceiling: (a) inherit and disclose gaps, or (b) a new content-free hourly
   count class (OD-F2 "daily aggregates kept longer" is the Freeze's form of the same question). Default (a).

### Resolved by the Freeze

- **Hourly check counts:** §13 Fio `AttentionWindow` = "aggregated counts"; "No durable per-check evidence." → counts per
  window are allowed; no per-check rows.
- **Coverage:** intervals per domain and source (§10); CONTRADICTED is a link state; precedence as the Master Plan.
- **Evidence record fields (§13)** replace the plan's envelope: id, schema version, domain, type (closed registry),
  subject ref, time (interval/instant + offset), `observed_at`, observation confidence, provenance + `source_kind`, basis
  references, lifecycle state, consent scope, sensitivity class, content reference with expiry, redacted summary,
  supersedes, tombstoned. Aggregates OBSERVED; comparisons INFERRED, confidence cap MEDIUM.
- **Outbox (§28.2):** "a fact and its intent to publish become durable together": the outbox row is written in the same
  transaction as the Phase 1 domain write (additive change to Phase 1 write paths: ingest, usage collection, Lio confirm).
- **Reconciliation (§28.6):** on start and after upgrade, drift between domain stores and the layer is detected and
  repaired. **Erase (§30):** resumable if interrupted (Phase 1 Erase to be checked for resumability).

### Later owner decisions that override the Freeze (recorded; all 2C-1, none blocks 2A)

| Freeze | Later owner decision |
|---|---|
| P6 "Mirror hours", user-editable (illustrative 07:00–22:00) | P6: full 24-hour local day |
| P9 "minimum observed stretch reported (C4)", illustrative 60 min | P9: 30 minutes |
| C4 wording "observed stretch, never quiet" | Master Plan §18/§31: "quiet digital time" allowed. **Wording conflict for OD-F10**, to settle before 2C-1 |
| P2–P5, P14 single values | Template-specific (owner); numbers still to be set before 2C-1 |
| P10 illustrative 6 weeks | 3 weeks minimum (2C-2) |
| OD-F1, OD-F6, OD-F8, OD-F9, OD-F11, OD-F12, OD-F13, OD-F14 | Decided by the owner in the Handoff |
| 2C-3, 2C-4, 2E (Master Plan) | Not in the Freeze; future gates only |

**Gate status: 2A production code NOT started.** Needed: answers to 1 (location), Freeze R2 and R3 values, confirmation of
2 (naming), and, ideally, 3.

---

## 14. Owner decisions recorded (2026-10-04) and the final 2A decision table

Parameter names: the **Freeze's R1/R2/R3** are authoritative. Owner policies use descriptive names: *source-derived
evidence retention*, *statement lifetime rule*, *user-content retention*.

| # | Item | Decision (owner, 2026-10-04) | 2A implementation consequence |
|---|---|---|---|
| D1 | Location | **Option A.** Phase 1 coarse location unchanged (not removed, not modified). Phase 2: no location reads, no PlaceStay collection, no location evidence; location **non-grantable** in the Phase 2 consent registry. Only the Freeze's manifest-level "no location permission" check is waived. | `PLACE_STAY` reserved in the type registry with no emitter; consent registry rejects location grants; negative tests: no Phase 2 class references `LocationManager`/location permission/`LifeSensors` location, no PlaceStay rows ever |
| D2 | Freeze R2: coverage intervals | Inherit the retention ceiling of the source/evidence they describe; never outlive it because content-free. Source expiry/delete/revoke → dependent coverage and statements handled accordingly. | Each coverage interval carries its source class and expiry; `Retention` purges it with its source |
| D3 | Freeze R3: queue / reconciliation | Completed work deleted immediately; retry/failure state bounded and kept only while operationally needed; reconciliation logs follow Phase 1's content-free rolling log, max 30 days; no permanent behavioural history. | Outbox row deleted in the same transaction as its result; bounded attempts and age, then dropped with a content-free log line; reconciliation lines go to the existing pilot log (30 days, size-capped) |
| D4 | R naming | Freeze R1/R2/R3 authoritative | Docs and code use the Freeze names |
| D5 | Freeze R1: windowed evidence; notification evidence and the weekly Mirror | **Option A.** Source-derived evidence retention: notification-derived evidence follows V4 notification-content retention (1/3/7/30 days). No new permanent hourly count class. An incomplete Mirror is acceptable (2C-1 uses only evidence still available, coverage shows the missing visibility, statements failing evidence/coverage are suppressed, missing ≠ zero). | `NotificationSummary` expiry = the newest contributing notification's content expiry; Fio from usage sessions ≤ 14 d, from usage days ≤ 180 d (2 d when history is off); `DigitalEventSummary` ≤ `event_ledger` 90 d |
| D6 | Phone-check counts | Hourly counts allowed as aggregated Fio evidence; no durable per-check evidence | `AttentionWindow` carries check counts per 60-min window; no per-check rows |
| D7 | C4 wording | Observational: "observed stretch without a phone check"; never peace, rest, recovery, calm. "Quiet digital time" may stay a future broader expression. | 2C-1 only; `QuietPeriod` evidence type keeps neutral payload fields (start, end, coverage) |
| D8 | Parameter overrides | P6 full local 24-h day; P9 30 min; P10 3 weeks; template-specific thresholds | 2A uses P9 (QuietPeriod ≥ 30 min, only inside COVERED intervals) and P12 (60-min windows); the rest is 2C |
| D9 | Scope | Build Phase 2A only. No 2B, 2C-1, 2C-2, Mio, 2D. Keep the architecture open for the full Master Plan and Mio. | Open domain/type registries; MIO reserved with no producer |
| D10 | Gate | Record decisions, show the table, verify no conflict, then implement | This section |
| — | Earlier answers still in force | Statement lifetime rule; user-content retention for confirmed Lio Moments; no identity; Trio ≠ Tio; LifeMoment = confirmed/user-created only; OD-F8 bridges OFF; P12 = 60 min; Phase 1 gates GREEN | As §11 |

### Conflict check before implementation

- Freeze 2A blockers: (1) Phase 1 gates GREEN; (2) P12 set; (3) R1 (D5), R2 (D2), R3 (D3) set; (4) OD-F8 set. **All
  resolved.**
- Location manifest check: waived by the owner (D1); every other location exit criterion kept.
- R naming: resolved (D4). C4 wording: resolved (D7, 2C-1).
- Remaining open owner items (OD-F2 past-Mirror persistence details, OD-F10 wording, OD-F13 validation, 2C-1 numbers) are
  **2C-1 items and do not affect 2A**.

**No unresolved semantic or product conflict remains for 2A. Implementation starts.**

## 15. Implementation status (0.38.0, versionCode 65, 2026-10-04)

**Built (JVM-verified; NOT yet validated on a real device).** Database v17 → v18 adds six tables only (`evidence_items`,
`coverage_intervals`, `coverage_transitions`, `evidence_links`, `evidence_outbox`, `consent_registry`); no Phase 1 table,
column or code path changes. SQLite triggers on Phase 1 source tables queue work in the same transaction (Freeze §28.2).
The processor publishes versioned, content-free evidence; reconciliation on start repairs drift; retention follows each
source's ceiling. Diagnostics (debug builds only) show counts, coverage per day and link states.

| Exit item | Proof (JVM) |
|---|---|
| Outbox in the same transaction; finished work deleted (D3) | `EvidenceRepositoryTest.aSourceWrite_…` |
| Phase 1 writes never fail because of the outbox | `…aSecondWriteToAQueuedUnit_…`, `EvidenceMigrationTest` |
| Idempotent replay, versioning | `…replayIsIdempotent_…` |
| Process death: queued work survives; recovery = rebuild | `…processDeath_…` (file database closed and reopened) |
| Bounded retry, nothing partial, class name only in errors | `…failingWork_…` |
| Rebuild = incremental; drift repaired | `…rebuild_equalsIncremental`, `…drift_isDetectedAndRepaired` |
| Deletion propagation; links UNAVAILABLE; Diagnostics explains it | `…aDeletedMoment_…` |
| Revocation purges, blocks reads, survives replay | `…revocation_…` |
| No content (text, name, amount, number) in any Phase 2 row | `…aNotificationWithTextNameAndAmount_…` |
| Retention ceilings; newest transition kept | `…nothingOutlivesItsSource_…` |
| No durable PhoneCheck (D6) | `…noDurablePerCheckRecords` |
| Unobserved time never quiet; NOT_OBSERVED recorded | `…unobservedTime_isNeverQuiet` |
| Location (D1): not grantable, no PlaceStay, no location API in Phase 2 code | `…location_…`, `EvidenceMigrationTest.phase2Sources_referenceNoLocationApi` |
| Erase Everything leaves no Phase 2 row | `…eraseEverything_leavesNoPhase2Rows` |
| Migration 17 → 18 validated against the exported schema | `EvidenceMigrationTest.v17ToV18_…` |
| Pure rules: precedence, UNKNOWN gaps, IST windows, schema allowlist, deterministic IDs | `EvidenceCoreTest` (12) |

**Defects the tests found and fixed before any install:**
1. A trigger's `INSERT OR IGNORE` is overridden by Room's outer `INSERT OR ABORT`, so a second Phase 1 write to an
   already-queued unit would have **failed the Phase 1 write itself**. The fix uses `INSERT … WHERE NOT EXISTS`, and
   triggers are dropped and re-created on every open.
2. The consent registry was re-synced from Android's Usage access on every run. That would have silently undone a
   user's Fio revocation (Freeze §11, "survives replay"). The registry now holds only the user's choice. Android
   permissions decide coverage (NOT_PERMITTED), which matches §5 "revoking Usage access turns new Fio windows
   NOT_PERMITTED".

**Interpretations taken conservatively (owner may overrule; none widens data use):**
- A Lio memory confirmed from a prompt whose evidence included a location signal is **not** indexed. Only manual
  memories, and prompt-confirmed memories with no location signal, become LIFE_MOMENT (D1 + "LifeMoment = confirmed
  or user-created").
- Dio coverage is COVERED only from 2A's first run. Before that it is UNKNOWN, because Phase 1 kept no history of when
  processing was paused.
- DELAYED and SOURCE_UNAVAILABLE have no 2A producer yet: Phase 1 has no collection-failure signal for usage. They
  stay in the model and the precedence.

**Still to do for the 2A exit:** real-device validation (install on "install" only). That covers the migration on the
real encrypted database; the triggers firing under real traffic; Diagnostics counts; process death (force-stop) with
queued work; revoking and restoring Usage access; and Phase 1 behaviour unchanged. Erase is tested on the emulator only.

### Device findings on 0.38.0 (OnePlus 13R, 2026-10-04) and owner decision D11

- Install over 0.37.7 kept all data. Migration 17 → 18 ran on the real encrypted database, and the first reconcile built
  1208 records. Diagnostics: NOTIFICATION_SUMMARY 1185, DIGITAL_EVENT_SUMMARY 23, ATTENTION_WINDOW 263, QUIET_PERIOD 54,
  LIFE_MOMENT 0, PLACE_STAY 0. Fio observed for every full day; Dio observed from the first 2A run only (as designed).
- Force-stop (about 2½ min): no crash, the listener reconnected, and the restart reconcile found no drift.
- **Defect found and fixed in 0.38.1:** notification work for the current hour was deleted before its window finished,
  so new notifications reached the layer only at the next app start. Work now stays queued until the earliest
  unfinished window it covers ends (IST windows straddle UTC hours). The listener's 5-minute heartbeat also drains the
  queue, and Diagnostics shows the queue by kind with attempts and error class.
  Test: `currentHourWork_staysQueuedUntilItsWindowEnds_thenPublishes`.
- **D11 (owner, 2026-10-04): option A.** Dio coverage follows Phase 1's existing liveness rule (Contract V4
  Decision 9). An interruption is recorded as NOT_OBSERVED only when Phase 1 records a blind period, that is, more
  than 5 minutes without a sign of life. Shorter interruptions stay COVERED. Phase 1 re-captures what is still in the
  shade on reconnect. No 2A-only gap rule.

### Device findings on 0.38.1 (2026-10-04)

- New notifications are now counted once their hour ends. NOTIFICATION_SUMMARY went from 1185 to 1196 (the
  18:00–19:00 window), ATTENTION_WINDOW from 263 to 264, and Dio coverage from 23m to 35m. Deferred work showed as
  DIO_NOTIF with 0 attempts.
- **Defect found and fixed in 0.38.2:** Usage access off (about 19:08) and back on (about 19:15) left no NOT_PERMITTED
  record. Fio coverage simply ended at 19:06, so the stretch was UNKNOWN (no false COVERED or quiet claim), but §5
  requires NOT_PERMITTED. Permission state was sampled only during a coverage refresh, and none happened while access
  was off. Now Android's Usage access change callback (`AppOpsManager.startWatchingMode`) records the change when it
  happens, and every listener heartbeat re-samples it as a fallback. Coverage and Fio evidence follow at once.
  Test: `usageAccessOffThenOn_isNotPermittedForExactlyThatStretch_andNeverQuiet`.
- Note (Phase 1 behaviour, unchanged): after access returns, Phase 1 may collect Android's usage history for the off
  stretch. In 2A, NOT_PERMITTED takes precedence (Freeze precedence), so no 2A evidence is produced for that stretch.

### 2A device validation results (OnePlus 13R; 0.38.0 → 0.38.3; 2026-10-04)

| 2A exit item | Device result |
|---|---|
| Migration on the real encrypted database, data kept | PASS. 0.37.7 → 0.38.0 and each later build installed over it; the first reconcile built 1208 records |
| Outbox publishes under real traffic | PASS from 0.38.1. NOTIFICATION_SUMMARY 1185 → 1196 when 18:00–19:00 finished; ATTENTION_WINDOW 263 → 264 |
| Queue health | PASS. Only deferred current-hour or freshly queued work, 0 attempts, no error class, nothing dropped |
| Process death (force-stop with queued work) | PASS. Restart reconcile found no drift; under 5 min, so no Dio gap (D11) |
| Usage access off/on → NOT_PERMITTED, never quiet | PASS on 0.38.2+. 19:31:04–19:36:24 matches Android's state (seen off at 19:31:16, on at 19:36:33). The earlier 0.38.1 stretch 19:08:27–19:16:40 ended about 1 min late (the defect fixed in 0.38.2; cautious direction) |
| Explain (Diagnostics) | PASS on 0.38.3. Per-interval times, reasons and permission changes; counts only |
| No location: PLACE_STAY 0; location not grantable | PASS (device and JVM) |
| Erase Everything leaves no Phase 2 row, resumable | PASS on the emulator with real SQLCipher (`EvidenceEraseDeviceTest`), run through `am instrument` on emulator-5560 only. The JVM test also passes |
| Phase 1 behaviour unchanged | PASS so far. Over 3 h: 0 crashes; shade tidy 47, relay 34 (17 posted), listener and catch-up after every restart. A longer normal-use soak is recommended before closing 2A |

### D12 (owner, 2026-10-04 evening)

"For now, schedule the balance for tomorrow, I mean for 2A, and start 2B now." This overrides D9's "2A only" for 2B:

- 2B starts now. Its first deliverable is `PHASE2B_PLAN.md`, checked against the Freeze, the Master Plan and D1–D12,
  with conflicts listed for the owner. 2B code starts after the owner accepts that plan.
- The remaining 2A item (normal-use soak; counts-only logs and Diagnostics) is scheduled for the morning of
  2026-10-05. A 2A defect found then is fixed in the shared layer before 2B builds on it.
- 2C-1, 2C-2, Mio and 2D stay not started.

### 0.38.4 (2026-10-04 night): defect found by the gate, fixed on main

The 2B-lite gate hit a time-of-day-dependent failure in a 2A test (`replayIsIdempotent_…`). A unit deferred until its
unfinished window ends was not woken by a new write for the same unit (the trigger's `WHERE NOT EXISTS` skipped it), so
the finished window's update could wait up to about an hour. It was eventually consistent; nothing was lost or wrong.
Fix: the trigger also resets `nextAttemptAt` for a queued unit with `attempts = 0` (waiting, not failing). A unit backing
off after a failure keeps its backoff. Test: `aNewWrite_wakesAUnitWaitingForItsWindow_butNeverOneBackingOff`.
Gate: 1053 tests, 0 failures. **Install held until after the 2026-10-05 08:30 soak** (installing would restart Riyo
mid-soak; the defect causes delay only).
