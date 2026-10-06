# Your profile: name, date of birth, email (contract v1.9)

Owner decision 2026-10-06. Status: **BUILD READY** (times confirmed 2026-10-06, §5); built as its own gate
(**Gate P**), independent of the Lio relationship gates.

## 1. What is collected

| Field | Rule |
|---|---|
| Name | Required. What Riyo calls you. 1–60 characters, trimmed |
| Date of birth | Required: day, month **and year**. Must be a real past date; age 13–120 (sanity bounds, never shown) |
| Email | Required. Format check only (something@something.tld). **Never verified, never used, never sent** |

## 2. Where it lives

- On the phone only, in Riyo's **encrypted database** (one-row `user_profile` table, migration with the next schema
  version). Not in plain settings files, not in logs, not in the pilot report or Diagnostics (counts only: "profile set:
  yes/no"), never in evidence, Tio, the Mirror, relay or notifications' lock-screen text.
- Covered by **Erase Everything**. Editable any time in Settings → Your profile (all three stay required).
- No INTERNET permission is added. No account, sign-in, backend or verification.

## 3. Registration flow

- **New install:** a "Your profile" step in onboarding, before Riyo starts reading notifications: name, date of birth
  (date picker), email. "Continue" stays disabled until all three are valid; plain inline hints ("Enter a real email
  address") with no error styling.
- **Existing install (update):** the same screen is shown once before Home until completed. Nothing else changes and no
  data is touched.
- Copy under the form: "Stored only on this phone. Riyo has no internet access and never sends this anywhere."

## 4. Birthday reminders

| When | Text (screen unlocked) | Lock screen |
|---|---|---|
| The night before | "Your birthday is tomorrow." | "A day to remember tomorrow" |
| On the day | "Happy birthday, {name}." | "A day to remember" |

- Channel: the existing "Moments you remembered". One alarm each, re-armed yearly, survives reboot (existing alarm
  mechanism). A switch in Settings turns both off.
- Never mentions age. No streaks, no gamification, nothing else added to the notification.
- 29 February birthdays: reminded on 28 February in non-leap years.

## 5. Defaults to confirm

1. Night-before reminder at **9:00 pm** (the 8:00 pm evening summary stays separate).
2. On-the-day reminder at **9:00 am**.

## 6. Tests

Profile required (onboarding cannot finish without it; update shows it once); validation (empty, bad email, future or
impossible date, 29 Feb); stored encrypted in the DB only; absent from logs, Diagnostics, evidence, Tio, Mirror; Erase
removes it; reminders fire at both times in the device time zone, re-arm yearly, respect the switch; lock-screen text
contains no name; no age anywhere; no INTERNET permission (existing static check).

## 7. Owner confirmations (2026-10-06)

1. Night-before reminder **9:00 pm** and on-the-day reminder **9:00 am**: confirmed.
2. **Evening summary (8:00 pm):** birthdays appear **only as a count** of remembered birthdays tomorrow ("1 birthday
   tomorrow", "2 birthdays tomorrow"), never names; nothing when there are none. This applies to all remembered
   birthdays (the user's own and other people's).
