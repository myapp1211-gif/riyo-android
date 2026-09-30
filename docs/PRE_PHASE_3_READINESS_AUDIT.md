# Riyo — Pre-Phase-3 Readiness Audit

Audited at commit `cf8078d`: 0.7.0, Room v6, 344 tests (0 failed, 2 opt-in skipped).

**Baseline correction.** The brief assumes 0.3.0 and Room v3. The repository already contains:
- Phase 2B: Spaces and personal rules.
- Phase 2C: attention modes.
- 2C V2:
  - people, conversations and message meaning;
  - Apps & notifications.
- Phase 3 readiness:
  - event threads (several notifications linked to one real-world event), one Attention item per event;
  - Hinglish words for time and urgency;
  - safe actions, reminder and interruption *policy*.

This audit covers what is still missing on top of that.

Each area is marked:
- **A** implemented
- **B** partial
- **C** missing
- **D** needs architectural improvement
- **E** keep unchanged

| # | Area | Status | Evidence / gap |
|---|---|---|---|
| 4 | App-level settings | **A** | Settings → Apps & notifications: a dynamic list with search, Priority / Normal / Quiet / Ignore, and "people and conversations with their own settings". |
| 5 | Sender intelligence | **A** | Person rules per app, which win over app rules. A prioritized person does not make a promotion important. |
| 6 | Conversations | **A** | `Conversation` is derived; conversation rules come first; groups are never low priority by default; a work-named group gets a boost. |
| 7 | Message intelligence | **A** / **B** | Small talk, routine notices, occasions, plan changes, requests, English + Hinglish time/urgency. **Gap:** Hinglish money phrases ("payment fail ho gaya", "paise kat gaye", "refund aa gaya"). |
| 8–10 | Event intelligence, grouping | **A** / **B** | `EventThreads`: stages per kind; linked by app + kind + identifier + time window; the newest update stands for the event; older ones stay in History. **Gaps:** the same debit arriving from SMS, the bank app and email is not merged across apps; there is no ride "started" stage. |
| 11 | Event state vs lifecycle | **A** / **E** | `EventStage` (with terminal stages) is separate from the lifecycle OPEN/HANDLED/DISMISSED/EXPIRED. Keep it that way. |
| 12 | "Why is this here" | **B** | Reason-based ("Your driver is arriving"). **Gap:** no event context ("Active ride · 3 updates"). |
| 13 | "Why wasn't this shown" | **B** | Users get up to 3 reasons for quiet items, and Details lists the engine's reasons. **Gap:** no ordered decision chain covering app, person, conversation, meaning, event, mode and result. |
| 14 | Which rule won | **C** | Only the winning rule is recorded; rules that matched and lost are invisible. |
| 15 | Quiet vs Ignore | **A** | The app sheet explains each treatment; the engine applies QUIET as a soft rule and MUTE as Ignore; the safety floor holds. |
| 16 | Controls on the Home card | **B** | Only Handled and Not important. Pin, Move to Space and person/conversation priority are on the detail screen only. Remind me and snooze don't exist. |
| 17 | Personal attention profile | **C** | The counts exist only in Diagnostics. |
| 18 | Learning | **A** / **B** | Learned from apps, people, conversations, ✓, 👍/👎, opens, swipes and Move to Space, with yes/no suggestions. **Gap:** pinning isn't learned from. |
| 19 | Modes | **A** / **E** | Five modes; they apply after priority; conversation-aware; no DND control. |
| 20 | Time of day | **B** | Only a late-night penalty for low-value items. **Gap:** work hours / evenings. |
| 21 | Noise fingerprinting | **B** | Promotions, social activity, OTPs and bursts. **Gap:** notifications that repeat the same template and that the user never acts on; noise counted by kind in Diagnostics. |
| 22 | Reminders | **B** | `Reminders.suggestTime` and `ReminderRequest` exist. **Gap:** nothing is stored, and there is no Remind me / Snooze in the UI. |
| 23 | Riyo's own notifications | **B** / defer | `InterruptionPolicy` exists. Posting notifications is Phase 3. |
| 24 | Actions | **A** (foundation) | `SafeActions` and `ForbiddenAction`; opening the source app works. |
| 25 | Hinglish / Indian SMS | **B** | Bank sender codes, ₹/Rs/INR, Hinglish time and urgency. **Gap:** money phrases. |
| 26 | Privacy | **A** / **E** | No INTERNET, counts-only diagnostics, redaction respected. **Gap (hardening):** the database isn't encrypted at rest. |
| 27 | Database | **A** | v6, additive migrations tested against real snapshots. |
| — | Measuring accuracy | **C** | No way to label "this should have been NOW / quiet" and measure Riyo against it. |
| — | History of rule changes | **C** | No log of rule changes, so no undo. |
| — | Listener health | **C** | Nothing notices when Android disconnects the listener. |
| — | Battery optimisation | **C** | Not explained or linked. |
| — | Onboarding "who matters" | **C** | Personalisation starts empty. |
| — | Quick Settings tile | **C** | Modes can only be switched on Home. |
| — | Export / import of rules | **C** | Rules are lost on reinstall. |
| — | Contacts | **C** | Riyo can't tell a saved contact from an unknown number. |

## Minimal plan (implementation order)

### 1. Understanding (no schema)
- A ride *started* stage.
- Hinglish money phrases.
- The same transaction merged across apps: a debit or credit with the same amount within 30 minutes, from SMS, bank app or email.
- Event-aware explanations.
- A light work-hours factor. It only applies when Riyo knows the day, and rules still win.
- Repeated-template noise, using the app's own history: at least 5 repeats never acted on gives −10. It is never applied to safety items, events or pinned items.
- Pinning counts as "useful" for learning.

### 2. Diagnostics (pure)
`DecisionTrace` rebuilds the ordered decision chain from the existing engine pieces, not a second engine:
- app;
- person;
- conversation;
- every matching rule, with the winner and the ones that lost;
- meaning signals;
- event stage and whether an older update was replaced;
- safety floor;
- mode;
- bucket;
- result.

It is shown in the detail screen's developer Details. Diagnostics also gets noise counted by kind, and accuracy against your labels.

### 3. Room v7 (additive)
- A `reminders` table (remind at a time, or snooze until a time).
- A `notifications.expectedLabel` column for your labels.
- A `rule_log` table for rule history and undo.
- Migration tests v6→v7 and v2→v7, and a check against a real snapshot.

### 4. Reminders and snooze inside Riyo
- A due reminder brings the item to the top of NOW, even when it's only Useful.
- A snoozed item leaves Attention until its time, then comes back to NOW.
- Neither is a lifecycle state.
- Posting a phone notification when a reminder is due is Phase 3.

### 5. UI
- Home card menu: keep in Attention, remind me, snooze, move to Space, prioritize person/conversation, open the app.
- Attention profile screen, with "who matters" (people and apps you've already seen).
- Rule history with undo.
- Label chips on the detail screen.
- A health card when notifications stop arriving, with a Reconnect button.
- A link to battery settings.
- A Quick Settings tile that cycles the mode.
- Export and import of rules (no message content).
- Optional contacts: READ_CONTACTS, off by default, only to know whether a sender is a saved contact.

### 6. Privacy hardening
Opt-in database encryption with SQLCipher and a key held in the Android Keystore. It is reversible and **off by default**. While it's on, the adb pull validation tools can't read the database; the switch says so.

### 7. Out of scope (Phase 3)
- Riyo posting its own notifications, and alarms.
- Calendar and call actions.
- On-device models.
- Anything that pays, approves or replies.
