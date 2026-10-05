# Phase 2D: Protecting (SPEC DRAFT)

**Status: SPEC DRAFT — OWNER DECISIONS REQUIRED — VALIDATION BLOCKED.** Freeze §24 says "2D Protecting gate (no
implementation)" and requires the safety-floor policy to be decided **before implementation**. Gate (Freeze §37):
2C-1 product gate passed **and** the §24 technical gate with artefacts **and** OD-F3, OD-F4, OD-F5 decided.

Authority: Master Plan §22 and 2D; Freeze §24; Handoff OD-F3 ("Protecting cannot override safety floor"), OD-F4
("protection/trust result reported at window end"), OD-F5 ("automatic People identification deferred").

## 1. Functional requirements

- **Observing Mode** (default) and **Protecting Mode** (user-authored): the user defines what is protected, when, what
  may interrupt and what may not. Riyo never decides what should be protected.
- **Reuse** Phase 1 Modes, Holds and the relay. No second attention engine (frozen).
- Riyo may keep its **own** surfaces quiet and may clear an original notification after its own copy is confirmed (the
  original may show briefly). It **cannot** silence other apps, calls or alarms. Every claim carries freshness.
- Protection states (frozen concept): INACTIVE → SCHEDULED → ACTIVE_CONFIRMED → ACTIVE_DEGRADED → ENDED_WITH_GAP. Only
  ACTIVE_CONFIRMED may make a strong claim; visibility gaps are disclosed.
- Safety floor: some notifications always pass (OD-F3, no override). **The floor list must be audited and decided.**
- Trust result reported at the window's end (OD-F4).

## 2. User flow (proposal)

Create protection (name, schedule, what may interrupt) → SCHEDULED → window starts → ACTIVE_CONFIRMED while Riyo's
listener and relay are confirmed alive, ACTIVE_DEGRADED on a gap → window ends → one end-of-window result ("Riyo held N
notifications; it could not see 12 minutes"), with no score.

## 3. Architecture, data and state

Protection definitions (user content) → mapped onto an existing Mode with Holds → relay delivers held items at the
end. State machine persisted with transition timestamps; gaps come from Phase 1 blind periods (the same source as 2A
coverage). No new permissions.

## 4. Error handling

Process death mid-window → resumes and discloses the gap. Listener loss → ACTIVE_DEGRADED, disclosed. Race between
post and hold → covered by relay tests. Safety-floor item → always delivered. Battery management (see the reliability
baseline) → degraded states disclosed, never hidden.

## 5. Test plan (technical gate, Freeze §24)

Visibility reliability against an **independent oracle**; relay behaviour; process death; Holds; notification races;
safety floor; protection trust timing; gap disclosure. All on real devices with artefacts.

## 6. Acceptance criteria

The §24 technical gate passes with artefacts; the 2C-1 product gate passes; OD-F3/F4/F5 decided; the safety-floor list
decided; its own product validation passes.

## 7. Dependencies

2C-1 PASS → (2C-2, Mio per the owner's chain) → 2D. Device reliability (battery management) directly affects
ACTIVE_CONFIRMED time.

## Owner decisions required

1. The safety-floor list (audit first; Freeze recommends keeping it narrow).
2. Whether People-based protections wait for OD-F5 (People identification deferred), i.e. whether 2D v1 is app and
   time based only.
3. The independent oracle used for validation.
4. Wording of states and end-of-window results (lexicon).
5. Where Protecting lives in the app.
