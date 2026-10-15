# DIO prototype — emulator walkthrough

**PROTOTYPE ONLY** (OWNER-DIO-PROTOTYPE-1015). Branch `dio-prototype`; never merged to main, never installed on the
phone. Signed spec rev 2.6 is untouched. Every surface outside rev 2.6 carries a **Prototype** marker and a row in
[`PROTOTYPE_CONFLICTS.md`](PROTOTYPE_CONFLICTS.md). Screenshots: [`screenshots/index.md`](screenshots/index.md).

## 1. How the emulator was set up, and what the data is

- **Device:** Android emulator AVD `riyo35_test` (Pixel 6 profile, API 35 x86_64, 1080x2400, 420 dpi), serial
  `emulator-5582`, cold boot (`-no-snapshot-load`), software GPU (`-gpu swiftshader_indirect`; the host-GPU mode drew
  blank app windows). Every adb command went through a guard script that refuses any serial that is not
  `emulator-*` and any model that is not an SDK/emulator build. The phone was never addressed.
- **App:** the integrated `dio-prototype` debug APK, installed fresh on the emulator (old emulator copy uninstalled),
  onboarded with a test profile (name "Asha", test date of birth, `asha@example.test`). Notification listener, usage
  access and POST_NOTIFICATIONS granted through the emulator shell.
- **Data: emulator test notifications through the real pipeline.** Riyo learns only from notifications. `cmd
  notification post` posts only as `com.android.shell`, which would collapse every source into one app and one area.
  So a tiny **test-poster app** was built outside the repo (scratchpad `integration/poster/`): one APK per flavour, each
  installed on the emulator under a source's package id (WhatsApp `com.whatsapp`, Amazon
  `in.amazon.mShop.android.shopping`, Flipkart, IndiGo, HDFC Bank `com.snapwork.hdfc`, YONO SBI, Paytm, Inshorts,
  Uber, Slack). Each posts one ordinary notification (MessagingStyle for chats) from intent extras. Riyo's real
  `RiyoNotificationListener` received them and the normal ingest, classification, event, obligation, attention and
  retention code processed them. Nothing was written into Riyo's database by hand; the prototype only reads.
- **The test day** (22 notifications, posted 20:39–20:41 IST): an Amazon delivery moving Order placed → Shipped → Out
  for delivery; an IndiGo flight (web check-in open, then a gate change); an Amazon refund; an HDFC card payment due
  today and a Paytm electricity bill due Monday; WhatsApp chats from Amma (2), Vikram and the "College Gang" group
  (Rahul, Priya); a Slack meeting change; SBI and HDFC card/account debits; an SBI OTP; Flipkart and Amazon promos; two
  Inshorts headlines; an Uber "driver arriving". All names, amounts and numbers are **invented test content**.
- **Limits of this data:** everything arrived within three minutes on one evening, so Today and 7 Days look the same,
  the rhythm strips have one bar, and nothing is older than a day (Archive's 90-day ledger part and "No recent
  update" groups can't be exercised). The poster apps have no icons (Riyo shows the letter tile) and are not the real
  apps; Riyo's package-name classification still treats them as those sources. No usage (Fio) data was generated.

## 2. The path through the experience

Read with the screenshot numbers in brackets.

### Home (calm NOW, AM-4) [20, 21, 45]
The Home tab opens the **prototype Home**: day and time, the Gate 8 Valley with Home's own headline ("3 things need
you", same counts as the shipped Home and widget), and a **short NOW**: exactly the objects the planner and `HomeFlow`
put in NOW (card payment due today, the IndiGo gate change, the Slack meeting change, …), capped
like Home's bands with "+ N more". Coming up, further ahead, open requests and waiting-not-urgent threads are not on
this Home: one entry, **More in Dio**, leads to the Dio tab. At the bottom, "Show the signed Home (rev 2.6)".
*Data:* `HomeViewModel` flows, `HomeFlow.of` (unchanged), `CalmHome.of` (`ui/dio/home/CalmHomeModel.kt`).
*PROPOSED:* the whole variant (C-80…C-86).

### Dio landing [01, 02, 03]
"Dio — Your digital world, at a glance." (shipped strings). Today / 7 Days. **The digital world**: the areas as
places around "You", bigger and ringed where Riyo kept more or something is in progress, dashed paths where nothing was
kept, no numbers on the map. One line in Riyo's words ("Riyo kept notifications in 6 areas today; Shopping has the
most."). **In progress**: live events and coming-up dates in Riyo's words (Trip · Gate changed · IndiGo · Travel,
Package delivery · Out for delivery, Ride, Card payment · Today). **Explore your digital world**, then the four
concept tiles **Situations, Threads, Changes, Archive**. Footer: "Prototype for review. Open the current Dio (signed
rev 2.6)" and the **Home toggle** (R-H1).
*Data:* `dioSourceFlow` → `DioWorldModel` (`ui/dio/DioPrototypeData.kt`): area counts from the existing Space/area
mapping, `LiveEvents.of`, `AttentionInputs.comingUp`. *PROPOSED:* C-1…C-13, C-90.
*Joins:* touching a place opens the area; every In progress row now opens its **situation** (C-92).

