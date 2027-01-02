# Maintaining Midnight Chess for Android

Implementation, build, testing, signing, and publishing notes for maintainers.
For the player-facing overview and installation instructions, see [README.md](README.md).

Native, offline chess built with Kotlin, Jetpack Compose, and Stockfish 19 Lite.
This is not a WebView or a wrapper around the website. Android 8.0+ (API 26),
Build targets are 32-bit ARM (`armeabi-v7a`), 64-bit ARM (`arm64-v8a`),
and x86-64 (`x86_64`). ARMv7 packaging covers 32-bit Android installations
such as the Galaxy J6 even when the processor supports 64-bit instructions.

`scripts/verify_native_package.py` checks APK/AAB ABI coverage, native dependency
architectures, embedded model copies, ELF load alignment, and direct APK loading.
Run `python3 -m unittest discover -s scripts -p 'test_verify_native_package.py'`
for focused checker tests. CI emulator execution uses x86-64, not ARMv7;
successful cross-compilation and packaging do not replace an offline engine
test on a physical 32-bit ARM device.

## Implementation details

Chess pieces and the header knight use a bundled six-glyph monochrome font
(`PieceArtwork.kt`), not the device's emoji font. Both sides use the same
glyph with explicit light/dark fills and contrasting outlines.
The same renderer covers the board, captures, moving pieces and promotion icons.
One shared Typeface, Paint and premeasured glyph bounds are reused; drawing
does not allocate bitmaps or run supersampling. Android's text renderer manages
its own glyph cache. This does not establish identical performance on every device.
The 6-glyph subset derives from Noto Sans Symbols 2 under SIL OFL 1.1 and is
renamed Midnight Chess Symbols. `licenses/CHESS-FONT-OFL.txt` preserves the license.
To reproduce it with FontTools, download the pinned source below and run
`python3 scripts/subset_chess_font.py /path/to/NotoSansSymbols2-Regular.ttf`.
Source: https://github.com/notofonts/noto-fonts/blob/main/hinted/ttf/NotoSansSymbols2/NotoSansSymbols2-Regular.ttf
Expected SHA-256: `630846d528dbe4c4981370a4d0a9475a1fd1491a129bb411f8e157cdb5de13c6`.
The generator verifies six-glyph coverage and rejects color-font tables.

The launcher icon uses the same bundled knight outline as the game, without
wordmark text, on the default green background. Its static vector paths do not
load a font or depend on device emoji. `scripts/generate_launcher_icon.py`
reproduces the drawable from the bundled six-glyph font. The in-game header
retains bold `midnight`, regular muted `chess`, and an accent-colored period.

Repeated board reads reuse one replayed board and its finished-state result until
the saved move list changes. Callers must treat that board as read-only. Move and
undo animation preparation replays history once, and board-flip animation
frames update drawing layers rather than recomposing the whole screen.
Native tests exercise cache invalidation and both-ply undo positions. A warm
software-Canvas drawing comparison is logged with native checks; it is diagnostic
evidence, not a guarantee of physical Samsung startup or frame-time performance.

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
  Promotion uses accessible icon buttons in a 2x2 grid: Queen/Rook above
  Bishop/Knight, drawn in the promoting player's color.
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
  Landscape player names align with the board's top and bottom; lower captures
  grow inward above the name. Branding, status and actions distribute evenly
  through the available rail height. Short rails use smaller decorative branding
  and capture chips, retaining all six actions when measured space permits.
  The rail uses all remaining width, with 8dp outer margins and an 8–24dp
  board gap taken only from spare width, never from the board.
- Website-style header branding: a rounded knight badge and a single-line
  **midnight**chess. wordmark that sizes to the available space. The badge and
  dot use the selected theme accent, including custom RGB colors, while the
  text retains readable light and muted colors.
