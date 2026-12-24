# Phase A3b: Design faults before A4

Plan, 2026-12-24. Part of [the plan](../PLAN.md), section 5. It fixes
what the [design review](../reviews/design-2026-12.md) found where the app
falls short of the spec. The spec does not change; what the review says
about the spec itself waits there for the owner.

## What changes

| # | How | How it is checked |
|---|---|---|
| 1 | The placeholder cover of design-answers.md: one of six inks by the title, the title in the serif, a short rule, the author, a thin frame, the format at the bottom. Drawn once to a bitmap and kept with the other covers, used wherever a cover shows: cards, list, hero, details, shelves, end card, X02. On a card the format is left out, because the label under it names it. | JVM test: same title, same ink; white text reads on all six. Screens 04, 04d, 12, 39. |
| 3 | Hero card: title, author, "Page 9 of 214", a progress line, and "Continue reading" with an arrow. The page is the one the reader showed: it is saved with the place, as two new columns (Room version 4). Until a book has one, the hero says what the card says. | DAO and migration tests, a Compose test, screen 12, and the Bangla and Hindi Library. |
| 4 | The four buttons go until their phase builds them. More stands alone at the right, as wide as Back at the left; Contents and Aa share the bottom bar in equal halves. | Screens 22, 31, 36. |
| 5 | The spec says nothing about tabs that are not built, so Archive and Notes are hidden until A6 and A4 build them. The code of the bar stays as it is. | Screen 04; Back from Settings still returns to the Library. |
| 7 | Each language card shows letters and digits of its own ("A B C · 1 2 3") and claims nothing. The spec asks for a preview with digits. | Screen 02. |
| 9 | The page keeps the width of board R06 (x 14 to 340) and stands in the middle of the room between the bars, where it already is without controls. So it gets a little smaller and does not jump. | JVM test on the sums, screens 35 and 36. |
| 10 | The placeholder's title starts under the corner of the tick, and the tick moves 2 dp up and out. | Screen 04e. |
| 12a | The path under a folder shows only when it says more than the name. | Screen 03. |
| 12b | A book opened but not read further is "New". From the first turned page on it is at least 1%. | JVM test, screens 12 and 39. |
| 12c | The tip gets the page's own colour, opaque. | Screen 20. |
| 12d | The size already is one step up (13 and 14 against 12 and 13). The weight is not: the boards ask for Medium, the bundled Noto fonts have none, and Regular was used. Medium now takes the SemiBold file. Tab labels get the line height of 1.45. | Screens 08, 43, 44. |

## Order

1. Rules without Android: label, ink, page fit, with tests.
2. Database version 4, and the reader saving its page.
3. Placeholder cover and hero card.
4. Reader bars, tip, tabs, onboarding, fonts.
5. The walk: it no longer visits the two tabs, and takes pictures of the
   hero card and of the Library in Bangla and Hindi with books.

## Left out

- The proposals in the review.
- Literata for the placeholder's title: the app does not carry it. The
  phone's serif is used (Noto Serif, with its Bangla and Devanagari), as
  in the reader's titles.
- R10 and R05's bubble, still open from A3.

## Added while doing it

- A long word of a title made the drawn cover break it in the middle
  ("akkhor-smo / ke"). The title now gets smaller, down to two thirds,
  until its longest word fits.
- A book that is opened and still on its first page says "New" on its
  card and stays under "Reading" in the filter: its status did not change,
  only the label.
- The walk opens a search on a Bangla text and on an EPUB with an author,
  to see their drawn covers (19-cover-bn, 19-cover-author).

## Done when

- [x] This file and the review are committed before any code.
- [x] CI green, the walk included, with a new picture for every finding
      (run 51502878501).
- [x] New strings in English, Bangla and Hindi.
- [ ] A native reader has checked the Bangla and Hindi.
