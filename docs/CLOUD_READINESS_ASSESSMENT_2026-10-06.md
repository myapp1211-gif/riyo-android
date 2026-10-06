# Cloud-ready Android architecture: engineering review and contract impact (2026-10-06)

Review only. No code was changed for this document. Repository: `main` at 169cb57 (0.44.0, DB v21). Every finding
below was read from the code; file references are given so each can be checked.

**Verdict at the end (§Y):** READY FOR IMPLEMENTATION, for a deliberately small set of test-enforced boundaries that
change no runtime behaviour. Everything RIO-related is held by Open Decision OD-1.

---

## A. Current Android architecture

| Layer | Package | Size | What it holds |
|---|---|---|---|
| Domain (pure Kotlin) | `domain/*` (access, behaviour, engine, life, lio, mirror, model, people, pilot, profile) | ~14,300 lines | Classification, priority, relay policy, Lio, Tio (`life`), Mirror, People, profile rules. **No `android.*` and no Room imports** (checked by grep) |
| Evidence (Shared Life Event Layer) | `evidence/*` | 486 lines | Model, schema (ids, fingerprint), consent, coverage rules, producers. Pure Kotlin except `EvidenceSchema` → `IdHash` |
| Storage | `data/local/*` | ~3,000 lines | One Room database (`RiyoDatabase`, v21, 40 entities) on SQLCipher; key sealed by the Android Keystore (`DatabaseStorage`, `Secrets`) |
| Settings | `data/prefs/SettingsRepository` | 577 lines | DataStore; sensitive values sealed with `SecretBox` (Keystore AES-GCM) |
| Repositories | `data/repository/*` | ~4,000 lines | 20 concrete classes, constructed with `RiyoDatabase` |
| Android sources | `data/repository/Android*` | — | Already behind interfaces: `ContactDates`, `ContactLookup`, `UsageSource`, `AppInfoSource`, `HealthData`, calendar source |
| Services | `service/*` | ~2,200 lines | Listener, relay, alarms, Erase Everything, birthday card, pilot log |
| UI | `ui/*` | ~15,000 lines | Compose screens and ViewModels |
| Wiring | `RiyoApplication.AppContainer` | — | Manual dependency container; one instance of each repository |

Data flows one way: Android source → repository → Room → domain (pure) → UI. Evidence is filled from Room by SQLite
triggers that write a durable outbox (`EvidenceTriggers`), drained by `EvidenceRepository`.

## B. Cloud-readiness assessment (summary)

The codebase is **structurally sound for a later cloud phase**:
- the domain is storage-free;
- the evidence layer already has versioning, tombstones, provenance, consent and an outbox;
- encryption at rest, retention and Erase Everything are central, not scattered.

Four things are **device-bound by design**, and each is a decision for later, not a defect:
1. local integer identifiers;
2. per-install hashed evidence IDs;
3. hard deletion of user content with no tombstone;
4. a non-exportable Keystore key.

There is **no network code, no network library and no INTERNET permission** (`AccessTest` asserts this).

## C. Already cloud-ready

| Property | Where |
|---|---|
| Storage-free domain logic | `domain/*`, `evidence/*` (no Android or Room imports) |
| Android data sources behind interfaces | `ContactDates`, `UsageSource`, `AppInfoSource`, `HealthData`, calendar source |
| Append-only evidence with `version`, `fingerprint`, `lifecycle` (ACTIVE / SUPERSEDED / TOMBSTONED), `tombstoneReason`, `provenance`, `confidence`, `sensitivity`, `retention`, `expiresAt`, `schemaVersion`, `ruleVersion` | `EvidenceItemEntity` |
| Durable outbox written in the same transaction as the fact (idempotent, bounded retries) | `EvidenceTriggers`, `evidence_outbox` |
| Consent registry checked at read time; unknown scopes denied; location non-grantable; bridges off | `evidence/Consent.kt`, `consent_registry` |
| Coverage registry ("missing data never means nothing happened") | `coverage_intervals`, `coverage_transitions` |
| Link invalidation when a target is tombstoned | `EvidenceRepository.tombstone` → `invalidateLinksTo` |
| Timestamps as epoch ms, plus the UTC offset where the local day matters | `lio_memories.occurredOffsetMinutes`, evidence `offsetMinutes` |
| `createdAt` / `updatedAt` on user-authored rows | `people`, `life_moments`, `lio_memories`, `user_profile`, `mirror_notes` |
| Retention as physical deletion, one table of periods | `Retention.kt`, `secure_delete` |
| Verified full reset | `EraseEverything` (checks every table, settings, files, alarms, notifications) |
| Encryption at rest with no plaintext fallback | `DatabaseStorage`, `SecretBox` |
| OS backup and device transfer disabled | `allowBackup=false`, `data_extraction_rules.xml` |
| User-mediated transfer without a server | birthday card (share sheet + on-phone decode), pilot report (share sheet) |