### Explore — the dashboard inside Dio [04–08, 42, 43]
"Your digital world — Explore what Riyo kept across your areas." **Your rhythm** (22 kept, 5 surfaced, 10 held quietly;
a 24-hour strip; "Riyo kept the most between 7:00 PM and 9:00 PM."), **Your signal** (existing screen), **In progress**
(6 things across 4 areas, "Show all 6"), **Your areas** (a tile per area with its real record: "5 kept · 2 in
progress · 1 transaction · 2 payments due", or "No notifications kept today."), **Held quietly** and History,
**Look closer** (the four concepts), **What Riyo can see** (coverage, gaps ≥ 30 min, the 7-day keep window), **More
in Dio** (Worth it, Life ledger). *Data and copy:* [`streams/dashboard.md`](streams/dashboard.md); C-20…C-30.

### An area [09–13, 27–29, 44]
Money, Shopping, Travel: a summary card ("Riyo kept 5 notifications in Money today." · "1 transaction · 2 payments
due" · "Riyo held nothing quietly today." · "In progress here: 2 coming up."), **Rhythm today** (midnight to midnight),
**In progress here** (each opens its situation), **Changes here** (honest empty: "Riyo recorded no changes here
today."), **Apps that feed Money** (per app, real counts and latest time), **Go deeper → Everything Riyo kept here**
(the kept view [12]: by app, Today/7 Days) and the **item view** [13] (one app inside the area: each kept update,
opening the existing item detail). Link to the rev 2.6 area page. Calendar [29] shows the empty states for an area
with nothing kept. *Data and copy:* [`streams/areas.md`](streams/areas.md); C-40…C-55.

### Situations [14–17]
"What Riyo understood is in progress, from your notifications." **By time**: Today (card payment due today; Amma, 2
new messages; Trip, gate changed, tagged "Change to plans"; Package delivery with its path dots; Ride; Meeting
changed), Coming up (Bill, due Mon). **Moved here from Home** (R-H3) [16]: the calm Home's NEXT/LATER objects that
Situations does not already show (here the HDFC "Money debited" thread), in Home's own words, never "needs you".
**By area** [17] groups the same situations by area. Links to Threads, Changes, Archive.
*Data:* `DioSituations.of` (`domain/engine/dio/situations/`), `CalmHomeInDio` (`ui/dio/home/CalmHomeDio.kt`).
*PROPOSED:* C-60…C-66, C-73, C-74, C-91. **Owner item C-62:** the card payment due today is in Home's NOW and also under "Today"
here.

### A situation [18, 18b, 18c, 19, 19b]
Title and kind line, where it stands ("Out for delivery · Last update 8:41 PM · Amazon · Shopping"), **Its usual
path** (Order placed, Shipped, In transit, Out for delivery, Delivered; a stage is "Passed" only when Riyo recorded it:
"In transit" was never notified, so it is hollow), **What Riyo recorded** (each step opens the existing item detail),
the reading note (C-68), and **Open** (the conversation, when there is one; the latest notification). The trip [18b] shows
an off-path stage ("Gate changed … off this usual path"). A dated item [18c] has no path. The existing item detail
[19b] is rev 2.6, unchanged. *Data:* `DioSituations.find`. *PROPOSED:* C-67, C-92.

### Threads [22, 23]
"Updates and conversations that belong together, as Riyo kept them." **One thing, several updates** (Trip: Check-in
open → Gate changed, linked by the same reference; Package delivery: 3 updates) and **One conversation over time**
(Amma; College Gang), with the plain rule for how Riyo groups. **Threads across situations** [23] is a PROPOSED
concept block, generic glyphs, marked "Concept · not your data": Riyo does not join a flight, a stay and a ride today.
*PROPOSED:* C-69 (**owner item: naming clash**), C-70 (**owner item: deferred**).

### Changes [24, 25]
"Updates Riyo recorded to things already in progress." Today / 7 Days: Trip Check-in open → Gate changed ("Change to
plans"), Package delivery Shipped → Out for delivery and Order placed → Shipped ("Next stage"), Meeting changed.
*Data:* `DioChanges` (`domain/engine/dio/changes/`); C-71.

### Archive [26]
"What reached its end, within what Riyo keeps." The retention line (7 days for notifications; 90-day content-free
event record), **Reached their end** (the Amazon refund, read by Riyo as "Refunded"), **Earlier, without
notifications** (Life ledger), **Attention that ended** (Handled, Not important, Expired counts linking to History).
*Data:* `DioArchive`; C-72.

### Comparison and toggles [30, 31, 32]
`dio/classic` [30] is the signed rev 2.6 Dio (Digital Orbit, Today's signal, Active now), unchanged. The landing's
Home toggle [31] switches the Home tab to the **signed Home** [32] (unchanged `HomeScreen`, with a "Prototype · back to
the prototype Home" bar), and back. The toggle is in memory only; a cold start returns to the prototype Home.

### Dark mode [40–45]
Landing, Explore, Money and the calm Home in dark mode: tokens only, no hard-coded colours.

### Without notification access [50, 51]
With the listener revoked on the emulator, Home shows the access card and the Valley says "Riyo can't see your
notifications"; the Dio landing shows the coverage notice "Riyo can't see your notifications … Turn on notification
access" above the world, and the world still shows what Riyo **kept** (its record), never "quiet" or "nothing
happened". Access was restored afterwards.

## 3. Honest-empty behaviour seen on the emulator

- Area with nothing kept (Calendar [29]): "Riyo kept no notifications in Calendar today.", "Over the last 7 days Riyo
  kept 0 notifications here.", "No live updates here right now.", rhythm strip of open rings; no invented item.
- Changes here (Money [10]): "Riyo recorded no changes here today." with what would appear.
- World map: dashed paths and dimmed places for zero; the spoken description says "No notifications kept today.".
- Coverage: absence is only stated while Riyo can see; without access the screens say why they can't [50, 51].

## 4. Fixed during the emulator pass

| Defect seen | Fix | File |
|---|---|---|
| World map: "Entertainment" truncated to "Entertainmen…"; neighbouring nodes and rings drawn over "Social"/"Entertainment" labels | wider place column (108dp), labels on a soft token-coloured pill, labels drawn in a second pass above every node | `ui/dio/DioWorldMap.kt` |
| Concept tiles and area tiles in a row had unequal heights | rows use intrinsic height, tiles fill it | `ui/dio/DioLandingScreen.kt`, `ui/dio/explore/DioExploreScreen.kt` |
| Long section header ("What Riyo keeps from HDFC Bank here") broke the Prototype marker into "Prototy / pe" | title wraps in its own space; the marker never wraps | `ui/dio/DioSurfaces.kt` (`DioSectionHeader`, `PrototypeMarker`) |
| Situation path marked "In transit" as **Passed** although Riyo never saw that stage (a claim beyond the evidence) | a stage is "Passed" only when Riyo recorded it; off-path events still mark the recorded stages | `ui/dio/situations/DioSituationsScreen.kt` |
| "latest Today · 8:40 PM" (capital mid-sentence) | "latest: Today · 8:40 PM" | `ui/dio/area/DioAreaParts.kt`, `DioAreaKeptScreen.kt` |
| In progress rows opened the raw notification, skipping the situation | rows open the situation detail (C-92) | landing, Explore, area screens + `dioSituationFor` |

## 5. Known gaps (not fixed here)

- **Shipped behaviour, not prototype code:** content scrolls under the transparent status bar and gesture bar on every
  scrolling screen (`RiyoScaffold`, shipped Home); the signed Home's NOW card wraps "Not important" mid-word at 1080px
  (`HomeScreen`, must not be edited); in dark mode the selected segment of `RiyoSegmented` has low contrast against
  the track; the item detail says "Why Riyo kept this quiet" (shipped copy).
- Explore's rhythm is the last 24 clock hours (left label "9:00 PM" = yesterday 9 PM) while an area's rhythm is
  midnight to midnight; the peak line's two-hour window can end after "now" ("between 7:00 PM and 9:00 PM" at 8:50 PM).
  Consistent wording needs a decision (M-b).
- Riyo read "Refund initiated" as stage "Refunded", so the refund is already in Archive's "Reached their end". That is
  the existing event reader, not the prototype.
- Dimmed zero-area labels on the world map are low contrast by design (dimmed = nothing kept); their spoken
  descriptions carry the meaning.
- Test data spans three minutes: 7 Days, "No recent update", ledger history, Archive's earlier part and multi-day
  rhythm are not exercised. No Fio usage data.
- Situations › "Moved here from Home" builds Home's bands with a second `HomeViewModel` instance on that screen (read
  only); a production version would share one plan source.
- The Home toggle is in memory only (by design, no new persistent store).

## 6. Owner items (decisions, not built differently here)

C-62 bills due today in Situations vs NOW · C-69 Thread naming clash · C-70 cross-situation threads deferred · C-82
"people waiting on you" stays in NOW. Details and options: [`PROTOTYPE_CONFLICTS.md`](PROTOTYPE_CONFLICTS.md) §"Open
items for the owner".
