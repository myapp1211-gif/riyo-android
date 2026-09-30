# Phase 2B: custom Spaces, personal rules, personalization

Validation report. Plan: `docs/PHASE_2B_PLAN.md`. Previous phase: `docs/PHASE_2_MVP_VALIDATION.md`.

| | |
|---|---|
| **Version** | 0.4.0 (versionCode 4) |
| **Build** | **PASS**: clean `./gradlew :app:assembleDebug :app:testDebugUnitTest`, no compiler warnings, no-INTERNET guard passed |
| **Tests** | **180 run: 179 passed, 0 failed, 1 skipped.** The skipped one is the opt-in real-DB check; it **passed** on two real phone copies (see *Migration*). |
| **New tests** | 45 (135 before Phase 2B) |
| **Database** | Room **v4** (was v3), one additive migration `MIGRATION_3_4` |
| **Migration** | **PASS** in JVM tests and on copies of real phone databases. **On-device upgrade 0.3 → 0.4: NOT YET TESTED** (the phone was disconnected; see *Real-device validation*) |
| **APK** | `C:\Users\user\Desktop\Riyo\Riyo\app\build\outputs\apk\debug\app-debug.apk` (~17 MB) |

## Schema changes (v3 → v4)

| Change | Why |
|---|---|
| New table `spaces` (id, name, icon, accent, sortOrder, enabled, createdAt, updatedAt) | User-created Spaces. Ids are `custom:<uuid>`, stable forever. **Default Spaces are not stored here**: they stay the `Category` enum with their canonical names (FINANCE, WORK, …). |
| `notifications.overrideSpace` (nullable) | The user's per-item choice, remembered apart from the derived effective Space, so turning a Space off and on again restores exactly where the user put things. Backfilled from 0.3 manual moves (`categorySource = 'OVERRIDE'`). |
| No other changes | `rules.targetSpace`, `rules.category` and `corrections.toSpace` were already TEXT and may now hold a `custom:` id. No existing row is rewritten except the backfill. |

## Custom Space behaviour

The key design choice separates *where an item lives* from *what it is*:
- **Effective Space id:** where the item lives. Used by Home, Spaces, Digest, Space mute and Move to Space.
- **Scoring category:** what Riyo understands the item to be. For a custom Space this stays Riyo's classification, so an SBI debit moved into "Investments" is still parsed as money, scored as money, and protected by the safety floor.

| Action | Result |
|---|---|
| Create | Name + icon + colour. Names are checked: blank, too long, duplicate of your Space, or duplicate of a default Space or its alias ("Finance" → "Money is already one of Riyo's Spaces"). |
| Rename, change icon/colour, reorder (↑↓) | Id unchanged; everything that points at the Space keeps working. |
| Turn off | Reversible. Items go back to where Riyo (or another rule) would put them; per-item choices and rules are kept and apply again when turned back on. New items don't go to a disabled Space. |
| Delete | **No notification or History is deleted.** Items are re-filed deterministically: override cleared → sender rule → app rule → Riyo's choice. Rules and mutes pointing at the Space, and learning about it, are removed. Default Spaces can't be deleted. |
| Move to Space | The dialog lists "Your Spaces" after the defaults. |
| Home, Spaces tab | Custom Spaces use the same card (state + highlights such as "₹45,000 debited · Card payment due tomorrow"), after the defaults, in the user's order. Home still shows only Spaces with activity in the last 24 h. |
| Space detail, Digest | Work the same for custom Spaces (search, filters, Mute Space; Digest sections after the defaults). |

## Rule precedence (tested: `RulePrecedenceTest`, `MoveToCustomSpaceTest`)

**Space** (first match wins):
1. Item override
2. Sender rule
3. App rule (newest wins among equals)
4. System classifier

A target that was deleted or is disabled is skipped. Learning never moves anything by itself.

**Priority:** base (scoring category) + factors + learned behaviour → OTP cap → most specific Mute/Prioritize → **safety floor**. Space mutes and "ignore this type" match where the item **lives**: "Mute Shopping" no longer touches an Amazon item you moved into "Deals", and "Mute Deals" does.

The classifier is never modified: `systemCategory` is always its answer; `categorySource` is SYSTEM, RULE or OVERRIDE. The brief's "USER_OVERRIDE" is the existing canonical name `OVERRIDE`.

## Learning behaviour (tested: `LearningVsRuleTest`)

- Repeated moves of an app to the same Space (default or custom) **ask** after 3: "You've moved Amazon to Deals 3 times. Always put it there?", with **Always** / **Not now**.
- Nothing is created without **Always**. "Not now" is remembered and never asked again for that app and Space.
- If you already gave an explicit rule for that app, Riyo does **not** suggest a different Space. A rule Riyo only learned may be revisited, with your OK.
- An explicit rule replaces a learned one for the same app.
- Explanations:
  - "Moved to Finance because you asked Riyo to always move Amazon here."
  - "Moved to Shopping based on your previous choices." (learned)
  - "You moved this to Clients. Riyo had put it in Work."

