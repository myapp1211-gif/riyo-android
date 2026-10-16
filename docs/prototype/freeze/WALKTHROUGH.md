# DIO design freeze: wave 3 emulator walkthrough (PROTOTYPE ONLY)

Owner rows OWNER-DIO-DESIGN-FREEZE-1015 / OWNER-DIO-FINAL-IMPL-1015. Branch `dio-freeze` (never merged to main; owner
review gate). Integration commits: 51cbad4, e5806f0, 6b1f30c, da7de97 (wave-2 merges), 8de7073 (integration),
6aabe81 (fixes from this pass). Screenshots and per-file notes: [screenshots/index.md](screenshots/index.md).

## Setup (emulator only)

- AVD `riyo35_test` on emulator-5582, `-no-snapshot-load -gpu swiftshader_indirect`. Every adb call went through the
  guard script (pinned to emulator-5582, refuses non-emulator models): 303 calls, all to emulator-5582, 6 refusals while
  the emulator was booting, **0 calls to the phone a5bce632** (log: `scratchpad/dio-proto/integ3/guard-wave3.log`).
- The old Riyo on the emulator was uninstalled (emulator only) for a clean run; the integrated debug APK was installed,
  onboarded with test values (name "Tester", test e-mail on `example.test`), notification listener + usage access +
  POST_NOTIFICATIONS granted on the emulator.
- **All data below is emulator test data.** A test poster app (11 flavours: WhatsApp, Amazon, Flipkart, IndiGo, HDFC
  Bank, YONO SBI, Paytm, Inshorts, Uber, Slack under their real package ids, plus an invented `app.tidewell.journal`
  as the unfamiliar app) posts one notification per call through Riyo's real listener (`seed2.sh` waves).

## Data path (what was posted, when)

| Time | Wave | Posts |
|---|---|---|
| 05:02–05:06 | wave1 | Earbuds order placed + shipped, desk lamp shipped, IndiGo booking + web check-in, Amazon refund initiated, HDFC card due today, Paytm electricity bill due in 4 days, Paytm failed payment, WhatsApp Amma / College Gang (Rahul, Priya) / Vikram, Slack meeting moved, SBI OTP + debit, HDFC card spend, Flipkart/Amazon promos, 2 news items, Uber driver arriving, 2 Tidewell posts |
| 05:07–05:08 | – | Dio home viewed, then left for Home (lastLooked) |
| 05:09–05:12 | wave2 | Earbuds out for delivery, IndiGo gate change, desk lamp delivered, Uber trip completed, refund credited, Amma ×2 ("Please call me, it is urgent", "Are you there?"), Slack meeting moved again, Tidewell |
| 05:13–06:55 | gap | Listener access revoked on the emulator; a news item and a group message posted during it (not seen). The PC suspended during the planned 10 minutes, so the real gap is 1 h 42 min. Restored 06:55 |
| 07:46–08:11 | (real) | A second, unplanned real gap: reinstalling the fixed APK (`install -r`) stopped the listener |
| 08:14–08:15 | wave3 | IndiGo boarding, earbuds delivered, Paytm refund for the failed payment, Vikram, Amma, Slack agenda |
| 08:41 | unknown | 3 Tidewell "pending item" reminders (attempt to produce UNKNOWN; see gaps) |
| 08:45–08:46 | wave4 | USB-C cable placed + shipped, electricity bill paid, Uber driver arriving, Vikram |

## The path, screen by screen

1. **Dio tab → Digital World home** (`01*`). On the emulator the Dio tab now opens `DioWorldHome` (Robolectric keeps the
   previous landing, so RiyoUiTest is unchanged). The tree shows ten areas; badges = Home's needs-you per area
   (Money 1: card payment, Work 1: Slack meeting change, Personal 1: Amma), which equals Home's "3 things need you"
   (`14`). Glow follows kept counts (Shopping brightest), dashed rings + "Coverage incomplete" mark the observation gap,
   and the banner states the exact window. The calm line is hedged ("In what Riyo could see…"). Footer: links to the
   signed rev 2.6 Dio (`20`), the previous prototype landing (`19`) and the component gallery (`18`).
2. **While you were away** (`02`), from the home's compact WhileAwayCard ("See what changed"). Real changes since the
   lastLooked the home showed, grouped (Changed / Settled), the gap banner, "Enter digital world".
