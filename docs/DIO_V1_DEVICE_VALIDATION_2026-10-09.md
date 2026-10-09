# DIO V1 device validation, Cases 1–7 (2026-10-08 / 2026-10-09)

Status: evidence record (OBSERVED / INFERRED marked). Authorisation: owner "DIO V1 — AUTHORIZE DEVICE VALIDATION, NOT MERGE"
(2026-10-08) and "OPTION 1 — USE WHATSAPP BUSINESS"; later owner decisions relayed by Riyo Master (ledger OWNER-DIO-CASE3,
OWNER-DIO-CASE4, OWNER-DIO-CASE4-DETAIL, OWNER-DIO-CASE5-GO, OWNER-DIO-CASE6-GO, OWNER-DIO-CASE7). Protocol: single-driver
phone slot, foreground `com.riyo.app` verified before every tap, in-app Back only, no shade collapse by command, no setting
changed by the validator, no code, no commit on the phone's build. Raw evidence (screenshots, uiautomator texts, PilotLog
excerpts, per-case notes) lives in the validator's session scratchpad `dio-v1-device/`; message texts other than the
owner-authorised Case 4 detail were not recorded; the Case 6 code value was never read.

## A. Build and device

| Item | Value |
|---|---|
| Branch / commit | `dio-v1` @ `640f5ca` (13 commits on `main` `6d3eb51`; docs commit `7fbb429` added later, not installed) |
| Version | 0.51.1 / build 87, unchanged by owner instruction (replaces the PD-4 validated APK `6d3eb51` under the same number, installed 2026-10-08 16:22:23; Riyo Master asked for 0.52.0 / 88 on any later install, none made) |
| Gate at 640f5ca | 1314 unit tests, 0 failures, 21 skipped; lint 0 errors / 26 warnings; debug and release APKs built |
| Device | OPPO CPH2691 (`a5bce632`), Android 16; emulator not used |
| Settings observed (never changed by the validator) | mode NORMAL throughout; contact recognition ON; Pull mode OFF; WhatsApp Business relayed; personal WhatsApp not relayed; hidden message content ON (detail shows "Message content is hidden") |
| Rule state | 8 Oct and until 10:45 on 9 Oct: app-scope **Prioritize WhatsApp Business** present (plus Prioritize Phone, LinkedIn, Clock; one Phone sender rule; Quiet rules on Flipkart, Dhan, ET Markets, AJIO, Investing; Myntra Shopping quiet; Dhan and INDmoney → Money). From 10:45:11 on 9 Oct (owner removed it, OWNER-DIO-CASE4 option b): **absent**; every other rule unchanged. **Restored by the owner after Case 7; confirmed read-only on the Rules screen at 11:59:09 IST on 9 Oct** ("Added: Prioritize WhatsApp Business" in Recent changes; the full list equals the 8 Oct list). No sender rule for Dad, Rahul or R Shaik on any app at any time (the owner's belief that blood relatives carry one was not borne out by the Rules screen). |

## B. Case-by-case results

| Case | Owner brief | When (IST) | Rule state | Result |
|---|---|---|---|---|
| 1 Reach-out ask (E1) | Dad, WhatsApp Business: one alert, once per instance | 8 Oct 16:55–17:00 | app rule present | **PASS** (E1 NOW placement and once-per-instance OBSERVED; alert trigger ambiguous: PM-10 via the app rule also alerts) |
| 2 Persistence (E2) | KNOWN non-priority person, 3 messages / 15 min: NOW on the third, one alert | 8 Oct 17:08–17:11 | app rule present | **E2 transition PASS** (Rahul in NOW on message 3, KNOWN via contact); **presentation INCOMPLETE** (DIO why-line never reaches Home); **consolidation FAIL, pre-existing** (priority chat-gap BUNDLE → `relay_kept`, originals left in shade; Phase 2 B29 / M-d; Master policy O4) |
| 3 Unknown sender, urgent wording (U-a) | unknown number "URGENT…": no alert, counted, Home ≤ TODAY | 9 Oct 10:15:54 | app rule present | **NOT TESTABLE** (owner option c): sender "R Shaik" is a saved contact ⇒ KNOWN; app rule ⇒ PM-10 ALERT for any sender. Observed ALERT is the contracted outcome for that input. U-a device evidence stays unit-only (UnknownCeilingTest, DioV1MatrixTest); device check moves to the M-c window under OD-9. |
| 4 Group @mention (E4), leg 1 Normal | saved-contact member mentions the exact profile name: one alert | 9 Oct 10:48:25 (also 11:03:21, 11:10:58) | **absent** (checked 10:45:11) | **FAIL against the brief, root cause found (§C)**: relay BUNDLE "Family group · 1 message", group never in NOW, three times. Mention recognised (quiet line "You were mentioned…" present in detail). Member not KNOWN because the row's sender is WhatsApp's pseudo-person **"📣 Mentioned you"**. Owner option (a)/(b)/(c) pending; **leg 2 (Focus) held**: moot until decided. |
| 5 Missed call (E3), leg 1 | Dad's WhatsApp Business call rings out: ringing stays on phone; missed call represented per call policy | 9 Oct 11:23:45–11:24:10 | absent | **PASS**: KEEP_ON_PHONE ×2, Riyo posted nothing, original "Dad · Missed voice call" (category `missed_call`) left in shade; Dad thread detail shows the 11:24 call as a member with the 8 Oct messages (4 messages, 4 open). |
| 5 leg 2 | second call, answered or declined: handling on phone; identity joins Dad's thread; no call-log permission | 9 Oct 11:32:33–11:32:45 | absent | **PASS** with observation O5: WhatsApp re-posted the same notification (id 4, identical text) ⇒ 6-hour dedupe folded it into the 11:24 row (History shows one entry); no Riyo alert; no call-log permission exists. |
| 6 Safety floor | genuine OTP / bank notification: stays on phone, no Riyo alert, floor unchanged | 9 Oct 11:42:33–11:43:24 | absent | **PASS ×3**: three IDFC First Bank SMS, KEEP_ON_PHONE ×4, Riyo notification set identical to the pre-case snapshot, no NOW card (codes are LEAVE and excluded from NOW by the existing planner; `git diff 6d3eb51..640f5ca` shows no change to OTP/protected/safety lines in Attention.kt, RelayPolicy.kt, HoldProtection.kt). |
| 7 Renewal | legitimate "renewal" / "renew by" SMS arriving naturally | — | — | **INCOMPLETE** by the owner's rule: no legitimate renewal SMS arrives for the owner; nothing fabricated. DUE lexicon additions covered by unit tests only. |

## C. Observed vs expected, by case

**Case 1.** Expected one alert, NOW, once per instance. Observed: 16:55:51 relay ALERT, 16:58:09 ALREADY_RELAYED (second
message updated the alert in place, "2 new messages"); Dad in NOW. Both PM-10 (app rule) and E1 produce this; the device
cannot separate them. Later finding (Case 3/4 rule read): Dad has no sender rule; the app rule explains the alert.

**Case 2.** Expected no alert on messages 1–2, NOW + one alert on message 3. Observed: message 1 ALERT (app rule, PM-10),
messages 2–3 BUNDLE → `relay_kept`, Rahul in NOW on message 3 as "1 new message · Important" (PERSISTENT instance, (f)).
Home shows the AttentionValue reason, not the DIO line (`HomeUiState.kt:160` overwrite; detail Explainer not given
surfaced/persistent). Three presentations for one conversation = acceptance failure recorded for Phase 2 (B29).

**Case 3.** Expected no alert, counted, Home ≤ TODAY. Observed: 10:15:54 ALERT (silent), "R Shaik · 1 new message",
NOW "Important". Precondition unmet (saved contact; app rule). No verdict on U-a.

**Case 4 leg 1 (rule absent).** Expected one alert. Observed: 10:48:25 relay BUNDLE, Riyo bundle "Family group · 1 message",
original removed, group absent from Home (Now 4 unchanged). Repeated at 11:03:21 (ALREADY_RELAYED, same instance) and
11:10:58 (BUNDLE, new instance after the group chat had been opened). Owner's own detail read: surfaced chip absent.
Authorised detail read (History route, 11:14:55): header "From **📣 Mentioned you** · 11:10 am", level Low, stored text
`R Shaik: @⁨Riyaz Shaik⁩ hey bro` (exact bytes), lines "Group chat" and "You were mentioned. Riyo alerts for mentions
only from saved contacts or people you set a rule for". Mechanism (code read, `RiyoNotificationListener.toRaw`,
`Known.of`, `AttentionPlanner.reachEligible`, `RelayPolicy.decide`): sender = MessagingStyle last-message person name =
WhatsApp's pseudo-person "📣 Mentioned you"; `contacts.isContact` on it is false ⇒ no KNOWN_CONTACT; no rule matches ⇒
KNOWN false ⇒ `reachEligible` false ⇒ not NOW ⇒ BUNDLE "a group chat". Matcher (`Mentions`), group flag and profile-name
plumbing all worked. Consequence: on WhatsApp Business (very likely WhatsApp too) E4 cannot reach the user, and History
attributes the row to "📣 Mentioned you" as a person. Options sent to the owner: (a) listener rule: when the person name is a
known pseudo-label and the text starts with `<name>: `, take `<name>` as sender and strip the prefix; (b) same, for the
KNOWN lookup only; (c) record as a known limitation. Recommendation (a), explicit pseudo-label list, after the owner's
decision; it changes what Riyo infers, so it is not engineering latitude.

