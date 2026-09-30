# Home V3 — Attention Command Center: Validation (0.14.0)

Scope: see `HOME_V3_AUDIT.md`. No database changes, no new permissions, no network.

## What changed
- Home order: Header (Hello, Name · mode, compact Mode / History / Protection icon buttons) →
  Attention Center → urgent threads → collapsible "Waiting, not urgent" → Held quietly → Attention impact → Quick actions.
- The "Spaces · last 24 hours" grid is removed from Home (Spaces tab unchanged).
- Typed `HomeUiState` built by the pure `HomeUiModel.build` from the existing planner snapshot (`ui/HomeUiState.kt`).
- Attention Center sits on the brand sunrise landscape (RiyoLandscape; restored after owner feedback that the flat dark card lost the sunrise feel).
  A teal dot when quiet, a warm sun dot when active. No red badges. The `command*` tokens remain but are unused on Home.
- Held card appears only when real open Low/Noise items (plus mode-held items) exist, and says "held quietly".
- Impact card appears only with real facts: "N low-priority items stayed out of your attention today", and
  "Nm below your usual <day type> by this time" only when the Phase 3 baseline exists (shared `Baseline.byNowFromRollups`, also used by Srio).
  Nothing is described as saved, reclaimed or blocked.
- Quick actions are only the existing mode switches (Focus, Wind down, Back to Normal); the current mode is excluded.

## Automated evidence
- `HomeV3Test` (9 tests), all synthetic:
  - A×4 WhatsApp → 1 thread ("4 new messages");
  - A×2 + B×1 → 2 threads;
  - "Where are you? Call me.", an OTP, an amount, a merchant and a link never appear in `HomeUiState.strings`;
  - the quiet headline, with no held or impact cards and no "0 …" strings;
  - active headline counts;
  - held counts only open Low/Noise items;
  - impact time appears only with a baseline, with no "saved/reclaimed/blocked" wording;
  - quick actions and the protection state.
- `RiyoUiTest`: Home shows the Attention Center and no longer shows the "last 24 hours" Spaces grid. Existing lifecycle action tests are unchanged and pass.
- Full suite: 547 tests, 0 failures (6 opt-in tests skipped).
- Robolectric screenshots, light and dark, with synthetic demo data (`-PriyoScreens=true`), reviewed. A header subline duplication ("Hello" twice) was found and fixed.

## Real device (Oppo CPH2691, Android 16)
| Item | Result |
|---|---|
| Install 0.14.0 (versionCode 16) over 0.13.0 | Done, `Success`; data kept (no migration) |
| App process running after install, no crash-buffer entries | Done |
| Visual check of quiet/active Home on device | **Not done**: phone was dozing/in the owner's use window; screen not woken or captured |
| Thread grouping with real notifications | **Not verified on device** (covered by unit tests only) |
| Held / impact numbers vs. real data | **Not verified on device** |
| Mode quick actions on device | **Not verified on device** |
| Protection icon routes (Privacy / Access) | **Not verified on device** |
| Dark theme on device | **Not verified on device** |

The remaining items need a hands-on pass by the phone's owner. No notification content was read for this report.
