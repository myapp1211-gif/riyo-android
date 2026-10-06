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

## 8. Riyo birthday cards (owner approved 2026-10-06; Gate C, after Gate P)

- **Share:** Your profile → "Share my birthday" → Riyo renders a card image (Valley style, the sharer's name, "{name}
  shared their birthday with you", "Open it in Riyo to remember it") with a **Riyo code**: a QR-style pattern holding
  a versioned, obfuscated payload of **name + day + month only** (never the year, phone, email). Sent through the system
  share sheet; Riyo sends nothing itself. The date is **not printed** on the card: only Riyo can turn it into a reminder.
- **Receive (Riyo users):** share the image to Riyo or open it from the gallery; Riyo decodes the code from the image
  on the phone and asks "Remember {name}'s birthday, {d} {Month}?". Nothing is stored until **Remember** (then a Person,
  name only, plus a birthday Life Moment).
- **Non-users:** see the card and the invitation; their phone cannot read the date.
- **Consent:** only the owner shares their own card; one explanatory line before sharing.
- **Constraints:** no server, no INTERNET, no account, **no new permission** (decoding from a shared image needs no
  camera). One small offline open-source QR decoding library, reviewed before adding. Obfuscation, not real
  encryption (stated honestly; payload is only a name and a day/month).
- **Later, optional:** "Show my code" on screen for in-person scanning; a server-based automatic exchange is a future
  phase needing its own contract (owner may add a server later).

### 8.1 Built (Gate C, 0.44.0, 2026-10-06)

- **Library:** `com.google.zxing:core:3.5.3` (Apache-2.0, pure Java, offline). The owner chose it on 2026-10-06 over a
  custom pattern. It is used only to draw the code and to read it from an image already on the phone. No camera, no
  network.
- **Code** (`domain/profile/BirthdayCode`): `RIYO1.` followed by base64url of
  `[version][4-byte nonce][masked: day, month, name length, UTF-8 name, CRC-16]`.
  - The mask is an xorshift stream seeded from the nonce, so every card looks different.
  - The year, phone and email are never included.
  - Any changed character fails the checksum, so Riyo never shows a wrong name or date.
  - This is obfuscation, not encryption (§8).
- **Card** (`service/BirthdayCards`): 1080×1350 PNG in the Valley palette. It shows "Riyo", the name, "shared their
  birthday with you", the code on a cream panel, and "Open it in Riyo to remember it". The date is not printed.
  - It reads correctly after being halved, saved as JPEG at quality 60, and placed off-centre in a larger screenshot
    (`BirthdayCardTest`).
- **Share:** Settings → Your profile → "Share my birthday". One explanatory line is shown first. The card is written to
  `cache/cards/` (replaced each time) and opened in the Android share sheet through the existing FileProvider. Riyo
  sends nothing itself.
- **Receive:** MainActivity accepts `SEND` / `VIEW` for `image/*`. Your profile also has "Read a birthday card someone
  sent you", which uses the Android Photo Picker (no permission).
  - Only `content://` images are read, shrunk to at most 2,400 px. The image itself is never kept.
  - Riyo asks "Remember {name}'s birthday, {d} {Month}?". Only **Remember** stores anything: a Person with the name only
    (relationship "Someone else"), or the existing person with that name, plus a BIRTHDAY moment with no year.
  - If that person already has a birthday on that day, Riyo says "You already remember …" and adds nothing.
  - Your own card is recognised and not stored.
- **Erase everything** now also deletes `cache/cards/` and cancels the birthday reminder alarm (the alarm was a Gate P
  omission).
- **No new permission. INTERNET is still absent.**
