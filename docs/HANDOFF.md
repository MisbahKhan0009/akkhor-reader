# Handoff

Written 2026-12-24 (Dhaka), for whoever goes on with Akkhor Reader, a
person or a new chat. It says where things are and what to do next; the
detail is in the documents it points to.

## In short

- The Library (A2) and the reader (A3) are built, on `main`, and green on
  CI, the whole walk on the Android 14 emulator included. The last code
  change is `b1efecd` (CI run 51420073620).
- The app has never run on a real phone with this code. A2 and A3 are not
  ticked until it has.
- Next: the phone check, then phase A4 (selection, highlights, notes,
  bookmarks, search in books), its plan first.
- Try it: open the newest [CI run on `main`](https://github.com/MisbahKhan0009/akkhor-reader/actions?query=branch%3Amain),
  Artifacts, `akkhor-reader-arm64-...`. Needs a GitHub login. It is a
  debug build, larger and slower than the release one.

## Do this next, in order

1. **Phone check on the Realme 9i** (list below). Fix what it finds.
2. **Tick or correct** "Done when" in [A2](phases/A2.md) and
   [A3](phases/A3.md) with the numbers from the phone.
3. **Look once more at the scanner.** The last fixes (F1 to F4 in
   [reviews/A2.md](reviews/A2.md), commit `1ef15a9`) have tests but were
   not reviewed by anyone who did not write them. N7 in
   [reviews/A3.md](reviews/A3.md) was.
4. **Answer the proposals** of the
   [design review](reviews/design-2026-12.md): five things in the spec
   itself. The faults it found in the app are fixed
   ([A3b](phases/A3b.md)); the database is at version 4 since then.
5. **Write `docs/phases/A4.md`** and push it before any A4 code.

### Phone check

| Check | Why |
|---|---|
| Open real books: a long Bangla one, a big PDF, one of each format | only small test books so far |
| Pinch zoom on a PDF | the sums are tested, nobody has pinched |
| Page slide, sheets, menus, icons | the emulator runs without animations |
| Close and reopen, turn the phone, switch apps: same page? | saving the place, on a real device |
| Move and rename a book in Files, then open the app: same place? | the scanner's main promise |
| Share, Show in folder, Delete file (on a file you do not need) | never tapped |
| "+": add a file, add a folder; a book from that folder | the system picker was never used |
| Cold start, first page, memory with a big PDF | targets: 400 ms, 300 ms, 120 MB |
| Bangla and Hindi words in menus | need a native reader |

Numbers: `adb logcat -s AkkhorTiming` prints each first page, and
`adb shell dumpsys meminfo dev.akkhor.reader` the memory. Measure the
release build when it counts.

## What is not built

- Reader: search and bookmark (A4), share (A5) and warm light (A6). Their
  buttons are hidden until then (A3b): add them back in `ReaderBars.kt`,
  with their words in three languages. Links and footnotes do nothing when tapped.
  The card that grows into the reader (R10) and the page bubble of a fast
  scroll (R05) are missing.
- Library: the cover moving between grid and list, language shelves,
  sort by size, scrolling the Shelves page while dragging.
- Notes (A4), Archive and the rest of Settings, landscape (A6). The first
  two have no tab until then: the list of tabs is in `AkkhorShell.kt`.

## Known limits and risks

- When a place can still end up wrong: "Known limits" and F5 to F7 in
  [reviews/A2.md](reviews/A2.md).
- On the emulator, debug build: first pages mostly 170 to 550 ms, 135 MB
  with a small PDF open. Both are over target and unmeasured on a phone.
- Android 8 to 11 and memory cards: read, never run.
- Release APKs are signed with the debug key until A7.

## Rules that do not change

- Commits are by Md. Misbah Khan only: no co-author, no mention of a tool.
- The full plan is written and pushed before a phase's code; an
  independent review follows it, and what became of each finding is
  written down in `docs/reviews/`.
- No Material, no INTERNET. A new permission is a decision, not a side
  effect: the list is in `scripts/guard.py`.
- Every word on screen in English, Bangla and Hindi. Plain words, no em
  dashes.
- Copyrighted test books stay off GitHub.
- A Room change gets a new version number, a migration and its test.
  `data/schemas/` is committed; when it is stale, CI prints the new file.

## How to work on it

- CI is the compiler wherever Google's Maven cannot be reached. Pushing
  `main` or any `work/...` branch builds it, about 10 minutes, and 15 more
  for the walk. A newer push waits for the running one.
- `scripts/ci_status.py main` shows the newest run and the errors of
  failed jobs. `scripts/ci_status.py main shots DIR` also saves the walk's
  screenshots.
- `scripts/scanner_test.sh 8000` runs the scanner's tests on any machine
  with Java and Gradle's jars. Run it before touching the rules in
  `Scanner.kt`: this is where most of the serious faults were.
- `scripts/smoke.py` is the walk. If the emulator ends by itself again,
  look at the step "What the machine says about the emulator" first. The
  cause last time was its graphics mode, now `swangle_indirect`.
- The engine is pinned in `engine.lock` (`7a6e7ba`, the newest engine
  `main` today); the README says how to move it.

## Where things are

| What | Where |
|---|---|
| Plan, decisions, phases | [PLAN.md](PLAN.md) |
| State of each phase | the end of [A2.md](phases/A2.md) and [A3.md](phases/A3.md) |
| Reviews | [reviews/](reviews) |
| Every screen in words, and design answers | [design/](design) |
| The drawn screens | the "Akkhor Reader screens" canvas, claude.ai |
| Engine | [MisbahKhan0009/akkhor](https://github.com/MisbahKhan0009/akkhor), its interface in `docs/api/android.md` |

## Branches

`work/a2-data`, `work/a2-library` and `work/a3-reader` are fully in
`main` and can be deleted. `work/exp-emulator` was a CI experiment and
can go too; its result is in `main`.
