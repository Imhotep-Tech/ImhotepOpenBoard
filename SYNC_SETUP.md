# Encrypted GitHub Sync — Step-by-Step Setup Guide

ImhotepOpenBoard syncs your **macOS app**, **Android phone/tablet**, and **Web PWA** asynchronously across any network with **zero backend and zero database** by storing a single client-side encrypted file (`openboard.enc.json`) in your own **private GitHub repository**.

All data is encrypted locally with **PBKDF2-HMAC-SHA256 (600,000 iterations) + AES-256-GCM** before leaving your device — GitHub only ever sees encrypted ciphertext.

---

## Step 1: Create a Private GitHub Repository

1. Go to [github.com/new](https://github.com/new).
2. Name the repository something like `openboard-sync` (under your personal account or `Imhotep-Tech`).
3. Set visibility to **Private**.
4. Check **"Add a README file"** (this initializes the default `main` branch so the first sync upload works cleanly).
5. Click **Create repository**.

Note your `owner/repo` slug — for example: `Kbassem10/openboard-sync`.

---

## Step 2: Create a Fine-Grained Personal Access Token (PAT)

1. On GitHub, click your profile picture (top-right) → **Settings**.
2. Scroll down the left sidebar → **Developer settings** → **Personal access tokens** → **Fine-grained tokens**.
3. Click **Generate new token**.
4. Fill in:
   - **Token name**: `ImhotepOpenBoard Sync`
   - **Expiration**: pick a duration you're comfortable with (e.g. 90 days or 1 year).
   - **Repository access**: select **Only select repositories** → pick your private `openboard-sync` repo.
   - **Permissions → Repository permissions**:
     - Set **Contents** to **Read and write** *(this is the only permission needed; leave everything else as No access)*.
5. Click **Generate token** and **copy the `github_pat_...` token immediately** (GitHub only shows it once).

---

## Step 3: Choose an Encryption Passphrase

Pick a strong passphrase (e.g. a memorable 4+ word passphrase) and save it in your password manager.
- You will enter this **exact same passphrase** on your Mac, Samsung phone, and Web PWA.
- If you ever forget it, nobody (not even GitHub) can decrypt `openboard.enc.json` — though your local devices still keep their unencrypted SQLite/IndexedDB copies so you can reset sync and re-push with a new passphrase.

---

## Step 4: Connect Each Device

### macOS (`ImhotepOpenBoard.app`)
1. Open **Settings › Sync** (`⌥⌘S`).
2. Enter:
   - **Repository**: `your-owner/openboard-sync`
   - **GitHub PAT**: paste your `github_pat_...` token
   - **Encryption Passphrase**: your chosen passphrase
3. Click **Test Connection** — you should see a green confirmation.
4. Click **Sync Now** (`⇧⌘S`). Your Mac will encrypt your tasks & projects and upload `openboard.enc.json` to your private repo.
5. Leave **Sync automatically** enabled so edits sync automatically on launch, focus, and ~8 seconds after changes.

### Android (Samsung Phone / Tablet)
1. Open **ImhotepOpenBoard** → tap the **Settings** tab.
2. Enter the **exact same**:
   - **GitHub Owner / Org**: `your-owner`
   - **Repository Name**: `openboard-sync`
   - **Personal Access Token**: your `github_pat_...` token
   - **Sync Encryption Passphrase**: your exact same passphrase
3. Tap **Save Settings** → **Test Connection** → **Sync Now**.
4. Your phone pulls `openboard.enc.json`, decrypts it locally via Rust (`openboard-core`), and merges it with any tasks already on your phone!

### Web PWA
1. Open the Web PWA (locally via `cd web && npm run dev`, or your deployed static URL).
2. Go to **Settings & Sync** in the sidebar.
3. Enter the **exact same** Owner, Repo, PAT, and Encryption Passphrase.
4. Click **Save Settings** → **Test Connection** → **Sync Now**.

---

## Step 5: Verify Sync & Conflict Resolution

- **Normal offline/online sync**: Add a task on your MacBook, wait ~8 seconds (or press `⇧⌘S`), then tap **Sync Now** (or reopen the app) on your Samsung phone — the task appears automatically!
- **Auto-merge**: Edit a task's *title* on your Mac while offline and change its *priority* on your Samsung while offline. When both come back online, the 3-way merge engine combines both changes automatically.
- **Conflict resolution**: If you edit the **exact same field** (e.g. the same task's title) differently on two devices while offline, ImhotepOpenBoard pauses the push and opens the **Conflict Resolution** screen so you can pick **Keep Local**, **Keep Remote**, or **Custom** text before syncing.

---

## Troubleshooting

- **404 / Repository not found**: Make sure the repo exists, the spelling matches `owner/repo`, and your fine-grained PAT has **Contents: Read and write** on that specific repository.
- **"Could not decrypt remote sync data"**: The passphrase on this device doesn't match the passphrase used to encrypt `openboard.enc.json` on GitHub. Re-enter the exact same passphrase.
- **Token expired**: Generate a new fine-grained PAT on GitHub and replace it in Settings › Sync on each device (your encrypted data in the repo stays untouched).