## D. Tightly coupled to device-local assumptions

| # | Coupling | Where | Why it matters later |
|---|---|---|---|
| D1 | **Local auto-increment IDs** on all user content | `lio_memories.id`, `people.id`, `life_moments.id`, `user_labels.id`, `moment_labels.memoryId`, `reminders`, `rules` | Two devices would create the same ID for different rows |
| D2 | **Evidence and link IDs are per-install HMACs** (`ev:`/`ln:` = `IdHash.of(...)`, salt random per install, Keystore-sealed) | `EvidenceSchema.id/linkId`, `IdHash` (G-01, G-03, G-04) | The same Moment has different evidence IDs on two devices. This is by design: it makes the IDs pseudonymous |
| D3 | **Evidence subject = local row ID** (`lio_memory:<id>`, `ledger:<id>`) | `EvidenceProducers` (G-03) | Inherits D1 |
| D4 | **User content is hard-deleted** and its evidence tombstone is deleted at once ("leaves nothing behind") | `EvidenceRepository.tombstone` (USER_CONTENT), DAO deletes | There is nothing to propagate a deletion with |
| D5 | **Database key and salt are non-exportable** (Android Keystore) | `KeystoreCipher`, `IdHash.loadOrCreate` | A backup can't be restored on another device with these keys |
| D6 | **One "user" per installation**: `user_profile` is a single row (`id = 1`); identity = this install | `ProfileEntities`, `ProfileRepository` | It is not an account; see K |
| D7 | **Hashed keys in settings** (declined / forgotten / priority keys are `IdHash` values) | `SettingsRepository` | Per-install, so not portable (as D2) |
| D8 | **Repositories are concrete classes** built on `RiyoDatabase` | `AppContainer` | A remote implementation would need a seam. There is no second implementation today, so this is not a problem yet |
| D9 | **Three storage leaks above the repository layer** | `ViewModels.kt:1154` (`c.database.stats()`), `MirrorScreen.kt` (imports `MirrorStatementEntity`), `ViewModels.kt:1072` (Erase, Core, acceptable) | UI is tied to table shapes |

## E. What must change now

Nothing in the runtime behaviour. Only three things protect the future architecture and are cheap now and costly later
(see G):
1. **A data inventory enforced by a test.** Every table, settings key group and file gets a data class (A/B/C, §10 of
   the brief), an owning domain and a retention period. The test fails if a new table is unclassified, or if anything
   personal is marked C.
2. **A dependency guard enforced by a test.** No network library may appear on the classpath unless a contract allows
   it. This extends the existing INTERNET assertion.
3. **Close the two UI storage leaks** (D9: the stats DAO in a ViewModel, a Mirror entity in the UI). Optional, but small.

## F. What should NOT change now

| Item | Reason |
|---|---|
| Local integer IDs (D1) | Until sync exists, every data set lives on exactly one device, so global IDs can be backfilled safely when sync is enabled. Adding them now would either change G-03 (the evidence subject) or create two identities for every row |
| Evidence and link IDs, the fingerprint, versioning (G-01 to G-11) | iOS parity and 2A validation depend on them. No cloud requirement exists yet that justifies an amendment (see U) |
| Hard deletion of user content (D4) | Contract: "no permanent history". Changing it is a product decision (OD-4) |
| Keystore-only keys (D5) | Correct for local-only use; a key strategy needs the backup/sync contract (OD-5) |
| Repository interfaces everywhere (D8) | No second implementation exists. Adding interfaces now is abstraction without a user |
| A sync-state column, device ID, account module, auth, outbox-to-network | No contract defines them; inventing them would pre-empt OD-2, OD-7 and OD-9 |
| The Shared Life Event Layer's scope (DERIVED_FROM only, not an event bus) | Brief §19; contract |

