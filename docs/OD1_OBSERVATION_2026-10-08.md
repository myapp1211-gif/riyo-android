# OD-1 real-device observation (2026-10-08)

OD-1 (dated payment obligations, decided 2026-10-04, implemented 0.34.0) moved to Phase 2 validation. This is the
read-only capture P0-1 of the Friends Beta queue. No row was opened for this capture, nothing was tapped except
navigation (Home tab, Riyo Centre → Settings → Diagnostics, the display-only "+ N more" expander), and no setting, data,
code or build was changed. All financial digits are masked.

**Device:** OnePlus CPH2691 (`a5bce632`), Android build of Riyo **0.51.0 / 86** (commit `0fc9483`, = `main`).
**Status: HOLD** (consistent so far; the remaining dated checks are not due yet).

## 1. Home (accessibility tree, 2026-10-08 00:54:07 IST)

| Section | Observed |
|---|---|
| NOW | "Now, 2, Needs you now"; one bill: **"PhonePe, Card payment due, Important"** |
| NEXT ("Coming up") | "Next, 53, Coming up"; bill-type rows: "Amazon, Auto-debit, Sat" and "Messages, Auto-debit, Sat" (at 00:27 the same list showed the Messages row **twice**: rows at y 1228–1374 and 1394–1540) |
| LATER | "Later, 4, Further ahead" |
| "Card payment due" occurrences across NOW + NEXT | **1** |
| The word "Overdue" anywhere on Home | **0** |

## 2. Diagnostics → Events by type (2026-10-08 00:56:00 IST)

Counts of classified notification events in Riyo's retained window (not obligations, not unique bills):

| Bill type | Count |
|---|---|
| Scheduled auto-debit | 6 |
| Bill due | 5 |
| Card payment due | 4 |
| EMI due | 0 (not listed) |
| **Total bill-type events** | **15** |

(5 Oct baseline, same method: Bill due 6, Card payment due 4, Scheduled auto-debit 3; 13 total.)

## 3. The "Card payment due" item over time

| Time (IST) | Day relative to the expected due date (Wed 7 Oct) | Where | Count |
|---|---|---|---|
| 7 Oct 15:55, 17:02, 17:12, 18:03, 18:12 | T-0 | NOW, "Important" | 1 each time |
| 8 Oct 00:05, 00:20, 00:27, 00:54 | T+1 | NOW, "Important" | 1 each time |

## 4. What this supports, and what it does not

Supports (consistent with the OD-1 rule): one card-bill entry in NOW on T-0 and on T+1 (OPEN until due date + 1 day is
allowed), never duplicated, no second attention instance.

Not established:
- that this card item's due date is 7 Oct (the row was not opened: opening marks it seen and needs the owner present);
- the T-3…T-1 "once per day" window for this bill (no observation on 4–6 Oct; cannot be reconstructed);
- expiry after T+1 and no daily resurfacing (check on 9 Oct);
- the "Overdue" display in Coming up ending within 3 days (check on 11 Oct).

Separate PD-4 finding on the same screen (diagnosed separately; see `PD4_AUTOPAY_ADDENDUM_2026-10-08.md`): one
AutoPay due Sat 10 Oct appears as three NEXT rows.

## 5. Remaining scheduled OD-1 checks (read-only)

1. **9 Oct:** the card bill has left NOW and does not resurface; the Amazon AutoPay (due 10 Oct) is at T-1.
2. **10 Oct:** that AutoPay is in NOW on its due day.
3. **11 Oct:** the card bill's overdue display has ended.

## 6. Interim read on 8 Oct (T+1), 16:27–16:34 IST, build 0.51.1 / 87

The phone now runs **0.51.1 / 87** (`6d3eb51`), installed 8 Oct 09:02. This is an extra data point for T+1. It does not
replace the scheduled checks in §5.

**Method:** read-only, with one session driving the phone (no other adb input). The only taps were navigation: Home
tab, Riyo Centre, Settings, Diagnostics. Each tap was made only after two identical screen reads, and each was logged.
No row was opened, no alert button or suggestion was touched, and nothing was changed.

At 16:27:05 the screen was briefly in landscape. The Home-tab tap used that read's landscape position, and the script
stopped on the unexpected screen that followed. The run was restarted in portrait at 16:28:07.

