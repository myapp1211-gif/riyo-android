# M1: cloud-ready semantics (Android), 2026-10-07

"Cloud-ready semantics, not cloud plumbing." Everything here is additive and local.

There is no backend, network, INTERNET permission, account, sync, backup, analytics, AI, cloud SDK or credential, and none
was added. User-visible behaviour and privacy wording are unchanged. No RIO capability was added.

- **Baseline:** **cfe4e92**, the clean pre-Gate-1 main (0.44.0, DB v21): 1,138 unit tests, 0 failures, 21 opt-in
  skipped; lint 0 errors and 41 warnings; both builds green.
- **Gate 1 is not on main.** It is preserved on branch `lio-gate1-v1.8` (ebdc61f) for selective reuse after the RIO
  Domain Contract. An earlier M1 attempt built on Gate 1 is on `m1-wip-on-gate1` (not for merging).
- **M1:** 0.44.1, DB v22.
- **Authority:**
  - the owner's M1 brief;
  - the RIO ADR of 2026-10-07;
  - the M1 audit approval of 2026-10-07 (Q1–Q5 and the Data Copy Register).

## Owner decisions applied

| # | Decision |
|---|---|
| Q1 | Random global UUIDs for Moments, Place/Activity labels, People, dates, goals, experiments, rules and reminders. Evidence IDs, link IDs, fingerprints, evidence subjects and G-01/G-03/G-04 are unchanged; the UUID is a future portable entity identity, not a replacement for evidence identity |
| Q2 | Empty purpose-consent table with purpose, data class, scope, granted time, notice version and revoked time. Five purposes. Nothing granted by default, nothing migrated, no purpose implies another, no UI |
| Q3 | A Moment with user-authored Place/Activity labels is **T3**. Raw location, trails, proximity or observed location are T4. Fields that are not user-authored are flagged (§2) |
| Q4 | Master-contract amendment **drafted, not applied**: docs/MASTER_CONTRACT_AMENDMENT_RIO_DRAFT.md |
| Q5 | Screen-capture / Recents protection deferred: recorded in the Data Copy Register as a separate privacy/security decision |

## 1. Stable global identifiers (migration v21 → v22)

| Table | Record | Before | After |
|---|---|---|---|
| `lio_memories` | Moments | integer, auto-numbered per phone | + `uid` UUID v4, unique |
| `user_labels` | Place/Activity labels | integer | + `uid` |
| `people` | People | integer | + `uid` |
| `life_moments` | Dates | integer | + `uid` |
| `behaviour_goals` | Goals | integer | + `uid` |
| `behaviour_experiments` | Experiments | integer | + `uid` |
| `rules` | Rules | integer | + `uid` |
| `reminders` | Reminders | integer | + `uid` |

- **How the ID is given:**
  - Existing rows are filled by the migration with SQLite `randomblob`, as lower-case UUID v4.
  - New rows get one at creation (`UUID.randomUUID()`, the entity default).
  - `IdentityTriggers`, installed on every open, fill any blank ID and keep an ID from ever changing, so a full-row
    update from code that doesn't know the ID can't blank or replace it.
- **Properties:** random, globally unique (unique index), content-independent, not derived from user content, not tied
  to any device secret, portable.
- **Unchanged:** integer IDs, foreign keys, evidence subjects (`lio_memory:<id>`), evidence and link IDs, fingerprints,
  provenance.
- **Proof:** `M1CloudReadyTest` pins golden values for the evidence and link ID algorithms, and the files under
  `evidence/` are unmodified except for the new `PurposeConsent.kt`.
- **Portable already:** custom Spaces (`custom:` + UUID); Mirror notes and switches (natural keys: week, template).
- **Not migrated, by design:** evidence and link IDs (deterministic per install; kept device-derived, OD-3), the
  per-install salt, and the keys.

**iOS contract impact:** if iOS adopts sync, the same eight record types need a random UUID v4 created alongside their
local ID. The evidence contract is unchanged on both platforms.

## 2. Data classification

`DataInventory` now gives every entry:
- **an owner:** Dio, Fio, Lio, Mio, RIO, Tio or Core. RIO owns nothing yet; nothing moves before the RIO Domain
  Contract.
- **a tier:** T0–T4.
- **a location:** **LOCAL_ONLY** for every entry, enforced by a test.
- **a sync-candidacy flag:** DEVICE_ONLY or CANDIDATE. A candidate is not a permission.

