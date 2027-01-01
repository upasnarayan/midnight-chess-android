# Visual-review test contract (proposed)

This infrastructure is proposed for review before it becomes release policy.
The reviewer may change the flows, assertions, sizes, screenshot checkpoints, or
approval requirements in the infrastructure PR. The app-change PR depends on it.
Keep app PRs up to date with their target before final review. The release guard
rejects an untested app/build change introduced by the merge itself, even when
the PR head had passing evidence.

## What this does and does not mean

The pipeline exercises real Android emulator interactions and makes functional
assertions. A human judges full-resolution screenshots. It does **not**
compare pixels against an approved screenshot baseline, automatically judge
aesthetics, or certify every feature/device/position as exhaustively tested.
Native app CI separately checks board geometry, captures, reduced motion,
animation ordering, accessibility semantics, and rule-specific edge cases.

Screenshots contain emulator-rendered app frames with fixture games, not user
data. They stay at their original resolution, with no lossy conversion.
No videos or GIFs are generated. Existing end-of-step images are retained,
and additional checkpoints show loading, open dialogs, all four promotion
choices, validation errors, every theme preset, RGB controls, privacy/licenses,
training help, reset confirmation and final boards. Loading uses the real app
with background restoration held by the test, not a mock loading screen or a
production startup delay. Screenshots cannot demonstrate animation quality;
native frame-clock tests retain that responsibility.
After display/font configuration changes, setup warms up the app and launcher
and waits for accessibility idle before the first captured chapter. This lets
the emulator's tablet taskbar/navigation layout settle without adding an app delay.

## Proposed review matrix

| Configuration (logical dp) | Text | Density |
|---|---|---|
| Short phone 360x640 | 130% | 320dpi |
| Phone 360x800 | 100% | 320dpi |
| Phone 411x891 | 100% | 320dpi |
| Short phone landscape 640x360 | 130% | 320dpi |
| Normal phone landscape 800x360 | 100% | 320dpi |
| Tall phone landscape 891x411 | 100% | 320dpi |
| Tablet 800x1280 | 100% | 240dpi |
| Tablet landscape 1280x800 | 100% | 240dpi |

These are emulator configurations, not physical-device, foldable-posture,
multi-window, or Play device-compatibility certifications.
The eight profiles cover three phone shapes in both orientations and one tablet
in both orientations. Large text is repeated only on the short phone. Smaller
320x568 layouts, normal-text short phones and 600dp tablets retain lightweight
native regression coverage without duplicating every visual scenario.
The two-profile pilot uses the short portrait phone and wide landscape tablet.
Four parallel jobs complete the full matrix in two batches, excluding queue time.

## Proposed tour coverage on every configuration

| Screenshot chapter | Flows and assertions |
|---|---|
| `01-play` | Real startup with and without system animations; restored board; local setup; legal-destination selection; e4 and Undo; castling; en passant; cancel promotion and choose each piece from the 2x2 icon grid; real Stockfish reply; computer-game two-ply Undo |
| `02-menus-settings` | All six actions on roomy layouts; overflow contains only hidden actions, never duplicates; Flip; History; intercept PGN sharing without sending; default/Advanced difficulty; validation; saved Skill/Elo; six theme presets and custom RGB; offline policy/licenses; saved-game restore |
| `03-training-endings` | Training and suggestion dialogs; invalid depth; real forced-move suggestion; reset help; legal hints off/on; cancel/confirm a rewind; human win, computer-delivered human loss and local checkmate; new-game dialog over a finished board; final capture and draw with 15 captured pieces per side |

Seeds set only the initial chess position and settings. Moves, dialogs, menu
choices, validation, engine requests, and rewinds are exercised through actual
app controls. The engine is not mocked. Reset search remains bounded by the
app's existing limits. Assertions never require arbitrary engine evaluations.

The real Android chooser is blocked by an instrumentation monitor before PGN
sharing is tapped. No game is sent. No Play credentials are exposed and these
capture jobs cannot create a release or upload an app.

## Evidence and failure behavior

Each screen artifact includes:

```
README.html                 Open locally to review the evidence
stills/*.png                Full-resolution checkpoints
logs/*.txt                  Instrumentation output
manifest.json               App/harness commits, actual configuration,
                            per-step pass/fail, time range, and file hashes
```

The combined `visual-review-html-bundle` artifact has one `index.html` linking
all screen sizes. Each screen's HTML references its labeled PNGs, stored once
rather than duplicating their bytes inside HTML. Unzip the entire folder and
open `index.html`; no server or internet is required. The PR contains one short evidence link
that is updated on subsequent runs, not a growing inline media gallery.
Nothing is deployed to GitHub Pages. All Actions artifacts expire after 30 days,
using GitHub's built-in cleanup rather than a separate hosting-retention system.

The manifest distinguishes failed chapters from passed chapters. An instrumentation
timeout is a failure. Failed chapters are not retried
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
- Are loading screens, dialogs and final board states clearly represented?
- Are maximum captures visible/reachable without unexpected layout movement?
- Are the test flows and omissions acceptable before this becomes required?

## Explicit omissions

Not every legal chess position, engine strength, theme RGB, system font setting,
or device is tested. Receiving apps after PGN export, storage/engine failures,
process death, TalkBack, physical devices, other Android versions, foldable
postures, and split screen are outside this screenshot tour. Repetition/fifty-move
draws, exact loading/motion timing and other edge cases use separate app tests.

## Approval chain

Infrastructure PR: agree on this contract and its evidence first.
App PR: review that app change's screenshots and native checks next.
If GitHub authored the PR under your own account, it will not let you approve
your own PR. After reviewing its screenshots, use the exact `Screenshots approved: <head-SHA>`
comment supplied with the evidence. The release guard validates that approval
against the tested commit, its completion time, and the comment author's write
permission. A reviewer's standard approving review is also accepted.
If GitHub clears a workflow run's PR associations after merging, the guard
requires the persistent GitHub Actions evidence comment on that PR to identify
the exact successful run and tested head. Manual runs and user-written evidence
comments cannot substitute for the workflow's comment.
For recovery after an infrastructure fix, manually run **Release approved app
version** on `main` with the original exact `merged_commit`, first in dry-run
mode. The guard still requires that commit's merged PR, successful screenshot
evidence and approval. Version metadata and the release tag target come from
that commit, not newer app changes.
Only after the app PR is approved and merged to `main` does a new app version
create a GitHub release and dispatch Internal testing. Neither PR is merged
automatically by this review workflow. CI-only changes do not publish an app.