Context: PD-4 device validation on the same phone earlier that day included accidental input, recorded in
`PD4_AUTOPAY_ADDENDUM_2026-10-08.md` §6. As far as observed, none of it touched this card item.

| Item (Home, 16:28:30) | Observed |
|---|---|
| Header | "2 things need you · Now 3, next 51, later 4" |
| NOW | **"PhonePe, Card payment due, Important"** and "WhatsApp Business, Bill due, Critical" (the third NOW item was not in view) |
| "Card payment due" rows across NOW + NEXT | **1** |
| The word "Overdue" anywhere on Home | **0** |

**Diagnostics → Events by type (16:31–16:34):**

| Type | 8 Oct 00:56 | 8 Oct 16:3x |
|---|---|---|
| Scheduled auto-debit | 6 | **8** |
| Bill due | 5 | **4** |
| Card payment due | 4 | **4** |
| EMI due | 0 | 0 |

**Reading:** on T+1 the card bill is in NOW **once**: not duplicated, and no "Overdue" shown. This is consistent with
OD-1, which allows a bill to stay OPEN until the due date + 1 day.

Not established:
- the card item's due date (its row still has not been opened);
- the reason for the NOW / NEXT count changes during the day;
- the reason for the "Bill due" count falling from 5 to 4 (probably an event ageing out of the 7-day window, not
  verified).

Status stays **HOLD**. The decisive next read is still **9 Oct** (§5.1).

## 7. Dated check, 9 Oct (T+2 for the card bill), read-only, build 0.51.1 / 87 = `dio-v1` `640f5ca`

**Driver:** DIO Phase session under the single-driver slot. **Method:** foreground-package check before every tap; Riyo
brought to front by launch intent; Home read by accessibility dumps; the only taps were in-app navigation (Back from the
Rules screen, where the previous session had left Riyo, through the Centre to Home), the Home tab, and the display-only
expanders "+ 45 more" (NEXT) and "+ 1 more" (NOW). No row opened, no suggestion answered, no PD-4 state touched, no
setting changed. The phone's notification shade came down in front of Riyo several times (01:23, 01:25, 10:13); each
time the sequence stopped and was resumed later. Digits masked (none shown on Home).

**Note on the build:** the phone has run the DIO V1 build (`640f5ca`, labelled 0.51.1 / 87) since 8 Oct 16:22, not the
PD-4 build `6d3eb51`. OD-1, PD-4 and `Obligations.kt` are unchanged on that branch.

| Time (IST) | Fact | Observed |
|---|---|---|
| 01:21:40 | Header | "3 things need you · Now 4, next 48, later 2" |
| 01:21–01:24 | NOW, visible cards | "WhatsApp Business, Bill due, Critical"; "WhatsApp Business, Dad, 3 new messages, Important"; "YOU · 8 waiting on you"; "WhatsApp Business, Bill, Overdue"; "+ 1 more" (not expanded at that time: the shade interrupted) |
| 01:22–01:24 | NEXT ("Coming up"), expanded (45 more rows scanned) | **"Messages, Auto-debit, Tomorrow"** and **"Amazon, Auto-debit, Also in Messages · you said it's the same bill, Tomorrow"**; no "Card payment" row anywhere in NEXT |
| 10:12:50 | Header | "1 thing needs you · Now 4, next 46, later 2" |
| 10:13:05 | NOW, "+ 1 more" expanded | "WhatsApp Business, Dad, 3 new messages, Important"; "YOU · 8 waiting on you · Longest 47h 16m"; "WhatsApp Business, Bill, Overdue"; **"PhonePe, Card payment, Overdue"** |
| 10:13:10 | NEXT | the two Auto-debit rows above, both labelled **"Tomorrow"** (T-1 for Sat 10 Oct) |
| 10:13 | "Card payment" occurrences on Home | **1** (NOW, labelled "Overdue") |
| 10:13 | "Overdue" occurrences on Home | 2 (the PhonePe card payment and a WhatsApp Business "Bill") |

