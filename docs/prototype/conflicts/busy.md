# DIO prototype conflicts: busiest-apps stream (BUSY-1…)

Same columns and authorities as [`../PROTOTYPE_CONFLICTS.md`](../PROTOTYPE_CONFLICTS.md): spec `docs/DIO_V1_CANONICAL_SPEC.md`
rev 2.6 (untouched), wording review `DIO_V1_WORDING_REVIEW_2026-10-12.md` (WR), Master audit
`DIO_PROTOTYPE_AUDIT_2026-10-15.md` (AM-n), owner request OWNER-DIO-REDESIGN-1015 ('high usage' = notification volume).
Row ids use the `BUSY-` prefix so they never collide with the numbered C-rows of concurrent streams. **No copy below is
approved** (M-b closed); every string is a prototype candidate.

| # | Surface / line | Marker on screen | Conflicts with | Amendment candidate (wording PROPOSED) |
|---|---|---|---|---|
| BUSY-1 | New DIO thread `dio/busy` "Apps that send the most": apps ordered by notifications Riyo kept from each in the period (Today = last 24 h / 7 days), with held-quietly and in-progress counts, share, Riyo's kind labels and the part of the day; each row → the areas stream's app item view `dio/area/{id}/item/app:<pkg>` → existing item detail | "Prototype" under the title and on the section header | :123 (no new surfaces in V1), :293-299 (§6 existing screens only; D4 open); AM-7 (Threads term, here "a thread" = owner's word for a DIO destination, not a communication thread) | AM-1 + AM-2 + new AM candidate: "DIO may show, read-only, which apps Riyo kept the most notifications from in a period, with Riyo's own counts and kinds; never screen time or usage access (A9), never a verdict about an app." |
| BUSY-2 | Ordering by volume (most kept first) | (BUSY-1 marker) | N-21 / AM-9 only if read as attention ordering: it is not (volume only, never "needs attention") | none beyond BUSY-1 |
| BUSY-3 | Part-of-day label "Mostly mornings / afternoons / evenings / at night": only with ≥ 4 kept, the part holds ≥ half and strictly more than any other; else nothing | (BUSY-1 marker) | W-21 "Most active around {window}" (KEEP) is the shipped rhythm line; this is a coarser variant per app | new copy (M-b); "active" deliberately not used |
| BUSY-4 | Kind labels per app (up to 3): EventKind label of its linked event ("Package delivery"), else `PrivacyPresentationPolicy.kind` ("Message", event type), else the area label ("News") | (BUSY-1 marker) | none (all shipped labels) | none |
| BUSY-5 | Scope lines: "Riyo counts notifications only. It does not read how long you use apps." / "Riyo stores nothing from apps you chose not to collect, so they are not listed." / "Riyo keeps notifications for {n} day(s). Nothing older is counted here." (last one = dashboard stream's line) | (BUSY-1 marker) | A9 (usage beyond "opened" forbidden): the line states the boundary, it collects nothing | new copy (M-b) |

New copy strings (all PROPOSED, M-b): "Apps that send the most" (title); "Notifications Riyo kept, by app, {today \| in the
last 7 days}" (subtitle); "Riyo kept {n} notification(s) {span}. {App} sent {k} of them." (summary); "By notifications
Riyo kept" (section); "{n} kept · {h} held quietly · {p} in progress" (row counts; zero parts omitted); "{pct}% of what
Riyo kept · {kind, kind, kind} · Mostly {part}" (row detail); empty "Riyo kept no notifications {span}." (observing) /
"Riyo can't fully see your notifications right now, so this may be incomplete." (not observing) + "Apps that send you
notifications appear here, with how many Riyo kept from each."; BUSY-5 scope lines.

Never used (tested): "too many", "spam", "noisy"/"noise", "annoying", "excessive", "screen time", "usage", "busy",
"quiet" (except the shipped "held quietly"), "activity", "needs you", "waiting on you", scores, streaks.
