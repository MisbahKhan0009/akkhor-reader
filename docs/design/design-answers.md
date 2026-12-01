# Design answers (from the claude.ai project, 2026-11-26)

## Reading themes (final)

| Theme | Background | Text | Secondary text | Link (underlined) | Selection rgba / flat |
|---|---|---|---|---|---|
| Paper | `#F7F3EA` | `#2A2620` | `#6B6354` | `#9A4A00` | `#FF8D2852` / `#FAD2AC` |
| Sepia | `#F1E4CC` | `#433422` | `#6B5539` | `#8A4200` | `#FF8D2852` / `#F5C898` |
| Dusk | `#2A2825` | `#DDD3C2` | `#A39A8B` | `#F0A25C` | `#FF92305C` / `#774E29` |
| Night | `#000000` | `#B8B2A6` | `#8A8478` | `#C98A4E` | `#FF92305C` / `#5C3511` |

Highlights (rgba / flat):

| Theme | Yellow | Green | Blue | Pink |
|---|---|---|---|---|
| Paper | `#FFCC005C` / `#FAE596` | `#34C75942` / `#C4E8C4` | `#0A84FF33` / `#C8DDEE` | `#FF375F33` / `#F9CDCE` |
| Sepia | `#FFCC005C` / `#F6DB83` | `#34C75942` / `#C0DCAE` | `#0A84FF33` / `#C3D1D6` | `#FF375F33` / `#F4C1B6` |
| Dusk | `#FFD60A3D` / `#5D521F` | `#30D15838` / `#2B4D30` | `#409CFF42` / `#30465E` | `#FF64823D` / `#5D363B` |
| Night | `#FFD60A3D` / `#3D3302` | `#30D15838` / `#0B2E13` | `#409CFF42` / `#112942` | `#FF64823D` / `#3D181F` |

Engine theme codes: 0 paper, 1 sepia, 2 dusk, 3 night, 4 original (PDF
colours untouched). The engine already uses these backgrounds and text
colours; the app passes the link colour with `setThemeColors` for its own
codes.

Other rules:
- PDF page view ground: Paper `#ECE7DC`, Sepia `#E6D7BC`, Dusk `#1F1D1B`, Night `#000000`.
- Hyphenation (Latin only) and left alignment by default; justify is a reader option.
- Selection is the only orange on a page; saved highlights never orange.
- Links: 1 px underline at 3 px offset in the link colour (the engine draws it).
- Search matches: yellow highlight with a 1.5 px outline in the text colour at 40%.
- Read-aloud word (later): selection colour at half alpha.
- PDF page view in Dusk and Night: engine remap for text and line art, photos in colour at 85%.

## Placeholder covers (drawn by the app)

- Plain cover in one of six inks by a stable hash of the title: `#2F4F4A`, `#5B3B2E`, `#3E4A5C`, `#6B4E1E`, `#3A3F2C`, `#4A3036`. Text `#F3EEE4`.
- Title in the book's script and serif (Literata, Noto Serif Bengali, Noto Serif Devanagari), semibold, 12.5% of the cover width (13% for Indic, line height 1.45), from 16% from the top, up to 4 lines, ellipsized at a grapheme cluster boundary.
- A short rule (14% wide) at 62%, then the author at 6.4% of width, 86% opacity; the format (TXT, EPUB) in small caps at the bottom left; an inner hairline frame at 22%.
- All measures relative to the cover width. Rendered once to a bitmap and cached.
- PDFs never get a placeholder: the engine draws their first page.
- Card tint (`--cc`) for a placeholder: its ink at 74%.

## PDF Page / Reflow switch

- In the reader's top glass bar, centred, a compact two-segment switch "Page | Reflow" (about 150 x 32 dp) in place of the title; the title and page line move to the subtitle under it. Also a row in the More menu. Remembered per book.
- Scanned PDFs: Reflow disabled; tapping shows "These pages are pictures, so there is no text to reflow."
- Switching keeps the place (`convertLocator`); the page crossfades 220 ms.

## Wide pictures and tables in Reflow

- Scaled to the column with a 32 dp clear-glass expand badge (48 dp hit area) and a 0.5 dp hairline frame.
- If the figure's text would be under about 7 sp (wider than about 2.4 columns), it scrolls sideways in a strip instead.
- Tap opens Figure zoom (R08): pinch 1x to 6x, double tap fit/100%, rotate, Share as an image; Back or a downward swipe closes it.
- Dusk and Night: line art remapped, photos at 85%.
- Small tables turned into text lines are text, not zoomable.
- Boxed notes: indented blocks with a 3 dp leading rule in the secondary text colour at 40%.

## Font-pack hint

- For Bangla or Hindi PDFs whose engine flag `needs_fonts` is true.
- Never on open, never a dialog. First time the reader opens Reflow, searches, copies or highlights: an inline glass card under the top bar: "Search and reflow work better with the free Bangla font pack. It is already in the app (2.1 MB), nothing is downloaded." Install (orange) and Not now.
- Also in Book details (Text quality row) and Settings, Storage.
- Installing unpacks the bundled asset, then "Rebuilding text for this book, 12 of 214 pages", then "Font pack installed".
