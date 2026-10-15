# DIO prototype — conflicts with signed rev 2.6 and amendment candidates

Spec: `docs/DIO_V1_CANONICAL_SPEC.md` rev 2.6, sha256 `e5b9b59d5275f288eef1478d2d9e6f36d5389b4c517c99989d03ef8f7fbd65c7`
(verified 2026-10-15). Wording authority: Phase 3 wording review `DIO_V1_WORDING_REVIEW_2026-10-12.md` (WR), M-b
closed (P3-D75 (1)): **no copy below is approved**; every new line is a prototype candidate. AM-n = Master audit
`DIO_PROTOTYPE_AUDIT_2026-10-15.md` §5 proposals. Nothing here is decided; each row is a **SPEC AMENDMENT CANDIDATE**
for the owner (rev 2.7 + wording review), per OWNER-DIO-PROTOTYPE-1015.

Rev 2.6 lines in play: **:123** §1.4 "No new surfaces in V1"; **:293-299** §6 existing screens only, Home's "Needs you"
not shown in Dio (V4:340), D4 open; **:300-301** strings via WR, CD empty-state reading ("Riyo kept / saw / held", never
"quiet", "nothing happened", "arrived"); **:454** Dio tab / Orbit KEEP for V1, design artifact OPEN (D4); **:457**
REJECT "Situations list / Awareness sheet / Complete Dashboard / NOW in Dio"; **:458** REJECT "Situation", "Awareness",
"Escalating" in user copy; glossary **:660-676** (Situation internal alias; Awareness, Escalating, Archived: no signed
basis).

## Foundation stage (this commit)

| # | Surface / line | Marker on screen | Conflicts with | Amendment candidate (wording PROPOSED) |
|---|---|---|---|---|
| C-1 | Dio landing layout (world, state line, In progress, Explore, tiles) replacing the rev 2.6 Dio tab content | "Prototype · D4 design" under the title | :454 (Orbit KEEP for V1; D4 open), :299 (no approved design) | AM-1: "D4: the DIO V1 design artifact is the reviewed prototype `<commit>`; the Dio tab keeps its role as DIO Home." |
| C-2 | The digital world visual (`DioWorldMap`): stable geography, dashed path = nothing kept, no counts on the map | (C-1 marker) | :454 (Orbit is the kept design until D4) | part of AM-1 |
| C-3 | State line "Riyo kept no notifications today." / "Most notifications Riyo kept {span} are in {X}[ and {Y}]." / "All notifications Riyo kept {span} are in {X}." / "Riyo kept notifications in {n} areas {span}; {X} has the most." | (C-1 marker) | replaces W-04 (`SpioMap.summary`, REVISE, owner O-2/O-3); :300-301 (no REVISE before M-b) | WR W-04 candidates as written, plus the two new variants; approve under M-b with O-2 ("quiet" visual treatment: dashed path instead of the word) |
| C-4 | Area spoken description "No notifications kept {span}." | (C-1 marker) | W-03 (zero-count "Quiet", REVISE, O-2) | WR W-03 candidate "No notifications {span}" (adapted: "kept") |
| C-5 | "In progress" section (live events + coming up, Riyo's words: kind, stage, when, app, area) | "Prototype" on the header | :297 W-02 area ("Active now"); coming-up dues on Dio may read as Home's NOW (:457 "NOW in Dio", V4:340) | AM-4 (NEXT/LATER objects move to Dio, never labelled "needs you"). Header name "In progress" is new copy (M-b) |
| C-6 | Empty "No live updates in Riyo right now." (only while observing) / "Live updates appear here while Riyo can see your notifications." | (C-5 marker) | W-02 ("Nothing is moving right now.", REVISE CD) | WR W-02 candidate as written; the not-observing variant is new (M-b) |
| C-7 | "Explore your digital world" entry → `dio/explore` (the dashboard inside DIO) | "Prototype" on the Explore header | :123, :457 ("Complete Dashboard" REJECT), V4:354 | AM-2 (four secondary screens reached only from the Dio tab; read-only; no NOW/needs-you) |
| C-8 | Tiles Situations / Threads / Changes / Archive and their one-liners | (C-7 marker) | :123, :457 (Situations list REJECT), :458 ("Situation" in copy REJECT), :379/:673 (Archive no basis), AM-7 (Threads grouping) | AM-2, AM-3 (names), AM-5 (Archive), AM-6 (Changes), AM-7 (Threads: DEFER or user-made) |
| C-9 | Route stubs `dio/explore`, `dio/area/{id}`, `dio/situations`, `dio/threads`, `dio/changes`, `dio/archive` | "Prototype" under each title | :123 (no new surfaces) | AM-2 |
| C-10 | Explore stub subtitles: Held quietly "Notifications Riyo kept out of your attention."; Your signal "What Riyo saw and kept, and what it did with it."; Worth it "Per source: how many notifications came, and what you told Riyo about them."; Life ledger "Real-world events Riyo understood from your notifications."; History "Everything Riyo kept, including what you've handled." | (stub marker) | W-06 KEEP-adjacent, W-22, W-07, W-08, W-09 (REVISE) | WR candidates as written (Held quietly line is a shortened W-06) |
| C-11 | Landing footer link "Prototype for review. Open the current Dio (signed rev 2.6)" → `dio/classic` | is itself the marker | review aid only; would not ship | none (remove before any production use) |
| C-12 | "Touch a place to step into it." | (C-1 marker) | replaces "Touch an area, or drag across the orbit." | new copy (M-b) |
| C-13 | Coverage notice on Dio (`Visibility.headline`, shipped text) with actions "Turn on notification access" / "Open privacy settings" | (C-1 marker) | closes G-1/G-2 partially (coverage on Dio); headline NO_ACCESS text "may miss important activity" is shipped Home copy | none for the text (shipped); action labels are new copy (M-b) |
| C-14 | Home goes through `PrototypeHomeEntry` (today identical to the shipped Home) | none (no visible change) | — | AM-4 when the Home stream lands its variant |

Not changed and still in force on the landing: title "Dio", subtitle "Your digital world, at a glance." (SpioScreen
:101-102), Riyo's glyph to the Centre, the Today / 7 Days segment (`SpioPeriod`), `StorageNotices`. Removed from the
landing (still on `dio/classic`): the "{n} notifications · {m} areas" count line (W-01, O-1), "Today's signal" row
(reachable from the Explore stub), "Your areas" / "Quiet" lists, "Add an area" (on the classic screen and Settings).

Never on any prototype screen (checked by `DioPrototypeFoundationTest` for the landing's generated lines): scores,
streaks, badges, counts as goals, "AI", "Needs you", "Awareness", "Escalating", "quiet" for zero, Freeze §18 / M6 words
(busy-, calm-, peace-, interrupt-, "needed", "because").

## For later streams

Each stream appends its rows here (C-20+ dashboard, C-40+ areas/detail, C-60+ situations/threads/changes/archive,
C-80+ Home boundary), same columns. Known ones to expect: Situations list (:457), "Situation"/"Situations" on screen
(:458, :665), Threads grouping across kinds (AM-7; must stay an honest PROPOSED empty state), Changes (AM-6),
Archive (AM-5; never "handled" for passive dispositions, V4:78), Space pages' "{n} need attention" from Dio (AM-9,
W-19), Home NEXT/LATER moving to Dio (AM-4; AM-4′ not recommended).
