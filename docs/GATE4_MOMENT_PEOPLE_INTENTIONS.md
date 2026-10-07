# Gate 4: Moments with People (Lio) and Relationship Intentions (RIO), 2026-10-07

- **Authority:**
  - RIO Domain Contract v2.0 (approved): A3, A6, A8 and A14 (Lio owns Moment→Person references; RIO owns Relationship
    Intentions);
  - the locked v1.8 extension rules it carries over: §6 Moments + People, §7 Person Detail, §8 Intentions, §4C and §5
    deletion;
  - the owner's instruction to continue the feature work.
- **Baseline:** Gate 3 (0.45.0, DB v24).
- **Target:** 0.46.0, DB **v25**.

**Not in this gate:** gestures / flowers (not authorised), prompts, Anchors, Memory Lane, time together, export.

## 1. What the user gets

- **Moment Detail (Lio):** a "People (optional)" picker. You choose who was part of a Moment, from the people in your
  directory (not hidden, not being removed). Riyo never links anyone by reading the Moment text: no NLP, no name matching.
- **Person Detail (Rio tab):**
  - "Moments with them" lists the Moments you linked (Lio records, displayed literally, never counted or summed);
  - "Intentions" (RIO) holds your own words ("More Sunday calls"), ACTIVE or ARCHIVED, which you can edit or delete, and
    which can be shared with other people.
- **Deleting a person:** a new switch, "Also delete the Moments that only they were part of", **off by default**.
  - If it is on, Moments linked only to that person are deleted at once.
  - Multi-person Moments are never deleted; they just lose this person.
  - Moment text is never edited.

## 2. Data (migration v24 → v25, additive)

| Table | Owner | Columns |
|---|---|---|
| `moment_people` | Lio | `memoryId` INTEGER, `personUid` TEXT, PRIMARY KEY (`memoryId`, `personUid`); index on `personUid` |
| `relationship_intentions` | RIO | `id` (auto), `text` (≤ 500 characters), `status` (ACTIVE / ARCHIVED), `createdAt`, `editedAt`, `uid` (M1 identity, immutable) |
| `intention_people` | RIO | `intentionId` INTEGER, `personUid` TEXT, PRIMARY KEY (`intentionId`, `personUid`); index on `personUid` |

- All three start empty, and nothing is converted.
- `relationship_intentions` joins M1's identity triggers.
- Classification: `moment_people` T4 (who you were with); intentions and their links T4. All LOCAL_ONLY.

## 3. Rules

- **Evidence:** Lio's LIFE_MOMENT evidence stays `summary = {}`. No person ID, name, count or time-together value ever
  enters the Shared Life Event Layer (enforced by test).
- **Tio, Mirror, Home, Relay, notifications:** never see links or Intentions. `LioMemory`, which Tio reads, carries no
  people.
- **Intentions:** literal text only. Riyo never analyses them, infers fulfilment, counts them, reminds about them or
  turns them into tasks, streaks or progress.
- **A sealed person:** their chips disappear from every Moment at once, and their Intentions are unreadable.
- **Hidden person:** their chips are not shown on Moments (locked §4B). The links stay.
- **Remove relationship context (A9):** also deletes Intentions linked only to that person. Shared Intentions just
  lose the link.
- **Core purge order:** Moment links → Intentions (linked only to them; shared ones lose the link) → remembered dates →
  relationship context → person → verify zero references.
- **Forget a Moment:** its people links go with it, and are restored by undo. "Forget all Lio" clears `moment_people`.