## G. Proposed minimal cloud-ready abstractions

| # | Change | Why it is necessary | What it solves | Why now | What stays unchanged |
|---|---|---|---|---|---|
| G1 | `DataInventory`: a static table of every Room table, DataStore group and app file → {owner domain, data class A / B-candidate / C-candidate, sensitivity, retention, user-authored?}, plus a test that it matches `RiyoDatabase`'s entity list | The brief's three data classes exist only in prose today | No table can be added without a class. Analytics can never be built on a table marked personal. The future consent, sync and Command Center scopes start from one list | Free now; later it means auditing 40+ tables under pressure | Every table, query and screen. No runtime effect |
| G2 | Dependency guard test: fail if `build.gradle.kts` adds a network library (OkHttp, Retrofit, Ktor, Firebase, Supabase, AWS, gRPC, Cronet) or the manifest gains INTERNET | Makes "cloud is a future capability, not a current dependency" mechanical | A dependency added by accident (or pulled in transitively by a new library) | Cheap; guards the current phase | `AccessTest` stays; this adds to it |
| G3 | Move `stats()` from the ViewModel into `NotificationRepository`; map `MirrorStatementEntity` to a domain type before the UI | Keeps entities below the repository line | A future remote or merged source can't leak table shapes into Compose | Two call sites | Behaviour and visuals identical |

Not proposed: repository interfaces, UUID columns, sync metadata, account or device registration types. Each waits for
its Open Decision.

## H. Privacy boundary requirements (for the future; nothing to build now)

1. **The data class decides the path.** A-data never leaves the device. B-data leaves only after explicit, scoped,
   revocable consent. C-data is aggregate and de-identified by construction. The inventory (G1) is where each table's
   class is declared.
