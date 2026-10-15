# DIO V1 design prototype

**Status: PROTOTYPE / PROPOSED.** Built under owner decision OWNER-DIO-PROTOTYPE-1015 (with OWNER-DIO-SUNDAY-BRIEF-1015
and OWNER-DIO-PROTO-REFS-1015) to settle **D4**, the DIO V1 design artifact. The signed spec
`docs/DIO_V1_CANONICAL_SPEC.md` rev 2.6 (sha256 `e5b9b59d…7fbd65c7`) is untouched and stays authoritative.

- Branch `dio-prototype` (worktree `riyo-dioproto-wt`), based on `main` at `cc2630f`. **Never merged to main, never
  installed on the phone.** Review happens on the emulator only.
- No change to the database schema or migrations, permissions, notification ingest, relay, Attention/priority engines,
  IngestPolicy, retention or contracts. The prototype reads existing flows through a thin read-only adapter
  (`ui/dio/DioPrototypeData.kt`); it writes nothing and logs nothing.
- Real data only. Where a concept has no data, the screen says so plainly; it never invents an item.
- Every surface or line outside rev 2.6 shows a small **Prototype** marker and has an entry in
  [PROTOTYPE_CONFLICTS.md](PROTOTYPE_CONFLICTS.md) with the amendment it would need.

## How to navigate

| Where | How you get there | Built by |
|---|---|---|
| Dio landing ("Your digital world, at a glance.") | Dio tab | foundation (this stage) |
| The current Dio (rev 2.6), for side-by-side review | landing footer: "Open the current Dio (signed rev 2.6)" (`dio/classic`) | unchanged |
| Deep dashboard inside DIO | landing: "Explore your digital world" (`dio/explore`) | dashboard stream (stub today; lists the rev 2.6 Explore destinations) |
| An area | touch a place on the world (`dio/area/{id}`) | areas + detail stream (stub today; links to the current area page) |
| Situations / Threads / Changes / Archive | landing tiles (`dio/situations`, `dio/threads`, `dio/changes`, `dio/archive`) | concepts stream (stubs today) |
| An item in progress | landing "In progress" row → existing item detail (rev 2.6 "Situation Detail" mapping) | existing |
| Home | Home tab, through `ui/dio/home/PrototypeHome.kt` (today: the shipped Home, unchanged) | Home-boundary stream |

The bottom bar is unchanged. Prototype screens below the landing hide it and have a Back button, like every other
secondary Riyo screen; Back returns to the landing, and reselecting the Dio tab returns to its root.

## Documents in this folder

| File | What |
|---|---|
| `README.md` | this page |
| [`DIO_VISUAL_SYSTEM.md`](DIO_VISUAL_SYSTEM.md) | tokens, surfaces, icons, motion, accessibility rules |
| [`DATA_MAP.md`](DATA_MAP.md) | audit: what real data exists for each DIO concept, and where |
| [`PROTOTYPE_CONFLICTS.md`](PROTOTYPE_CONFLICTS.md) | every surface/line outside rev 2.6, the lines it conflicts with, amendment candidate wording |
| [`FILES.md`](FILES.md) | new/changed files and the file ownership plan for the parallel streams |

Reserved for later stages (assembled by Master): `WALKTHROUGH.md` (emulator walkthrough), `screenshots/` (every
surface, light and dark), `REV_2_7_PROPOSAL.md` (proposed rev 2.7 changes), `D4_DESIGN_ARTIFACT.md`.

## Inputs used

- Owner direction (ledger rows above). No owner concept images reached this stage (Master, OWNER-DIO-PROTO-REFS-1015);
  if they arrive, the visual system is the place to absorb them.
- `docs/design/home-valley/` (approved Gate 8 Home visual language: calm.png, night.png, icons.png,
  riyo-valley-v2.html): warm sand/cream canvas, soft hills, rounded cream surfaces, restrained teal/olive/sun accents.
- `docs/RIYO_DESIGN_SYSTEM.md`, `docs/RIYO_ICON_SYSTEM.md`, `ui/theme/Tokens.kt`, `ui/design/RiyoIcons.kt`.
- The rev 2.6 Dio tab (`ui/screens/SpioScreen.kt`, `SpioMapUi.kt` Digital Orbit, `SignalUi.kt`) as the baseline.
- Phase 3 wording review `riyo-ios/docs/phase3/DIO_V1_WORDING_REVIEW_2026-10-12.md` (W-01…W-87; Freeze §18 + M6
  banned words) and Master's read-only audit `riyo-ios/docs/master/DIO_PROTOTYPE_AUDIT_2026-10-15.md` (AM-1…AM-9).