3. **Area overview** (`03`, Money): NEEDS ME (Prototype marker) / HAPPENING / SETTLED, filter chips with real counts,
   apps as provenance (source chips now use the model's packages for icons and labels for text).
4. **Situation detail** (`04`): scene, state pill, title, status, ONE interpretation line ("Card payment: due today."),
   Details (source, started, updated, evidence count, coverage stated honestly as partial, confidence), and only the
   actions Riyo can perform.
5. **Shopping** (`05`): by the time of the shot both test orders had been delivered, so it honestly says there is
   nothing open and lists 4 settled.
6. **Delivery detail** (`06c`): USB-C order, Order placed → Shipped with dates, "Next: In transit" (only because a
   known path exists), "Moved forward" callout with its time, based on 2 notifications. `06`: a delivered order.
7. **Travel** (`07`, `07c`): the trip at Boarding with its lifecycle once in the hero (IndiGo + 1 source); the ride
   settled. Trip detail earlier showed "Gate changed" in Needs me with partial coverage stated.
8. **Communication** (`08`, Personal): "2 conversations · 1 in Needs me"; Amma in Needs me with Riyo's hedged line
   "Appears to be trying to reach you" (never "Awaiting your reply"); Vikram happening.
9. **Changes** (`09`, `09b`): Since you last looked (2: package moved forward, Vikram changed) and Today (20, with both
   gap banners). Type chips with counts.
10. **Search** (`10*`): deterministic intents with counts, "Show me what needs my attention" → the 3 Needs-me
    situations; a query ("amazon") matching names/status/apps only; nothing is stored.
11. **Archive** (`11`): retention line (7 days), both gaps, This week (7 settled).
12. **Unknown** (`12*`): see gaps; the gallery's UnknownCard is shown, labelled as sample values.
13. **Coverage interruption** (`13`): the 5:13–6:55 gap on the home banner and the tree overlay; also in Changes,
    Archive, Apps and the away page.
14. **Home boundary** (`14`): the calm Home (Prototype · Home NOW only), "3 things need you", its own gap notice.
15. **Apps** (`15`), **app detail** (`16`), **Dio settings** (`17`, existing screens only), **gallery** (`18`).
Dawn: `01_dawn`, `03_dawn`, `04_dawn`.

## PROPOSED (outside signed rev 2.6; every surface carries a Prototype marker)

Needs me in Dio (badges, sections, search intent), While you were away, the interpretation lines, the area pages'
grammar, Changes/Archive/Search/Apps/Dio settings as designed here, and the new copy listed in
`docs/prototype/conflicts/freeze*.md`.

## Honest states seen

- Two real coverage gaps, each shown with its exact window; areas and details say "Riyo could observe only part of
  this area/time"; the calm line hedges; nothing claims "quiet" or "nothing changed" over a gap.
- Empty: Shopping and Other areas ("No open situations Riyo could see in this area."), Changes empty line.
- Search with a focus and a query now says it searched only that focus.

## Defects found on the emulator and fixed (6aabe81)

1. A person waiting showed twice (Needs me "Amma · Longest 3h 12m" from Home's WAITING object, and Happening "Amma ·
   3 new messages"): the model now matches a single-person WAITING object to its conversation.
2. Changes "Since you last looked" was always empty when opened from the home (the home stores "left" on ON_STOP):
   the record screens now read the Digital World anchor, as the world screens do.
3. Area hero repeated the lead situation's lifecycle inside the card below it: shown once.
4. The area "Changes" chip said 0 while earlier in-retention changes were listed: it counts both.
5. Tree branches cut through leaf labels ("Calendar", "Shopping"): labels have a canvas-tinted backing; the backing first
   truncated "Entertainment", fixed by letting labels extend past the hit box.
6. The detail state pill was translucent over the scene's lit windows: opaque base.
7. Apps / Dio settings / record screens used a text "Back" or a bare chevron: all use the shared round 48 dp back.
8. Search empty line claimed "Nothing in your digital world matches" inside a focus: now names the focus.

## Performance and battery (emulator, software GPU; content-free)

- Home visible, 30 s: 236 frames (~7.9 fps, the breath runs at 10 fps), all counted janky (50th pct 150 ms,
  GPU 95th pct 4.95 s) because swiftshader renders in software; Riyo ~32% of one core (`top -n 1`).
- Backgrounded (Home key) 30 s: frame count unchanged (251 → 251), Riyo 0.0% CPU: **the tree's breath stops when
  backgrounded.**
- Home scrolled to its footer, 20 s: 179 frames, because part of the tree stays on screen on this short page (the
  breath is gated on any visible part); Riyo 81% of one core in that sample.
- ANRs: two "Riyo isn't responding" dialogs at 06:58 while the host PC was at 100% CPU (Master's v0.55.0 gate plus
  another agent's emulator, 780 MB free RAM) and System UI was also not responding; the trace shows the main thread
  waiting on RenderThread, which was spending its time in the kernel (software GPU pipe). Not reproduced once the host
  load dropped. A real-device frame check is still needed before judging the breath's cost.

## Known gaps (not fixed here)

- **UNKNOWN never occurs from this data.** The model's UNKNOWN comes only from Home NEXT/LATER threads no detector typed;
  the unfamiliar app's posts never entered Home's flow (also not after three "pending item" reminders). Owner/Master:
  decide whether UNKNOWN should also cover kept activity outside Home's flow.
- IndiGo's boarding post was first stored under the label "Android" (Riyo's label fallback for `in.goindigo.android`
  when the app label could not be read), so it appeared as a separate app until it linked into the trip.
- The seed texts carry no order numbers: the earbuds' "Delivered" did not link to its earlier stages ("Based on 1
  notification"; earlier stages drawn as reached but undated, since Delivered implies them). Refund initiated/credited
  and failed-payment/refund also stayed separate situations; the electricity "bill paid" did not settle the bill.
- Home's own hero ("3 things need you") and its accessibility line ("Now 4") count differently (an in-motion trip is
  NOW but not needs-you). Dio's badges follow the needs-you count. At 08:16 Dio briefly showed 4 badges while Home
  said 3 (before fix 1); not reproduced afterwards.
- The away anchor is per process: after a process restart the record/away pages fall back to the stored lastLooked.
- Poster apps have no icons (generic Android icon or letter), so app icons are not representative.
- FLIGHT is never produced (Riyo's TRAVEL kind can't tell a flight from a train): trips use the travel-booking scene.
- The previous landing (`dio/landing`) and classic Dio are pushed routes without the bottom bar.
