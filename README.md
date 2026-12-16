<p align="center">
  <img src="assets/imhotep-openboard-logo.png" alt="ImhotepOpenBoard by Imhotep Tech" width="112" height="112">
</p>

<h1 align="center">ImhotepOpenBoard</h1>

<p align="center"><b>Plan. Organize. Execute — everywhere, offline-first, with zero backend.</b><br>
An <a href="https://github.com/Imhotep-Tech">Imhotep Tech</a> fork of <a href="https://github.com/igorsyrbu/openboard">OpenBoard</a> adding <b>Today ("My Day")</b>, <b>end-to-end encrypted GitHub sync</b>, a <b>static Web PWA</b>, and a <b>native Android app</b>.</p>

<p align="center">
  <a href="ROADMAP.md">Fork Roadmap &amp; Status</a> ·
  <a href="SYNC_SETUP.md">Encrypted Sync Setup Guide</a> ·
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

- **Today & My Tasks** *(Core ✅, macOS ✅, Web PWA ✅, Android ✅)*: Standalone personal tasks stored in their own `personal_task` table (no project required!) with **Today**, **Tomorrow**, and **Upcoming** tabs plus any-date scheduling (`⌘T`) — future tasks automatically surface in **Today** when their date arrives, and unfinished items carry over with a subtle **"From yesterday"** badge. You can also pull any project task into Today.
- **Routines & Today Categories** *(Core ✅, macOS ✅, Web PWA ✅, Android ✅)*: Create custom colored **Today categories** and recurring **routines** (**weekly** on selected weekdays, **monthly** on day X, or **yearly** on selected dates) that automatically create Today tasks on their scheduled days with their assigned category. Devices pull latest from GitHub first on open and track `last_generated_date` + deterministic task IDs so routines never duplicate across synced devices.
- **Zero-Backend End-to-End Encrypted Sync** *(Core ✅, macOS ✅, Web PWA ✅, Android ✅)*: Syncs asynchronously across Mac, Android, and Web through your own **private GitHub repository** (no deployed backend or unified database). All data is encrypted client-side with **PBKDF2-HMAC-SHA256 + AES-256-GCM** (credentials stored in macOS Keychain / Android Keystore / browser IndexedDB) and merged via a **3-way field-level merge engine** (`core/openboard-sync/`, compiled natively and to WASM via `core/openboard-sync-wasm/`) that auto-merges non-overlapping edits and surfaces true conflicts in a side-by-side resolution UI.
- **Static Offline-First Web PWA** *(Web PWA ✅)*: Static React + TypeScript (Vite + `vite-plugin-pwa`) PWA in `web/` using IndexedDB + `openboard-sync-wasm` (WASM) + direct GitHub Contents API sync.
- **Native Android App** *(Android ✅)*: Native Kotlin + Jetpack Compose + Material 3 app in `android/` powered by `openboard-core` via UniFFI Kotlin bindings, offline SQLite, Android Keystore, WorkManager background sync, and adaptive Phone + Tablet UI.

See **[ROADMAP.md](ROADMAP.md)** for the full architecture and progress, and **[SYNC_SETUP.md](SYNC_SETUP.md)** for the step-by-step Encrypted GitHub Sync setup guide.

## Features (from OpenBoard)

