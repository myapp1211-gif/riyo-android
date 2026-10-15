# DIO prototype — emulator screenshots

**PROTOTYPE ONLY.** Captured on the Android emulator (AVD `riyo35_test`, Pixel 6 profile, API 35, 1080x2400, serial
`emulator-5582`, software GPU) on 15 Oct 2026, from branch `dio-prototype`. Never the phone.

**All data shown is emulator test data.** Riyo learned it from test notifications posted on the emulator by small
test-poster apps (one per source package) through Riyo's real notification listener; see
[`../WALKTHROUGH.md`](../WALKTHROUGH.md) §1. The names (Asha, Amma, Rahul, Priya, Vikram, Karan, Ravi), amounts,
flight numbers and orders are invented test content, not anyone's real data.

Light mode unless marked dark. Walk order in [`../WALKTHROUGH.md`](../WALKTHROUGH.md).

| # | File | Screen | Route |
|---|---|---|---|
| 01 | `01_dio_landing_top.png` | Dio landing: title, Today/7 Days, the digital world, its one line | Dio tab (`spio`) |
| 02 | `02_dio_landing_middle.png` | Landing: In progress (live events + coming up), Explore entry | Dio tab, scrolled |
| 03 | `03_dio_landing_bottom.png` | Landing: the four concept tiles, review footer, Home toggle (R-H1) | Dio tab, bottom |
| 04 | `04_explore_top.png` | Explore (dashboard inside Dio): Your rhythm, Your signal | `dio/explore` |
| 05 | `05_explore_in_progress.png` | Explore: In progress (6) | `dio/explore` |
| 06 | `06_explore_your_areas.png` | Explore: Your areas tiles (equal-height rows) | `dio/explore` |
| 07 | `07_explore_held_quietly_look_closer.png` | Explore: Held quietly, History, Look closer tiles | `dio/explore` |
| 08 | `08_explore_bottom.png` | Explore: Look closer, What Riyo can see, More in Dio | `dio/explore` |
| 09 | `09_area_money_top.png` | Area Money: summary, rhythm, in progress here | `dio/area/{id}` |
| 10 | `10_area_money_scroll.png` | Area Money: changes here (honest empty), apps that feed Money | `dio/area/{id}` |
| 11 | `11_area_money_bottom.png` | Area Money: apps, Go deeper, link to the rev 2.6 area page | `dio/area/{id}` |
| 12 | `12_area_money_kept.png` | Area kept view: everything Riyo kept in Money, by app | `dio/area/{id}/kept/...` |
| 13 | `13_area_item_view.png` | Area item view: one app (HDFC Bank) in Money | `dio/area/{id}/item/{ref}` |
| 14 | `14_situations_by_time_top.png` | Situations, By time: Today | `dio/situations` |
| 15 | `15_situations_by_time_middle.png` | Situations, By time: Today (cont.), Coming up | `dio/situations` |
| 16 | `16_situations_moved_from_home.png` | Situations: "Moved here from Home" (R-H3), reading note, links | `dio/situations` |
| 17 | `17_situations_by_area.png` | Situations, By area | `dio/situations` |
| 18 | `18_situation_detail_delivery.png` | Situation detail: package delivery, usual path (only recorded stages "Passed") | `dio/situations/e:…` |
| 18b | `18b_situation_detail_trip_from_landing.png` | Situation detail: trip, reached from the landing's In progress row (integration join) | `dio/situations/e:…` |
| 18c | `18c_situation_detail_bill_due_today.png` | Situation detail: card payment due today (dated) | `dio/situations/d:…` |
| 19 | `19_situation_detail_open_links.png` | Situation detail: recorded steps, Open | `dio/situations/e:…` |
| 19b | `19b_item_detail_existing.png` | Existing item detail (rev 2.6, unchanged) from the situation | `notification/{id}` |
| 20 | `20_home_calm_top.png` | Calm Home (prototype, AM-4): Valley, short NOW | Home tab |
| 21 | `21_home_calm_bottom.png` | Calm Home: More in Dio, "Show the signed Home (rev 2.6)" | Home tab, scrolled |
| 22 | `22_threads_top.png` | Threads: one thing several updates; one conversation over time | `dio/threads` |
| 23 | `23_threads_concept_block.png` | Threads: the PROPOSED concept block "Concept · not your data" (C-70) | `dio/threads` |
| 24 | `24_changes_today.png` | Changes, Today | `dio/changes` |
| 25 | `25_changes_7days.png` | Changes, 7 Days (same items: all test data is from today) | `dio/changes` |
| 26 | `26_archive.png` | Archive: retention line, reached their end, life ledger, attention that ended | `dio/archive` |
| 27 | `27_area_shopping.png` | Area Shopping | `dio/area/{id}` |
| 28 | `28_area_travel.png` | Area Travel | `dio/area/{id}` |
| 29 | `29_area_calendar_empty.png` | Area with nothing kept (Calendar): honest empty states | `dio/area/{id}` |
| 30 | `30_dio_classic_rev26.png` | The current Dio (signed rev 2.6) for comparison | `dio/classic` |
| 31 | `31_landing_footer_home_toggle.png` | Landing footer after the Home toggle: Home tab now shows the signed Home | Dio tab, bottom |
| 32 | `32_home_signed_via_toggle.png` | Signed Home (rev 2.6, unchanged) via the toggle, with "back to the prototype Home" bar | Home tab |
| 40 | `40_dark_dio_landing_top.png` | Dark: Dio landing | Dio tab |
| 41 | `41_dark_dio_landing_middle.png` | Dark: landing In progress / Explore | Dio tab |
| 42 | `42_dark_explore_top.png` | Dark: Explore top | `dio/explore` |
| 43 | `43_dark_explore_areas.png` | Dark: Explore Your areas | `dio/explore` |
| 44 | `44_dark_area_money.png` | Dark: area Money | `dio/area/{id}` |
| 45 | `45_dark_home_calm.png` | Dark: calm Home | Home tab |
| 50 | `50_noaccess_home.png` | Notification access revoked (emulator): calm Home's access card and blocked Valley | Home tab |
| 51 | `51_noaccess_dio_landing.png` | Notification access revoked: Dio landing coverage notice; kept record still shown as Riyo's record | Dio tab |
