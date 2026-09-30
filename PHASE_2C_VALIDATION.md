# Phase 2C — Validation (context / attention modes)

Build: **0.5.0 (versionCode 6)** · Room **v5** · no INTERNET permission (`verifyNoInternet` passes).
APK: `app/build/outputs/apk/debug/app-debug.apk`.

## Automated

`./gradlew :app:assembleDebug :app:testDebugUnitTest` → **233 tests, 0 failures, 1 skipped**. The skipped one is the opt-in real-DB migration, which needs `-PriyoRealDb` and was run separately (below).

| Test class | Covers |
|---|---|
| ModeRepositoryTest (5) | Default NORMAL. Mode and `since` survive a restart (fresh DataStore on the same file). Re-selecting a mode is not counted as a change. Per-Space treatments persist and can be reset. Normal can't be adjusted. |
| ModePriorityTest (8) | Precedence: Normal → safety → pin → time-sensitive → Prioritize rule → Space treatment. Work brings work requests forward. |
| ModeSpaceTest (5) | Default treatment table. User adjustments. Custom Spaces use the Other column. |
| ModeSafetyFloorTest (3) | Suspicious activity, failed payments and security alerts surface in every mode, including Sleep. |
| ModePersonalRuleTest (4) | Prioritize comes through (waits in Sleep). Mute and Move are unchanged by modes. |
| ModeQuietTest (5, repo level) | A held item is stored with `modeAtArrival` and `heldByMode`, stays OPEN, is never dropped, and shows in History (All and Kept quiet). The Digest "While you were in Focus" card shows counts only. The quietedByMode, surfacedDespiteMode, overridesAfterMode and modeChanges counters work. |
| ModeNowFloodTest (2) | The NOW limit of 3 still holds; safety items stay exempt. |
| ModeLifecycleTest (4) | Still exactly four states. Quiet is a treatment, not a state. Switching back to Normal restores the items. |
| ModeMigrationTest (3) | v4→v5 keeps custom Spaces, per-item overrides, rules that target a custom Space, corrections, behavior, states and daily_stats. New columns default to NORMAL / not held / 0. The full v2→v5 chain works. |

All 194 tests from before Phase 2C still pass unchanged: in Normal mode, behavior is identical to before.

## Real device (Oppo CPH2691, Android 16) — what was actually done

- **Migration against a real snapshot:** a DB pulled from the phone (v4, 125 notifications) passed the opt-in real-DB migration test with before = after (notifications 125, rules 3, behavior 51).
- **Upgrade install:** `adb install -r` took the phone from 0.4.1 to 0.5.0 and the app launched. A second DB pull after launch shows user_version **5**, and the counts, states, sources, feedback and reactions are identical to before. All 125 rows are `NORMAL` and not held.
- **Home:** the "Normal ▾" mode chip shows under the greeting (screenshot taken, kept outside the repo).
- **Not yet done on the device:** switching modes (Normal → Focus → Normal), the confirmation message, the waiting-quietly line, the Digest card and the Attention & modes screen. The phone was on a call during the walkthrough, so I stopped using its screen. These are covered by the automated tests but **not** validated on the device.

## Known limitations

- The Digest card names only the mode that held back the most in the window. If several modes held items back, the others aren't named, but all held items are still counted in its total.
- `heldByMode` records the treatment at arrival. If the user changes a Space's treatment later, items already stored keep their original label.
- Modes act only inside Riyo. Riyo does not silence the phone or control Do Not Disturb.