- **Kanban or List.** Backlog as the first column, your own lanes after it. Drag a card and the
  lane makes room; ⌘] and ⌘[ move it a lane, ⌘↩ marks it done.
- **Work items** with ids like `WEB-12`, four types, five priorities, colored labels, due dates,
  modules, and notes. Click a title to rename it in place (⇧⌘R).
- **Task panel** beside the board with Details and **History**: every change to a work item, one
  entry per change, what it was and what it became, with the time.
- **Projects as spaces.** The sidebar shows one project at a time: Overview, Work items, Modules,
  and Labels, then pins and folding sections. Swipe two fingers, or press the mouse's back and
  forward buttons, to change project (⌥⌘→, ⌃1–⌃9) and the window takes its colors.
- **A theme per project**: up to three colors, a light or dark sidebar, transparency, and grain,
  with an SF Symbol or any emoji as its icon (⇧⌘T, ⌃⌘I).
- **Home** (⌘0): what's overdue, due this week, and in progress across every project. Each
  project's Overview, Modules, and Labels show how much is done.
- **⌘K** searches every project (titles, ids, notes, labels, modules; words in any order, any
  language), finds settings, and runs commands.
- **Window**: ⌘S hides the sidebar and the window buttons with it, and it peeks in from the left
  edge; the sidebar resizes by its edge; the page sits in a frame on the theme (⌥⌘F). Liquid Glass
  on macOS 26, or solid: one setting for the interface, one for cards.
- **Git commits**: link a local working tree in Project Settings, then enter a commit ID on a
  task. Git supplies its full hash and exact committer timestamp, including timezone. The UI
  shows seven characters; Copy Full Commit ID (⌥⌘C) copies the full hash. The timestamp is
  read-only and right-aligned. The card shows Completed, Committed, and Commit ID with
  matching property-row separators; dates use `dd MMM yyyy HH:mm` in the local timezone.
  Click the ID to copy the full hash; right-click to change it.
  Hide the commit date with ⌥⌘D. Settings > General > Open commits in selects OpenBoard,
  GitHub, or GitNav (requires its commit-link handler). Creation and update timestamps
  remain in History. Agents use
  `openboard repository WEB /path/to/repo` and `--commit-id abc1234` (`--no-commit-id` unlinks).
  Export format 10 retains resolved commits; repository paths stay local to this machine.
- **Archive** work items: off the board and out of search, history kept, back in a click.
- **Your data**: one SQLite file, export everything or one project as JSON (⇧⌘E, ⌥⌘E), import
  merged or replacing (⇧⌘I), and a daily JSON backup.
- **Settings**: light, dark, or system; accent color; card density and what cards show; ten app
  icons in black and white.
- **Agents**: the `openboard` command and its MCP server let Claude, Codex, or any agent list,
  add, edit, move, and archive work items, and claim one so two agents never take the same item;
  cards show which agent holds it. The app shows each change within a second. See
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

## Linux

The same Rust core with a GTK 4 window, in `linux/`. Ubuntu 24.04 or later (GTK 4.12 or later).

From a release: download `OpenBoard-linux-x86_64.tar.gz` from the
[latest release](https://github.com/igorsyrbu/openboard/releases/latest), unpack it, and run
`./install.sh` in the `OpenBoard` folder.

From the source:

```bash
sudo apt install build-essential libgtk-4-dev   # and Rust: https://rustup.rs
git clone https://github.com/igorsyrbu/openboard
cd openboard
linux/install.sh
```

That installs `~/.local/bin/openboard`, a desktop entry, and the icon. The Inter font and the app icons
are inside the binary, so it looks the same on any desktop. `openboard` alone opens the
app; with arguments it is the agent command (`openboard projects`, `openboard mcp`). The data is
`~/.local/share/OpenBoard/OpenBoard.sqlite`, with a daily JSON backup in `Backups` beside it.

| The whole app | CPU when idle | Memory when idle | Video memory |
| --- | --- | --- | --- |
| 2.2 MB | 0.1% | 69 MB (31 MB of its own) | 0 |

Measured on Ubuntu with an RTX 5060 and the sample data, 20 seconds after launch with a board open.
It draws on the CPU by default: the GPU renderer cost 206 MB, 46 MB of video memory, and five times
the idle CPU for the same flat window. `GSK_RENDERER=gl openboard` switches it back.

Shortcuts use Ctrl where the Mac uses ⌘: Ctrl K search and commands, Ctrl N new work item,
Ctrl Shift N new project, Ctrl 0 Home, Ctrl S sidebar, Ctrl ] and Ctrl [ move the selected item a
lane, Ctrl Return marks it done, Alt 1 to 9 switch projects, Ctrl , Settings.

Notes are Markdown, formatted as you type; the line with the caret shows its marks. A sideways
swipe on the sidebar goes to the next project. Right-click a project or a pin to move it. The app
icon is chosen in Settings.

## Windows

Download `OpenBoard-windows-x64.zip` (or `-arm64`) from
[Releases](https://github.com/igorsyrbu/openboard/releases), unzip it anywhere, and run
`OpenBoard.exe`. It needs Windows 10 version 2004 or later (Windows 11 for Mica).
The archive includes the .NET and Windows App SDK runtimes; no separate redistributable is needed.
`bin\openboard.exe` is the agent command.
Settings › General › “Add openboard to PATH” makes it available in every terminal. Data lives in
`%APPDATA%\OpenBoard\OpenBoard.sqlite`, in the same format as the Mac app's.

### WSL

From WSL, run the Windows `bin\openboard.exe` directly through WSL interop rather than installing
the Linux `openboard` binary:

```bash
claude mcp add openboard -- /mnt/c/path/to/OpenBoard/bin/openboard.exe mcp
```

Installing the Linux binary inside WSL quietly uses its own store under `~/.local/share/OpenBoard/`,
so edits never appear in the Windows app. Pointing the Linux binary at `/mnt/c/...` with `--store`
is also unsafe because SQLite WAL mode is not safe across the WSL filesystem bridge. Running the
Windows `.exe` from WSL avoids both issues and talks directly to the Windows app's store.

## Build from source

Requirements: macOS 15 or later, the Xcode Command Line Tools (`xcode-select --install`), and
Rust 1.91 or later (`brew install rustup && rustup default stable`). Xcode itself isn't needed.

```bash
git clone https://github.com/Imhotep-Tech/ImhotepOpenBoard
cd ImhotepOpenBoard
./build.sh --open
```

This builds the Rust core, generates the Swift bindings, builds **ImhotepOpenBoard v1.1.0**, installs it to
`~/Applications/ImhotepOpenBoard.app` (with the Black & Yellow Imhotep Tech app icon), and links the agent command to `~/.local/bin/openboard`.
`./build.sh --dmg` also writes `dist/ImhotepOpenBoard-<version>.dmg`; `./build.sh --clean` removes all
build output.

On Windows, install Rust, the .NET 8 SDK, and Visual Studio 2022 Build Tools with the
Desktop development with C++ workload and the Windows SDK. Run these commands from a
Developer PowerShell at the repository root. `dotnet` runs from `windows/`, where `global.json`
pins the SDK (dotnet looks for it only in the current folder and its parents).

```powershell
Push-Location core
cargo build --release --locked --lib --bin openboard
Pop-Location
Push-Location windows
dotnet publish src/OpenBoard.App -c Release -r win-x64 -p:Platform=x64 `
  -o ../dist/OpenBoard-windows-x64
Pop-Location
& .\dist\OpenBoard-windows-x64\OpenBoard.exe
```

To connect an MCP client on Windows, use the full path to `bin\openboard.exe` as the
command and `mcp` as its only argument. It uses the same local database as the app.

### Local Release Builds (macOS `.dmg` + Android `.apk`)

Build both release artifacts locally on your MacBook without using GitHub Actions quota:

```bash
./release.sh                     # builds dist/ImhotepOpenBoard-1.1.0.dmg & dist/ImhotepOpenBoard-1.1.0-android-arm64.apk
VERSION=1.2.0 ./release.sh       # custom version
./release.sh --install           # also install the APK onto a connected phone via ADB
./release.sh --upload            # optionally upload to GitHub Releases via `gh`
```

### Development & testing

```bash
# Run all Rust core & sync tests, clippy, and formatting checks
cd core
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace

# Run the macOS app against a safe throwaway /tmp database with sample data
rm -f /tmp/openboard-dev.sqlite*
APP_STORE=/tmp/openboard-dev.sqlite APP_SEED=1 ~/Applications/ImhotepOpenBoard.app/Contents/MacOS/OpenBoard

# Web PWA (rebuild WASM, run dev server, tests, and static production build)
./web/build-wasm.sh            # requires: rustup target add wasm32-unknown-unknown && brew install wasm-pack
cd web
npm install
npm run dev                    # http://localhost:5173
npm test                       # Vitest suite
npm run build                  # outputs static PWA + Service Worker into web/dist/

# Native Android App (cross-compile Rust core + UniFFI Kotlin bindings, build & install APK)
rustup target add aarch64-linux-android
./android/build-rust.sh        # builds libopenboard_core.so (arm64-v8a) + UniFFI Kotlin bindings
cd android
./gradlew assembleDebug        # outputs android/app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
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
openboard claim WEB-12 --agent claude              # no other agent can take it now
claude mcp add openboard -- openboard mcp       # or any MCP client
```

Agents use the same names and rules as the app, and archive instead of delete. The full guide is
[AGENTS.md](AGENTS.md).

## How it's built

```text
SwiftUI app (mac/)                 GTK 4 app (linux/, Rust)    WinUI 3 app (windows/, C#)
   |  Swift bindings (UniFFI)         |  direct crate dep         |  JSON C ABI (core/src/ffi.rs)
Rust core (core/): models, rules, SQLite, export and import, the agent command
```

Data lives in `~/Library/Application Support/OpenBoard/OpenBoard.sqlite`. The website is in
[site/](site/README.md). The second half of [AGENTS.md](AGENTS.md) is the map of the code and its
rules, for people and agents changing it.

## Contributing

Issues and pull requests are welcome; see [CONTRIBUTING.md](CONTRIBUTING.md).

## Repo activity

![OpenBoard Repo Activity](https://repobeats.axiom.co/api/embed/c986704891da7946e12423e900b9b187aec0a350.svg "Repobeats analytics image")

## The people behind OpenBoard

<a href="https://github.com/igorsyrbu/openboard/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=igorsyrbu/openboard" alt="OpenBoard contributors">
</a>

## License

[MIT](LICENSE)
