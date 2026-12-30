# Midnight Chess for Android

Native, offline chess built with Kotlin, Jetpack Compose, and Stockfish 19.
This is not a WebView or a wrapper around the website. Android 8.0+ (API 26),
64-bit ARM phones and x86-64 emulators are supported.

## Features

- Play Stockfish or another person on the same device. No accounts or server.
- Stockfish only, without an engine selector or custom weakening.
- Default opponent: Skill 0, Elo limiter enabled at 1320, 600 ms per move.
- Advanced controls for native Skill Level, Elo limiting, Elo target, and time.
- Legal moves, check/draw detection, castling, en passant, four promotions,
  undo, board flip, legal-destination hints, and PGN sharing.
- Saved games, themes, and settings stay on the device.
- Six theme presets and custom RGB sliders. Trails, suggestions, selection,
  and legend adjust together. Dark accents are lightened for readable text.
- Full-strength suggestions with separate Default/Advanced time and depth.
  Defaults: 600 ms and depth 20; supported ranges: 100–5000 ms, 1–64 plies.
- Reset to before the latest significant mistake, with confirmation before
  discarding moves. Full-strength analysis uses 300 ms/depth 18 per search,
  with a threshold of 100 centipawns. Mate distance changes alone are ignored.
- Visible top-right close controls on every settings/game dialog.
- A screen-fitting board with always-visible New game, Training, History,
  Suggest move, Undo move, and Flip board entry buttons. Theme and About stay
  in the header. Landscape places the action panel beside the board.
- Training tools and move history open in dialogs, instead of pushing controls
  below the screen. Suggestion settings return to Training when closed.

All engine code and neural-network data are in the installed app. There is no
INTERNET permission, runtime download, telemetry, account, or remote multiplayer.
The first engine action shows **Preparing Stockfish** while unpacking and
verifying the bundled network in private app storage. Later launches verify and
reuse that copy instead of unpacking it again. Subsequent searches reuse the
native engine. Engine work is off the UI thread. Network data uses lossless APK
compression and is unpacked locally on first use; no internet connection is
required. Cancelling a task discards its result; an in-flight native search may
finish its current bounded calculation before the next task can start.

Elo targets are approximate. Even the lowest Stockfish setting can be difficult.
Suggestions and mistake rewinds are finite analyses, not guaranteed winning moves.
Games end automatically on threefold repetition and the fifty-move rule.

## Try on your phone

Open this repository's **Releases** page in your Android browser and download
the `.apk` test build. Allow installation from that browser if Android requests
it, then open Midnight Chess. You do not need Android Studio or Copilot installed.
The APK includes Stockfish's large network; its download size is shown with the release.
After installing, airplane mode can be used to verify offline play and training.

Pre-releases are debug-signed test builds for 64-bit Android phones, not Play
Store releases. Test signing keys can differ between CI builds; Android may
require uninstalling an earlier test build, which also removes its saved game.
Share the PGN before uninstalling if you want to keep a game.

## Build and test

Requires JDK 17, Android SDK 36, NDK 28.2.13676358, CMake 3.22.1, and Python 3.

```sh
git clone --recurse-submodules https://github.com/upasnarayan/midnight-chess-android.git
cd midnight-chess-android
./gradlew testDebugUnitTest lintDebug assembleDebug bundleRelease
./gradlew connectedDebugAndroidTest
```

Set `ANDROID_HOME` or use Android Studio's local SDK configuration.
The wrapper pins Gradle 8.13. The build downloads the pinned Stockfish network
and verifies its official SHA-256 filename prefix. This is a **build-time**
download, not an installed-app network requirement. Keep
`engine/networks/nn-1a298aa575a0.nnue` to rebuild without downloading it again.

GitHub Actions runs JVM tests, lint, both ABI builds, and emulator tests.
The build artifact contains a debug-signed APK for device testing, an **unsigned**
release AAB, and reports. The debug APK is not a production Play Store release.
No production signing credentials are present in this repository.

## Google Play

Application ID: `io.github.upasnarayan.midnightchess`. Choose the permanent ID
before the first Play release. The owner must configure production signing or
Play App Signing, choose a release version, test on real devices, prepare store
assets/support details, and complete current Play Console policy declarations.
The app is not automatically published to Google Play by CI.

Native libraries use a recent NDK and 16 KB ELF page alignment. Validate the
release bundle and test it on required Android/device configurations before
submitting to Play. This initial version is a test build, not a Play-ready claim.

## Source and licenses

This application is GPL-3.0-or-later; see `LICENSE`. Both native engine source and
rules-library source are pinned git submodules:

- Stockfish 19 (`edb0d9db6731067ec50ce619ff372b463bc4dd5d`), GPLv3-or-later.
- Chesslib 1.3.7 (`2e9b4e1a71a84d4fe147e762cf39c82a8cd4c251`), Apache 2.0.

`licenses/NOTICE.txt` records provenance. Build preparation bundles their license
texts; the app exposes them under About. JNI/CMake integration and all app code
are here. When distributing binaries, supply the matching complete corresponding
source (including submodules, build files and engine network) under the applicable
licenses, not only an unrelated latest source branch. Preserve notices.

The existing [web version](https://upasnarayan.github.io/midnight-chess/) is
maintained separately and is unchanged by this project. Designs and product
behavior are aligned, but Android has its own native interface and release process.
