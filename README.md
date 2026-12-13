<p align="center">
  <img src="assets/imhotep-openboard-logo.png" alt="ImhotepOpenBoard by Imhotep Tech" width="112" height="112">
</p>

<h1 align="center">ImhotepOpenBoard</h1>

<p align="center"><b>Plan. Organize. Execute — everywhere, offline-first, with zero backend.</b><br>
An <a href="https://github.com/Imhotep-Tech">Imhotep Tech</a> fork of <a href="https://github.com/igorsyrbu/openboard">OpenBoard</a> adding <b>Today ("My Day")</b>, <b>end-to-end encrypted GitHub sync</b>, a <b>static Web PWA</b>, and a <b>native Android app</b>.</p>

<p align="center">
  <a href="ROADMAP.md">Fork Roadmap &amp; Status</a> ·
  <a href="#what-this-fork-adds">What This Fork Adds</a> ·
  <a href="#build-from-source">Build &amp; Test Locally</a> ·
  <a href="#staying-up-to-date-with-upstream">Upstream Sync</a> ·
  <a href="https://github.com/igorsyrbu/openboard">Original OpenBoard</a>
</p>

<p align="center"><img src="site/shared/shots/readme-board.webp" alt="OpenBoard: a project's board in Kanban, with its modules and labels in the sidebar on a lavender theme." width="900"></p>

No accounts, no cloud, no seats. Your data stays in one file on your Mac, and you can export it as
JSON whenever you like.

| The whole app | CPU when idle | Memory when idle | Accounts to make |
| --- | --- | --- | --- |
| 3.6 MB | 0.03% | 45 MB | 0 |

Measured on a MacBook Air (M1, 16 GB) with sample data: the installed app (agent command included),
then CPU and memory a minute after launch with the window open.

## What This Fork Adds

