# Midnight Chess for Android

A native, offline chess app with a dark theme. Play against the computer or
another person on the same device, get move suggestions, and revisit mistakes.
No accounts, ads, analytics, or internet connection required.

Prefer a browser? [Play the web version](https://upasnarayan.github.io/midnight-chess/).
See the [web app README](https://github.com/upasnarayan/midnight-chess/blob/main/README.md)
for its features. It is a separate app with its own layout.

## Get the app

1. Open [Releases](https://github.com/upasnarayan/midnight-chess-android/releases)
   on your Android device and download an alpha `.apk`.
2. Allow installation from your browser if Android asks, then open Midnight Chess.
3. Choose **New**, select **Computer** or **Local**, and start playing.

Current released alphas require **Android 8.0 or later and a compatible 64-bit
Android device**. The proposed alpha 15 adds 32-bit ARM support, including
32-bit Android installations such as the Galaxy J6; physical-device testing
is still required before claiming verified compatibility.
You do not need Android Studio or any developer tools.

These are early test builds, not a public Google Play production release.
Updating between test APKs can require uninstalling the previous build.
That removes its saved game, so export your PGN first if you want to keep it.

## What you can do

- **Play your way:** computer difficulty from Skill 0 to 20, optional advanced
  settings, or a two-player game on one device.
- **Get help:** **Suggest** recommends a full-strength move, independently of
  the opponent's difficulty. **Training** can find a recent significant mistake
  and offer a rewind. Suggestions are not guaranteed winning lines.
- **Review and share:** undo moves, flip the board, browse move history, and
  share a game as a PGN file.
- **Choose your colors:** six presets and custom RGB colors, with readable
  highlights and move markers.
- **Pick up later:** your game, theme, and settings are saved on this device.

The board adapts to portrait and landscape phones and tablets. All six action
buttons are shown when they fit; constrained screens use **More options**.
When a pawn reaches the opposite end of the board, choose its promotion using
the Queen, Rook, Bishop, or Knight icon buttons.

## Privacy and help

The app works in airplane mode. It does not collect gameplay data or contact
a server. Sharing a PGN is an action you choose.
Read the [privacy policy](https://upasnarayan.github.io/midnight-chess/android-privacy.html),
also available offline under **About**.

Found a problem? [Open an issue](https://github.com/upasnarayan/midnight-chess-android/issues)
with the app version, device model, Android version, and steps to reproduce it.
Do not include passwords, signing keys, or other private information.

## Source and development

Midnight Chess is open source under [GPLv3](LICENSE), using Stockfish Lite and
Chesslib. See [third-party notices](licenses/NOTICE.txt).

Building, testing, release workflows, and publishing setup are documented in
[MAINTAINING.md](MAINTAINING.md).