- Training tools and move history open in dialogs, instead of pushing controls
  below the screen. Suggestion settings return to Training when closed.
  Training's Suggest move and Reset to last good move each use a full-width
  row, retaining readable labels and the existing confirmation flow.
  Roomy layouts show all six actions directly: **Undo | Suggest | New** above
  **Flip | History | Training**. Layouts try six actions with the legend,
  six without it, then denser branding/captures and six actions before using
  overflow. Choices measure actual text and control heights, not font-scale
  breakpoints. Dense six-button rows keep Theme/About in the overflow menu.
  Only genuinely constrained layouts reduce to
  **Undo | Suggest | New | ⋮**, with 48dp touch regions and slimmer visual
  buttons. Tapping **More options** opens an anchored,
  overflow containing only hidden actions: Flip/History/Training,
  with Theme and About beneath. When all six game actions are visible,
  overflow contains only Theme and About. Move history contains
  the move list and PGN export, not the board legend. When measured labels cannot fit on one line, the bar
  wraps into Undo/Suggest above New/⋮ instead of shrinking the board or text.
  Exceptionally narrow windows whose three-column labels cannot fit may instead
  show all six actions in three two-column rows, but only when measured labels
  and the entire control stack fit. Normal portrait/landscape grids retain
  priority; extra height alone never selects two columns. This grid keeps
  Theme/About in a header overflow menu without duplicating game actions.
  The mode depends on window dimensions and font scale, not current captures.
  On exceptionally short windows or large fonts, content scrolls rather than
  shrinking the portrait board or user text.
  Portrait top and bottom padding is 3% of usable height, bounded to 8–32dp
  and reduced only when necessary to fit. Decorative content-edge padding can
  reach zero before content scrolls; system-bar insets remain protected.
  Spare space is distributed above
  and below the width-filling board: turn status is centered between the
  header and opponent, and the legend between player and buttons. Narrow
  action surfaces are 36dp high inside 48dp touch regions. Visible horizontal
  gaps are 12dp, increasing to 16dp in wide button grids.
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
Native layout tests exercise the measured candidate height boundaries and an
exceptionally narrow 196x800dp window. A separate 360x800dp check at 200% system
text size requires every action and Theme/About to remain reachable and
unclipped. It dismisses the Theme/About popup and checks that all six game
actions are displayed before capturing the main screen. The existing eight
visual profiles remain unchanged.
The build artifact contains a debug-signed APK for device testing, an **unsigned**
release AAB, and reports. The debug APK is not a production Play Store release.
No production signing credentials are present in this repository.

### Optimized releases

Version 1.0.1 (code 19) enables R8 code optimization and resource shrinking.
The release uses `proguard-android-optimize.txt` plus a narrow rule preserving
`NativeStockfish.search`, whose exact JNI name is exported by `bridge.cpp`.
There are no application-wide keep rules; Compose, lifecycle and serialization
use their libraries' consumer rules. Native Stockfish is still compiled with
`-O3`; R8 does not optimize C++ or its embedded model. Measure size, startup,
memory and frame times rather than assuming a particular improvement.

CI builds the actual unsigned optimized release AAB, verifies all three native
ABIs, the JNI class mapping, the final DEX native method signature and matching
exported ELF symbols, and archives R8 mapping/shrinking reports for diagnosis.
`scripts/verify_release_jni.py` uses the SDK's `dexdump` and NDK's `llvm-nm`;
unchanged native methods need not appear in R8's mapping.
It also runs a black-box release test that launches the real activity, plays a
move against Stockfish and closes/relaunches the activity to restore the save:

```bash
./gradlew connectedReleaseAndroidTest -PreleaseSmoke=true -Pandroid.injected.build.abi=x86_64
```

`releaseSmoke` selects only those black-box instrumentation sources (no direct
references to app classes that could keep otherwise removable code) and opts
into **debug signing**, not a debuggable build. Never publish that test APK;
normal `bundleRelease` remains unsigned for the owner's release signing.
The test APK alone suppresses two absent optional Error Prone annotations used
by AndroidX Test; the app's R8 configuration does not suppress missing classes.
Only the smoke build keeps `androidx.tracing.Trace`'s public static methods for
AndroidJUnitRunner's separately compiled calls. Normal release bundles do not
include that instrumentation-only keep rule.
Before publishing, also test the signed release on physical ARMv7/ARM64 devices,
including cold start, existing saves/settings, training, undo, promotion and PGN
sharing. Retain `mapping.txt` with each released version for crash deobfuscation.
This prepares a future release only; it does not change the 1.0.0 bundle in review.

## Google Play

Application ID: `io.github.upasnarayan.midnightchess`. Choose the permanent ID
before the first Play release. The owner must configure production signing or
Play App Signing, choose a release version, test on real devices, prepare store
assets/support details, and complete current Play Console policy declarations.
Ordinary pushes never publish to Google Play. Publishing a versioned GitHub app
release (for example `v0.1.0-alpha.13`, including a prerelease) automatically starts
**Send app release to internal testing**. It resolves that tag's exact commit and
configured version code, then starts **Publish Play internal test** on `main`
with that immutable source commit. Drafts and source-only `play-internal-*`
releases do not trigger uploads. There is no production publication step.

