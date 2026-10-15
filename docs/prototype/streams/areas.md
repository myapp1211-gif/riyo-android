# Stream: areas + detail (S-AREA) — PROTOTYPE

Branch `dio-proto-areas` (from `dio-prototype` @ `6927916`). Owns `ui/dio/area/*` and its tests. No foundation file,
shared file, existing screen, engine, schema, permission or test was edited. Conflict rows: [`../conflicts/areas.md`](../conflicts/areas.md) (C-40…C-55).

## What was built

The continuous flow **Dio landing → an area → everything Riyo kept there → one item → the existing item detail /
ThreadScreen**. An area reads as a place in the user's digital world, not a notification folder.

| Screen | Route | How to reach it | File |
|---|---|---|---|
| Area as a place | `dio/area/{id}` | landing: touch a place on the world | `ui/dio/area/DioAreaScreen.kt` |
| Everything Riyo kept here | `dio/area/{id}/kept/{TODAY\|WEEK}` | area → "Go deeper" → "Everything Riyo kept here" | `ui/dio/area/DioAreaKeptScreen.kt` |
| One item (event or app) | `dio/area/{id}/item/{key}` (`event:<EventThread.key>` or `app:<package>`) | area → a change row or an app row; deeper view → an event or an app row | `ui/dio/area/DioAreaItemScreen.kt` |
| Existing item detail | `notification/{id}` (not edited) | area → an "In progress here" row, an instance-end change; item → any update | existing |
| Existing ThreadScreen | `thread/{tid}` (not edited) | area or deeper view → a conversation | existing |
| Current area page (rev 2.6) | `space/{key}` (not edited) | footer of the area page | existing |

Area ids are Riyo's own: `FINANCE` (Money), `WORK`, `PERSONAL`, `SOCIAL`, `SHOPPING`, `ENTERTAINMENT`,
`TRAVEL_DELIVERY` (Travel), `CALENDAR`, `NEWS`, `OTHER`, and `custom:<uuid>` user areas (`SpaceIds`, `SpaceCatalog`).

### The area page, top to bottom
1. Shipped title/description (`Category.description`, or the shipped custom-area line), storage notices, coverage notice
   (`Visibility.headline`, same actions as the landing), Today / 7 Days.
2. **The place**: the area's own glyph and accent on the world gradient; one state sentence; SpaceStats counts; held
   quietly (W-06/W-05); "In progress here: …"; under Today, the last 7 days for contrast.
3. **Rhythm**: a soft strip (24 hours of today or 7 days), rounded marks, an open ring where nothing was kept, the
   current hour/day emphasised; no axes or numbers; read aloud with every count; "Most active around …" (W-21) when
   `SpioMap.peak` finds a clear window.
4. **In progress here**: live events + coming up whose lead notification is in this area (Home's inputs).
5. If nothing kept: one plain empty state (+ "See the last 7 days" when the week has something). Otherwise:
   **Conversations** (up to 4), **Changes here** (up to 6, link to `dio/changes`), **Apps that feed {Area}**,
   **Go deeper**.
6. Review footer to the rev 2.6 area page.

## Data mapping (source → UI)

All pure, in `ui/dio/area/DioAreaModel.kt`, from ONE `dioSourceFlow(c)` per screen (`DioAreaViewModels.kt`), mapped on
`Dispatchers.Default`.

| UI | Source |
|---|---|
| area membership | `DioSource.spaceOf` (= `SpaceLenses.spaceOf`, the landing's and rev 2.6's rule) |
| kept / 7 days / held quietly | stored rows in window `now - postedAt in 0..DAY*days` (same as `DioSource.within`); held = `!needsAttention && level.isFiltered` (SpioScreen formula) |
| stats line | `SpaceStats.of(category, items, EventThreads.link(all), max = 3)` |
| rhythm | hourly counts of the calendar day (as `SpioMap.nodes`), `SpaceLenses.pulse` for 7 days, `SpioMap.peak`, `SrioText.window` |
| in progress | `LiveEvents.of(all, now, 50)`, `AttentionInputs.comingUp(all, now, zone, 50)` filtered by the lead's area; same `DioMoving` model as the landing |
| conversations / deeper view | `SpaceThreads.group(items, openIds = ∅, EventThreads.link(all))` (no attention ordering, N-21) |
| changes | `EventThread.stages[i-1] → stages[i]` where the stage changes, timed by the stored notification; stored `instanceEnd` SUPERSEDED / EVENT_SETTLED (`InstanceEnd.label`) not already told by an event |
| apps | stored rows grouped by `packageName`; icon via `AppIcon` |
| item: event | `EventThreads.link`, `EventFreshness.status` (STALE → "No recent update"), path from `LiveEvents.of` steps/stepIndex when live |
| item: app | the area's stored rows from that package; labels from event thread stage, event type, or `PrivacyPresentationPolicy.identity` |
| coverage | `rememberDioCoverage` (foundation) |

Privacy: no message text on any area screen (Riyo labels, app names, masked identities only); text stays in the
existing detail/thread screens with their reveal rules. Nothing writes; no logs.

## Empty and not-observing states
Absence is said only while observing (Decision 9); otherwise the line says Riyo can't fully see. Unknown/removed area,
unknown or expired item: plain "no longer" states pointing to History. Never "quiet", "Quiet is good", "nothing happened".

## Tests
`app/src/test/java/com/riyo/app/ui/dio/area/DioAreaModelTest.kt`: real-row mapping (kept, week, held, apps, rhythm),
conversations → ThreadScreen ids, stage changes and instance ends (and period bounds), event item story, empty area
wording, removed/custom areas, unknown items, no message text, banned words across every generated line.

## Known gaps
- Live/coming-up rows open the existing item detail (as the landing does), not this stream's event view; the event view
  is reached from changes and the deeper view.
- "Today" in counts = last 24 h (existing convention) while the hourly strip shows the calendar day (as rev 2.6).
- App item view covers everything Riyo keeps from that app in the area (retention), not only the period; said in its header.
- Event "usual path" only for live events with a known path (`LiveEvents` keeps the paths private; not duplicated).
- Each screen runs `EventThreads.link(all)` (and `LiveEvents` again); fine at prototype scale, a shared memo would be a foundation change.
- Calendar is a default area in Riyo's model, so it appears too.
