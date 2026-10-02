# Riyo privacy learning boundary

Status: 0.28.0. Code: `domain/behaviour/LearningBoundary.kt`. Tests: `HabitsAndBoundaryTest` (B1, B2) and `LearningBoundaryRepositoryTest` (B3, B4).

## 1. The rule

**Receiving is not learning.** Every notification is still received, ranked and shown, because safety comes first: a code, a bank alert, or a message from someone you love must reach you. The boundary decides only whether Riyo may **learn** from it:

- update counts about a person, chat or app;
- infer a habit;
- mention it in *What Riyo has learned*.

## 2. Never learned

| Class | How it's detected | Example |
|---|---|---|
| Sexual or intimate content | words such as nudes, sexting, porn, NSFW… in the title or text | a private message |
| Dating and adult apps | package or app name (tinder, bumble, hinge, grindr, okcupid, happn, aisle, truly madly, "dating", "adult"…) | any notification or use of those apps |
| Credentials and secrets | password, passcode, PIN code, CVV, recovery code, seed phrase, private key | "Your new password is…" |
| Password managers and authenticators | 1Password, Bitwarden, LastPass, KeePass, Dashlane, NordPass, "vault", "authenticator" | app use |
| Private health | HIV, STD/STI, pregnancy, abortion, IVF, fertility, psychiatric, therapy session, rehab | a clinic message |
| Hidden content | "Sensitive notification content hidden", "contents hidden" | Android 15 OTP redaction |
| Message text, always | Riyo stores counts and times, never phrases, in any learner | n/a |

The boundary is deliberately conservative. A false "don't learn" costs a missed suggestion; a false "learn" costs trust.

## 3. Where it's enforced

- `NotificationRepository`, at every *implicit* learning signal:
  - posted (ingest);
  - tapped or swiped in the shade;
  - opened in Riyo;
  - handled and its undo (symmetric, so counts never go negative or drift).
- `Habits.find`: apps outside the boundary never become habits.
- `LearnedViewModel`: people and chats from apps outside the boundary are never listed.

**Explicit feedback is the user's own instruction and is not gated.** This covers 👍 / 👎, a rule, or a move to a Space: the user chose to teach Riyo.

## 4. What the user controls

- **Forget a habit.** It never comes back (`forgottenLearning`).
- **Forget a person or chat.** Its counts are deleted and it starts from zero.
- **Reset learning.** Everything learned is cleared; your rules are kept.
- **Exclude an app entirely.** This is an Apps rule: Riyo then doesn't even store its notifications (`IngestPolicy`).
- **Pause processing.** Nothing is stored or counted.

## 5. What leaves the phone

Nothing. Riyo has no internet permission. The pilot report is counts only, the user sees it first and shares it themselves, and it never includes anything from this boundary's classes.
