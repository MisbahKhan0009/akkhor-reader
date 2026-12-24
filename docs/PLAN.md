# Akkhor Reader: plan

Draft 4, 2026-12-01, last updated 2026-12-24. The Android app on the Akkhor engine
(`MisbahKhan0009/akkhor`). Draft 3 lives in the claude.ai project
(`claude/akkhor-reader-app-plan.md`); this file replaces it and is
updated as phases finish.

Design: 79 hi-fi boards on the "Akkhor Reader screens" canvas
(claude.ai/artifact/JYz5CbbU9rR1ueuhyr6kmL), with the index
`claude/akkhor-reader-screen-spec.md` and the engine answers
`claude/design-answers-for-engine.md` in the project. The boards are
the specification: every screen is built from its board, values from
the F01 to F05 foundation boards (tokens, materials, components, icons,
motion). A local copy of the boards sits in `design/boards/` (not in
git).

Changes in draft 4: every engine format is in (PDF, EPUB, MOBI, AZW3,
FB2, CBZ, TXT); the engine's interface is version 2 (passwords, error
kinds, layout options, links, pictures, paragraphs for TalkBack, one
outline for every format, peek, fingerprints, quotes, PDF export with
progress, long chapters in parts); decisions taken for the open
questions (below).

## 1. Goals

| Goal | In practice |
|---|---|
| Offline | No `INTERNET` permission. Nothing fetched, nothing tracked. |
| Light | APK under 12 MB for arm64 (engine about 6.4 MB). RAM under 120 MB reading a large PDF. Library on screen under 400 ms from a cold start. |
| English first, Indic-ready | English interface by default, Bangla and Hindi as choices (first launch and Settings). Books in all three read correctly. |
| Eye-friendly | Four reading themes, warm light, dimming, PDF night with photos kept, calm motion. |
| Direct sharing | Real files through Android's share menu. |
| Apple-like Liquid Glass, not Material | Own design system, Akkhor Glass, from the F boards. No `material3`, no Material look. |
| Fluid | Springs, interruptible, 60 to 120 fps, Remove animations respected. |
| Finds every book | Whole-device scan (All files access) or chosen folders. |

## 2. Decisions on draft 3's open questions

Taken so work can go on; Misbah can change any of them.

| Question | Decision |
|---|---|
| Repo | `MisbahKhan0009/akkhor-reader`. Until it exists, the code lives on the `app` branch of the engine repo (its own history, its own CI) and moves over whole. |
| App name | Akkhor Reader (application id `dev.akkhor.reader`). |
| Minimum Android | 8.0 (API 26). Blur from API 31 (RenderEffect); solid glass below. |
| Default look | Follow the phone; the boards' dark variant when the phone is dark. |
| Interface languages | English, Bangla, Hindi (`values`, `values-bn`, `values-hi`). Bangla and Hindi strings need a native reader's check before release. |

## 3. Stack

| Part | Choice |
|---|---|
| Language | Kotlin 2.x, JVM 17 |
| UI | Jetpack Compose with Foundation only (`compose.foundation`, `ui`, `animation`); no `material` or `material3` |
| Glass | Haze (`dev.chrisbanes.haze`, blur only), one source per screen; solid fallback on API 30 and below, battery saver, Reduce transparency |
| Engine | `libakkhor.so` built by this repo's CI from a pinned engine commit with cargo-ndk (arm64-v8a, armeabi-v7a, x86_64); `dev.akkhor.Native` copied from the engine as-is |
| Data | Room (books, shelves, positions, highlights, notes, sessions), DataStore (settings) |
| Background work | WorkManager (scan, covers, page counts) |
| Fonts | Inter, Noto Sans Bengali, Noto Sans Devanagari, bundled (OFL), subset |
| Navigation | own small navigator (state-based, shared-element transitions), no navigation-compose Material deps |
| Build | Gradle (Kotlin DSL, version catalog), R8, resource shrinking, ABI splits; CI on GitHub Actions builds debug and release APKs on every push and reports their size |

No analytics, no ads, no Firebase, no image loading library.

## 4. Modules

```
:app              activity, navigation, themes, interface language, DI by hand
:design           Akkhor Glass: tokens, glass, bevel buttons, tab bar, sheets that
                  grow from their source, menus, sliders, switches, segmented
                  controls, toasts, animated icons, springs
:engine           Kotlin wrapper over dev.akkhor.Native: coroutines, threads,
                  bitmaps, JSON parsing, error kinds as types
:data             Room database, DataStore, scanner, file access, fingerprints
:feature-onboarding  O01 to O05
:feature-library  L01 to L14, A01 to A05 (archive), X03 to X06
:feature-reader   R01 to R11, S01 to S14, X01, X02, X07, X10 to X13
:feature-notes    N01 to N04
:feature-settings T01 to T08
```

## 5. Phases

Each phase gets `docs/phases/A<n>.md` (screens, data, tests, done-when)
before its code, and a review after it.

| Phase | Content |
|---|---|
| A1 Skeleton | Gradle modules, CI building the engine and the APK with a size report, `:engine` wrapper over the whole interface, `:design` tokens and base components, three languages, app shell with the tab bar. Done 2026-12-02 ([review](reviews/A1.md)). |
| A2 Library | Onboarding (O01 to O05), scanning, Room, covers, Library (L01 to L14), book details, search over titles. Built and reviewed ([review](reviews/A2.md)); phone checks open ([where it stands](phases/A2.md#where-it-stands-after-the-second-session)). |
| A3 Reader | Page view (PDF, CBZ) and reflow (EPUB, TXT, MOBI, FB2, PDF reflow), immersive and chrome states, themes, Appearance, side bar with knots, hold-to-repeat, positions saved, contents, go to page, end of book. Built and reviewed ([review](reviews/A3.md)); phone checks open ([where it stands](phases/A3.md#where-it-stands)). |
| A3b Design faults | What the [design review](reviews/design-2026-12.md) found short of the spec: covers, hero card, controls and tabs that do nothing yet ([plan](phases/A3b.md)). Its proposals about the spec wait for the owner. |
| A4 Annotations and search | Selection, highlights, notes, bookmarks, search in book and library, Notes tab and export. |
| A5 Sharing and PDF extras | Share sheet, page range export with progress, quote cards, figure zoom, receiving files. |
| A6 Comfort and settings | Warm light, eye comfort schedule, Settings (T01 to T08), archive and stats, states (X01 to X13), accessibility, landscape. |
| A7 Release | Phone benchmarks, accessibility pass, signed APK on GitHub Releases. |

## 6. Targets

| Metric | Target |
|---|---|
| APK, arm64 | under 12 MB |
| Library on screen, cold start | under 400 ms |
| First page of a book | under 300 ms |
| Page turn | 60 fps on a mid-range phone |
| RAM reading a 300 MB PDF | under 120 MB |

## 7. CI

- Every push to `main` builds the engine library (cached by commit),
  checks the rules, runs the unit tests, builds debug and release APKs
  and reports their sizes, then runs the smoke test on an Android 14
  emulator.
- The emulator draws through swangle since 2026-12-23. With the older
  swiftshader_indirect it ended by itself in most runs; side by side
  (run 51383540227) the old mode died and swangle passed the whole walk.
- The smoke job stays non-blocking for now; it is read on every run
  before a phase is ticked.

## 8. Rules

- Commits are authored by Md. Misbah Khan only, with no co-author lines.
- Plan before code for every phase; review after it.
- Plain words in the interface and in docs; no em dashes.
- The app never has the `INTERNET` permission.
- Glass never under book text.
