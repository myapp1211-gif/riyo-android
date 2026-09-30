# Phase 2C V2 — Validation

Build: **0.6.0 (versionCode 7)** · Room **v6** · no INTERNET permission (`verifyNoInternet` passes).
APK: `app/build/outputs/apk/debug/app-debug.apk`.

## Automated

`./gradlew :app:assembleDebug :app:testDebugUnitTest` → **315 tests, 0 failures, 1 skipped**. The skipped test is the opt-in real-DB migration, which was run separately (see below).

- **Before V2:** 233 tests. All of them still pass.
- **Existing tests changed on purpose (3):**
  - `ExplainerTest`: the heading is now "Why Riyo surfaced this".
  - `HomeCustomSpaceTest`: an app/sender Mute rule now reads "Ignore Instagram".
  - `AppRuleTest`: the renamed treatments are Priority and Ignore.
- **Seed helper:** the seed in `ModeMigrationTest` moved into its companion object so the v6 migration test can reuse it.

| Test | Covers |
|---|---|
| WhatsAppTest (9) | Scenarios A–F:<br>• Mom, with a person rule → IMPORTANT; without it → NORMAL<br>• Sales Team meeting moved → NOW<br>• "Good morning team" → NORMAL, even when the conversation is prioritized<br>• review request → IMPORTANT/TODAY<br>• cricket chat → not in Attention<br>• exam moved → IMPORTANT, even with the group set to Normal<br>Also: an urgent message in an everyday group is surfaced; prioritizing Mom does not prioritize WhatsApp. |
| UberTest (8) | • promo → quiet<br>• booked → NORMAL<br>• driver assigned → IMPORTANT<br>• driver arriving → NOW<br>• trip completed → NORMAL<br>• Uber is not globally important<br>• Quiet Uber still lets the driver through<br>• Ignored Uber stays out |
| SenderPriorityTest (7) | Prioritized, normal, muted and unknown senders; direct message; a person rule follows the person into a group; rules are per app. |
| ConversationPriorityTest (7) | Conversation identity. Work group important; social group normal; muted group; prioritized group. Conversation beats app, and conversation beats sender. |
| MessageUnderstandingTest (11) | Normal message, urgent request, meeting change, deadline, delivery, promotion, social message, small talk vs actionable messages, routine info, ride stages. |
| PriorityPrecedenceTest (7) | Order: per-item decision > conversation > sender > app > learning > meaning > context. The safety floor beats conversation and app rules (only muting that exact sender opts out). |
| AppDefaultTest (12) | App defaults Priority / Normal / Quiet / Ignore. Overrides by a sender rule, a conversation rule, and message meaning. Safety floor over Ignore. WhatsApp and Uber defaults with scenario examples. People and conversations with their own settings are listed. |
| ContextMessageTest (5) | Normal, Work, Focus, Sleep and Weekend with work-group, social-group and person messages. |
| MessagePrivacyTest (3) | Diagnostics carry no message text. `validation_report.py` never selects content columns. No new content columns. |
| RedactionTest (3) | Hidden content: no event, no small talk, no ride stage, nothing invented. |
| MessageNowFloodTest (1) | 7 urgent items → NOW keeps 3, the rest go to TODAY, nothing is hidden. |
| PrioritySuggestionTest (4, repository) | A suggestion appears after 3 ✓. Yes → a LEARNED conversation rule (a greeting stays quiet). No → remembered, no rule. |
| MigrationV6Test (3) | v5→v6 keeps rows, IDs, states, mode flags, rules, learning, corrections, Spaces and stats. The full v2→v6 chain works. |
| AttentionFilterTest (2) | Home filters. Diagnostics counts. |

## Real device (Oppo CPH2691, Android 16) — what was actually done

1. **Migration on a real snapshot.**
   - The DB was pulled from the phone just before install (v5: 141 notifications, 14 rules, 51 learning rows).
   - The opt-in real-DB migration test passed with before = after.
2. **Upgrade install.**
   - 0.5.0 → 0.6.0 via `adb install -r`, then the app was launched.
   - Pulled after launch: user_version **6**.
   - Rules (14) and learning rows (51) are unchanged. There were 142 notifications, because one new notification arrived.
   - States, sources, feedback and reactions are consistent.
   - Note: this second pull landed in the same timestamped folder and replaced the pre-install copy. The pre-install counts above come from the migration test output.
3. **Re-reading real notifications (counts only, no content was read or recorded).**
   - All 142 rows were re-extracted with extractor v3.
   - Levels: 13 Important / 34 Useful / 37 Low / 58 Filtered.
   - New understanding on real data: 4 small-talk messages, 1 routine notice, and 14 items affected by your own app Priority rules (13 Important, 1 Useful).
   - A small-talk message from a prioritized app was **not lifted** by the rule. One such message is Important on Riyo's own reading, because you usually open that chat (learning).
4. **Attention modes (from 2C):** the DB shows notifications arriving in **Work** mode (14, of which 7 were held back). So mode switching was used on the device. You did that yourself, not me.
5. **Home, Detail, Apps & notifications and Learning were *not* walked through on the device.** When I got there you were using the phone (Riyo open on Spaces with picture-in-picture video), so I did not tap anything.

### Not validated on the device, and why

- **WhatsApp groups / conversation rules / conversation suggestions:** the phone has captured **0 group conversations** so far. The 10 WhatsApp Business notifications are all direct chats. Group handling is covered by tests only.
- **Uber ride stages:** there is no Uber notification on the phone (one Rapido notification, no ride stage in it). Covered by tests only.
- **Sender prioritization, Not important, Handled, History and Digest in the V2 UI:** not driven on the device this session.

## Known Android limitations

- Riyo sees a notification only after Android posts it. It cannot stop the original sound or vibration.
- Sender and conversation data depend on the app using MessagingStyle. Apps that don't use it give only a title and text, so Riyo falls back to the app.
- Redacted content (Android 15+ sensitive content, or app-hidden previews) is treated as unavailable.
- Riyo cannot read other apps' databases, reply, pay, approve or act.