**Protocol incident 11:06:12.** The first authorised detail open used Riyo Centre → IN RIYO → Family group row, which is an
open-in-app shortcut: WhatsApp Business opened. Stop condition honoured (no further input, no hardware Back); the owner
returned the phone to Riyo Home; the group rows received an in-app disposition. Lesson recorded: Riyo detail for rows not on
Home is reached via Centre → History (`HistoryScreen` rows call `nav.notification`), never via IN RIYO.

**Case 5.** Expected: ringing on phone; missed call per call policy; identity joins Dad's thread; no call-log permission.
Observed as expected (§B). O5: two missed calls within 6 h = one row (WhatsApp reuses id 4 and the text "Missed voice
call"); Phase 2 dedupe behaviour, owner question logged, no DIO V1 change. A "Phone · 11:23" History entry (dialer
notification during the first call, KEEP_ON_PHONE) was not opened.

**Case 6.** As expected (§B). The Truecaller spam-SMS flag on one bank SMS is third-party and irrelevant to Riyo's decision.

**Case 7.** Not run.

## D. PilotLog evidence (decisions only; `files/pilot/health.log`, IST)

| Case | Entries |
|---|---|
| 1 | 16:55:51 relay ALERT · relay_posted ALERT · shade_tidied 1 · 16:58:09 relay ALREADY_RELAYED · relay_posted ALREADY_RELAYED |
| 2 | 17:09:25 relay ALERT · relay_posted ALERT · 17:09:31 relay BUNDLE · relay_kept BUNDLE · 17:09:37 relay BUNDLE · relay_kept BUNDLE |
| 3 | 10:15:54 relay ALERT · relay_posted ALERT · shade_tidied 1 |
| 4 | 10:48:25 relay BUNDLE · 10:48:28 relay_posted BUNDLE · shade_tidied 1 · 11:03:21 relay ALREADY_RELAYED · 11:03:23 relay_posted ALREADY_RELAYED · 11:10:58 relay BUNDLE · 11:10:59 relay_posted BUNDLE |
| 5 | 11:23:45 relay KEEP_ON_PHONE · 11:24:10 relay KEEP_ON_PHONE · 11:32:45 relay KEEP_ON_PHONE (no relay_posted) |
| 6 | 11:42:42, 11:43:09, 11:43:14, 11:43:24 relay KEEP_ON_PHONE (no relay_posted) |

Unrelated entries during the window: LinkedIn ALERTs under "Prioritize LinkedIn" (e.g. 11:06:45), Truecaller and Weather
bundles, `shade_tidied` lines. PilotLog records the relay kind only, never the reason string; reason strings quoted above are
INFERRED from `RelayPolicy.kt` unless shown on a Riyo screen.

## E. Open items for the owner (not engineering latitude)

1. Case 4 listener fix: **option (a) APPROVED** (OWNER-DIO-CASE4-FIX; package item P6 in
   `DIO_V1_PREMERGE_PACKAGE_UPDATE_2026-10-09.md`). Open: whether leg 2 (Focus) is re-run after the fix lands.
2. O5: one row per missed-call burst, or calls exempt from text dedupe (changes what Riyo retains).
3. Case 2 presentation: the DIO explanation on Home and in the detail (covered by the Human Communication Attention Contract
   draft, Master; P4 superseded).
4. Case 3 / U-a: device check in the M-c window after OD-9 rule removal.
5. ~~Restoration of "Prioritize WhatsApp Business"~~ done and confirmed 11:59:09 on 9 Oct; phone slot released to Master.
