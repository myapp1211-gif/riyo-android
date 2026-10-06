# iOS handoff (2026-10-06): canonical names, locked Mio and Rio, Rio contract

From the Android side, for whoever builds `riyo-ios`. The Android side did **not** edit the iOS repo. Read-only scan of
`riyo-ios` at `87cb112`: no Swift user-facing strings use Spio/Srio/Trio yet; the old names and the superseded "need
Riyo less" lines appear in its documentation and in `reference/android-docs/` (copies of Android contracts).

## 1. Refresh these reference copies from the Android repo (`docs/`)

| File | Why |
|---|---|
| `RIYO_MASTER_CONTRACT.md` | Amendments **v1.6** (canonical names, navigation, Mio/Rio locked, Fio and Tio wording rules) and **v1.7** (Rio principle; "the user needs Riyo less" superseded) |
| `RIO_CONTRACT.md` (new) | The canonical Rio (Relationship Intelligence) contract |
| `CONTRACT_V4_OPEN_DECISIONS.md` | Decision log for v1.6, v1.7, Q8, PD-4, Mio K1–K4 |
| `CANONICAL_NAMES_AUDIT.md` (new) | What changed on Android and which internal names stayed |
| `MIO_SPEC_DRAFT.md` | K1–K4 resolved |
| `Q8_VALIDATION_PROPOSAL.md`, `Q8_MODERATOR_KIT.md` (new) | 2C-1 validation, decided |
| `PULL_MODE_DECISIONS.md` | PM-1…PM-13, amendments 1-A and 1-B (Android-specific mechanics; see §4) |
| `PHASE_3_BEHAVIOUR_PLAN.md`, `PHASE_4H_HOME_MOMENTS.md` | "Need Riyo less" lines marked superseded |

## 2. Product rules to mirror on iOS

- **Names users see (LOCKED):** Dio (Digital life), Fio (Attention), Lio (Real life), Mio (Money Intelligence), Rio
  (Relationship Centre), Tio (Total life). Never Spio/Srio/Trio. Internal code names may differ.
- **Navigation:** Dio · Fio · Lio · **Home** · Mio · Rio · Tio, Home in the middle. Settings through the Riyo Centre.
- **Mio and Rio are locked.** Calm screen, no data access, no digits, no currency, no sample content, no error styling.
  Android copy (use the same meaning):
  - Mio · Money Intelligence · "What's happening with my money?" · UNDER CONSTRUCTION · "Your money world will live here
    when it's ready." · "Mio is part of Riyo. Nothing is collected or shown here yet."
  - Rio · Relationship Centre · "Who matters in my life?" · UNDER CONSTRUCTION · "Your relationships will live here when
    they're ready." · "Rio is part of Riyo. Nothing is collected or shown here yet."
- **Tio** holds the living tree and the Life Mirror ("Your week"). Tree labels are plain observations: "More phone time",
  "Quieter phone", "Roots = Your rhythm", "Light in the roots = Quiet nights". No "calm/mindful", "rest" or "focus"
  verdicts.
- **Fio** is observational: "several short checks", never "distracted" or "wasted".
- **Rio principle (v1.7):** make time spent in Riyo meaningful and help turn it into real-life connection. Less time in
  Riyo is not a success metric; manipulation, streaks, guilt and pressure stay forbidden; default is no interruption.
- **Mio (when built, after Phase 2):** sealed, separately consented money evidence with amounts hidden by default; no
  location; no Mio notifications by default.

## 3. Suggested iOS checks (Android equivalents)

- A static test that no user-facing string contains Spio/Srio/Trio (Android: `CanonicalNamesTest`).
- A test that the tab order is exactly Dio, Fio, Lio, Home, Mio, Rio, Tio.
- A test that the Mio and Rio screens access no data store and render no digits or currency.

## 4. iOS reality to plan around

iOS gives apps no access to other apps' notifications. Dio's notification intelligence, Pull mode, "held for you" and
needs-you items from messaging apps cannot work on iOS as on Android. Fio's numbers would come from Apple's Screen Time
APIs, which allow showing reports but not freely reading the numbers. The iOS Home will lean more on Lio, people, life
moments and the calendar; this needs its own iOS design decision.
