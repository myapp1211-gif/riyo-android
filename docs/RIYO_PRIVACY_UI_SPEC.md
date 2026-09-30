# Riyo Privacy UI Specification

**"Riyo knows more than it shows."**

```
Room (raw) → intelligence (classifier, priority, threads, behaviour)
  → PrivacyPresentationPolicy / ThreadSummary / SafeRow / SpaceThread  (domain/engine)
  → safe UI models → Riyo components → screens
```

No screen decides whether raw text may be shown. That decision is made once, in
`domain/engine/Privacy.kt` and `Threads.kt`.

## Collapsed UI never shows message content

**Collapsed UI covers:**
- Home (`RiyoThreadCard`);
- Spaces and Space overview (`RiyoSpaceCard`, `SpaceThread`);
- Space and History lists (`NotificationRow` via `SafeRow`);
- Srio;
- search result rows;
- menus and snackbars.

**It never shows:**
- message text or notification titles;
- one-time codes;
- amounts or transaction text;
- links;
- email or UPI addresses;
- full phone numbers (masked as `+91 ••••• ••223`).

**By construction:** `RiyoThreadCard` accepts only a `ThreadSummary` and `RiyoSpaceCard` only
strings of counts, so neither has a parameter that could carry message text.

## Intentional reveal

- **Thread detail:** identity (masked until revealed), app, count, time range, status. Then
  `RiyoPrivacyReveal`: a lock, "Message content is hidden.", and **Reveal**. Only after that are
  messages shown, and **Hide** puts them away again.
- **Notification detail:** reached only by intentionally tapping a single item; it shows the
  notification.

## Visual language

Privacy is designed in, not an error. The hidden state is a calm muted row with a lock glyph and a
teal action; there is no warning colour.

## Tests

| Test | Covers |
|---|---|
| `PrivacyPresentationTest` (domain) | Masking, and models free of content |
| `RiyoUiTest.homeRendersThreadCardsWithoutMessageText` | No demo message body and no full phone number anywhere in the rendered Home semantics tree (and after scrolling) |
| `RiyoUiTest.spacesAreStatisticsFirst` | The same for Spaces |
| `RiyoUiTest.threadCardTakesOnlyASafeSummary` | A synthetic body, code, link and phone number never render; the masked identity and count do |
| `RiyoUiTest.threadDetailHidesContentUntilRevealed` | Hidden state first, revealed after the tap |