## Safety-floor validation (tested: `SafetyFloorTest`, plus the existing `PersonalLearningTest`)

A suspicious transaction, a failed payment and a security alert all stay **≥ Important** when:
- the item is moved into a muted custom Space;
- its app is muted;
- "ignore this type" applies;
- learning is strongly negative.

Only muting that exact sender silences them. Moving into a custom Space never changes what an item *is*. The Rules screen states this under every mute.

## Personalization UI

- **Settings → Personalization:** Spaces · Rules · Learning · App rules.
- **Spaces:** your Spaces (on/off switch, ↑↓, edit, delete with an explanation) and "Create Space"; Riyo's Spaces are listed read-only.
- **Rules:** every rule as a plain sentence ("Amazon → Investments", "Keep Instagram quiet", "Always surface Amma (WhatsApp)"), grouped as *Where things go* / *What gets attention* / *Not collected*, each removable, learned ones marked. No automation builder.
- **Spaces tab:** "+ New Space".

## Tests added (45)

| Suite | Tests |
|---|---|
| CustomSpaceRepositoryTest (Robolectric, in-memory Room) | 7: create, fallback icon/colour, rename + duplicates, default/alias collisions, appearance, reorder, disable/delete |
| SpaceDeletionTest | 5: notifications kept, fallback to Riyo's choice, rules/mutes removed, next rule applies, disable reversible, new items skip disabled |
| CustomSpaceMigrationTest | 3: v3 → v4 keeps every row and remembers 0.3 moves; the app reads it with default Spaces intact; full v2 → v4 chain |
| MoveToCustomSpaceTest | 5 |
| RulePrecedenceTest | 7 |
| LearningVsRuleTest | 6 |
| SafetyFloorTest | 6 |
| HomeCustomSpaceTest | 6: order, meaningful summary, effective-Space grouping, quiet state, Digest sections, plain rule sentences |

## Migration

| Check | Result |
|---|---|
| `CustomSpaceMigrationTest` (schema validation, v3 → v4 and v2 → v4) | PASS |
| App opens a migrated v3 DB via Room + DAOs + mappers | PASS |
| Opt-in check on a **copy** of the phone's real v3 DB (0.3.0) | PASS: notifications 83 → 83, rules 0 → 0, behavior 39 → 39 |
| Opt-in check on a **copy** of the phone's real v2 DB (0.2.0), full chain | PASS: 82 → 82, 0 → 0, 39 → 39 |
| **On-device install of 0.4.0 over 0.3.0** | **Not tested yet**: the phone was not connected during this phase |

## Real-device validation

**Not done for Phase 2B.** No custom-Space behaviour, UI screen or on-device upgrade has been seen on the phone yet. What is verified is the JVM tests and the upgrade of real databases pulled earlier from the phone (on copies, on the PC). To finish:

1. Plug in the phone. I'll pull a pre-upgrade copy, `adb install -r` 0.4.0 (data kept), then pull again and compare counts. The expected result is identical counts, `user_version` 4 and an empty `spaces` table.
2. On the phone: Settings → Spaces → create a Space → move one notification into it → check Home/Spaces → delete the Space and check the notification returned.

## Known limitations

- **Default Spaces** can't be renamed, reordered, hidden or deleted. Custom Spaces are ordered among themselves, after the defaults.
- **Insights and Diagnostics "by Space"** still count by Riyo's classification, not by custom Space.
- **The Learning screen's rule list** names custom-Space rules generically ("Always in a Space"). The new Rules screen names them properly.
- **Suggestions are per app**, not per sender.
- **Name collisions** use a fixed alias list (e.g. Finance, Banking, Bank → Money). An unusual synonym is allowed as a custom Space.
- **UI verification:** the new screens compile and are wired up, but none has been checked on a device yet.

## Recommended next step

1. **Finish 2B-10 on the phone** (install over 0.3.0, compare counts, walk through create/move/delete once).
2. **Then keep using Riyo for several days** with a few real custom Spaces (e.g. Investments, Family, Job Search), and pull the data for review.

**Phase 2C should wait for that evidence.**

**Proposed Phase 2C (context), not started:**
- `ContextMode` (Normal / Work / Focus / Sleep / Weekend) as a `ScoringContext` input with an explicit ModeFactor. The safety floor sits above modes.
- Quiet collection with a "While you were in Focus" Digest.
- A manual mode chip first, schedules second. No DND control.
- Tested like 2B: pure factor tests, NOW flood-guard interaction, safety floor under every mode.
