# Contract v4 — Open Product Decisions

Items the contract requires but does not specify precisely enough to implement without inventing a value.
Engineering does not choose these. Each stays unimplemented until a product decision is recorded here.

## OD-1 — "Materially different amount or deadline" (Decision 4, category (e))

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

**Decision:** _not yet made._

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
