# Akkhor Reader: screen spec index

Copied from the claude.ai project (`claude/akkhor-reader-screen-spec.md`),
design phase A0, finished 2026-11-26. 79 boards on 9 pages. The boards
(`design/boards/`, local) are the full spec; this index lists the lead
decisions that override earlier rules, and for every board the one thing
a developer must not miss.

## Lead decisions that override earlier rules

1. Reader arrows never cover words. Reader chrome layout (390x844):
   - The two 56dp bevel arrow circles sit in the bottom row and flank the bottom glass bar: previous arrow centred at x 44, next arrow centred at x 346, bottom edge 34dp above the screen bottom.
   - The bottom glass bar sits between them (x 80 to 310, 60 high, bottom 32): Contents, Aa, Warm light, Share.
   - PDFs: the Page / Reflow switch is in the TOP bar, centred, a compact segmented control (about 150x32) in place of the title; the title moves to the scroll-edge subtitle line under it. The bottom bar for PDFs keeps Contents, Aa, Warm light, Share. The switch is also in the More menu.
   - While chrome is shown, reading text is clipped above y 740 and keeps the 52dp margin on the side bar's side. No re-pagination when chrome toggles: the page recedes (scale 0.928, +46 down) so the last visible line ends above y 740.
   - The side progress bar: right edge, 10dp in, from 150 below the top to 120 above the bottom.
