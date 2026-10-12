# Contract v4 — Open Product Decisions

Items the contract requires but does not specify precisely enough to implement without inventing a value.
Engineering does not choose these. Each stays unimplemented until a product decision is recorded here.

## OD-1 — "Materially different amount or deadline" (Decision 4, category (e)) — **DECIDED 2026-10-04**

_Status: closed. The decided rule is at the end of this section; the history below is kept as it was._

**Contract text:** "(e) Materially different amount or deadline on the same event" starts a new attention instance.
Banking example: "Same amount/counterparty/time repost updates in place."

**Ambiguity:** "materially" has no definition. Any concrete rule (exact inequality, a percentage, an absolute amount,
a number of hours) is a threshold, and the contract says thresholds change only with evidence, never by engineering
preference.

**What the build does today (0.32.0+):** category (e) is not applied. A change of amount or deadline on the same
event is judged by (a)–(d) only, so it updates in place unless it also enters a time-critical stage, fails or is
cancelled, rises in priority, or is a new ask. This can under-surface a genuinely changed bill amount or due date;
it never over-surfaces.

**Smallest decision needed (one answer per line):**

1. Amount: is *any* change in the parsed amount material, or only a change of at least ‹X %› or ‹₹Y›?
2. Deadline: is *any* change of the due date material, or only a change of at least ‹N hours› / a different calendar day?
3. Does an amount or deadline that newly appears (none before) count as a change?

Recommended minimal answer to unblock (for product to accept or reject, not adopted): (1) any change in the parsed
amount, (2) a different calendar day, (3) no. Engineering will implement exactly what is recorded here, with a
regression test per line.

**Decision (approved by the product owner, 2026-10-04):** no money, percentage or other materiality threshold. Rule (e)
is replaced by a due-date rule for unresolved dated obligations (bills, card payments, EMIs, auto-debits):

1. **Final 3 days.** On T-3, T-2 and T-1 the obligation is eligible for attention **once per calendar day**.
2. **Due date.** On T-0 it is eligible for **NOW** attention until it is resolved.
3. **Daily idempotency.** At most **one** attention opportunity per obligation per calendar day. Recomposition, app
   restart, listener reconnect, repeated notification updates, Home refreshes and repeated reconciliation never create
   another one for the same day.
4. **User control.** *Close / Complete / Paid* ends attention immediately and stops further deadline resurfacing; the
   item moves to its terminal state and History. *Snooze* suppresses the current attention only: it does not mark the
   obligation Handled, does not lower its importance, teaches nothing, and the obligation stays OPEN; when the snooze
   ends it can be eligible again under the deadline rule.
5. **Amount change** updates the existing event or card; by itself it never creates a new attention instance
   (₹1,200 → ₹1,201 updates, does not re-surface).
6. **Deadline change** (a different calendar due date) updates the existing event with the new deadline and
   recalculates its deadline window; the normal rule then applies (₹1,200 due Oct 10 → ₹1,450 due Oct 8).
7. **First appearance** of an amount or a deadline on an existing event updates it and does not by itself create a new
   attention instance; the deadline then controls attention through T-3…T-0.
8. **After the due date** the existing overdue handling applies (still OPEN until due date + 1 day, then EXPIRED; Coming
   up shows "Overdue" for at most 3 days). No endless daily resurfacing; OPEN, overdue and terminal stay distinct.
9. **Attention vs event.** Daily T-3…T-1 resurfacing is attention planning; it never creates duplicate events.
10. **Learning.** Deadline resurfacing is no learning evidence. Close means completion, not "less important". Snooze
    means timing, not low importance.

Days are the user's **local calendar days**, not elapsed 24-hour intervals.

**Implemented (0.34.0):** `domain/engine/Obligations.kt` (obligation key = type, app, counterparty; local-day window;
latest update speaks for the obligation; closed for its due date once completed). `AttentionPlanner.bucket`: T-0 and
overdue NOW, T-3…T-1 TODAY, earlier LATER; superseded or closed obligation rows are not planned. `ComingUp.of`: one
entry per obligation, honours active snoozes, carries the window. `HomeFlow`: T-0 and overdue in the NOW zone as
"needs you", T-3…T-1 in "Coming up", earlier in "Further ahead". `Instances.meaningful`: (e) never starts an instance.
Tests: `Od1ObligationTest` (A–P, Home placement, no row changes).

