# Phase 2B v2: validation

Refinement of Phase 2B to fit the UI reviewed on the device. Plan: `docs/PHASE_2B_V2_PLAN.md`. The Phase 2B docs are unchanged.

| | |
|---|---|
| **Version** | 0.4.1 (versionCode 5) |
| **Build** | **PASS**: clean `./gradlew :app:assembleDebug :app:testDebugUnitTest`, no compiler warnings, no-INTERNET guard passed |
| **Tests** | **194 run, 194 passed, 0 failed** (with `-PriyoRealDb` pointed at today's phone snapshot, so the opt-in real-DB test ran too). Without it: 193 passed, 1 skipped. |
| **New/extended tests in v2** | +14 (180 → 194): `AppRuleTest` (7, new); extended `CustomSpaceRepositoryTest` (+2), `MoveToCustomSpaceTest` (+2), `LearningVsRuleTest` (+2), `RulePrecedenceTest` (+1). `HomeCustomSpaceTest` gained a status-line check. |
| **Database** | **v4, unchanged in v2**: no new fields were needed |
| **Migration** | **PASS**, including the real **on-device upgrade 0.3.0 → 0.4.1** |
| **APK** | `C:\Users\user\Desktop\Riyo\Riyo\app\build\outputs\apk\debug\app-debug.apk` |

## 1. What Phase 2B already had (kept)

- Custom Space model and CRUD.
- Two-layer Space: `systemCategory` / effective `category` / `categorySource` / `overrideSpace`.
- `SpaceResolver` precedence.
- Space rules in their own lane.
- Space mutes matching the effective Space.
- Learning suggestions (never automatic).
- The safety floor.
- Custom Spaces in the summaries and the Digest.
- Room v4 migration.

## 2. What v2 changed

| Area | Change |
|---|---|
| **Settings** | Back to the reviewed baseline: Privacy Center · App rules · Learning & preferences · Insights · Notification access · Diagnostics. The Phase 2B "Personalization" section and its separate Spaces and Rules screens were **removed**. |
| **Create Space** | A **"+ Create Space" card in the Spaces grid**, the same card style, after Riyo's Spaces and yours. Dialog: **name + icon**; the colour is picked automatically. |
| **Custom Space management** | On the Space's own screen (⋮): Rename or change icon, Move earlier, Move later, Delete Space. Riyo's Spaces have no such menu. |
| **Move to Space** | Two light steps. First pick a Space. Then choose **This notification only** / **Future notifications from ‹app›** / **Future notifications from ‹sender›** (shown when there is a sender). |
| **App rules** (existing screen) | Each app shows one line ("Always in Shopping · Prioritized", "Muted", "Not collected", "Riyo decides"). Tapping opens an **App rule** sheet: Space · Attention (Normal / Prioritize / Mute) · Collection (Collect / Don't collect) · status · Remove rule. |
| **Learning & preferences** (existing screen, original name) | **Suggestions** (Always do this / Not now, across all apps) · **Your rules** (plain sentences, removable) · **Learned patterns** ("You often move Zepto to Shopping (4 times)" plus the existing opens/swipes learning). |
| **Space cards** | The status says "2 things need attention" rather than a generic label. |

## 3. Files changed (v2)

25 files, +966 / −485 (`git diff --stat 3149fb3 HEAD`).

- **New:** `domain/engine/AppRules.kt`, `ui/screens/AppRulesScreen.kt`, `ui/screens/SpaceEditor.kt`, `test/.../AppRuleTest.kt`.
- **Removed:** `ui/screens/PersonalizationScreens.kt`.
- **Changed:** `NotificationRepository`, `SpaceLearning`, `Attention`, `ViewModels`, `LearningScreen`, `MoveToSpace`, `SpacesScreen`, `SettingsScreen`, `HomeScreen`, `NotificationDetailScreen`, `RiyoApp`, `Daos`, plus the tests listed above.

## 4. Custom Space behaviour

- **Create / rename / reorder / delete** from the Spaces tab and the Space's own screen.
- **Delete** never removes notifications, History or attention states, and never changes `systemCategory`. Items fall back deterministically (sender rule → app rule → Riyo's choice). Rules, per-item choices and learning that point at the deleted Space are removed.
- **Riyo's Spaces** (Money, Work, Personal, Social, Shopping, Entertainment, Travel, Calendar, News, Other) can't be deleted. Their names and aliases (e.g. Finance and Banking for Money) are refused as custom names, so there are never two identical-looking Spaces.
- **Appearance:** custom Spaces use the same card, the same Space screen and the same summary engine. They appear on Home only when active, like any Space.

## 5. Personal rules and precedence

- **Space:** item override → sender rule → app rule → learned rule (exists only after *Always do this*) → system classifier. Tested, including that a learned rule sits below sender rules and item overrides.
- **Priority:** scoring → learned behaviour → explicit Mute/Prioritize → **safety floor**.
- **Explanations:**
  - "Moved to Shopping because you asked Riyo to always move Zepto here."
  - "Moved to Shopping based on your previous choices."
  - "You moved this to Clients. Riyo had put it in Personal."

  No `categorySource` or other internal terms appear in normal UI.

## 6. Learning behaviour

- Moves are counted per app and Space.
- From 2 moves Riyo *shows* a pattern; from 3 it *asks*.
- **Only "Always do this" creates a rule.** "Not now" records the decline and creates nothing.
- Riyo never suggests against a rule the user set explicitly.

## 7. Safety floor

**Unchanged, and regression-tested through the new entry point.** An App rule sheet **Mute** on the whole SMS app (moved into a custom Space) still leaves possible fraud, failed payments and security alerts at ≥ Important, while ordinary SMS are muted as asked. The Mute choice in the sheet says so on screen.

## 8. Real-device validation (Oppo CPH2691, Android 16)

| Check | Result |
|---|---|
| Pre-upgrade snapshot (0.3.0, DB v3) | 110 notifications, 7 Not important / 103 Open, rules 0, behaviour 48, 7 👎, 2 shade reactions |
| `adb install -r` 0.4.1 over 0.3.0 | Success; notification access still enabled |
| Post-upgrade snapshot | **DB v4**; notifications 110 (same ids), states 7 / 103, behaviour 48, 👎 7, reactions 2, `spaces` 0, no overrides: **identical** |
| Crash log | Empty |
| Home on 0.4.1 with real data | Renders: Spaces grid with states and highlights (screenshot) |
| **Interactive walkthrough** (Spaces tab Create card, create / move / delete, App rule sheet, Learning & preferences) | **Not done.** I stopped because the phone was **in use on a call**, and my taps were scrolling the screen. These screens are verified only by compilation and JVM tests so far. |

## 9. Known issues

- **Business SMS read as personal messages:** SMS from business senders ("Message from Zepto", "VM-SCMCS-S") still show in Personal as messages from a person. The classifier was deliberately **not** changed; the fix is the user's correction: *Move to Space → Shopping → Future notifications from this sender*.
- **UI checks outstanding:** the new screens haven't been seen on the device yet (see §8).
- **Riyo's Spaces are fixed:** they can't be renamed, reordered or hidden.
- **"By Space" counts:** Insights and Diagnostics count by Riyo's classification, not by custom Space.
- **Per app only:** suggestions and the App rule sheet work per app. Sender-level rules are made from Move to Space and shown and removed in Learning & preferences.

## 10. Recommended next step

1. When the phone is free, finish the walkthrough, which takes a few minutes:
   - Spaces → *Create Space* → create one (e.g. "Investments").
   - Open a "Message from Zepto" item → *Move to Space* → Shopping → *Future notifications from this sender*.
   - Settings → *App rules* → an app → change Space or Attention.
   - Settings → *Learning & preferences*.
2. Use it for several days and pull the data for review.
3. **Phase 2C (context modes) should start only after that.** It stays unstarted: ContextMode as a scoring input under the safety floor, quiet collection with a post-mode Digest, a manual mode chip first, no DND control.
