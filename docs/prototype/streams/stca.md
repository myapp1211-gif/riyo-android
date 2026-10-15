# Stream stca — Situations, Threads, Changes, Archive (PROTOTYPE)

Branch `dio-proto-stca` (worktree `riyo-dioproto-stca-wt`) from `dio-prototype` @ 6927916. OWNER-DIO-PROTOTYPE-1015:
prototype only, never merged, never on the phone. Conflicts and every new string: [`../conflicts/stca.md`](../conflicts/stca.md)
(C-60…C-74).

## Screens and how to reach them

| Screen | Route | How to reach |
|---|---|---|
| Situations | `dio/situations` | Dio landing → tile "Situations" |
| Situation detail | `dio/situations/{key}` (key `e:<event key>`, `c:<thread id>`, `d:<lead id>`) | tap a card in Situations; an event in Threads; a stage change in Changes; an ended event in Archive |
| Threads | `dio/threads` | landing tile "Threads"; Situations → "Around situations" |
| Changes | `dio/changes` | landing tile "Changes"; Situations → "Around situations" |
| Archive | `dio/archive` | landing tile "Archive"; Situations → "Around situations" |

Onward links go only to existing screens: item detail `notification/{id}`, conversation `thread/{tid}`, History, Life ledger.
Routes are registered inside the stream's own `dio…Routes()` functions; no foundation file was edited.

## Files (all new or the stubs handed over)

`app/src/main/java/com/riyo/app/`
- `domain/engine/dio/situations/DioSituations.kt` — pure read-model (Situation = event thread / communication thread / dated item)
- `domain/engine/dio/threads/DioThreads.kt` — pure read-model (real groupings only)
- `domain/engine/dio/changes/DioChanges.kt` — pure read-model (what changed, by day)
- `domain/engine/dio/archive/DioArchive.kt` — pure read-model (ended events, ledger, History counts, retention line)
- `ui/dio/situations/DioSituationsScreen.kt` (was stub) — list + detail screen + VMs + detail route
- `ui/dio/situations/DioStcaParts.kt` — shared cards, tags, step dots, coverage notice, captions for the four screens
- `ui/dio/threads/DioThreadsScreen.kt`, `ui/dio/changes/DioChangesScreen.kt`, `ui/dio/archive/DioArchiveScreen.kt` (were stubs)
- test: `app/src/test/java/com/riyo/app/domain/dio/stca/DioStcaReadModelsTest.kt`

## Data mapping (source → UI)

Every screen collects `dioSourceFlow(c)` once (Archive also `c.ledger.observeEvents(90)`, a different table), maps on
`Dispatchers.Default`, writes nothing.

| UI | Source |
|---|---|
| Situations: events | `EventThreads.link(all)` (EventThreads.kt:437), not TRANSACTION, no "Not important" member, not `isComplete`; stage `EventStage.label`; path = the same paths as `LiveEvents` (copied into `DioSituations.PATHS`, LiveLayer.kt untouched); staleness `EventFreshness.status` → "No recent update"; area `SpaceLenses.spaceOf` via `DioSource.spaceOf/areaLabel` |
| Situations: conversations | `CommunicationThreads.derive(all, now, inputs.known)` (Threads.kt:120); open = not SETTLED/LAPSED and an undisposed OPEN member that is surfaced (`needsAttention`) or carries REACH_OUT_ASK / MENTIONED_YOU, or state PERSISTENT/REACHED; title `PrivacyPresentationPolicy.identity` (masked, app when "Hide names") |
| Situations: dated | `AttentionInputs.comingUp(..., max = Int.MAX_VALUE)` = Home's "Coming up" with snoozes and "Same bill?" answers (Glance.kt:56); members by `Obligations.Index.groupOf` |
| Situation detail steps | the thread's stored rows: stage label per row (events), `PrivacyPresentationPolicy.kind` (conversations), OD-1 step labels (dated: due date/amount added/changed, never the amount); time, app, masked identity from `PrivacyPresentationPolicy.row` |
| Threads | events with ≥2 updates (`EventThread.stages/identifiers/items`); conversations with ≥2 rows; bills whose `Obligations.Index` group spans ≥2 apps; TRANSACTION threads spanning ≥2 apps |
| Changes | consecutive differing stages in each event thread (first stage only when it is a change to plans); OD-1 group members whose due date/amount changed; rows with stored `instanceEnd = SUPERSEDED` not covered above, timed by the recorded newer row in the same thread (`Instances.sameThread`), skipped if none |
| Archive | event threads `isComplete` (incl. cancelled → "Did not complete"); `LedgerEvent.done` within 90 days whose `memberIds` are no longer stored; counts `History.matches` for HANDLED / NOT_IMPORTANT / EXPIRED / KEPT_QUIET; retention from `RiyoSettings.retentionDays` + ledger 90 days (Retention.kt) |

## Empty states

All absence lines are gated on coverage = OBSERVING (`rememberDioCoverage`); otherwise "… appear here while Riyo can see
your notifications." The shipped coverage notice (`Visibility.headline`) sits at the top of each screen. Threads always
shows the PROPOSED "Threads across situations" concept (no data, "Concept · not your data"). Detail for a key no longer
kept: "Riyo no longer keeps this."

## Known gaps

- Situations mirrors T-0/overdue dues that Home shows in NOW (under "Today", no NOW/needs-you label) — owner call (C-62, AM-4).
- No "Bank Verification" / Travel / Work Request situation types (no detectors; OD-A2). Not invented.
- Changes only within notification retention; the event ledger stores only the latest stage, so older stage moves are gone with their notifications.
- Situation detail for a dated item resolves only while it is still in Home's "Coming up" window (−3…+7 days).
- Archive does not list settled conversations separately (passive dispositions are not "handled"); they are in History.
- "Kept quiet" appears as History's shipped filter label (C-72); not used for missing data.
- No emulator pass here (Master's stage).