2. **Notification content is A, permanently.** The master contract (line 588: "No Internet permission… unless explicitly
   approved") and the backup rule ("notification history must not leave the device") point the same way.
3. **The consent registry is the natural seam.**
   - Today: COLLECT scopes, plus bridges that are off by default.
   - Later: SYNC and BACKUP scopes would sit beside them, checked at read time, the same way bridges are.
4. **Encryption in transit and at rest belongs to the backup/sync contract.**
   - The likely shape is application-level encryption of B-data before it leaves the device; the server would never
     hold the key.
   - This is OD-5. Not decided here.
5. **Pseudonymous IDs (D2) are a privacy asset.** A server receiving per-install HMACs can't join them across users.
   Keep that property in any amendment.

## I. Data lifecycle implications

| Domain / data | Collect | Store | Process | Synthesise | Retain | Delete | Cloud would change |
|---|---|---|---|---|---|---|---|
| Dio notifications | listener | `notifications` (content) | engine | ledger, evidence summaries | 1/3/7/30 days | retention, Erase | Nothing: stays A |
| Dio ledger / source days | engine | `event_ledger`, `source_days` | — | evidence | 90 days | retention | Possibly C (aggregate counts) after G1 classification |
| Fio usage | UsageStats | `usage_*`, `behaviour_*` | behaviour | evidence, Tio | 14 / 180 days | retention | A; C only as de-identified aggregates |
| Lio Moments | user | `lio_memories`, labels | Lio | evidence (content-free), Tio | until the user deletes | hard delete + evidence removal | B-candidate. Needs global ID (OD-2) and deletion propagation (OD-4) |
| People / life moments | user, birthday card | `people`, `life_moments` | People | none (v1.8 #30) | until deleted | hard delete (Gate 1: 7-day sealed purge) | B-candidate; RIO ownership (OD-1) |
| Profile | user | `user_profile` | — | — | until edited / Erase | Erase | Relationship to an account (OD-7) |
| Evidence | triggers / outbox | `evidence_*` | reconcile | links (DERIVED_FROM) | never outlives its source | tombstone; user content removed at once | Recommended: remains device-derived. Each device derives its own evidence from synced sources (OD-3) |
| Tio | evidence | `life_days`, `life_snapshots` | Tio | — | 365 days | retention | Derived: re-derive per device, never sync as fact |
| Mirror | evidence | `mirror_*` | Mirror | — | weeks | retention | Derived + user notes (B-candidate) |
| Caches / indexes | — | memory, Room indexes | — | — | process | Erase clears memory caches | Never synced |

**Deletion propagation to derived cloud data** works today on one device (tombstone → link invalidation → physical
delete). Across devices it needs a deletion record that outlives the row. That conflicts with "no permanent history"
(OD-4).

## J. Sync-readiness requirements (identified, not built)

| Requirement | Status today | Open item |
|---|---|---|
| Stable identifiers | local integers | OD-2 |
| Versioning | evidence yes; domain rows have `updatedAt` only | OD-9 (conflict policy) |
| Timestamps | epoch ms + offset | Clock trust across devices (OD-9) |
| Provenance | evidence yes (`provenance`, `confirmationSource`, `timeSource`, `source`) | none |
| Conflict detection | none | OD-9 |
| Tombstones | evidence yes; user content no | OD-4 |
| Deletion propagation | single-device only | OD-4 |
| Idempotency | outbox handlers idempotent; evidence keyed by deterministic ID | carries over |
| Synchronisation state | none | after OD-2 / OD-9 |

No sync algorithm is proposed; no contract defines one.

## K. Identity implications

| Identity | Today | Scope | Survives Erase? |
|---|---|---|---|
| Installation salt (`IdHash`) | 32 random bytes, Keystore-sealed | per install | No (deleted) |
| Database key | Keystore-sealed | per install | No |
| `pilotId` | random UUID in DataStore | per install, pilot reports only | No (settings cleared) |
| `lifeSeed` | random long | per install (People salt) | No |
| Local profile (name, DOB, email) | `user_profile`, one row | this device's user | No |
| Riyo account | **none** | — | — |
| Device registration / recovery / revocation | **none** | — | — |

Rules for later:
- None of these may be promoted to an account or device ID. The pilot ID and salt in particular would link a person's
  history across contexts.
- An account would be a new identity, created by explicit sign-up under its own contract.
- The local profile's email "has no use until a future account/backup phase, which needs its own contract change"
  (contract #33).
- **Erase Everything already behaves as local revocation:** every per-install identity is regenerated. Account deletion
  and device revocation are new concepts (OD-7).

## L. Analytics implications

- **The only analytics path today is the pilot report:** counts only, assembled on the phone and shared by the tester
  through the share sheet. It carries `pilotId`, the tester's name, device model and permission states. That is
  acceptable for a consented pilot. It is **not** a model for product analytics, because it is linkable to a person.
- **Class C must be designed separately (OD-8).** It needs a fixed schema of aggregate counters with no IDs that link to
  a person or install, a minimum aggregation threshold, and its own consent.
- `PilotLog` is an on-phone diagnostic file that never leaves except inside a pilot report. It already excludes
  exception messages (they can carry data), which is the right principle for future error reporting.

## M. Command Center implications

The future Command Center may only ever read **Class C** (and, for security events, content-free event types). For that
to hold, the Android side needs:
1. the inventory (G1), so it is known which data can never be C;
2. no telemetry interface that accepts arbitrary payloads. Error and health reporting stays as typed, content-free
   events, the same way `PilotLog` and `PilotReport.crashWhere` already work.

Nothing to build now.

## N–S. Domain impact

| Domain | Cloud-readiness impact | Contract constraints that stay |
|---|---|---|
| **Dio** | Notification content stays A permanently. Aggregates (ledger, source days) are C-candidates only after de-identification. Hashed sender keys (D7) are per-install | No cloud notification processing or storage (master contract lines 578–582) |
| **Fio** | Usage stays A; only de-identified aggregates could be C | Observational only: no scores, addiction, judgement or "reclaimed time" |
| **Lio** | Moments, labels and People are the strongest B-candidates. They need global IDs (OD-2) and deletion propagation (OD-4) | Moments canonical; no inferred companion, emotion or enjoyment; location ≠ activity |
| **Mio** | Not built (K1: after Phase 2). K2 already says money evidence is sealed with amounts hidden, which fits A by default | Factual, no judgement; K3 no location; K4 no notifications |
| **RIO** | **Conflict, see OD-1.** In code today: People, `life_moments` and the birthday card live in Lio's repository. The Rio tab is still present (removal is in Lio Gate 1) | v1.8 #29–31: Rio is a lens in Lio. No person data to Tio or evidence. No network |
| **Tio** | Derived; would be re-derived per device from synced sources, not synced as fact | Does not create another domain's facts; v1.8 #30: no person data |

## T. Shared Life Event Layer impact

The layer is the most sync-shaped part of the app: versioned records, a fingerprint, tombstones, an outbox, consent at
read time, coverage and explicit provenance. Recommended stance (OD-3):
- **The layer stays device-derived.** Each device derives its own evidence from synced **source** data and never
  receives another device's evidence.
- **Why:**
  - it keeps G-01 to G-11 unchanged;
  - it keeps the IDs pseudonymous;
  - it avoids syncing derived data that would then need its own deletion propagation;
  - "not a duplicate source store" holds by construction.
- **Still required for cross-device deletion:** when a synced source row is deleted on device X, device Y must delete its
  copy. Its own triggers then tombstone the evidence locally. That is the source-level deletion record of OD-4, not an
  evidence change.

DERIVED_FROM stays the only link type.

## U. Evidence and identity contract impact

**No amendment is required now.** If OD-3 is decided the other way (evidence shared across devices), these change:
- G-01 (salt per install → a per-account key);
- G-03 (subject from a global ID);
- G-04 (link input);
- the iOS reference pack.

That would be documented as an amendment before any code. Under the recommended stance, G-01 to G-11 stay as they are.

## V. Migration strategy (for when a cloud phase is approved)

1. Contract amendment first: backup/sync scope, data classes, consent wording, key model.
2. Room migration adding global IDs to the B-tables, backfilled on the device (safe: one device per data set).
3. Deletion records for B-tables, scoped by the OD-4 decision (for example, content-free, ID-only, expiring).
4. A remote implementation behind the repositories that sync, introducing interfaces only for those (not for all 20).
5. Evidence untouched (device-derived), unless OD-3 says otherwise.

Each step is additive. The current offline app keeps working at every step.

## W. Open Decisions

| ID | Decision | Why it is open |
|---|---|---|
| **OD-1** | **RIO ownership.** The brief makes RIO a canonical domain that owns relationship context and feeds Tio. Contract v1.8 #29–30 (locked 2026-10-06) says Rio is NOT a domain, is a lens inside Lio, Lio owns People and facets, and Tio and evidence receive no person data | Direct conflict between the brief and the locked contract. Nothing RIO-related should be prepared until the owner rules |
| OD-2 | Global identifier scheme for user content (form, when assigned, whether the evidence subject moves to it) | Needs the sync contract |
| OD-3 | Evidence: device-derived per device (recommended) vs synced | Decides whether G-01/G-03/G-04 ever change |
| OD-4 | Deletion propagation vs "no permanent history" (content-free, expiring deletion records?) | Product principle vs sync correctness |
| OD-5 | Key management for backup/sync (user-held vs account-held, end-to-end) | Keystore keys are non-exportable by design |
| OD-6 | Which tables are B (user-controlled cloud) | Product and consent decision; G1 lists them as candidates only |
| OD-7 | Account identity: sign-up, relation to the local profile, recovery, device revocation, account deletion vs Erase | No contract |
| OD-8 | Class C schema, de-identification thresholds and consent | No contract; the pilot report is not a model |
| OD-9 | Conflict policy (last writer wins, per field, or the user resolves) and clock trust | Not to be invented |
| OD-10 | Internal identifiers still say spio/srio/trio (routes, classes) | The brief says they are not canonical. User-facing names are already canonical and guarded by `CanonicalNamesTest`. Renaming internals is churn without user value; owner to decide |
| OD-11 | Contract amendment needed for any network at all (master contract #33 and line 588; the backup exclusion rule) | Every cloud step starts here |

## X. Risks

| Risk | Mitigation |
|---|---|
| Building sync seams now that the eventual contract contradicts | Only G1–G3; everything else waits for its decision |
| The RIO conflict leading to code that violates v1.8 | OD-1 blocks RIO preparation |
| Changing the evidence ID contracts and breaking iOS parity | U: no amendment; device-derived stance |
| Over-abstraction slowing Phase 2 | No repository interfaces without a second implementation |
| Analytics creeping in through "diagnostics" | G1 forbids personal tables from being C; typed content-free events only |
| An accidental network dependency (a transitive SDK) | G2 |

## Y. Recommended implementation plan

**READY FOR IMPLEMENTATION**, limited to the three changes below. They change no behaviour, add no dependency and need
no contract amendment. RIO-related preparation is **BLOCKED by OD-1**.

1. **G1 Data inventory** (`data/local/DataInventory.kt` plus a test): every entity, DataStore group and app file is
   classified, the classification matches the database's entity list, and no personal table is C.
2. **G2 Dependency guard** (extends `AccessTest`): no network library in `app/build.gradle.kts`, and INTERNET stays
   absent.
3. **G3 Storage leaks** (optional): the stats DAO moves into `NotificationRepository`, and the Mirror UI receives a
   domain type.

Full gate (unit tests, lint, both builds). No phone install is needed (no runtime change).

---

## Implementation of G1–G3 (2026-10-06, baseline 12aa1cc)

No runtime behaviour changed. No dependency, permission, network, account, sync or RIO change.
G-01 to G-11 are untouched.

- **G1** `data/local/DataInventory.kt`: 40 Room tables, 5 `riyo_settings` DataStore groups (68 keys), 2
  SharedPreferences files and 7 file locations. Each entry has an owner, a data class, sensitivity, retention and
  whether it is user-authored.
  - `mayLeaveDevice` is false for every entry. Nothing is C.
  - People and life moments are Lio per contract v1.8, with OD-1 noted.
  - `DataInventoryTest`:
    - the tables come from SQLite itself (`sqlite_master` of a fresh database), not from a hand-kept list;
    - the settings keys come from `SettingsRepository.Keys` by reflection;
    - every source line that writes to app storage must match an entry, and every entry must still match code.
  - A deliberate omission was shown to fail (a table and a key removed: both reported).
- **G2** `verifyNoNetworkLibraries<Variant>` in `app/build.gradle.kts` walks the variant's **resolved** runtime
  classpath (transitive included) and fails on OkHttp, Retrofit, Ktor, Firebase, Supabase, AWS, gRPC, Cronet, Volley
  or Apache HttpClient. It runs with every assemble, next to `verifyNoInternet<Variant>`.
  - A deliberate positive control (a transitive Room module added to the list) made it fail, then was reverted.
  - `AccessTest.noNetworkLibraries_andTheBuildGuardStaysInPlace` fails fast in the unit tests.
  - **Limits:** networking built into Android (`java.net`, `HttpURLConnection`) needs no library, and code bundled
    inside another library's jar without a declared dependency can't be seen. The merged-manifest INTERNET guard is
    the backstop for both.
- **G3** `NotificationRepository.observeStatsSince` replaces the ViewModel's direct `c.database.stats()` (same window,
  same rows). `MirrorRepository.View.statements` is now `List<MirrorStatementView>` (same fields, same order) instead
  of the Room entity.
  - `StorageBoundaryTest` keeps UI code free of every `*Entity` / `*Dao` type and allows `c.database` only for Erase
    Everything.
- **Existing test scoped, not weakened:** `HumanContextTest.staticScan_onlyLioCodeTouchesYourWordsAndLabels` (B1/B7)
  flagged `DataInventory.kt` because it names the `user_labels` / `moment_labels` tables as text. The inventory reads no
  table. It is now allowed to *name* those tables only; the `UserLabel` type and the title/words/label setters stay
  forbidden for it like everywhere else.