2. Scroll-mode page bubble (R05): docked top right in the faded band under the status bar; shown while scrolling fast or dragging, fades out 900ms after scrolling stops. Never over the line being read.
3. Sheets and menus GROW FROM THEIR SOURCE control (morph from the button's capsule), never rise from the bottom edge, except the keyboard-attached note sheet. F05 tokens.
4. Reader glass reads as glass: menus, sheets and bars over the page use theme-tinted regular glass with visible rim light and sheen; glass opacity on Sepia/Paper about 0.74, text contrast kept at 4.5:1.
5. One app mark: the O01 splash mark is the brand mark everywhere (T07, X screens, notifications).
6. One data sheet (DATA.md, design phase) was the single source for mock numbers. In the app, numbers come from real data.
7. Show in folder opens the system Files app. An in-app folder list (A04) is reached only from the Archive.
8. Rotation lock in the reader More menu stays (flagged to Misbah as an addition).
9. Boards added in the fix round: X10 PDF password, S11 go to page, S12 highlight menu, S13 search bar, S14 PDF export progress, R10 book opening, R11 end of book, N04 notes empty, T08 time picker, X11 file changed, X12 TalkBack, X13 landscape.
10. Tab bar: clean bar from the moodboard Library screen, identical on every top-level screen, light and dark. It never collapses or shrinks on scroll (hidden only inside the reader).
11. The PDF format chip never sits on cover art: it is in the melt meta line ("PDF · 48%").
12. One card progress label everywhere: "12%", "New" or "Finished"; page numbers ("Page 9 of 214") only on the hero card, book details and the reader.
13. Tapping a card opens the reader immersive (R01). Only a book opened for the first time shows the controls for 2.5 s (R02).
14. Search field (L08, L09): docked at the bottom above the keyboard in both states; results scroll above it. The round search button morphs into it.
15. O01 splash uses the Android 12+ SplashScreen API: app icon on a solid background, then the app's own exit animation morphs into the glass mark and the next screen.
16. More boards: L11 add to shelf, L12 delete confirm, L13 library list, L14 library scrolled.
17. Tap zones: 28 / 44 / 28 percent everywhere.
18. Storage and size numbers come from real data.

## Every board, and the one thing a developer must not miss

- **F01-Tokens** (1440x3986): Use the token names, never raw hex (AkTheme.colors). The four reading themes are FINAL (design-answers.md). Orange text on light is #9A4A00, never #FF8D28. Bangla and Hindi UI are one size step larger with line height 1.45 and no letter spacing.
- **F02-Materials** (1440x6791): One Haze source per screen with an opaque background; never a blur per card. Glass never under book text. Menus, sheets and toasts use the text-carrying tint (0.84 to 0.9). Solid fallback on API 30 and below, Battery saver, low RAM or Reduce transparency. Blur radius never animates.
- **F03-Components** (1440x11672): The Library tab bar is the only tab bar: clean, never collapses, only the lens moves. Reader bottom row: arrows flank the bottom bar; text recedes and is clipped above y 740. PDF Page/Reflow in the top bar. Card meta: N%, New or Finished, PDF in the meta line.
- **F04-Icons** (1440x3704): Every icon animation plays once per trigger and rests in its end state; only scan and export loop, only while working. Tweens as AnimatedVectorDrawables, spring ones as code-built ImageVectors driven by the F05 springs. No Lottie. Remove animations: end state at once.
- **F05-Motion** (1440x3741): Every sheet, menu and dialog morphs out of its control and back into it; only the note sheet rises with the keyboard. Only the six spring tokens, interruptible. Hold-to-repeat: 1 page, repeat after 400 ms at 2.5/s, ease-in to 12/s at 3 s. Reduce motion turns moves into fades.
- **O01-Splash**: Android 12+ SplashScreen: solid #131316, the mark as adaptive icon in the 160 dp circle, no text. Hold with setKeepOnScreenCondition while Room opens. Exit animation opens the circle into the mark's rounded square, then fades into O02 or L01.
- **O02-Welcome**: Picking a language re-renders the screen in that language at once, before Continue. Preselect the phone's locale if bn or hi, else English. Per-app locale (LocaleManager on 13+). Book titles never change script.
- **O03-Access**: Allow access opens ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION; check isExternalStorageManager() in onResume, then O04. Choose folders opens ACTION_OPEN_DOCUMENT_TREE with a persistable permission. Android 8 to 10: READ_EXTERNAL_STORAGE. No internet permission, ever.
- **O04-Scanning**: The scan sweep loops only while the scan runs. Counts only grow. Throttle updates to 4 per second. Scan end opens O05 after 600 ms; zero books opens L07.
- **O05-Ready**: N books in M folders: top three folders as 64 dp rows with path subtitles, then "k more folders". The number counts up. Unsupported files are not counted. Open library clears the onboarding back stack.
- **L01-Library** (dark): Clean tab bar, never collapses. Card meta is one label: N%, New or Finished; PDF/TXT as "PDF · 48%" in the meta line. Edit chip pinned right opens L10. Tap opens the reader immersive. One shared Haze source.
- **L02-Library-Light**: Same as L01 in light tokens. Cards and the hero keep white text on the cover's palette tint in light mode. Appearance changes crossfade the whole screen in 200 ms.
- **L03-Sort-Filter**: Grows out of the "Recent" button, never from the bottom edge. No close button: changes apply live; done, back, scrim tap or drag down dismiss. Counts ignore their own section's filter. Layout List switches to L13. Sort Indic titles by grapheme cluster.
- **L04-Book-Menu**: Long press lifts the card in place and the menu grows from its corner. Icon row: Share, Details, Select. Show in folder opens the system Files app. Delete file opens L12. Remove from library keeps the file, with Undo.
- **L05-Multi-Select**: The tab bar morphs into the action bar (count plus Share, Add to shelf, Mark finished, Remove). Selection survives rotation and filtering. Remove only removes from the library, with Undo.
- **L06-Book-Details**: Text quality row only for Bangla/Hindi PDFs that need fonts (engine `needs_fonts`), worded "fair" or "low", no warning colour; Install works offline. Show in folder opens Files. EPUB/TXT show Length instead of Pages. Dates drop the current year.
- **L07-Library-Empty**: No illustration, no "error". Two actions: Scan again and Choose folders; + opens a file from Files straight into the reader. Say what was searched and which formats count.
- **L08-Search**: No large title. The round search button morphs into the field, which rides on the keyboard with back beside it. Titles search on every keystroke; inside-book search after 400 ms or the search key. Recent searches are local.
- **L09-Search-Results**: Field docked at the bottom with back beside it; results scroll above. Status and Stop in the Inside books header. Rows stream in without shifting what is on screen. Matching ignores ZWJ/ZWNJ and unifies nukta forms.
- **L10-Shelves**: Changes save immediately. Tap name = rename inline, drag handle = reorder with haptic ticks, swipe left = delete shelf (books stay) with Undo. Automatic shelves are switches after custom shelves.
- **A01-Archive**: Hero tile morphs into the goal sheet (A03). Streak never breaks before midnight. Clean tab bar. Last read opens the reader immersive. Paths use a middle ellipsis.
- **A02-Archive-Scrolled**: Same screen scrolled. A 17 dp centred "Archive" fades in over the scroll edge. Content ends 110 dp above the bottom. "Also found k MOBI and k FB2" style counts. Finished covers show finished books only.
- **A03-Goal-Sheet**: Morphs from the hero tile and back. Changes apply only on the check; close discards. Steppers repeat on hold. Reminder: POST_NOTIFICATIONS on 13+, local alarm, fires only if the goal is not met.
- **A04-Folder**: Reached only from the Archive. Not recursive: subfolders are rows on top. Row tap opens the reader immersive. Sort and More menus morph from their buttons. Rings equal card percentages.
- **A05-Stats**: Minutes from reading sessions per local day (page visible 10 s+, idle over 2 min ends a session). Heat steps: 0, under 15, 15 to 29, 30 to 59, 60+. Today outlined. Tapping a day shows minutes and books.
- **R01-Reader-Immersive**: Laid out once in the immersive frame (28/28/64, 720 high), never re-paginated when chrome toggles. Tap zones 28/44/28%. Hint 3 dp at right 4, top 150, bottom 120; marker and footer from engine progress and layout pages (percentage until pagination finishes).
- **R02-Reader-Chrome**: Chrome = recede (scale 0.928, +46) plus clip at y 740 with a 24 dp page-colour fade, so no word sits under the bottom row or the side bar (150 to 724). Many chapters draw as dense ticks (spacing under 8 dp).
- **R03-Reader-Scrub**: While dragging, the bar widens to 64 dp to the left, labels inside it, the page veiled at 80%, the top bar keeps the starting chapter. Magnifier when knots are under 16 dp apart. Release shows "Back to page N" at bottom 108 for 6 s.
- **R04-Reader-Night**: Hindi interface uses Devanagari digits everywhere. Thumb uses --t1 (#D9D2C5), never white. Same recede, clip and bottom row as R02.
- **R05-Reader-Scroll**: Bubble docks top right (top 40, right 12) inside the faded top band: shown above 1200 dp/s, during a fling or while the hint is grabbed, gone 900 ms after scrolling stops. 64 dp bottom fade.
- **R06-PDF-Page**: Page / Reflow in the top bar; the subtitle shows printed page and zoom. With chrome the page fits x 14 to 340, immersive 8/8. Page strip (off by default) floats at bottom 108.
- **R07-PDF-Reflow**: Small tables are engine text lines joined with ' · ' (selectable, not zoomable); wide tables are pictures fitted to the column with a 32 dp clear-glass expand badge (48 hit area) that opens R08. Subtitle "From page N of M".
- **R08-Figure-Zoom**: Hero transition from the figure and back. Pinch 1x to 6x of fit, double tap fit/100%, rotate turns the figure only. Minimap and zoom pill only above fit. Close, Back or a downward swipe past 1/3 (or 700 dp/s) dismisses.
- **R09-Hold-Repeat**: Turn on touch down; repeat from 400 ms at 2.5/s, r = 2.5 + 9.5((t-0.4)/2.6)^2, cap 12/s at 3 s. Veil and live bubble from the first repeat. Release finishes the current turn.
- **S01-Selection**: Handles move by whole clusters. The menu morphs from the selection and never covers it or its handles: above, else below, else pinned. Yellow is the default dot. Hold a handle at the page edge 500 ms to cross pages.
- **S02-Note-Sheet**: The only sheet that rides the keyboard. Opening it has already saved the yellow highlight; Cancel keeps it. Save disabled until text is typed.
- **S03-Contents**: Morphs from the contents button. Orange only on the current chapter; read chapters neutral; front matter no ring. Highlights and Bookmarks counts. Open scrolled so the current row is in the upper third.
- **S04-Book-Search**: Morphs from the top search button. Results stream in batches: append, never reorder. Footer ring is real progress; Stop stops the engine. Marks: yellow plus 1.5 dp outline. Tapping a result shrinks the sheet into the S13 bar.
- **S05-Appearance**: No scrim; opens at the medium detent (top 388) so about 9 lines preview live. Spacing, margins, size and font are all in the layout key: relayout but keep the place. Justify and Page number below the fold with Light. PDF night row only for PDFs.
- **S06-Font-Pack**: Only Bangla/Hindi PDFs that need fonts, first use of Reflow, search or copy; never on open, never a dialog. While shown: a page-colour band under the card and the side bar starts at 248.
- **S07-Share**: Morphs from the share button. Sends the real file via FileProvider + ACTION_SEND. Pages as PDF only for PDFs. Quote card uses the selection, else the latest highlight, else is disabled.
- **S08-Page-Range**: One continuous tint band per row behind the selected run; badges on first and last page. Tap sets From, next tap sets To. Size is an engine estimate, always "about". Create PDF morphs into the S14 progress capsule.
- **S09-Quote-Card**: Save writes a 1080 x 1350 PNG to Pictures/Akkhor (no permission on API 29+); Share sends the same PNG. Over 400 characters: "Shortened" chip plus Edit text. No app mark on images.
- **S10-More-Menu**: Book details, Go to page, Lock rotation. Show page strip toggles R06's strip. Show in folder opens Files. Report text problem writes a local file and opens the share menu.
- **N01-Notes**: Quotes are book text: solid surface, never glass, in the book's serif, with a colour rule AND the colour name in the meta line. Inline search filters notes only.
- **N02-Book-Notes**: Order by stored position, not page numbers; chapter headers come from the outline. Export writes UTF-8 Markdown or text in the book's script and opens the share sheet.
- **N03-Note-Edit**: Autosaves (400 ms after typing, and on leaving): no Done button. Delete asks: note only, or highlight and note, then Undo. Go to page flashes the highlight once.
- **T01-Settings**: Every setting applies at once from DataStore, no Save. Chevron rows push a sub-page; up-down rows open a small glass menu in place. Theme and font here are defaults for books never opened.
- **T02-Language**: Applies immediately (LocaleManager on 13+, recreate with a 200 ms crossfade below). Each card previews its own language, digits included.
- **T03-Scanning**: Whole device needs All files access; if declined, chosen folders (SAF). Turning a format off hides those books, never deletes files. Middle-ellipsize paths.
- **T04-Reading**: Tap zones 28 / 44 / 28. Show page arrows off removes both arrows and centres the bottom bar. Hold speed has 5 detents; volume keys never turn pages while TalkBack is on.
- **T05-Eye-Comfort**: Warm light fades in over 600 ms at the scheduled time. In-app Reduce motion and Reduce transparency override the system when on.
- **T06-Storage**: Sizes computed off the main thread. Clear needs a second tap within 3 s and never touches books, highlights or notes. Font pack install is offline (bundled) and rebuilds text for affected PDFs.
- **T07-About**: The O01 mark. Versions from BuildConfig and Native.version(). "See app permissions" opens Android app info. Licence list generated at build time.
- **T08-Time-Picker**: Never Android's Material TimePicker: a glass wheel sheet that morphs out of the tapped numeral. 24 h or 12 h follows the phone. Equal start and end disables Save.
- **X01-DRM**: DRM files are never opened. Title and author from the OPF (engine `peek`); the real cover only if not encrypted, else the placeholder. "Open in another app" is the primary action. Remove offers Undo.
- **X02-Damaged**: The file's own first page as far as the engine drew it, cut where the data ends. Only for files the engine cannot open at all; partly damaged PDFs open with "This page couldn't be read" placeholders. The sentence follows the engine's error kind.
- **X03-Unsupported**: The scanner stores unsupported files (KFX, CBR, CB7) with supported = false. The sheet grows from the tapped card. Close or swipe down = "Keep in library".
- **X04-Missing**: Before this dialog, relink silently by size + engine fingerprint among scanned files; show it only when nothing matches. Find it again uses ACTION_OPEN_DOCUMENT and keeps place, highlights and notes when the fingerprint matches.
- **X05-Access-Denied**: Check isExternalStorageManager() in onResume. Library, progress and notes stay visible from Room. Close collapses the banner into an "Access off" pill. After access returns, rescan.
- **X06-Open-With**: Open with goes straight to the immersive reader. Add the real path if readable, else copy once into Documents/Akkhor/Received. Toast 8 s with Undo. Duplicates (same fingerprint) open at their saved place.
- **X07-Loading**: No spinners. Room rows first; covers fill in. PDF pages: quarter-scale bitmap at once, then 256 dp sharp tiles crossfade in (150 ms each). Skeletons static with Reduce motion.
- **X08-Accessibility**: At font scale 1.3+ the cover grid becomes rows and the hero stacks; tab labels cap at 14 sp. Book text follows Aa, not the system scale. Increase contrast: melt tint 94%. Reduce transparency: opaque tint.
- **X09-Bangla-Hindi-UI**: Digits follow the interface language in all chrome; book text, titles and authors never change script.
- **X10-PDF-Password**: Only for user-password PDFs (engine error kind 3/4). The panel rides on the keyboard. Wrong password: one soft shake, a calm helper line, no red, no lockout. Remember stores the password with the Android Keystore, keyed by file fingerprint, excluded from backup.
- **L11-Add-To-Shelf**: Grows from the control. Round checks have three states: off, mixed, on. A new shelf is typed inline and starts ticked. Done applies in one transaction with Undo.
- **L12-Delete-Confirm**: The only way a file gets deleted. Name the file, its folder and the highlights or notes that go with it. Focus starts on Cancel. Cannot be undone.
- **L13-Library-List**: Books as 84 dp rows in one glass group, same order and labels. Switching layout moves each cover from card to thumbnail (shared element).
- **L14-Library-Scrolled**: Large title scrolls away; a 17 dp centred title fades in; shelf chips pin under it. Tab bar and search never move. Tapping the compact title scrolls to top.
- **R10-Book-Opening**: Card bounds grow to the screen (520 ms) with the cover kept at card size, page appears from a quarter-scale render then sharp tiles, no spinner. First open shows chrome 2.5 s; the tap-zone tip appears once per install.
- **R11-End-Of-Book**: Reaching the end marks the book Finished automatically; the switch undoes it. Next book = next unfinished in the same folder or shelf. No rating anywhere.
- **S11-Go-To-Page**: The More menu morphs into this panel. Page or Percent; accepts ASCII or native digits. Out of range shakes 3 x 4 dp. After the jump "Back to page N" for 6 s. EPUB pages are layout pages.
- **S12-Highlight-Menu**: Tap on a saved highlight. Same panel and placement as S01: current colour checked, Remove in red. Colour change crossfades 200 ms. Remove: fade plus Undo (8 s).
- **S13-Search-Bar**: Replaces the bottom row while stepping through matches. Previous/next cross pages and chapters; "+" while still streaming. Close clears marks.
- **S14-PDF-Export**: Create PDF morphs into the progress capsule. Ring = real engine progress. Success: check, then the share menu. Failures are toasts with one action. Stop deletes the partial file. Cache files expire after 24 h.
- **N04-Notes-Empty**: Only when there are zero highlights. A one-time demo, hidden from TalkBack.
- **X11-File-Changed**: Compare size, mtime and fingerprint on every open. Re-anchor places and highlights by quoted text plus context (engine `findQuote`), then by unique text, else keep them unplaced in Notes. If the file changes while open, keep reading the old bytes until Reload.
- **X12-TalkBack**: One virtual node per paragraph (engine `paragraphsOnScreen`, ExploreByTouchHelper), highlights announced after the text, custom actions (next/previous page, next chapter, highlight paragraph, add note). The side bar is a slider by chapter.
- **X13-Landscape**: Landscape reader: 560 dp centred column, no recede, one top row of controls, arrows in the side margins at mid height. Library: hero left, 3-column cards right.
