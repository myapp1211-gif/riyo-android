# People, entities and the two "people" counts (Phase 1, 0.37.4)

Product decisions 2026-10-04 (session 24 on the OnePlus). Both counts are kept; they measure different things on
purpose and must not be normalised to match.

## Entity boundary (`domain/engine/Senders.kt`, `EntityKind`)

Every notification's "who" is one of HUMAN, HUMAN_GROUP, BUSINESS, BRAND, SERVICE, APP, SYSTEM, UNKNOWN.
**Only HUMAN and HUMAN_GROUP are people.** Communication is not a person; a chat is not a relationship.

| Kind | How Riyo decides (signals it already has; no hard-coded list of brands) |
|---|---|
| SYSTEM | Android or system packages (`android`, System UI, Settings, Play services) |
| UNKNOWN | Android hid the words ("Sensitive notification content hidden"), so who it is cannot be known |
| APP | No sender at all, or the "sender" is only the app's own title (outside chat, SMS, calling and email apps) or reads as content ("Remo, see what's on Spotlight", "Peak scrolling hours 🌙") |
| HUMAN_GROUP | The chat app marks it a group conversation |
| BUSINESS | An organisation word in the name (India, Official, Ltd, Pvt, Bank, Money, Times, News, Support, Services, Store, ™, ®…), automated wording ("Dear Customer", "Thanks for choosing", "Watch now", "Read more", coupons, unsubscribe…), or Riyo already marked it a promotion |
| BRAND, SERVICE | In the vocabulary, not assigned in Phase 1: WhatsApp gives no way to tell them from a business, so they come out as BUSINESS |
| HUMAN | Everything else that reads as a name or a phone number in a chat |

Where only people count: Home "waiting on you", Spio's people line and "N people" stat, "N people asked you for
something", per-person ledger rows (`source_days.isPerson`, hashed), and People's "You hear from … often" suggestions.
Rows stored before 0.37.4 are filtered at suggestion time by the same name rules (`Senders.labelCanBePerson`).

## Home: "N people are waiting on you"

- **Scope:** chat threads Riyo **surfaced to your attention** (Home's NOW, TODAY/NEXT and LATER lists, including ones
  Riyo learned you answer later), in **every area**.
- **Window:** whatever the attention lifecycle keeps open (no deadline: up to 48 h), so waits can be close to two days.
- **Unit:** one per **thread**. The same person in two apps (WhatsApp Business and Phone) counts twice; a group counts once.
- **Who:** HUMAN or HUMAN_GROUP only; never money.
- **Number:** everyone in scope (no cap since 0.37.2); the row shows the five longest waits and "+N more".
- **Words:** "waiting on you" is used **only** here, because only here has Riyo judged that each item needs you.

## Spio → Personal: "N people in open chats · last 24 h"

- **Scope:** every **open** chat notification in the **Personal area**, including ones Riyo kept quiet.
- **Window:** the **last 24 hours**.
- **Unit:** one per **distinct name** (case-insensitive); the same person in two apps counts once.
- **Who:** HUMAN or HUMAN_GROUP only; never money.
- **Words:** says what it counts, not "waiting on you" (until 0.37.3 it said "waiting on you", which read as a
  contradiction of Home).

## Observed on the OnePlus (session 24)

- 0.37.2: Home "7 people are waiting on you", Spio Personal "6 people waiting on you · oldest 23 h".
- 0.37.3: Home "5 people are waiting on you": Mahesh MSL Jio (WhatsApp Business, 47 h), Alumni group (44 h), a masked
  number (43 h), Mahesh MSL Jio (Phone, 19 h), R Shaik (Messages, 15 h). Three of the five are older than 24 h, so they
  are outside Spio's window, and Mahesh counts twice on Home but would count once in Spio. Spio's own number on 0.37.3
  was not read. Re-check both screens on 0.37.4 with the new Spio wording.
