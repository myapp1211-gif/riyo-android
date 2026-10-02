# Contract v4 — Open Product Decisions

Items the contract requires but does not specify precisely enough to implement without inventing a value.
Engineering does not choose these. Each stays unimplemented until a product decision is recorded here.

## OD-1 — "Materially different amount or deadline" (Decision 4, category (e))

**Contract text:** "(e) Materially different amount or deadline on the same event" starts a new attention instance.
Banking example: "Same amount/counterparty/time repost updates in place."

**Ambiguity:** "materially" has no definition. Any concrete rule (exact inequality, a percentage, an absolute amount,
a number of hours) is a threshold, and the contract says thresholds change only with evidence, never by engineering
preference.

**What the build does today (0.32.0+):** category (e) is not applied. A change of amount or deadline on the same
event is judged by (a)–(d) only, so it updates in place unless it also enters a time-critical stage, fails or is
cancelled, rises in priority, or is a new ask. This can under-surface a genuinely changed bill amount or due date;
it never over-surfaces.

**Smallest decision needed (one answer per line):**

1. Amount: is *any* change in the parsed amount material, or only a change of at least ‹X %› or ‹₹Y›?
2. Deadline: is *any* change of the due date material, or only a change of at least ‹N hours› / a different calendar day?
3. Does an amount or deadline that newly appears (none before) count as a change?

Recommended minimal answer to unblock (for product to accept or reject, not adopted): (1) any change in the parsed
amount, (2) a different calendar day, (3) no. Engineering will implement exactly what is recorded here, with a
regression test per line.

**Decision:** _not yet made._
