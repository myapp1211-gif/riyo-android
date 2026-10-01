# Lio: implementation plan

See `LIO_ARCHITECTURE.md` for the design.

**Contract amendment v1.4:**
- Lio is the real-life layer.
- A Lio micro-prompt may appear on Home as one small card under the Life Moment, at most one at a time, never for sensitive places, and never with an amount.
- Lio is opt-in.

## Stages
| Stage | Scope | Status |
|---|---|---|
| **1A Evidence + candidate engine** | Signal adapters (payment, phone-idle, calendar), `MomentEvidence`, merchant categories and filters, the points model, dedupe, the lifecycle, expiry | **Built in 0.20.0** |
| **1B Micro-prompts + confirmation** | Home card (STRONG: yes/no; MODERATE: chips), the Lio page, ignore and mute, "Why am I seeing this?" | **Built in 0.20.0** |
| **1C Lio memory** | `lio_memories`, provenance summary, forget and forget-all, retention | **Built in 0.20.0** |
| **1D Value loop** | "How was it?" asked once after confirming (skippable). Repeat intent and value tags on the memory sheet. | **Minimal, built in 0.20.0:** rating plus repeat intent and tags |
| **1E Pattern engine** | Life rhythm (outings per week, weekend vs weekday, new vs repeat), Quiet Favorites, Life Drift, experience chains | Planned |
| **1F Srio integration** | Presence during a memory ("phone active about 5 of 90 min"), shown on the memory. Next: the reclaimed-time destination ("during the same period…"). | Presence **built**; reclaimed time planned |
| **1G Trio integration** | The rename to **Trio** is done (0.21.0, with Lio as its own tab). Next: confirmed Lio memories become blooms on their branch, and Srio stays the weather. The tests must show every visual comes from real data. | Rename **done**; blooms planned |
| **2: location dwell** | Opt-in fine and background location, the user's own places, Unseen Return without payments | Planned. Needs the Play background-location declaration. |

## The minimum vertical slice (built)
**REAL SIGNAL → CANDIDATE → MICRO-PROMPT → CONFIRMATION → LIO MEMORY**
1. A **payment notification** that Riyo already reads names a merchant.
2. **Srio's usage sessions** around it give a "phone mostly idle" window. The **calendar** adds a kind if the user allowed it.
3. The **meaning model** scores the evidence with named reasons, and the **candidate engine** filters, dedupes and stores it.
4. **Home** shows one card, for example:

   > Paid at Blue Tokai Coffee around 7:40 PM · phone mostly idle for about 1h 20m
   > Was this a coffee break?
   > ☕ Yes · No · Ignore
5. **Yes** creates a `LioMemory` (provenance plus presence), then asks "How was it?" once.
6. The **Lio page** lists possible and remembered moments, the signals, and forget.

## Unseen return (built in the engine)
A candidate at a place whose last confirmed memory was rated Loved or Good, or tagged Peace, at least 60 days ago, adds a line such as:
> You haven't been here in 4 months. Last time you marked it restorative.

It never prompts on its own.

## Real-device validation (to do)
1. Turn on Lio (Lio page → **Turn on**). Keep Usage access on, so the phone-idle signal works.
2. Pay at a café with UPI, and keep the phone mostly idle for 40 minutes or more. After about an hour, open Riyo: a card should appear on Home.
3. Check each answer:
   - **Yes** → it appears in Remembered with its presence numbers.
   - **No** on another → the candidate is closed.
   - **Ignore** twice at one place → that place is muted.
4. Pay at a pharmacy and check that **no** card appears.
5. Pay on an online merchant (Swiggy or Amazon) and check that **no** card appears.
6. Turn on calendar, add "Dinner" in the calendar during an outing, and check that the card asks about food.
7. Forget a moment; then Erase everything and check that Lio is empty.
8. Diagnostics shows counts only.
9. ColorOS, MIUI and Vivo: confirm that candidates still appear the next time Riyo opens, after a day of standby.