**Interpretations made in implementing (for review):**
- ~~*Same obligation* = same event type, same app and same counterparty.~~ Superseded the same day by **PD-4** below
  (one bill across apps, cross-verified).
- *Closed* applies to the due date it was closed for: a later update with the same due day stays closed; a new due date
  (the next cycle, or a moved deadline after payment) is a new occurrence and can surface.
- An update to an obligation whose earlier notification already ended by the lifecycle (for example a bill without a
  date, which stops asking after 48 h) starts a new instance by Decision 4 Rule 1, as before.
- Before T-3 the obligation is still visible as information ("Further ahead" on Home, LATER in the plan); OD-1 does not
  hide it.
- Appointments keep their previous placement; the rule covers payment obligations only.
- ~~Snooze is honoured on Home (plan and Coming up); the home-screen widget's "due today" count does not see snoozes.~~
  Superseded 2026-10-11 by the product owner (Master ledger OWNER-DUETODAY-PARITY): the home-screen widget's "due today"
  and Spaces' coming-up items honour snoozes and "Same bill?" answers exactly as Home's Coming up does (one shared path).

---

## Decided 2026-10-03 (approved by the product owner in chat: "approve 1 and approve 2 yes")

### PD-1 — Wording after the phone pauses Riyo (Decision 9)

**Evidence:** OnePlus 13R, Android 16, 4 of 4 freezes with notification access still granted (OxygenOS Smart 45 min,
Restrict 57 min, simulated Doze 40 min, plus session 6): every probe posted *and removed* during the freeze was stored
after the thaw (sessions 7, 14, 15). An access cut (`disallow_listener`) did lose removed items (sessions 6, 13).