**§5 check 1 (card bill left NOW, no resurfacing): NOT OBSERVED.** At T+2 the PhonePe card payment is still in NOW,
labelled "Overdue", behind the NOW limit's "+ 1 more". What is consistent with the rule: a single entry (no
duplicate instance), the "Overdue" label, and NOW placement while the item is OPEN (OD-1 §8: NOW while overdue and
OPEN). What is not established: whether the item is kept OPEN because PhonePe posted a fresh alert on 8 Oct (the
lifecycle keeps an obligation OPEN until the later of 48 h after its latest alert and due date + 1 day; "the latest update
speaks for the obligation"). Establishing that needs the row's latest alert time (opening it) or the Diagnostics
"Card payment due" count against the 8 Oct value of 4; the Diagnostics read was attempted at 10:13 and stopped because
the notification shade took the foreground. Not a DIO V1 behaviour: `Obligations.kt`, `AttentionLifecycle` windows and
the planner's obligation buckets are unchanged on `dio-v1`.

**§5 check 2 (Amazon AutoPay at T-1): OBSERVED.** Both grouped rows ("Messages" and "Amazon … you said it's the same
bill") sit in Coming up with the label "Tomorrow" at 01:22 and again at 10:13.

Evidence: DIO Phase scratchpad `dio-v1-device/40-od1-9oct-*.png`, `41-od1-9oct-now-expanded.png`,
`42-od1-9oct-now-expanded2.png`, `41-od1-9oct-home-texts.txt`. Next reads: 10 Oct (AutoPay in NOW on its due day;
card payment still present or gone) and 11 Oct (overdue display ended).

### 7.1 Diagnostics retry, 9 Oct 14:40 IST (DIO Phase, read-only; ledger FABLE-OD1-DIAG-10-09)

Riyo Centre → Settings → Diagnostics, foreground-verified taps, no row opened, backed out to Home. **"Card payment due" =
4, unchanged from the 8 Oct 00:56 read (4).** No PhonePe card-payment alert was classified between the two reads, so the
card bill's presence in NOW at T+2 (§7 check 1) is not explained by a fresh alert; the question is the obligation
lifecycle (why the row is still OPEN at T+2) and goes to Phase 2 as an off-phone analysis item (Master).

Other figures at 14:40: Events detected 312; grouped re-posts 1003; Message 262; Money debited 12; Scheduled auto-debit 8;
Delivery update 3; Coverage · DIO 2026-10-09: COVERED 867 min, NOT_OBSERVED 12 min. The remaining per-type counts are not
quoted (their pairing in the scrolled accessibility dump is ambiguous). Capture: DIO Phase scratchpad
`dio-v1-device/68-diagnostics-144008.txt`.

### 7.2 Home check after 16:00, 9 Oct (DIO Phase, read-only; ledger FABLE-OD1-T2-TRACE)

Purpose: test Phase 2's trace, which predicts the card bill leaves NOW at max(latest postedAt + 48 h, 8 Oct 23:59), i.e.
after ~15:55 today if the latest row is 7 Oct 15:55, or after ~00:0x on 10 Oct if it is ~8 Oct 00:0x.

Read 16:47:15–16:48:24 IST (the phone was off adb at 16:01 and back at 16:41; the shade and lock screen delayed the read).
Home by swipes, one tap to expand the NOW group's "+ 1 more" (as on the 10:13 read), no row opened, no setting touched.

- **"PhonePe · Card payment · Overdue" is still in NOW at 16:48**, in the "9 waiting on you · Longest 45h 48m" group next to
  "WhatsApp Business · Bill · Overdue". Headline "1 thing needs you · Now 4, next 56, later 2".
- AutoPay unchanged: "Messages · Auto-debit · Tomorrow" and "Amazon · Auto-debit · Also in Messages · you said it's the
  same bill · Tomorrow".

Reading: the first branch of the trace (gone after ~15:55 today) is NOT OBSERVED. The observation is consistent with the
second branch (latest card row ~8 Oct 00:0x, leaving NOW after ~00:0x on 10 Oct); the Sat 10 Oct 10:00 read decides it.
Evidence: DIO Phase scratchpad `dio-v1-device/69-od1-t2-home-164724.txt` (+ .png), `70-od1-t2-now-expanded.txt` (+ .png).

### 7.3 Read 10 Oct 10:13–10:14 IST (DIO Phase, read-only; slot per FABLE-SLOT-PLAN-10-09)

adb showed exactly one device; installed build 0.51.1 / 87 (unchanged). Home read by swipes plus one tap to expand the NOW
group's "+ 2 more" (as on 9 Oct); no row opened, no setting, rule or row changed. Phone released 10:14:37.

- **§5 check (AutoPay in NOW on its due day): OBSERVED.** NOW card "Messages · Scheduled auto-debit · Critical", first in
  NOW; headline "2 things need you · Now 5, next 62, later 4". The 9 Oct grouped "Amazon · … you said it's the same bill"
  row is not shown separately today; INFERRED that the PD-4 group now shows under the Messages row (card not opened).
- **Card bill: still in NOW.** "PhonePe · Card payment · Overdue" in the YOU group ("10 waiting on you · Longest 47h 58m")
  next to "WhatsApp Business · Bill · Overdue". Both exit times predicted by Phase 2's trace (FABLE-OD1-T2-TRACE: after
  ~15:55 on 9 Oct, or after ~00:0x on 10 Oct) have passed with the card still in NOW; the lifecycle question stays open
  (Phase 2, off-phone).
- New since 9 Oct: NEXT shows "PhonePe · Scheduled auto-debit · 6:42 am" (a PhonePe auto-debit notification this
  morning; not opened; any relation to the card bill is unverified).

Evidence: DIO Phase scratchpad `dio-v1-device/71-od1-10oct-home-101329.txt` (+ .png), `72-od1-10oct-now-expanded.txt`
(+ .png). Next read: 11 Oct 10:00–10:20.

### 7.4 Read 11 Oct 01:25:09–01:26:48 IST (DIO Phase, read-only; owner-authorised slot 01:25–01:45, evidence E-SUN)

adb showed exactly one device, serial a5bce632. Riyo version label 0.51.1 / 87; this is a label only, not a
build-identity hash. Riyo was brought to the front with `am start`; Home was read with one swipe down and one back.
No tap was performed: the only "+ N more" on screen belonged to NEXT ("+ 71 more"), not NOW. No row was opened; no
setting, rule or row changed. Phone released 01:26:48.

Evidence: 11 files in the DIO Phase scratchpad `od1-11oct/`. The hash manifest SHA256SUMS.txt was created after capture
(file time 01:27:05, after the last capture at 01:26:48); a later verification at 01:32:51 confirmed all 11 listed file
hashes.

This read is evidence E-SUN: it serves G0-2 (Sunday OD-1 read) and G0-3 (the required DIO read) as one read, counted
once. G0-1 (Mon 12 Oct 06:00 Mirror pilot) and G0-4 (Mon 12 Oct 05:55 installed-build hash check against
830f96d7…4c7f) are separate and not covered here.

Observed (Home, 01:25–01:26):
- Headline "1 thing needs you · Now 2, next 74, later 4".
- NOW showed exactly two cards: "Messages · Scheduled auto-debit · Critical" and the collapsed "YOU · 7 waiting on you ·
  Longest 39h 9m" card. The YOU card had a collapse chevron and was not expanded. NOW showed no "+ N more" indicator.
- The words "Card payment", "Overdue", "Bill" and "PhonePe" did not appear on Home.
- The auto-debit card remained labelled Critical; it was not opened.
- A pause/catch-up banner was visible and left undismissed: "Your phone paused Riyo between 9:38 am and 9:50 am. Riyo
  caught up with what Android kept for it."
- The launcher's Riyo widget showed "3 things need you" at 01:25:28; Home showed "1 thing needs you" at 01:25:50.

Comparison with §7.3:
- 10 Oct, 10:14:37: the PhonePe card payment (and the WhatsApp Business bill) appeared as Overdue in NOW, as separate
  NOW cards behind NOW's "+ 2 more", below the collapsed YOU card.
- 11 Oct, 01:25:50: neither overdue card appeared in NOW.

Interpretation (not observed):
- **§5 check 3 (card bill's overdue display ended):** the overdue display was absent from NOW during this observation.
  Assuming both records are accurate, the transition occurred sometime between 10 Oct 10:14:37 and 11 Oct 01:25:50 IST;
  the exact transition time is unknown.
- Nothing here shows that the bill was paid, resolved or removed from every internal group. Whether the collapsed YOU
  card's count still includes the bill is not established by Home (the card was not expanded).
- The widget/Home count discrepancy is observed; its cause is unknown.

Limitations: the 10 Oct baseline files have no capture-time hash manifest; their hashes were computed later (11 Oct) and
do not verify them as of capture. The manifest times above are filesystem modification times, which are not
independently attested.