ImhotepOpenBoard builds on [igorsyrbu/openboard](https://github.com/igorsyrbu/openboard) while keeping its native speed, local SQLite storage, and zero-server philosophy:

- **Today ("My Day")** *(Core ✅, UI 🔄)*: A global manual focus list across all projects. Unfinished items carry over to the next morning with a subtle **"From yesterday"** badge until completed or cleared.
- **Zero-Backend End-to-End Encrypted Sync** *(Core ✅, UI 🔄)*: Syncs asynchronously across Mac, Android, and Web through your own **private GitHub repository** (no deployed backend or unified database). All data is encrypted client-side with **PBKDF2-HMAC-SHA256 + AES-256-GCM** and merged via a **3-way field-level merge engine** (`core/openboard-sync/`) that auto-merges non-overlapping edits and surfaces true conflicts in a side-by-side resolution UI.
- **Static Offline-First Web PWA** *(Planned)*: Static React + TypeScript (Vite) PWA using IndexedDB + `openboard-sync` compiled to WASM.
- **Native Android App** *(Planned)*: Native Kotlin + Jetpack Compose app powered by `openboard-core` via UniFFI.

See **[ROADMAP.md](ROADMAP.md)** for the full architecture and phase-by-phase progress.

## Features (from OpenBoard)

- **Kanban or List.** Backlog as the first column, your own lanes after it. Drag a card and the
  lane makes room; ⌘] and ⌘[ move it a lane, ⌘↩ marks it done.
- **Work items** with ids like `WEB-12`, four types, five priorities, colored labels, due dates,
  modules, and notes. Click a title to rename it in place (⇧⌘R).
- **Task panel** beside the board with Details and **History**: every change to a work item, one
  entry per change, what it was and what it became, with the time.
- **Projects as spaces.** The sidebar shows one project at a time: Overview, Work items, Modules,
  and Labels, then pins and folding sections. Swipe two fingers to the next project (⌥⌘→, ⌃1–⌃9)
  and the window takes its colors.
- **A theme per project**: up to three colors, a light or dark sidebar, transparency, and grain,
  with an SF Symbol or any emoji as its icon (⇧⌘T, ⌃⌘I).
- **Home** (⌘0): what's overdue, due this week, and in progress across every project. Each
  project's Overview, Modules, and Labels show how much is done.
- **⌘K** searches every project (titles, ids, notes, labels, modules; words in any order, any
  language) and runs commands.
- **Window**: ⌘S hides the sidebar and the window buttons with it, and it peeks in from the left
  edge; the sidebar resizes by its edge; the page sits in a frame on the theme (⌥⌘F). Liquid Glass
  on macOS 26, with glass or solid cards.
- **Archive** work items: off the board and out of search, history kept, back in a click.
- **Your data**: one SQLite file, export everything or one project as JSON (⇧⌘E, ⌥⌘E), import
  merged or replacing (⇧⌘I), and a daily JSON backup.
- **Settings**: light, dark, or system; accent color; card density and what cards show; ten app
  icons in black and white.
- **Agents**: the `openboard` command and its MCP server let Claude, Codex, or any agent list,
  add, edit, move, and archive work items. The app shows each change within a second. See
  [AGENTS.md](AGENTS.md).
- **Keyboard first**: every action has a menu item and a shortcut.

Try it with test data: File › Import… and pick `samples/sample-data.json`.

## Install

**Download** the [latest DMG](https://github.com/igorsyrbu/openboard/releases/latest/download/OpenBoard.dmg),
open it, and drag OpenBoard into Applications. The app isn't notarized, so the first time you open
it macOS says it can't check the developer: open System Settings › Privacy & Security, scroll
down, and click **Open Anyway**. You only do this once.

Updates will install themselves in a later release. Until then, download the new DMG from
[Releases](https://github.com/igorsyrbu/openboard/releases) and replace the app; your data stays
where it is.

## Build from source

Requirements: macOS 15 or later, the Xcode Command Line Tools (`xcode-select --install`), and
Rust (`brew install rustup && rustup default stable`). Xcode itself isn't needed.

```bash
git clone https://github.com/Imhotep-Tech/ImhotepOpenBoard
cd ImhotepOpenBoard
./build.sh --open
```

This builds the Rust core, generates the Swift bindings, builds the app, installs it to
`~/Applications/OpenBoard.app`, and links the agent command to `~/.local/bin/openboard`.
`./build.sh --dmg` also writes `dist/OpenBoard-<version>.dmg`; `./build.sh --clean` removes all
build output.

### Development & testing

```bash
# Run all Rust core & sync tests, clippy, and formatting checks
cd core
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace

# Run the macOS app against a safe throwaway /tmp database with sample data
rm -f /tmp/openboard-dev.sqlite*
APP_STORE=/tmp/openboard-dev.sqlite APP_SEED=1 ~/Applications/OpenBoard.app/Contents/MacOS/OpenBoard
```

## Staying up to date with upstream

This fork keeps new code in additive modules (`core/openboard-sync/`, `core/src/sync.rs`, `web/`,
`android/`, `assets/`) and avoids renaming internal identifiers so upstream merges stay clean:

```bash
git remote add upstream https://github.com/igorsyrbu/openboard.git   # once
git fetch upstream
git checkout main
git merge upstream/main
cd core && cargo test --workspace
./build.sh
```

## Agents

```bash
openboard help                                  # the guide, for people and agents
openboard add WEB "Fix the footer links" --label Bug
claude mcp add openboard -- openboard mcp       # or any MCP client
```

Agents use the same names and rules as the app, and archive instead of delete. The full guide is
[AGENTS.md](AGENTS.md).

## How it's built

```text
SwiftUI app (Sources/OpenBoard)
   |  generated Swift bindings (UniFFI)
Rust core (core/): models, rules, SQLite, export and import, the agent command
```

Data lives in `~/Library/Application Support/OpenBoard/OpenBoard.sqlite`. The website is in
[site/](site/README.md). The second half of [AGENTS.md](AGENTS.md) is the map of the code and its
rules, for people and agents changing it.

## Contributing

Issues and pull requests are welcome; see [CONTRIBUTING.md](CONTRIBUTING.md).

## License

[MIT](LICENSE)
