# ImhotepOpenBoard Roadmap & Architecture

**ImhotepOpenBoard** is a fork of [igorsyrbu/openboard](https://github.com/igorsyrbu/openboard) maintained by **Imhotep Tech**. It preserves OpenBoard's native macOS speed, local-first SQLite core, and zero-server philosophy while adding **Today ("My Day")**, **end-to-end encrypted zero-backend GitHub sync**, a **static offline-first Web PWA**, and a **native Android app**.

---

## Core Design Principles

- **No deployed backend & no unified database**: Devices sync asynchronously through a **private GitHub repository** via the GitHub REST API using a Personal Access Token (PAT). Works offline and across different networks even when only one device is open.
- **End-to-end encrypted**: All synced data is encrypted client-side with **PBKDF2-HMAC-SHA256 (600,000 iterations) + AES-256-GCM** before leaving the device. GitHub only stores encrypted blobs (`openboard.enc.json`).
- **3-way field-level merge with Conflict Resolution UI**: Each device keeps its last-synced base snapshot. Non-overlapping edits (different tasks or different fields) auto-merge cleanly; concurrent edits to the same field or delete-vs-edit conflicts pause and surface a side-by-side resolution UI.
- **Shared Rust core everywhere**:
  - `core/openboard-sync`: Pure Rust (no SQLite dependency) handling encryption, tombstones, and 3-way merge. Compiled natively into `openboard-core` (macOS & Android) and to **WASM** for the Web PWA.
  - `core/` (`openboard-core`): Local SQLite, business rules, CLI/MCP, and UniFFI bindings for Swift (macOS) and Kotlin (Android).
- **Upstream-friendly fork**: New fork capabilities live in isolated modules/directories (`core/openboard-sync/`, `core/src/sync.rs`, `web/`, `android/`, `assets/`, and dedicated Swift views) with minimal surgical edits to upstream files, so pulling updates from `igorsyrbu/openboard` stays straightforward.

---

## Phased Delivery Status

### Phase 1: Rust Core — Today & Encrypted Sync Engine — ✅ Completed
- [x] Standalone `openboard-sync` crate (PBKDF2-HMAC-SHA256 + AES-256-GCM envelope, deterministic snapshots, deletion tombstones, 3-way field-level merge, conflict resolution engine).
- [x] SQLite Migration #21, #22 & #23 (`task.today_date`, `personal_task`, `today_category`, `routine`, `sync_meta`, `sync_tombstone`) and Export format v16 (backward-compatible with v1–v15).
- [x] UniFFI-exported Today, Categories & Routines APIs (`set_task_today`, `today_tasks`, `clear_carried_over_today`, `all_today_categories`, `create_today_category`, `all_routines`, `create_routine`, `apply_due_routines`) and sync state machine (`sync_status`, `sync_export_encrypted`, `sync_merge_remote`, `sync_pending_conflicts`, `sync_resolve_conflicts`, `sync_mark_pushed`, `sync_reset_state`).
- [x] 151 passing Rust workspace tests, zero clippy warnings, clean macOS `./build.sh` release build.

### Phase 2: macOS App — Today Tab, GitHub Sync & Conflict UI — ✅ Completed
- [x] Global **Today & My Tasks** view pinned in the sidebar (`⌘T`): standalone personal tasks stored in their own `personal_task` table (no project required) with inline quick-add, **Today / Tomorrow / Upcoming / Routines** tabs, custom **Today Categories** manager + filter bar, recurring **Routines** (weekly, monthly, yearly) with pull-first sync deduplication, and any-date scheduling that auto-surfaces in Today when its date arrives — alongside project tasks pulled into Today, **"From yesterday"** carryover badges, and a completed-today section.
- [x] Quick **Add to Today / Remove from Today** action on task cards, context menu, inspector panel, and create/edit sheet (`⇧⌘Y`).
- [x] **Settings › Sync** tab: GitHub `owner/repo`, PAT & sync passphrase stored in macOS Keychain, Test Connection, Sync Now (`⇧⌘S`), and automatic background sync (launch, focus/activation, debounced ~8s after edits), plus compact sidebar status/conflict indicator.
- [x] **Conflict Resolution Sheet** (registered in `AppModel.Presentation`) for side-by-side Local / Remote / Base / Custom resolution.
- [x] **ImhotepOpenBoard v1.1.0 macOS Branding**: App bundle renamed to `ImhotepOpenBoard.app` (`com.imhoteptech.openboard`, version `1.1.0`) with the Black & Yellow Imhotep Tech logo (`assets/imhotep-openboard-logo.png`) baked into `AppIcon.icns` and shown in the Dock by default.

### Phase 3: Static Offline-First Web PWA (`web/`) — ✅ Completed
- [x] `core/openboard-sync-wasm` (`wasm-bindgen` exports of `openboard-sync` built via `web/build-wasm.sh` into `web/src/wasm/`).
- [x] Static React + TypeScript (Vite + `vite-plugin-pwa`) PWA with Service Worker + IndexedDB local storage (`web/src/db.ts`) and direct GitHub Contents API sync (`web/src/sync.ts`, deployable to GitHub Pages / Cloudflare Pages / Vercel with zero backend).
- [x] Core v1 views: **Today & My Tasks** (standalone `personal_task` quick-add with Today / Tomorrow / Upcoming / Routines / Any-Date scheduling + Today categories + pull-first routine generation + project tasks in Today), Projects (Kanban Board + List), Task editor with Markdown notes (Write / Preview), Search (`⌘K`), Labels & Modules filters, Settings › Sync (Dark & Light theme + JSON backup), and Conflict Resolution modal.

### Phase 4: Native Android App (`android/`) — ✅ Completed
- [x] Native Kotlin + Jetpack Compose + Material 3 app (`com.imhoteptech.openboard`, v1.1.0) backed by `openboard-core` via UniFFI Kotlin bindings (`android/build-rust.sh` cross-compiling `libopenboard_core.so` with NDK + `uniffi-bindgen`).
- [x] Offline SQLite storage, Android Keystore (`EncryptedSharedPreferences`) for GitHub PAT & passphrase, WorkManager periodic background sync + resume/connectivity/debounced auto-sync.
- [x] Adaptive Phone (bottom nav bar + compact top bar) & Tablet/Landscape (persistent macOS-style sidebar) layout with ImhotepOpenBoard Black & Yellow (`#FACC15` / `#EAB308`) Dark & Light themes and launcher icon.
- [x] Core v1 screens: **Today & My Tasks** (standalone `personal_task` quick-add with Today / Tomorrow / Upcoming / Routines / Any-Date `DatePickerDialog` + Today categories + pull-first routine generation + project tasks in Today), Projects (List + horizontal Kanban Board + Labels & Modules filters), Task Detail sheet with Markdown notes (Write / Preview), Search, Settings & Encrypted GitHub Sync, and Conflict Resolution dialog.

---

## Staying Up to Date with Upstream

This fork keeps `upstream` pointed at `https://github.com/igorsyrbu/openboard.git`. To pull in upstream improvements:

```bash
git fetch upstream
git checkout main
git merge upstream/main
# Resolve any minor conflicts (usually only in MIGRATIONS or README if upstream added a schema change)
cd core && cargo test --workspace
./build.sh
```

> **Note on SQLite migrations:** If upstream adds a new migration to `MIGRATIONS` in `core/src/db.rs`, keep upstream's migration before fork-only migrations on fresh stores or reconcile `user_version` carefully before bumping the schema.
