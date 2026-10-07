# DRAFT: Master contract amendment v2.0, RIO as a domain (for owner sign-off)

**Status: PROPOSED. Not in force.** docs/RIYO_MASTER_CONTRACT.md is unchanged until the owner signs this off; then the
text below is appended as "AMENDMENT v2.0" and the superseded items are marked.

- **Source:** owner ADR of 2026-10-07 ("RIO is a separate Relationship Intelligence domain") and the M1 approval of the
  same day.
- **Supersedes:**
  - v1.8 #29 and #30 in full;
  - the domain wording of v1.6 #20–22 for Rio.
- **Keeps:**
  - v1.8 #31 (no observed relationship inputs), restated in 37;
  - v1.7 (Rio's purpose).
- **Open:** items marked **[open]** need an owner choice before sign-off.

---

```text
------------------------------------------------------------
AMENDMENT v2.0 (DRAFT, owner ADR 2026-10-07: RIO is a domain)
------------------------------------------------------------

35. RIO IS THE SIXTH INTELLIGENCE DOMAIN. Riyo has six components:
   Dio (digital life), Fio (attention), Lio (real life), Mio (money),
   RIO (relationship intelligence) and Tio (total life / synthesis), with
   Riyo Core above them (consent, privacy, policy, security, audit,
   retention, deletion, lifecycle, access control, attention arbiter,
   People Directory). Supersedes v1.8 #29 ("Rio is NOT a domain"). Body,
   emotion, social, learning and values are a conceptual taxonomy only:
   never modules, agents, tabs, databases, fields, classifiers or scores.

36. RIO OWNS relationship-specific facts and context: relationship facets
   (label, context note), relationship Seasons, Relationship Intentions,
   relationship Boundaries (suggestions, visibility, relationship context),
   Anchors/Rituals, and relationship-specific milestones and gestures where
   a contract approves them. Every RIO record is user-authored; RIO never
   infers, scores, ranks or changes one on its own.

37. RIO INPUTS. RIO uses only what the user tells Riyo. No Dio or Fio
   signals, calendar, calls, SMS, email, location, Bluetooth, proximity,
   background monitoring or LLM interpretation for relationships; no new
   permissions; no network (restates v1.8 #31). No relationship scoring,
   health, ranking, automatic Seasons, Connection Garden or relationship
   journey state unless a future RIO contract defines it.

38. LIO / RIO BOUNDARY. Lio owns Moments, experiences, user-confirmed
   life events, user-authored meaning on Moments, Place/Activity labels,
   Moment tags (Gratitude) and Moment-to-Person references. RIO owns what
   is about the relationship, not the Moment. Neither writes the other's
   primary data. A Moment may reference a Person; RIO may read that
   reference to show the user their own Moments with that person, never to
   compute anything from it.
   [open] Remembered dates (birthdays, anniversaries; life_moments): RIO
   (relationship dates) or Lio (life events)? Proposed: RIO.

39. RIYO CORE PEOPLE DIRECTORY. A Person's shared identity (ID, display
   name, lifecycle, visibility) belongs to Riyo Core, so Lio and RIO
   reference the same Person without either owning it. One People
   directory only; no second People database. A Person holds no phone
   number, email, contact ID or notification sender identifier.

40. CORE-ORCHESTRATED PERSON DELETION. Deleting a Person is a Core
   operation: Core seals the Person at once (no domain may read them), asks
   each domain to remove its person-linked records (RIO: facets, Seasons,
   Intentions, gestures; Lio: Moment-to-Person references, and Moments
   only when the user chose "also delete the Moments"), verifies no
   reference remains, then removes the Person. No undo; 7-day cleanup; no
   tombstone (restates the locked extension contract §5 at Core level).

41. RIO CONSENT SCOPE. RIO records are user-authored and need no collection
   consent (like Lio Moments). Any future purpose (sync, backup, analytics,
   AI processing, support diagnostics) needs its own purpose-bound consent
   for RIO data; one purpose never implies another; analytics may never
   include RIO data. [open] Whether a COLLECT:RIO scope should exist in the
   consent registry for symmetry (proposed: no; nothing is collected).

42. RIO DATA CLASSIFICATION. Relationship data is T4 (highest sensitivity),
   LOCAL_ONLY until a contract and the user's purpose-bound consent say
   otherwise. RIO data never enters the Shared Life Event Layer as person-
   specific evidence and never reaches Tio, the Life Mirror, Home, Relay,
   the lock screen or notifications (remembered birthdays stay as the
   user's own reminders, v1.1 #9–10).

43. DATA INVENTORY OWNERSHIP. The Data Copy Register (DataInventory) names
   RIO as owner of relationship tables and Core as owner of the People
   Directory once the RIO Domain Contract moves them; until then their
   storage is unchanged and the inventory says so.

44. TERMINOLOGY. "Rio is a lens inside Lio", "the relationship lens", and
   "Lio owns People / relationship facets" (v1.8 #29–30, Lio Gate 1 docs)
   are replaced by: RIO (Relationship Intelligence) is a domain; People are
   a Core directory; Lio owns Moments. User-facing name stays "Rio";
   architecture name "RIO". The Rio tab stays (owner, 2026-10-07) as the
   locked "Under construction" screen until the RIO Domain Contract decides
   its contents.
```

---

## What changes in the code when this is signed (not before)

Nothing is done now. After sign-off, the RIO Domain Contract decides:
- the RIO module boundary;
- moving `people` identity into a Core People Directory;
- reusing parts of `lio-gate1-v1.8` (deletion lifecycle, removal of contact IDs and of Dio-based People features) under
  RIO and Core ownership;
- the DataInventory owners.

## Questions for sign-off

1. **Item 38:** do remembered dates belong to RIO or Lio?
2. **Item 41:** should the consent registry have a COLLECT:RIO scope?
3. Are numbers 35–44 right, or should this be v2.0 with its own numbering?