**Decision:** a gap recorded while the listener stayed bound (reason `UNEXPLAINED`, "paused by the phone") says
"Your phone paused Riyo between ‹t1› and ‹t2›. Riyo caught up when it resumed." (notification title "Your phone paused
Riyo"; Home/glance fallback "Your phone paused Riyo for a while — Riyo caught up when it resumed."). Access cuts
(`DISCONNECTED`) and a killed or stopped process (`UNOBSERVED`) keep "Items cleared during this time may be missing."
The ladder (10 min notice, 30 min notification, once per loss) and the no-all-clear rule are unchanged.
**Implemented:** 0.33.0, `Visibility.noticeText/noticeTitle/recovered`; test `VisibilityTest.gapWording_followsWhyRiyoCouldNotSee`.
**Limit:** "caught up" rests on Android delivering queued callbacks on thaw, proven on one device and OEM only.

### PD-2 — Text Android hides from Riyo (Invariant 8)

**Evidence:** on Android 15+ an app without `RECEIVE_SENSITIVE_NOTIFICATIONS` receives notifications Android judges
sensitive with the title replaced by the app name and the text "Sensitive notification content hidden" (session 15;
about 100 such items stored on the user's phone in the retention window).

**Decision:** the item is stored as now; its details show "Android hid this notification's text from Riyo." instead of
the placeholder. No extra permission is requested.
**Engineering consequence (applied with it):** such an item is protected: never taken out of the shade by the tidy and
never held, because Riyo cannot tell what it is (`HoldProtection.isProtected` via `TextSignals.isHidden`).
**Implemented:** 0.33.0; test `GateTruthTest.hiddenText_saidPlainly_andNeverTidiedOrHeldOnAGuess`.
**Not changed (flagged):** its priority level is still computed from the placeholder (it showed as "Low"), and lists
other than the details screen still show Android's placeholder text.

### PD-3 — Reconcile the shade when setup completes (approved 2026-10-04, option A)

**Evidence:** emulator session 17: after Erase Everything, three messages posted while capture was locked stayed in the
shade, were never stored after setup, and Home said "Nothing needs you".

**Decision:** ERASE → EMPTY RIYO STATE → SETUP → RECONCILE CURRENT ACTIVE NOTIFICATIONS → NORMAL OPERATION. Only what
Android still shows when setup completes is reconciled, through the normal catch-up; nothing removed earlier is
reconstructed or invented. Home is derived from the resulting state and may not say "Nothing needs you" before that
first read. Erase semantics are unchanged.
**Implemented:** 0.33.1. `SettingsViewModel.completeOnboarding` sets `RiyoNotificationListener.beginSetupReconcile()`,
unlocks capture, then `runSetupReconcile()`; the listener's connect catch-up and this one share `reconcileShade()`
(relay recovery, `activeNotifications` through `handle`, tidy). `Visibility.state(reconciling = true)` is `UNKNOWN`
until it finishes. Tests: `SetupReconcileTest` (a–f plus the Home gate); all 7 fail without the setup call.

**Still deferred by product (2026-10-04):** OD-1 stays open. The storage decisions (salt-reset disclosure, failure
wording, retry policy, plaintext lifetime) are not decided; the owner will review them one by one.

### PD-4 — One bill, many apps (approved 2026-10-04)

**Owner's direction:** "a credit card bill alert from PhonePe, Paytm, the bank (IDFC) and Amazon Pay … cross-verify last
four digits, card name, amount, date; just give one alert; when in doubt ask the user to confirm, to learn."

**Rule (implemented in 0.35.0, `Obligations.match` / `Obligations.Index`):** alerts about dated payment obligations are
compared on what their own text says: card or account last 4 digits, issuer (IDFC, HDFC, SBI…), amount, due date.
- **SAME:** the same last digits; or the same issuer and the same due date (amounts may differ: total vs minimum due);
  or the same app's own updates (a biller or bank app; for apps that announce many people's bills, such as PhonePe,
  Paytm, Amazon, Google Pay or CRED, only when the date or the amount agrees).
- **DIFFERENT (never merged):** different last digits; different issuers; different bill types without matching digits.
  Merges are checked group-wide, so a chain of alerts can never join two cards.
- **UNSURE:** the same issuer on different dates; the same amount and date without names; an aggregator's two bills
  with different amounts and dates. They stay **apart** and Riyo asks once in the Centre, "Same bill?", showing the
  evidence ("Inferred from the two alerts' text: the same due date, the same amount. Riyo can't be sure, so it asks.").
  "Same bill" / "Different" is remembered for alerts with the same signatures (type, app, issuer, digits, title), stored
  only as a hash, sealed, expiring after 180 days untouched, and forgotten by Reset learning. It teaches nothing about
  importance.
- **What the user sees:** one entry per real bill on Home and in Coming up (the latest alert speaks for it) with "Also in
  PhonePe, Paytm…"; completing or snoozing it in any app applies to the whole obligation; OD-1 timing applies to it.
- The apps' own notifications stay in Android's shade (money alerts are protected from tidying by design).
**Tests:** `BillAcrossAppsTest` (10), `StoragePrivacyTest.billAnswers_storedHashedAndSealed_forgottenOnReset`.

---

## Storage decisions (engineering review §23), decided one at a time

### SD-1 — How long Riyo may stay stuck with unencrypted data (§23 item 1) — decided 2026-10-04: **B, 7 days**

- Riyo preserves the unencrypted database during the recovery window.
- Riyo retries encryption on startup.
- Riyo stays blocked from normal notification ingestion while unencrypted.
- After **7 consecutive days** unable to complete encryption, Riyo presents an explicit choice: (1) keep waiting / retry,
  or (2) Erase Everything and start fresh with encrypted storage.
- No automatic deletion happens because the 7 days pass; the clock never deletes or alters the data by itself.

**Engineering notes (for implementation, not yet done):** the 7-day clock starts at the first failed attempt and must
survive restarts, so it lives outside the database (`riyo_storage` prefs, content-free timestamp); it resets when
encryption succeeds. Implementation waits until the related storage decisions (SD-2 to SD-7) are decided, because they
share the failure screen and recovery path.

### SD-2 — When Riyo retries the encryption (§23 item 2) — decided 2026-10-04: **B**

- On startup, as today.
- Via an explicit **"Try again"** button on the migration-error screen.
- No automatic background retries.
- Before attempting, check available storage and report immediately if it is insufficient.
- The retry uses the same encryption-migration path (`DatabaseStorage.open`), not a separate recovery mechanism.

### SD-3 — Running on unencrypted data while stuck (§23 item 3) — decided 2026-10-04: **A, never**

- While migration is stuck Riyo never opens or operates on the unencrypted database.
- No new notifications are read, stored, relayed or processed.
- Existing Centre and history data stay inaccessible until encryption succeeds.
- Riyo stays on the migration/recovery screen; "Try again" is the only recovery action during the 7-day window.
- Riyo's operational data is only ever processed from encrypted storage.
- After 7 days the explicit choice from SD-1 appears; still no automatic deletion.
(This is today's behaviour; SD-3 confirms it as the rule.)

### SD-4 — Lifetime of the unencrypted backup copy `.previous` (§23 item 4) — decided 2026-10-04: **A**

- In a successful migration `.previous` exists only for the minimum time needed to verify and complete the atomic switch.
- Once the encrypted database is verified and authoritative, `.previous` is deleted immediately (today's `promote()`).
- If the migration or switch is interrupted, `.previous` stays available for recovery, governed by SD-1 to SD-3: 7-day
  window, startup + Try again, never operate on plaintext, no automatic deletion when the 7 days pass, explicit choice.
- No extra post-success retention; no automatic deletion of the only recovery copy while migration is unresolved.

### SD-5 — Recovery options on the error screen (§23 item 5) — decided 2026-10-04: **A**

- **Cause-specific guidance: yes**, from the actual migration error, never claiming a cause Riyo cannot establish:
  insufficient storage → "Free up approximately 200 MB, then tap Try again"; Keystore or system issue → "Restart your
  phone, then tap Try again"; unknown failure → a concise generic instruction.
- **No export** (it would reopen the unencrypted database and create a new plaintext copy).
- **No early erase**: during the 7-day window the only action is Try again; after it, the SD-1 choice.
- Full path: migration fails → encrypted DB unavailable → Riyo stops → guidance + Try again → retry on startup or tap →
  up to 7 days → explicit choice (keep waiting or erase and start fresh) → never a silent deletion.

### SD-6 — Automatic wipe and restart (§23 item 6) — decided 2026-10-04: **B, ask first**

If Riyo determines that the encryption key is permanently lost:
- Riyo stops normal operation and does **not** delete the encrypted database automatically.
- The user sees a clear explanation that the previous encrypted history cannot currently be opened, with **Start fresh**
  (explicit confirmation before deletion) and **Try again** (restart or retry, in case the condition was temporary or
  misdiagnosed).
- Until the user chooses, Riyo reads and stores no new notifications.
- Any unencrypted recovery copy stays governed by SD-1 to SD-5 and is never silently destroyed.

**Invariant (storage recovery):** Riyo never automatically destroys user data as a consequence of an encryption or key
failure. Migration failure → preserve → retry → explicit choice. Permanent key loss → preserve what exists → explicit
choice → only then a destructive reset.
**Changes today's behaviour:** `DatabaseStorage.keyLost()` currently deletes encrypted-only data and starts clean
automatically; that becomes a stop-and-ask state.

### SD-7 — Error-screen wording (§23 item 9) — decided 2026-10-04: **approved as written**

| State | Title | Body | Actions |
|---|---|---|---|
| Couldn't encrypt (failed / pending) | Riyo couldn't finish encrypting your data | Your notification history is safe and unchanged on this phone, but it isn't encrypted yet, so Riyo won't open it. Riyo isn't reading new notifications until encryption finishes. + cause line: "Free up about N MB, then tap Try again." / "Restart your phone, then tap Try again." / unknown: "Tap Try again. If it keeps failing, restarting your phone can help." | Try again |
| Same, after 7 days | Riyo still can't encrypt your data | The above, plus "It's been 7 days. You can keep trying, or erase Riyo's data and start fresh with encrypted storage." | Keep trying · Erase and start fresh (confirm: "Erase Riyo's data? Your notification history on this phone will be deleted and Riyo starts fresh with encrypted storage. This can't be undone.") |
| Interrupted | Riyo was interrupted while encrypting your data | Every copy of your data was kept. Riyo will finish or undo the change safely before it opens anything. Riyo isn't reading new notifications until then. | Try again |
| Key temporarily unavailable | Riyo can't open its encrypted storage right now | Nothing was deleted. Android didn't give Riyo access to its encryption key; this is often temporary. Riyo isn't reading new notifications until it can open its storage. Unlock or restart your phone, then tap Try again. | Try again |
| Key permanently lost | Riyo can't open your previous history | Riyo's encryption key is no longer available on this phone, so your previous Riyo history can't be opened. Nothing has been deleted. Riyo isn't reading new notifications until you choose. If you haven't yet, restart your phone and tap Try again; this can sometimes be temporary. | Try again · Start fresh (confirm: "Start fresh? Riyo deletes its previous history, which can't be opened, and starts again with new encrypted storage. This can't be undone.") |
| Not enough space | Riyo needs more free space to encrypt your data | Your data is safe and unchanged. Riyo isn't reading new notifications until encryption finishes. Free up about N MB, then tap Try again. | Try again |

- "About N MB" is computed from the actual migration requirement; a cause line appears only when Riyo has evidence for it.
- No wording implies data loss unless Riyo knows it occurred. Riyo distinguishes *intact but inaccessible*, *deleted*,
  and *cannot currently establish*.
- F6 ("Nothing needs you yet.", already gated in code): **kept as is**. OEM background-activity guidance: **deferred
  until after Phase 1**.

**Storage decisions SD-1 to SD-7 are frozen (2026-10-04).** §23 items 7 (corrupt source), 8 (salt-loss disclosure) and
10 (validation artefacts on the PC) were not part of this review and remain open (not exit-blocking per §24).

### SD-1 to SD-7 — implementation (0.36.0)

- **SD-1:** `DatabaseStorage.stuckSince` (`migration_stuck_since` in `riyo_storage` prefs, content-free) starts at the
  first failure that leaves unencrypted data (`CONVERSION_PENDING`, `CONVERSION_FAILED`, `CONVERSION_INTERRUPTED`,
  `INSUFFICIENT_STORAGE`; also the salt-unavailable path via `noteStuck()`), survives restarts and clears on success.
  After `RECOVERY_WINDOW_MS` (7 days) the screen offers Keep trying / Erase and start fresh (confirmed). The clock changes
  no data.
- **SD-2:** Try again (and Keep trying) restarts Riyo through the one startup path (`DatabaseStorage.open`); the free-space
  check runs first. No background retries exist.
- **SD-3:** unchanged rule: a failed open runs Riyo on an empty in-memory database behind the error screen; the
  unencrypted file is never opened.
- **SD-4:** unchanged: `promote()` deletes `.previous` right after the in-place verification; an interrupted state keeps
  it and is a stuck state under SD-1.
- **SD-5:** the cause line follows the failure kind: `INSUFFICIENT_STORAGE` → "about N MB" from `shortfallBytes`
  (needed − free, rounded up; no number when unknown); `CONVERSION_PENDING` (Android's key store unavailable) → restart;
  `CONVERSION_FAILED` (cause not established) → generic. No export, no early erase.
- **SD-6:** new `StorageFailure.KEY_LOST`. A truncated, undecryptable or missing key with **encrypted-only** data now stops
  and asks; nothing is deleted (the key file is kept too). `keyLost()` keeps restoring an unencrypted original when one
  exists (the encrypted copy it drops holds nothing that original lacks) and can no longer delete data-holding files.
  `discardAndStartFresh()` is the only deletion, called only after the user confirms.
- **SD-7:** `storageScreen()` in `MainActivity.kt` holds the approved texts and actions; destructive actions go through a
  confirmation dialog.
- **Tests:** `StorageScreenTest` (5), `StorageStatesTest` (truncated and missing key now KEY_LOST with nothing deleted;
  `sd6_startFresh_*`, `sd1_stuckClock_*`, `sd1_encryptedOnlyProblems_*`), `EncryptedStorageTest.keyLost_stopsAndAsks_*`,
  emulator gate A4/A5 updated to the SD-6 rule.

### PD-1 amendment (2026-10-04, Invariant 8 audit #8, approved with "fix all")

The phone-paused wording is softened from "Riyo caught up when it resumed." to **"Riyo caught up with what Android kept
for it."** (notice, trust notification and Home fallback), so it claims only what Riyo can stand behind.

### Phase 1 closure decisions (2026-10-04)

- OD-1 real-bill observation (card payment due Wed 2026-10-07) and PD-4 normal-use validation **move to Phase 2
  validation** (tester: "we can add this to phase 2 the OD 1 and PD 4"). The OD-1 behaviour itself is implemented and
  unit-tested; nothing about it is waived, only when it is observed.
- F5 (newer OTP supersedes older): **N/A on Android 15+**: Android hides OTP words from Riyo.
- Real battery-only Doze and relay death between post and confirm on the device: optional hardening, not exit-blocking.
- Business, brand, service and automated accounts are not people; entity boundary `EntityKind` (see `PEOPLE_COUNTS.md`).
- Home and Spio people counts stay different by design; Spio says "in open chats · last 24 h".
- "Hide names on Home" lives in Data & privacy. About shows the real build. "Later" button wrap: cosmetic.

### Phase 2A owner answers (2026-10-04)

Phase 2A plan accepted (`PHASE2A_PLAN.md` §11). Phase 2 evidence derived from a Phase 1 source never outlives that
source's Contract V4 retention; user-created/confirmed Lio Moments stay until deleted; derived statements never outlive
their evidence; no permanent behavioural aggregate without a new owner decision. No location in Phase 2A (Phase 1
location unchanged). LifeMoment = confirmed/user-created Lio Moments only. No identity/accounts. Trio and Tio separate.
Production work waits for the complete Freeze v1.0.

## Decision 1-A: Pull mode (owner amendment, 2026-10-05)

Approved amendment to Decision 1 (Relay). Full text and the related owner decisions PM-1 to PM-9 are in
`docs/PULL_MODE_DECISIONS.md`. In short: an opt-in Pull mode relays every app except exclusions. Non-ALERT items,
including kept-quiet ones, are presented only as counts in one silent dashboard notification (app icons, names and
counts; tapping it opens Riyo). The dashboard is posted and confirmed before originals are cleared. ALERT, safety and
protected items are unchanged.

## Decision 1-B: Your priority list always alerts (owner amendment, APPROVED 2026-10-05)

Amends Decision 1 (Relay), which says a priority tick alone never alerts (ALERT only for what Riyo surfaces as NOW, or
at the safety floor). Owner: "if the user sets priority list then irrespective you have push them on priority".
Owner answers: alert even in Sleep mode; casual messages from a priority group or app alert too.

1. Riyo's own judgement is unchanged: what it surfaces as NOW, or at the safety floor, alerts as before.
2. Anything from a priority person, chat or app (the user's Prioritize rules; the most specific matching rule wins, so a
   muted sender inside a priority app does not count) **always alerts**: whatever its rank, in any mode including
   Sleep, past the hourly alert budget and however late it reached Riyo.
3. Still one alert per chat: a further message within 5 minutes updates that alert silently.
4. Calls, codes, money, security, alarms, pinned items and Pull mode exceptions stay on the phone, unchanged.

Details: `docs/PULL_MODE_DECISIONS.md` PM-10.

## Contract v1.6: canonical names Dio · Fio · Lio · Mio · Rio · Tio (owner, 2026-10-06)

Owner's canonical product vision. Rulings: the Trio tab becomes **Tio** (living tree + Life Mirror; leaf labels reworded
to plain observations); **Mio** and **Rio** (Relationship Centre, new) appear in the bottom bar, locked, "under
construction", with no data; Srio becomes **Fio**, features kept and worded as observations; bar order **Dio · Fio · Lio
· Home · Mio · Rio · Tio**. Supersedes v1.5 #16–18 and the Phase 2A "Trio and Tio separate" answer. Full text:
`RIYO_MASTER_CONTRACT.md` amendment v1.6; audit: `CANONICAL_NAMES_AUDIT.md`.

## Contract v1.7: Rio principle and real-life engagement (owner, 2026-10-06)

"Rio should make time spent in Riyo meaningful, and help turn that meaning into real-life connection." "The user needs
Riyo less" is no longer a goal or metric (marked superseded in the master contract §3, §55, §76/77 and older plans).
Meaningful engagement and real-life action are the outcomes; manipulation, streaks, guilt and pressure stay forbidden;
default for anything surfaced is no interruption. Rio remains locked in the app. Full text: `RIO_CONTRACT.md`.

## Owner decisions 2026-10-06: Q8, PD-4, Mio K1–K4

- **Q8 (2C-1 validation):** 8 testers × 2 weeks; §3 thresholds fixed; consent as proposed; synthetic control week
  (debug renderer needs separate build approval); owner moderates. Owner's 12 Oct Mirror is the pilot.
  (`Q8_VALIDATION_PROPOSAL.md`, `Q8_MODERATOR_KIT.md`)
- **PD-4:** owner-observed check of multi-app bills (digits masked), criteria §4 accepted. (`PD4_VALIDATION_2026-10-05.md`)
- **Mio:** K1 after Phase 2; K2 sealed, separately consented money evidence, amounts hidden by default; K3 no location;
  K4 no Mio notifications by default. (`MIO_SPEC_DRAFT.md`)

## Contract v1.8: Rio is a lens inside Lio (owner, 2026-10-06)

The locked "Phase 2 Extension: Lio / Relationship Intelligence" supersedes v1.6 #20–22 for Rio: Rio is **not** a domain
or a tab; it is the relationship lens inside Lio (People, Seasons, Boundaries, Intentions, flowers…). Bar: Dio · Fio ·
Lio · Home · Mio · Tio. Rulings C1–C8 and the build gates: `LIO_RELATIONSHIP_READINESS.md`.

## Contract v1.9: your profile (owner, 2026-10-06)

Registration requires name, full date of birth and email, stored only on the phone (encrypted, covered by Erase, never
sent; no account or verification). Birthday reminders the night before and on the day. Spec: `PROFILE_SPEC.md` (Gate P).

## Riyo birthday cards (owner, 2026-10-06)

Riyo-exclusive birthday cards: an image with an obfuscated Riyo code (name + day + month), shared via the share sheet,
readable only by Riyo, invitation for non-users; no server, internet, account or new permission. Gate C after Gate P.
A server may come in a future phase with its own contract. Spec: `PROFILE_SPEC.md` §8.

## DIO V1 decisions (owner, 2026-10-08; authorization "DIO V1 — IMPLEMENTATION AUTHORIZATION")

Baseline `main` = `6d3eb51` (0.51.1, build 87, DB v28). Architecture: `docs/ATTENTION_POLICY.md`,
`docs/DIO_COMMUNICATION_THREAD.md`. No new permission, table, migration, content store or attention engine.

### DD-1 — E2 thread persistence (Decision 4, new category (f))

**N = 3** distinct messages, **W = 15-minute** sliding window by `postedAt`, direct chat, same conversation, KNOWN HUMAN
sender (DD-3), no observed disposition (V4 Decision 2 set: tapped, swiped, cleared in bulk, cleared by the app, seen in
the app, Riyo's relay swiped; plus Handled / Not important). A disposition resets the count. Duplicates and re-posts of
one message never count twice. Excluded: unknown senders, business, app and system senders, groups. Becoming
PERSISTENT is a **meaningful transition, category (f) "thread persistence"**, never (d). N and W are contract values and
are not derived from the 5-minute relay gap, the 15-minute stale rule, the 6-hour dedupe, the 48-hour expiry or the
per-app burst window; those have different semantics.

### DD-1a — Persistence routes and what persistence may do (AD-7 / AD-7a, owner, 2026-10-09)

Persistence is a property of the Communication Instance, not a message count. There are two routes to PERSISTENT:

- **(a) Ask route:** 2 unresolved ask-family signals (QUESTION, REQUEST, REACH_OUT, FOLLOW_UP, CALL) within W, or
  1 ask + 1 missed call within W.
- **(b) Plain-message route:** DD-1 unchanged (N = 3 distinct messages, W = 15 minutes, direct chat, KNOWN human,
  no disposition).

**Clarification of DD-1 (AD-7a):** route (b) yields the PERSISTENT *state* only. Attention from volume alone is COUNT.
NOW from persistence requires an ask in the sequence or an applicable explicit policy (MC #48; policy-model contract).

Unchanged:
- Becoming PERSISTENT remains Decision 4 category (f), **never (d)**.
- Persistence resets on observable engagement (V4 Decision 2 dispositions).
- Unknown, business, app, system and group senders are never persistent.
- Duplicates are never counted twice.
- All values are owner parameters.

### DD-2 — E1 reach-out ask and E4 group mention (Decision 4 (d) interpretation)

- **E1:** a reach-out ask (`ReachOutLexicon` v1, a strict subset of `AskDetector`) is a distinct ask:
  `isReachOut(next) && !isReachOut(prev)` starts a new instance; repeated or reworded reach-outs in the same instance
  stay IN_PLACE and never alert again. No E1 time window; the existing instance and relay protections apply.
- **E4:** a mention ("mentioned you", "@you", or `@` + whole-word full profile name, at least 3 characters, never
  another person's name, no fuzzy matching) from a KNOWN participant is a distinct ask addressed to the user.
- Both make the item **NOW-eligible** from KNOWN senders without changing its level, remain governed by `ModePolicy`
  (no Focus or Sleep bypass), produce at most one alert per attention instance, add no learning weight and create no
  second engine. "jaldi" is urgency, not a reach-out ask.
- Lexicon v1 additions: are you there, where are you, pick up, call back, kahan ho, phone utha. `DUE` additions:
  renewal, renew by, expires on.

### DD-3 — KNOWN sender and the narrow unknown-sender ceiling (U-a)

**KNOWN** = the sender is a saved contact while "Recognise saved contacts" is on, **or** the sender or conversation is
covered by an explicit user rule. Prior history never makes a sender KNOWN. With recognition off and no rule, KNOWN is
undefined and E1, E2 and E4 never create REACH. For a group mention, KNOWN is established from the mentioning member
(contact match) or the group or member (rule). No new stored field: computed from the stored `KNOWN_CONTACT` reason
code and the rules table at decision time.

**U-a:** for a human sender who is not KNOWN, URGENT_WORDING, REACH_OUT_ASK, MENTIONED_YOU and THREAD_PERSISTENT never
by themselves create ALERT eligibility. The safety floor and explicit priority rules remain authoritative and are
decided first. Unknown senders are not globally barred from alerting.

### DD-4 — Safety floor (OD-F3 answer)

The floor is the existing one: `HoldProtection` (codes, money, security, alarms, reminders, calendar, pinned, hidden
content), calls (R1c), and protected-content handling (PD-2). It is kept narrow; nothing is added because it sounds
urgent. Any change to the list is a separate owner decision.

### Also recorded

- Attention Policy = PriorityEngine + ModePolicy + RelayPolicy + AttentionPlanner, documentation only; no façade.
- E3 missed calls: notification evidence only; a missed-call notification whose title is the person joins that
  person's thread in the same app. No call-log, SMS or DND access.
- "Not a person" (`RuleAction.NOT_A_PERSON`, sender scope): the user's correction that a chat is a business or
  service, not someone waiting on them.
- `com.android.shell` is no longer a production contextual package (test seam only).
- Unknown-sender security wording: deferred, unchanged.
- Relay §2 "@mentioned → ALERT" prose corrected to the DD-2 path (`RIYO_RELAY_ALGORITHM.md`).
