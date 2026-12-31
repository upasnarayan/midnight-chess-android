# Midnight Chess for Android

Native, offline chess built with Kotlin, Jetpack Compose, and Stockfish 19 Lite.
This is not a WebView or a wrapper around the website. Android 8.0+ (API 26),
64-bit ARM phones and x86-64 emulators are supported.

## Features

- Play the computer or another person on the same device. No accounts or server.
- Stockfish only, without an engine selector or custom weakening.
- Default opponent: Skill Level 0, Elo limiter off, 600 ms per move. New game has
  a native Skill Level slider from 0 to 20 without estimated Elo labels.
- Advanced controls for native Skill Level, Elo limiting, Elo target, and time.
  Fields appear in Skill Level, search time, then Elo order.
  Advanced starts in Skill Level mode; checking **Use Elo instead of skill level**
  enables the precise Elo field and disables Skill Level. Existing saved games
  retain their actual settings; changing the slider does not affect training strength.
- Legal moves, check/draw detection, castling, en passant, four promotions,
  undo, board flip, legal-destination hints, and PGN sharing.
- Pieces animate over 480 ms, matching the website, for human/computer moves and
  undo. Castling moves the rook too; promotion changes the piece at the end.
  Computer-game undo reverses both plies in order. Android's disabled-animation
  setting skips movement. Flip, resize, reset, new game, and restored saves do
  not replay old moves; interrupted movement cannot change the actual game.
  Board flip rotates the board over 480 ms with the pieces kept upright.
  The computer may calculate during your move, but its reply is applied only
  after the current piece movement and board flip have finished. Undo or a new
  game invalidates any queued reply; reduced motion introduces no extra delay.
- Saved games, themes, and settings stay on the device.
- New game and suggestion dialog edits survive screen rotation. PGN sharing
  sends a real `.pgn` file with temporary read permission, not text mislabeled
  as a file. Suggested moves use SAN, including promotion choices.
- Six theme presets and custom RGB sliders. Trails, suggestions, selection,
  and legend adjust together. Dark accents are lightened for readable text.
- Full-strength suggestions with separate Default/Advanced time and depth.
  Defaults: 600 ms and depth 20; supported ranges: 100–5000 ms, 1–64 plies.
- Reset to before the latest significant mistake, with confirmation before
  discarding moves. Full-strength analysis uses 300 ms/depth 18 per search,
  with a threshold of 100 centipawns. Mate distance changes alone are ignored.
  If no significant mistake is found, a result dialog explains that the game
  was left unchanged instead of silently returning to the normal turn status.
- Visible top-right close controls on every settings/game dialog.
- Dialog action labels are centered, paired controls share equal dimensions,
  and standalone actions span the content width with consistent padding.
  Dialogs use 90% of available width (up to 600dp), reducing phone side margins
  to about half their former size while retaining scrolling and close controls.
  Their maximum height also halves the spare vertical margins relative to the
  former 650dp limit; short dialogs still wrap their content rather than stretch.
- A width-first board: portrait phones and tablets use all available width
  except 8dp on each side. Landscape puts controls in a left rail, not above
  the board, and sizes the board to the remaining width and usable height.
  Compact portrait actions stay pinned outside the scrollable board region.
  Player strips align to the portrait board edges or the landscape board's
  top and bottom in the rail.
- Website-style header branding: a rounded knight badge and a single-line
  **midnight**chess. wordmark that sizes to the available space. The badge and
  dot use the selected theme accent, including custom RGB colors, while the
  text retains readable light and muted colors.
- Training tools and move history open in dialogs, instead of pushing controls
  below the screen. Suggestion settings return to Training when closed.
  The primary bar is **Undo | Suggest | New | ⋮**, with 48dp touch regions
  and slimmer visual buttons. Tapping **More options** opens an anchored,
  scrollable expansion of all six actions: Undo/Suggest/New, then
  Flip/History/Training, with Theme and About beneath. The legend is also
  available in History. When measured labels cannot fit on one line, the bar
  wraps into Undo/Suggest above New/⋮ instead of shrinking the board or text.
  The mode depends on window dimensions and font scale, not current captures.
  On exceptionally short windows or large fonts, content scrolls rather than
  shrinking the portrait board or user text.
  Portrait top and bottom padding is 3% of usable height, bounded to 8–32dp
  and reduced only when necessary to fit. Spare space is distributed above
  and below the width-filling board: turn status is centered between the
  header and opponent, and the legend between player and buttons. Narrow
  landscape rails use 36dp visual button surfaces inside 48dp touch regions.
- The opponent is labelled Computer. Stockfish attribution remains in About.
- Finished games color the existing status bar: gold for a human win or either
  local player's win, slate blue for a human loss, and light gray for a draw.
  Full outcome text remains available to screen readers; color is not the only
  indication. These colors stay consistent across themes, and the final board
  is never tinted or dimmed. A newly finished game reveals its result color
  left-to-right over 650ms without moving the board. Restored results and
  disabled system animations show the complete bar immediately. Undo clears it.
- Each player's label shows the opposing pieces they have captured, in capture
  order, matching the website. Icons use a contrasting chip background and
  wrap to another row when needed. Strips reserve enough height for all 15
  opposing pieces at the current width so captures never resize the board.
  Lists derive from replayed move history, including en passant and captured
  promoted pieces, so undo, mistake rewinds, restored saves, and board flips
  remain consistent without additional saved state.
