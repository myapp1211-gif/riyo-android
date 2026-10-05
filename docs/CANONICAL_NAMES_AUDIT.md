# Canonical names audit: Dio · Fio · Lio · Mio · Tio (2026-10-06)

Against the owner's "Canonical product vision + five intelligence systems + Mio locked state" prompt. Audit only: no code
changed. Counts are user-facing string literals in `app/src/main`.

## 1–9. Current state

| # | Question | Finding |
|---|---|---|
| 1 | Dio | **Internal only.** `evidence/EvidenceModel.kt` `Domain.DIO`, consent `COLLECT_DIO`, Phase 2 docs (2A plan §1: notifications, events, relay, obligations, ledger). 0 user-facing strings |
| 2 | Fio | **Internal only.** `Domain.FIO`, Mirror templates C4/C5 (`domain/mirror/Mirror.kt`). 0 user-facing strings |
| 3 | Lio | **Aligned.** Tab, screen, Moments (2B-lite), prompts: 33 strings in 11 files |
| 4 | Mio | **Internal only, reserved.** `Domain.MIO` exists; nothing may publish under it (`EvidenceSchema`: "MIO is reserved"). `docs/MIO_SPEC_DRAFT.md` (K1–K4 open) |
| 5 | Tio | **Internal only.** 2C-1 Life Mirror ("Your week", built, on the phone in 0.40.0) is Tio's first expression (PHASE2C1_PLAN §1). 0 user-facing strings |
| 6 | Spio / Srio / Trio | **User-facing everywhere.** Bottom bar `RiyoApp.kt:97-100` (Spio, Srio, Lio, Trio); Spio 11 strings / 9 files; Srio 25 / 13; Trio 34 / 13 (onboarding, privacy centre, settings, access, Home glimpses, Lio, Trio screens). Contract v1.5 #16–18 made these the product names |
| 7 | Mio route/screen | **None.** No route, no screen, no entry point |
| 8 | Fake Mio data | **None in the app.** (The Shore/Valley design mockups contain sample money rows; they are mockups only, never shipped) |
| 9 | Home and the five systems | Home shows a Spio · Srio · Lio · Trio "life signal" row (`HomeGlimpses.kt`, `GlimpseKind`). No Dio/Fio/Mio/Tio names; Mio absent |

## 10. Already aligned with the Shore / Valley philosophy

Pull mode (noise held, only what matters reaches you; dashboard counts only), priority-always-alerts, the living sky on
Home (`RiyoSky`), visibility honesty ("missing is not zero"), Mirror coverage rules, no scores/streaks/likes, Lio
user-confirmed Moments, the language policy tests (no judging words).

## Conflicts with earlier owner decisions (need a ruling)

| # | Conflict |
|---|---|
| C1 | **Trio vs Tio.** Phase 2A owner answer: "Trio and Tio separate; Trio not renamed" (`CONTRACT_V4_OPEN_DECISIONS.md` 286, `PHASE2A_PLAN` §6). The new prompt says no user-facing Trio. Removing the name needs a decision on what the living-tree tab becomes |
| C2 | **Trio's leaf states** include interpretive labels ("Calm / mindful", "High attention", "rest", "focus") that the new Fio/Tio rules forbid ("never conclude distracted…"). Renaming Trio to Tio as-is would put those words under Tio |
| C3 | **Srio contents** include experiments, habits, forecasts and "Riyo noticed" suggestions; the prompt defines Fio as observational. Renaming is fine; whether these stay under Fio is a scope question |
| C4 | **Life Mirror** is called "future" in the prompt, but 2C-1 is built and VALIDATION READY (first Mirror Mon 12 Oct). Assumed: keep it as is |
| C5 | **Design direction.** The prompt cites the Shore; on 2026-10-06 the owner approved the Valley scene (layout later). Assumed: Valley stays; Shore is the product metaphor (sky / sea / shore) only |
| C6 | **Contract v1.5 #16–18** name the tabs Spio/Srio/Trio. A v1.6 amendment is needed to make Dio/Fio/Lio/Mio/Tio the user-facing names |

## 11. Terminology-only changes (safe once C1/C6 are ruled)

- Bottom bar labels and screen titles: Spio → **Dio** "Digital life"; Srio → **Fio** "Attention"; Trio → per C1.
- Onboarding, privacy centre, settings, access rationale, Home glimpse labels, Lio cross-links: same mapping.
- Tests asserting the old names (`RiyoUiTest`, language/naming tests) updated to the new names; a static test that no
  user-facing string contains Spio/Srio/Trio.
- **Internal names kept** (no architectural renaming): routes `spio`/`srio`/`trio`, `SpioScreen`, `SrioScreen`,
  `TrioScreen`, `GlimpseKind.SPIO…`, `domain/life/*`, `Space*` model. Reported, not renamed.

## 12. Scope expansion (not terminology)

- **Mio locked screen + entry point** (new route and screen; small, but new UI). No data source, no repository access, no
  amounts, no ₹0, calm copy: "Mio · Money Intelligence · What's happening with my money? · Under construction · Your
  money world will live here when it's ready."
- Where Mio appears (6th tab vs Riyo Centre / Home) is a product decision (D2).
- Any change to Trio's content (C2) or Srio's features (C3).

## Proposed plan (after the rulings)

1. Contract v1.6 amendment text (names, Mio locked state, Trio/Tio ruling) for owner approval.
2. Terminology commit: user-facing strings + tests; internal names untouched.
3. Mio locked screen commit: route, screen, entry point; static test that the Mio screen reads no data and shows no
   currency or numbers.
4. Version 0.42.0, full gate (unit, lint, assemble, androidTest assemble), emulator UI check of every tab and Mio.
5. Install only on "install", after the reliability re-measurement and 0.41.0 install sequence.
