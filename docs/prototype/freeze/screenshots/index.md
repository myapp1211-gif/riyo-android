# DIO freeze, wave 3 emulator screenshots (PROTOTYPE ONLY)

Emulator `riyo35_test` (emulator-5582, API 35, `-gpu swiftshader_indirect`), 16 Oct 2026, build `dio-freeze` after
6aabe81 (APK sha256 917119f1…a59). **All data is emulator test data**: notifications posted by a test poster app
under real package names through Riyo's real NotificationListener (seed: `scratchpad/dio-proto/integration/seed2.sh`).
Night theme unless the name says `dawn`. The path and what each screen shows are in [../WALKTHROUGH.md](../WALKTHROUGH.md).

| # | File | Owner's screen | What it shows (real data) |
|---|---|---|---|
| 1 | `01_dio_digital_world.png` | 1 DIO Digital World | Tree, badges Money/Work/Personal = 1 each (= Home's "3 things need you"), coverage banner for the real 7:46–8:11 gap, "Coverage incomplete" overlay |
| 1b | `01b_dio_digital_world_lower.png` | 1 | Calm line "In what Riyo could see, Shopping is most active today.", entry pills |
| 1c | `01c_dio_digital_world_footer.png` | 1 | Entries + review footer (classic Dio, previous landing, component gallery) |
| 1D | `01_dawn_dio_digital_world.png` | 1 (Dawn) | Same, light theme |
| 2 | `02_while_you_were_away.png` | 2 While You Were Away | "3 things changed while you were away. Since you left Dio at 6:58 AM": Vikram changed; payment refunded, package delivered settled; gap banner |
| 3 | `03_area_overview_money.png` (+`03b`) | 3 Area (Overview) | Money: Needs me (card payment due today), Happening (debit, bill due Tue), Settled (refunds), Apps |
| 3D | `03_dawn_area_overview_money.png` | 3 (Dawn) | |
| 4 | `04_situation_detail_bill.png` (+`04b` actions) | 4 Situation detail | Card payment: scene, Needs me pill, "Card payment: due today.", Source/Started/Updated/Evidence/Coverage/Confidence, Open in HDFC Bank / Open in Riyo / Handled / Not important |
| 4D | `04_dawn_situation_detail_bill.png` | 4 (Dawn) | |
| 5 | `05_shopping_area.png` (+`05b`) | 5 Shopping area | Both test orders delivered by then: honest "No open situations Riyo could see", 4 settled |
| 6 | `06c_delivery_in_progress_detail.png` | 6 Delivery detail | USB-C order: Order placed → Shipped, "Next: In transit", "Moved forward" callout, 2 notifications |
| 6b | `06_delivery_detail.png` | 6 | A delivered order (settled, lifecycle complete) |
| 7 | `07_travel_area.png` (+`07b`), `07c_trip_detail.png` | 7 Travel | Trip at Boarding (IndiGo + 1), ride settled; trip detail (gate changed, partial coverage stated) |
| 8 | `08_communication_personal.png` | 8 Communication | Personal: "2 conversations · 1 in Needs me", Amma "Appears to be trying to reach you", Vikram |
| 9 | `09_changes.png`, `09b_changes_today.png` | 9 Changes | Since you last looked (2) and Today (20, both gap banners) |
| 10 | `10_search_intent.png`, `10a_search_empty.png`, `10b_search_query_amazon.png` | 10 Search | Intent "Show me what needs my attention" → 3; deterministic intents; query "amazon" |
| 11 | `11_archive.png` (+`11b`) | 11 Archive | Retention line, both gap banners, This week (7) |
| 12 | `12_unknown_card_gallery_sample.png`, `12_unknown_other_area.png` | 12 Unknown | UNKNOWN never arose from this data: the gallery's UnknownCard (labelled sample values) and the honest empty Other area |
| 13 | `13_coverage_interruption.png` | 13 Coverage interruption | Real 5:13–6:55 gap (listener access revoked on the emulator; the PC also suspended during it) |
| 14 | `14_home_boundary.png` | 14 Home boundary | Calm Home: "3 things need you", NOW list, Riyo's own gap notice |
| 15 | `15_apps.png` (+`15b`) | Apps | Apps as provenance, All/Active/Quiet |
| 16 | `16_app_detail.png`, `16b_app_detail_slack_lower.png` | App detail | WhatsApp (and Slack lower part: what this app sent, links) |
| 17 | `17_dio_settings.png` | Dio settings | Seven rows, each an existing screen |
| 18 | `18_component_gallery.png` | Gallery | "Component gallery · sample values" |
| 19 | `19_previous_prototype_landing.png` | – | Previous landing (dio/landing), linked from the footer |
| 20 | `20_classic_dio_rev26.png` | – | Signed rev 2.6 Dio (dio/classic) |