### One-time internal publishing setup

1. In GitHub repository **Settings → Environments**, create `play-internal`.
   Leave **Required reviewers** empty and restrict deployment branches to `main`.
   Internal testing requires no separate approval after starting the
   workflow. A future production workflow should use a separate environment
   with required reviewers; this workflow cannot publish to production.
2. In Google Cloud, enable the **Google Play Android Developer API** and create
   a dedicated service account. No Google Cloud Owner/Editor role is needed just
   to publish to Play. Create its JSON key and keep it private.
3. Invite that service-account email in Play Console **Manage account →
   Users and permissions** (at developer-account level, outside the app).
   Grant access only to Midnight Chess with **View app information (read-only)**
   and **Release apps to testing tracks**. Add **Manage testing tracks and edit
   tester lists** only if Play reports that it is required. Do not grant
   production-release, financial, account-admin, or other-app access.
4. Add these **environment secrets** to `play-internal`, never to source or chat:

   | Secret | Value |
   | --- | --- |
   | `PLAY_UPLOAD_KEYSTORE_BASE64` | Base64 contents of the existing upload `.jks` |
   | `PLAY_UPLOAD_STORE_PASSWORD` | Existing keystore password |
   | `PLAY_UPLOAD_KEY_PASSWORD` | Existing `upload` alias key password, often the same |
   | `PLAY_SERVICE_ACCOUNT_JSON` | Complete service-account JSON key |

   In PowerShell, copy the encoded keystore directly to the clipboard:

   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path .\midnight-chess-upload.jks).Path)) | Set-Clipboard
   ```

   Paste it into the keystore secret, save, then clear the clipboard. Base64 is
   not encryption. The existing key alias must remain `upload`; never generate a
   replacement upload key merely to configure CI.

### Publishing an internal test

### PR screenshot review

App changes are proposed in a PR. **Visual release review** exercises three native
UI tours on each of eight phone/tablet/font configurations. The PR's Checks tab
links to the Actions run; download the `visual-review-<screen-size>` artifacts
and open `README.html` to inspect full-resolution screenshots and the per-step
coverage report. Artifacts expire after 30 days. Failures remain in the report.
The scope is all primary features on the listed configurations, not exhaustive
coverage of every chess position, device, accessibility service, or failure mode.
Only the PGN chooser launch is intercepted; no game is sent to another app.

In repository **Settings → Rules → Rulesets**, protect `main`: require a pull
request and the **Visual review complete** status check. If another reviewer is
available, require an approving review with stale approvals dismissed on changes.
GitHub does not allow authors to approve their own PRs. For a sole-maintainer
PR authored by your account, review the evidence and leave the exact comment
`Screenshots approved: <PR-head-SHA>` instead to record your decision.
Do not require an impossible self-review in branch rules. Review and required
checks belong to the PR process, not the publishing workflow.
The workflow supplies evidence; only the reviewer decides whether the screenshots look
acceptable. A two-screen smoke run does not pass the PR's full-review check.

When `app/build.gradle.kts` changes on `main`, **Release app version** creates a
GitHub release only if its configured version tag does not already exist, then
dispatches that exact version to Internal testing. There is no PR-association
or screenshot-approval lookup. CI-only/documentation changes do not trigger it,
and reusing a versionName does not create another upload.
Increment both versionName and versionCode in an app PR intended for release.
For recovery, dispatch **Release app version** on `main` with an exact
`source_commit` from main's history; first leave `dry_run` enabled. Version
metadata and the release target come from that commit, not newer app changes.
An unused `visual-review` environment can remain unused. Production
publishing remains out of scope and needs its own protected approval policy.

The recording harness lives outside app sources and is injected only into the
instrumentation-test APK. The manifest identifies both the exact app commit and
the separate harness commit. Screenshots never contain signing secrets.
No GIFs or videos are generated. Download the combined `visual-review-html-bundle`,
unzip it, and open `index.html`. PNGs are kept at original resolution and stored
once, with additional checkpoints for loading, open dialogs and final boards.

### Internal-test upload mechanics

#### Promoting a tested release to production

**Promote tested app release to production** (`play-production.yml`) promotes
an existing completed internal-test version. It does not rebuild, resign or
upload another AAB. Both the app release and matching `play-internal-<code>`
source release must identify the same main-history commit and version.

Before enabling it, create a **play-production** GitHub environment with a
main-only deployment branch policy and a required reviewer. Add
`PLAY_SERVICE_ACCOUNT_JSON` there using the existing service account, with
Google Play permissions to manage production releases for this app. Keep
production credentials separate from the internal-test environment; the
workflow does not copy or bypass those environment secrets.

Dispatch on `main` with the release tag (for example `v1.0.0`, version code 18).
Keep **dry_run** enabled first. It validates a temporary Play edit and deletes it
without committing. **draft** is the default release status; with dry_run off it
creates a production draft without requesting a public rollout. The commit omits
the optional `changesNotSentForReview` parameter because Google rejects it for
apps whose changes are sent for review automatically. Google may automatically
send eligible changes for review; this workflow does not request review deferral.
Finish the listing, app-content forms, countries and review requirements
in Play Console. Choosing **completed** with dry_run off explicitly requests
production rollout/review, subject to Google approval, managed publishing and
account eligibility. It refuses to overwrite another draft or active rollout
or replace a newer production version.

No new signing key is needed for promotion. The existing upload certificate may
be self-signed; Google Play App Signing uses the configured app-signing key for
installs. Do not regenerate either key for a track change.

Normal flow: publish the reviewed GitHub app release. The version tag must match
the app's `versionName`, and its `versionCode` must be unused on Play. The trigger
uses short English notes linking to the full GitHub release notes. The workflow
builds the tag's source, not a newer app from `main`. No user workflow click is
needed. Layout-preview branches remain unpublished until explicitly released.

To test the trigger against an existing release without uploading, run **Send
app release to internal testing** with its tag and **dry_run** checked. Creating a
GitHub release with a workflow's `GITHUB_TOKEN` does not generate another workflow
run; such release-creation workflows must explicitly dispatch this trigger.
Releases created by the owner or a separate authorized GitHub App use the normal
published-release event.

For recovery or a direct on-demand run, open **Actions → Publish Play internal
test → Run workflow** on `main`. Supply
an unused version code higher than every code already uploaded to Play, a name
up to 50 characters, and English release notes up to 500 characters without
`<en-US>` tags. Codes are explicit rather than derived from CI run numbers, which
could collide with manually uploaded builds. `versionName` remains the app's
configured version; update it in source for a new named app version. A
`source_ref` supplied by the release trigger selects the immutable release
commit; leaving it blank builds the workflow commit.

Leave **dry_run** checked first. It runs the existing JVM/lint/build and emulator
checks and creates a `play-internal-package` artifact containing the unsigned
verified AAB, English notes, build metadata, and complete matching source.
It reads no signing credentials, creates no public release, and does not
contact Google Play. The metadata records the exact source commit and version
code; `PLAY_VERSION_CODE` overrides only the code during that build.

When ready, run again with the same reviewed inputs and **dry_run** unchecked.
No additional environment approval is required. The job restores credentials into
private temporary files, signs the AAB, verifies its signature, publishes the
matching complete GPL source as a GitHub prerelease, and uploads the AAB to Play
**Internal testing** with status `completed`. It does not use **Internal app
sharing**, modify testers, or publish a production release. Source prereleases
are public even if Play subsequently rejects the upload. A retry can reuse a
source prerelease only when its commit and archive digest match exactly.

Credentials are not included in artifacts or source archives and temporary key
files are deleted even after an upload error. Restrict changes to publishing
workflows, and review the exact commit before manually running a real upload.
Keep the environment's main-only branch restriction enabled to protect its
secrets. Google Play approval/processing and account eligibility remain external
requirements. An already-used version code cannot be uploaded again, even if a
previous release was discarded.

The manually dispatched **Capture Play Store screenshots** workflow captures four
unaltered native screens each at 1080x1920 (phone), 1920x1080 (7-inch-class
tablet layout), and 2560x1440 (10-inch-class tablet layout). Logical densities
exercise the responsive layouts; these are emulator configurations, not physical
hardware certifications. The artifact includes dimensions and board bounds.
Its screenshot test is skipped unless explicitly enabled by that workflow.

Reusable listing PNGs are archived in `store-listing-assets/`, grouped into
phone, 7-inch-class tablet, 10-inch-class tablet, milestone phone screenshots,
and branding. `manifest.json` records dimensions, file sizes, SHA-256 checksums,
source versions and capture runs. Native screenshots are kept unedited.
The launcher icon is 512x512 and the feature graphic is 1024x500. These images
can be downloaded from the repository without depending on expiring Actions
artifacts. The alpha16 game screenshots also represent alpha17, whose only
visual change is the separately archived launcher icon.
MP4s, raw clips and music are not duplicated in Git history. Review-download
links and checksums live in `store-listing-assets/video-links.json`; the files
are hosted as permanent GitHub release assets. The owner decides when a cut is
approved and when this asset PR is merged.

#### Agent workflow: regenerate the showcase

After this workflow is merged, use **Actions → Regenerate showcase → Run
workflow**, select `main`, and supply a published release tag. The CLI equivalent:

```sh
gh workflow run regenerate-showcase.yml --repo upasnarayan/midnight-chess-android --ref main -f release_tag=v1.0.0
```

Workflow source: [regenerate-showcase.yml](.github/workflows/regenerate-showcase.yml).
Capture scenarios: [ShowcaseCaptureTest.kt](visual-review/ShowcaseCaptureTest.kt).
Recorder: [capture_showcase.py](visual-review/capture_showcase.py).
Editing setup and pinned recipes: [prepare_showcase_render.py](visual-review/prepare_showcase_render.py).

The manual workflow resolves a published main-history app commit, builds that
exact app, injects the capture-only test harness, records real native motion,
normalizes variable-frame-rate recordings without changing speed, and renders
the captioned portrait video. Screen coordinates include dialog-window origins.
Every dissolve is confined to added still handles: the live action is preserved,
with a one-second outgoing still hold before the transition.

Generated review videos are attached to the selected existing release with
unique run/attempt names; links appear in the run summary. They do not expire
like Actions artifacts, provided the release/assets remain available. Raw
capture evidence is retained for 14 days. This does not create an app release,
change its version, submit to Google Play, or approve the video.

For a new feature, update the native scenario and recorder stage list, then
update the reviewed editing recipe and its checksum pin. Do not silently
substitute an unverified downloaded renderer.

#### Targeted native reshoots

For a small reshoot, use **Actions → Capture native showcase clips → Run
workflow** on `main`. This separate manual workflow preserves the existing
**Capture Play Store screenshots** workflow; it replaces the targeted workflow
previously available only on `media/native-showcase`:

```sh
gh workflow run capture-native-showcase.yml --repo upasnarayan/midnight-chess-android --ref main -f source_ref=v1.0.0 -f stages=10-themes
```

Workflow source: [capture-native-showcase.yml](.github/workflows/capture-native-showcase.yml).
`source_ref` must be a published, non-draft versioned app release whose resolved
commit belongs to main's history, just like the full regeneration path. The
released app is checked out by that exact commit and the current merged
capture-only harness is injected into its test sources; no app runtime is changed.

`stages` accepts unique comma-separated IDs from `STAGES` in
[capture_showcase.py](visual-review/capture_showcase.py), with no spaces; unknown
or duplicate IDs fail the recorder. Omit it or leave it empty to capture all
milestones. The `native-showcase-clips` artifact contains raw native MP4s,
unaltered PNGs (including settings/theme detail screens), per-stage timing/click
JSON, recorder/test logs, and a timing manifest under `showcase-evidence/`.
Artifacts expire after 30 days; download needed evidence before then. On failure,
inspect the retained logs and partial evidence rather than treating them as a
complete capture.

This read-only workflow does not render or upload release assets. The full
`Regenerate showcase` workflow remains the repeatable capture-and-edit path.
Neither path runs on app commits, changes versions/signing, submits to Google
Play, or approves a video. Preserve real gameplay and label separate seeded
demonstration positions honestly; do not replace footage with fabricated UI
screenshots.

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
texts; **About → Read licenses** opens a separate scrollable Licenses dialog,
like Privacy policy. Its close button and Android Back return to About without
changing the game. The bundled notices and license texts remain available offline
and selectable. JNI/CMake integration and all app code
are here. When distributing binaries, supply the matching complete corresponding
source (including submodules, build files and engine network) under the applicable
licenses, not only an unrelated latest source branch. Preserve notices.

The existing [web version](https://upasnarayan.github.io/midnight-chess/) is
maintained separately and is unchanged by this project. Designs and product
behavior are aligned, but Android has its own native interface and release process.