**T4 is used only for** relationship data (people, dates), health (steps), raw location (the saved life place),
third-party data (notification text and sender identifiers: notifications, source days, rules, learned sender
behaviour, corrections, relay state, Riyo's own notification copies, the Recents thumbnail), and keys.

**Flagged for review, not decided here:**

| Entry | Why |
|---|---|
| `lio_memories` (T3 provisional) | `placeKey` / `placeLabel` can hold a **merchant name taken from a payment notification**: not user-authored and not raw location (money-derived) |
| `lio_candidates` (T4 provisional) | Built from payment-notification merchants and calendar events (third-party, money-derived) |
| `user_profile` (T3 provisional) | Identity (name, full date of birth, email) is not in the approved T4 list |
| install identifiers (T1 provisional) | Pseudonymous per-install IDs; the pilot ID appears in shared pilot reports |

## 3. Consent foundation

- **Table:** `purpose_consents`: id, purpose, dataClass, scope, grantedAt, noticeVersion, revokedAt. Empty.
- **Rules (`PurposeConsent`):**
  - five purposes: SYNC, BACKUP, ANALYTICS, AI_PROCESSING, SUPPORT_DIAGNOSTICS;
  - `ACTIVE` is empty and `allows()` is false for everything;
  - only an exact, unrevoked record for the same purpose, data class and scope could ever count, so one purpose never
    implies another.
- **Existing collection scopes** (`consent_registry`) are untouched, and none is migrated into a purpose (tested).
- **Not built:** no UI, no writer.

## 4. Data Copy Register (inventory only, no remediation)

Every place personal data can exist because of Riyo is an entry in `DataInventory`, kept complete by
`DataInventoryTest` against the code.

- **Primary stores:** every table (including `purpose_consents`), the DataStore groups and the SharedPreferences files.
- **Database files:** the database with its WAL, SHM and journal files, and the conversion copies (`.convert`,
  `.previous`, `.source`).
- **Keys:** the database key and the IdHash salt, both Keystore-sealed.
- **Diagnostics:** the pilot health log and usage file.
- **User-shared files:** the pilot report and the birthday card (shared by the user through the share sheet; Riyo sends
  nothing).
- **Memory:**
  - the active-notification cache;
  - the app identity and loudness caches;
  - the relay state.
  All are cleared by Erase.
- **Held by Android:**
  - Riyo's own notifications and the dashboard: they can show message text; the lock screen gets a private version;
    Erase cancels them;
  - the home-screen widget text;
  - the **Recents thumbnail**: no screen-capture protection is set. This is deferred as a separate privacy/security
    decision;
  - **Android system logs** (logcat): storage and background-task warnings with exception types, no notification
    content, readable only over adb.
- **Not present:** search indexes, embeddings, replicas, cloud backups (Android backup and device transfer are excluded),
  crash-report services, analytics, push providers, support systems, third-party processors.
- **Queues:** the evidence outbox is a local work queue only.

## 5. Deletion audit and where future markers would attach

| Path | Today (unchanged) | Future sync would need |
|---|---|---|
| Forget one Moment / date / label | Row deleted; evidence for user content removed at once, no marker | A content-free, expiring deletion record keyed by the row's `uid` |
| Forget all (Lio, learned habits) | Rows deleted; hashed keys cleared | One record per affected `uid`, or a scope-level record |
| Delete a person (main) | Person and their dates deleted together (Life 4A, with undo) | A record keyed by `people.uid`, written by Core deletion orchestration (see the amendment draft) |
| Erase Everything | Every table, settings, files, alarms and notifications; verified | Account-level erase plus device revocation (OD-7) |
| Evidence invalidation | Tombstone, link invalidation, user content removed | Unchanged: evidence stays device-derived |
| Consent revocation | Collection scopes: unreadable from that moment | `purpose_consents.revokedAt` |

No deletion behaviour changed and no markers were added. Their form (content-free, bounded, expiring, "no permanent
history") is a contract decision.

## 6. Safety

- No Phase 2 contract changed.
- No evidence ID, link ID or fingerprint change. No provenance change; no DERIVED value.
- No privacy wording changed.
- No RIO capability. No Bio/Eio/Sio/Kio/Vio.
- No cloud abstractions.
- No INTERNET permission and no network library; both build guards pass.
- The nighttime `MomentCaptureUiTest` failure is pre-existing (it reproduces on cfe4e92 at night) and is documented, not
  changed, here.
- `EvidenceRepositoryTest.aNotificationWithTextNameAndAmount_yieldsEvidenceWithNoneOfThem` is a pre-existing,
  clock-dependent failure. It checks that the amount `4500` never reaches the evidence tables, but it also scans
  timestamps derived from `System.currentTimeMillis()`. On 2026-10-07 around 04:30 UTC, one evidence row carried
  `1791945000000` (2026-10-14 02:30 UTC), which contains `4500`. It fails the same way on a clean cfe4e92 checkout,
  and no amount leaked. The test is unchanged here: making it ignore digits inside timestamps (or pinning the clock)
  is a separate fix that needs owner approval.

## 7. Next gate

The **RIO Domain Contract**, plus sign-off of docs/MASTER_CONTRACT_AMENDMENT_RIO_DRAFT.md. Separately, owner review of
the four flagged tiers, and the deferred screen-capture decision.