- Suggestion and selection borders stay inset inside their squares, including
  when the board is flipped. Theme presets and the footer stay visible, with
  custom RGB sliders under an expandable dropdown.
- Startup uses Android's native indeterminate loading indicator, rather than a
  custom Compose animation, with a Loading game label. If Android animations are disabled, startup
  checks the actual Android animator setting and shows text-only loading status
  instead of a frozen spinner. Changes to that setting update a visible loading
  screen immediately. Startup tests use the real activity/frame clock and a
  pending background restore, not only an isolated spinner. Saved preferences
  are opened off the UI thread. No artificial startup delay is added.
- Both main action rows use visible themed buttons. Enabled labels and borders
  use the selected accent; disabled actions retain a muted outline.
- Searches show a progress status without flashing Cancel search buttons.
  New game, undo, or playing another legal move still invalidates pending work.
  Short game-status labels omit terminal periods; descriptions use sentences.
- File letters and rank numbers stay inside the board without reducing its size.
  Thinner highlight borders leave protected gaps around coordinate labels.
  Coordinate labels are transparent and capped at 30% of a square, including
  with large text, so opaque coordinate patches cannot hide pieces.

All engine code and neural-network data are in the native library. There is no
INTERNET permission, runtime download, telemetry, account, or remote multiplayer.
This uses the upstream Stockfish.js 19.0.2 C++ **Lite** build option, compiled
natively for Android, not its JavaScript/WASM runtime. It is the same engine
variant used by the website, with a much smaller model than full Stockfish 19.
Lite is weaker than the full model; full-strength suggestions mean Skill 20 of
this bundled Lite engine, not the larger full-model build.

The Lite network is embedded using upstream's standard INCBIN support. Android
loads it with the native library, with no asset unpacking or second model file
in app data. Obsolete full-size model files from earlier test builds are removed
when the engine loads. Subsequent searches reuse the native engine. Engine work
is off the UI thread. Cancelling a task discards its result; an in-flight native search may
finish its current bounded calculation before the next task can start.

Elo targets are approximate. Even the lowest Stockfish setting can be difficult.
Suggestions and mistake rewinds are finite analyses, not guaranteed winning moves.
Games end automatically on threefold repetition and the fifty-move rule.
Insufficient-material detection matches the web version: bare kings, a single
minor piece against a bare king, or bishops only on the same square color.
Knight-versus-knight and bishop-versus-knight endings remain playable.

It also reuses a native engine rather than recreating web workers, so cancelling
an analysis can leave its bounded native calculation finishing before the next
search starts. These are known platform differences, not claims of complete UI
or timing parity.

## Try on your phone

Open this repository's **Releases** page in your Android browser and download
the `.apk` test build. Allow installation from that browser if Android requests
it, then open Midnight Chess. You do not need Android Studio or Copilot installed.
The APK includes the native Lite engine and its model; its size is shown with the release.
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
The wrapper pins Gradle 8.13. The small Lite model is vendored at
`engine/networks/nn-61e7af4bb97d.nnue`; the build verifies its complete SHA-256
before embedding it. No model download or extraction is required at build time
or runtime. Initial dependency and SDK installation still needs internet access.
Model provenance and the source release checksum are recorded in `licenses/NOTICE.txt`.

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

The manually dispatched **Capture Play Store screenshots** workflow captures four
unaltered native screens each at 1080x1920 (phone), 1920x1080 (7-inch-class
tablet layout), and 2560x1440 (10-inch-class tablet layout). Logical densities
exercise the responsive layouts; these are emulator configurations, not physical
hardware certifications. The artifact includes dimensions and board bounds.
Its screenshot test is skipped unless explicitly enabled by that workflow.

The Android privacy policy is bundled for offline reading under **About →
Privacy policy** and published at
https://upasnarayan.github.io/midnight-chess/android-privacy.html for Play Console.
It covers local retention/deletion, user-directed PGN exports, the absence of
developer-operated telemetry, and a public privacy contact. Keep the bundled
policy and hosted page consistent when data handling changes. This policy
applies to Android, not the separate browser game. The owner must still review
Data safety, audience/content rating, export declarations, and final signing.

Native libraries use a recent NDK and 16 KB ELF page alignment. Validate the
release bundle and test it on required Android/device configurations before
submitting to Play. This initial version is a test build, not a Play-ready claim.

## Source and licenses

This application is distributed under GPLv3; see `LICENSE`. Both native engine source and
rules-library source are pinned git submodules:

- Stockfish.js 19.0.2 native Lite (`6ab3d63f7fe06d609b113f1caff2eac039542843`), GPLv3.
- Chesslib 1.3.7 (`2e9b4e1a71a84d4fe147e762cf39c82a8cd4c251`), Apache 2.0.

`licenses/NOTICE.txt` records provenance. Build preparation bundles their license
texts; the app exposes them under About. JNI/CMake integration and all app code
are here. When distributing binaries, supply the matching complete corresponding
source (including submodules, build files and engine network) under the applicable
licenses, not only an unrelated latest source branch. Preserve notices.

The existing [web version](https://upasnarayan.github.io/midnight-chess/) is
maintained separately and is unchanged by this project. Designs and product
behavior are aligned, but Android has its own native interface and release process.
