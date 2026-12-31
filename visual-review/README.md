# Visual-review test contract (proposed)

This infrastructure is proposed for review before it becomes release policy.
The reviewer may change the flows, assertions, sizes, recording quality, or
approval requirements in the infrastructure PR. The app-change PR depends on it.
Keep app PRs up to date with their target before final review. The release guard
rejects an untested app/build change introduced by the merge itself, even when
the PR head had passing evidence.

## What this does and does not mean

The pipeline records real Android emulator interactions and makes functional
assertions. A human judges the rendered GIFs and original MP4s. It does **not**
compare pixels against an approved screenshot baseline, automatically judge
aesthetics, or certify every feature/device/position as exhaustively tested.
Native app CI separately checks board geometry, captures, reduced motion,
animation ordering, accessibility semantics, and rule-specific edge cases.

The GIFs contain only emulator-rendered app frames, resized with their aspect
ratio preserved. They contain fixture games, not user data. Original MP4s and
full-resolution checkpoint stills accompany the GIFs.
GIFs skip launch/fixture setup before the first exercised step. The original
MP4 is untrimmed and has play/pause/seek controls in the gallery. Timestamps
refer to that original video. Representative stills are captured while the menu,
history, validation error, RGB picker, policy, training help, and reset confirmation
are actually visible, not only after those dialogs close.

## Proposed review matrix

| Configuration (logical dp) | Text | Density |
|---|---|---|
| Phone 320x568 | 100% | 320dpi |
| Phone 320x568 | 130% | 320dpi |
| Phone 360x640 | 100% | 320dpi |
| Phone 360x800 | 100% | 320dpi |
| Phone 411x891 | 100% | 320dpi |
| Phone landscape 568x320 | 130% | 320dpi |
| Tablet 600x960 | 100% | 240dpi |
| Tablet 800x1280 | 100% | 240dpi |
| Tablet landscape 960x600 | 100% | 240dpi |
| Tablet landscape 1280x800 | 100% | 240dpi |

These are emulator configurations, not physical-device, foldable-posture,
multi-window, or Play device-compatibility certifications.

## Proposed tour coverage on every configuration

| Recording | Flows and assertions |
|---|---|
| `01-play.gif` | Start local game through UI; legal-destination selection; e4 and Undo; castling king/rook placement; en passant capture; cancel promotion and promote to Queen/Rook/Bishop/Knight; real Stockfish forced king capture; computer-game two-ply Undo |
| `02-menus-settings.gif` | Expand full action menu where supported; Flip twice; History; intercept the PGN chooser launch without opening a receiving app; choose Black/Skill/Elo and reject invalid time without replacing the game; save skill then Elo; exercise six theme presets and custom RGB; read offline privacy policy and licenses; restore the actual saved game/theme/orientation |
| `03-training-endings.gif` | Reject invalid suggestion depth and save valid limits; real forced-move suggestion without changing history; reset help; legal-hint switch off/on; find, cancel, and confirm a mistake rewind; human win, real computer-delivered human loss, and local checkmate; legal terminal fixture with all 15 opposing pieces captured by each side |

Seeds set only the initial chess position and settings. Moves, dialogs, menu
choices, validation, engine requests, and rewinds are exercised through actual
app controls. The engine is not mocked. Reset search remains bounded by the
app's existing limits. Assertions never require arbitrary engine evaluations.

The real Android chooser is blocked by an instrumentation monitor before PGN
sharing is tapped. No game is sent. No Play credentials are exposed and these
recording jobs cannot create a release or upload an app.

## Evidence and failure behavior

Each screen artifact includes:

```
README.html                 Open locally to review the evidence
gifs/*.gif                  Three reviewable chapters
video/*.mp4                 Original screen recordings
stills/*.png                Full-resolution checkpoints
contact-sheets/*.png        Sampled frames for quick/AI review
logs/*.txt                  Instrumentation and recorder output
manifest.json               App/harness commits, actual configuration,
                            per-step pass/fail, time range, and file hashes
```

The combined `visual-review-html-bundle` artifact has one `index.html` linking
all screen sizes. Each screen's HTML embeds the GIFs, contact sheets, and labeled
checkpoint images. Open it locally after unzipping; no server or internet is
required. Original MP4s remain separate. The PR contains one short evidence link
that is updated on subsequent runs, not a growing inline media gallery.
Nothing is deployed to GitHub Pages. All Actions artifacts expire after 30 days,
using GitHub's built-in cleanup rather than a separate hosting-retention system.

The manifest distinguishes failed chapters from passed chapters. A recorder
timeout is a failure, even if the UI assertions pass. Videos are not silently
truncated, app frames are not rearranged, and failed chapters are not retried
until they appear successful. A smoke run does not satisfy the full-matrix
`Visual review complete` check. Artifacts expire after 30 days.
The tour checks that landscape status/result text is fully visible rather than
accepting a thin visible sliver as sufficient.

## What the human reviewer should evaluate

- Is the board playable and preserved at each size?
- Are labels, captures, status, legend, and controls aligned and spaced well?
- Are all primary actions reachable, with readable labels and usable targets?
- Does the expanded menu fit or scroll properly, and close after selections?
- Are dialog validation, return paths, and persisted settings understandable?
- Do animations communicate changes without flashes, jumps, or obscuring play?
- Are maximum captures visible/reachable without unexpected layout movement?
- Are the test flows and omissions acceptable before this becomes required?

## Explicit omissions

Not every legal chess position, engine strength, theme RGB, system font setting,
or device is tested. Receiving apps after PGN export, storage/engine failures,
process death, TalkBack, physical devices, other Android versions, foldable
postures, and split screen are outside this recording tour. Reduced motion,
loading behavior, repetition/fifty-move draws, exact motion ordering, and other
edge cases use separate app tests rather than all being repeated in these GIFs.

## Approval chain

Infrastructure PR: agree on this contract and its evidence first.
App PR: review that app change's GIFs and native checks next.
If GitHub authored the PR under your own account, it will not let you approve
your own PR. After reviewing its GIFs, use the exact `GIFs approved: <head-SHA>`
comment supplied with the evidence. The release guard validates that approval
against the tested commit, its completion time, and the comment author's write
permission. A reviewer's standard approving review is also accepted.
Only after the app PR is approved and merged to `main` does a new app version
create a GitHub release and dispatch Internal testing. Neither PR is merged
automatically by this review workflow. CI-only changes do not publish an app.
