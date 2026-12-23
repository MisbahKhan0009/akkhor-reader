# Akkhor Reader

An Android reader for PDF, EPUB, Kindle (MOBI, AZW3), FictionBook, comics
and text that gets Bangla and Hindi right. Offline (no internet
permission), light, and built on the [Akkhor engine](https://github.com/MisbahKhan0009/akkhor).

Status: in development. The Library (A2) and the reader (A3) are built and
wait for checks on a phone; annotations and search (A4) come next. Start
with [the handoff](docs/HANDOFF.md) and [the plan](docs/PLAN.md).

## Modules

| Module | What it holds |
|---|---|
| `:app` | The activity, the O01 splash, the shell with the tab bar, the interface language |
| `:design` | Akkhor Glass: tokens, glass, bevel button, tab bar, icons, the mark |
| `:engine` | `dev.akkhor.Native` (copied from the engine as-is) and the Kotlin wrapper over it |
| `:data` | Room, DataStore, the scanner, covers and kept PDF passwords |
| `:feature-*` | Onboarding, library, reader, notes and settings screens |

Compose uses `ui`, `foundation` and `animation` only. No Material artifact
or import is allowed; CI fails if one appears.

## Building

CI on GitHub Actions builds everything on every push
([`.github/workflows/ci.yml`](.github/workflows/ci.yml)):

1. **Engine library.** `engine.lock` holds one commit of the engine.
   CI checks that `engine/src/main/java/dev/akkhor/Native.kt` is that
   commit's `android/Native.kt` byte for byte, then restores
   `libakkhor.so` for arm64-v8a, armeabi-v7a and x86_64 from its cache,
   or builds it with `scripts/build_engine.sh` (Rust and cargo-ndk).
2. **Rules and versions.** No Material in sources or build files; a table
   of each catalog version against the newest release.
3. **App.** Unit tests, debug and release APKs (R8 and resource
   shrinking, one APK per ABI plus a universal one), no Material in the
   release dependency graph, no `INTERNET` and only listed permissions in
   any APK.
4. **Emulator.** `scripts/smoke.py` walks the app on Android 14; it does
   not block, but it is read on every run.

The job summary has the size of every APK and of the arm64 engine
library. The arm64 debug APK is uploaded as
`akkhor-reader-arm64-<YYYYMMDD>-run<n>-<sha>`.

To build on a computer: JDK 17, the Android SDK, Gradle 9.9.3 (the
version in `gradle/wrapper/gradle-wrapper.properties`; the wrapper jar is
not committed), and the engine library:

```sh
git clone https://github.com/MisbahKhan0009/akkhor ../akkhor
git -C ../akkhor checkout "$(cat engine.lock)"
scripts/build_engine.sh ../akkhor engine/src/main/jniLibs   # needs Rust and an NDK
gradle testDebugUnitTest assembleDebug
```

Release APKs are signed with the debug key until phase A7.

## Moving to a new engine commit

Put the commit in `engine.lock`, copy that commit's `android/Native.kt`
to `engine/src/main/java/dev/akkhor/Native.kt`, and cover any new call in
the wrapper (`WrapperCoverageTest` fails until every call is wrapped).
