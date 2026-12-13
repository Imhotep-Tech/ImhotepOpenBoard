import OpenBoardCore
import SwiftUI

/// Settings › Sync pane: GitHub repository, Keychain-stored PAT and passphrase, Test Connection,
/// Sync Now, Auto-sync toggle, and Reset sync state.
struct SyncSettingsView: View {
    let model: AppModel?

    @AppStorage(SettingKey.syncRepo) private var repo = ""
    @AppStorage(SettingKey.syncAutoEnabled) private var autoSync = false
    @AppStorage(SettingKey.syncBackgroundEnabled) private var runInBackground = true

    @ViewState private var pat = ""
    @ViewState private var passphrase = ""
    @ViewState private var isTesting = false
    @ViewState private var testResult: (ok: Bool, message: String)?
    @ViewState private var isConfirmingReset = false
    @ViewState private var credentialsLoaded = false

    var body: some View {
        Form {
            statusSection
            repositorySection
            automationSection
            advancedSection
        }
        .formStyle(.grouped)
        .onAppear { loadCredentialsIfNeeded() }
        .confirmationDialog(
            "Reset Sync State?",
            isPresented: $isConfirmingReset
        ) {
            Button("Reset Sync State", role: .destructive) {
                model?.syncController.resetSyncState()
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("This clears the local base snapshot and pending conflicts without deleting your tasks or the remote GitHub file. The next sync will perform a fresh merge.")
        }
    }

    @ViewBuilder
    private var statusSection: some View {
        if let sync = model?.syncController {
            Section("Status") {
                HStack(spacing: 10) {
                    Image(systemName: sync.state.symbol)
                        .foregroundStyle(sync.state.tint)
                        .font(.title3)
                        .frame(width: 22)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(sync.state.label)
                            .font(.callout.weight(.semibold))
                        if case .error(let detail) = sync.state {
                            Text(detail)
                                .font(.caption)
                                .foregroundStyle(.red)
                                .textSelection(.enabled)
                        } else if let last = sync.lastSyncedDate {
                            Text("Last synced \(last.formatted(.relative(presentation: .named)))")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        } else if !sync.isConfigured {
                            Text("Enter a private repository, PAT, and passphrase below.")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        } else {
                            Text("Ready to sync.")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                    Spacer()
                    if sync.state.isSyncing {
                        ProgressView()
                            .controlSize(.small)
                    }
                    if sync.hasPendingConflicts {
                        Button("Resolve Conflicts…") {
                            model?.isResolvingConflicts = true
                        }
                        .buttonStyle(.borderedProminent)
                    }
                    Button("Sync Now") {
                        saveCredentials()
                        sync.syncNow()
                    }
                    .disabled(sync.state.isSyncing || !canSync)
                }
                .settingAnchor(.syncStatus)

                if let info = sync.statusInfo, info.localDirty, sync.isConfigured {
                    LabeledContent("Local changes") {
                        Text("Pending upload")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
    }

    private var repositorySection: some View {
        Section {
            TextField("Repository", text: $repo, prompt: Text("owner/openboard-sync"))
                .autocorrectionDisabled()
                .onChange(of: repo) {
                    testResult = nil
                    model?.syncController.refreshStatus()
                }
                .settingAnchor(.syncRepo)

            SecureField("GitHub PAT", text: $pat, prompt: Text("github_pat_…"))
                .onChange(of: pat) {
                    SyncKeychain.write(pat.trimmingCharacters(in: .whitespacesAndNewlines), for: .githubPAT)
                    testResult = nil
                    model?.syncController.refreshStatus()
                }
                .settingAnchor(.syncPAT)

            SecureField("Encryption Passphrase", text: $passphrase, prompt: Text("Used on all your devices"))
                .onChange(of: passphrase) {
                    SyncKeychain.write(passphrase, for: .passphrase)
                    model?.syncController.refreshStatus()
                }
                .settingAnchor(.syncPassphrase)

            HStack {
                Button("Test Connection") {
                    runTestConnection()
                }
                .disabled(isTesting || repo.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || pat.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)

                if isTesting {
                    ProgressView()
                        .controlSize(.small)
                } else if let result = testResult {
                    Label(result.message, systemImage: result.ok ? "checkmark.circle.fill" : "exclamationmark.triangle.fill")
                        .font(.caption)
                        .foregroundStyle(result.ok ? .green : .red)
                        .lineLimit(2)
                }
                Spacer()
            }
        } header: {
            Text("GitHub Repository")
        } footer: {
            Text("Data is encrypted locally with PBKDF2-HMAC-SHA256 + AES-256-GCM before uploading `openboard.enc.json`. Your PAT and passphrase are stored in the macOS Keychain and never leave this device.")
                .font(.caption)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
                .foregroundStyle(.secondary)
        }
    }

    private var automationSection: some View {
        Section("Automation") {
            Toggle(SettingEntry.syncAutoEnabled.title, isOn: $autoSync)
                .settingAnchor(.syncAutoEnabled)
                .onChange(of: autoSync) {
                    model?.syncController.updateBackgroundActivity()
                }
            Toggle(SettingEntry.syncBackgroundEnabled.title, isOn: $runInBackground)
                .settingAnchor(.syncBackgroundEnabled)
                .onChange(of: runInBackground) {
                    model?.syncController.updateBackgroundActivity()
                }
            Text("Pushes local edits immediately when online, checks GitHub every 8 seconds for remote changes, and keeps syncing from the menu bar when the window is closed.")
                .font(.caption)
                .foregroundStyle(.secondary)
        }
    }

    private var advancedSection: some View {
        Section("Advanced") {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Reset Sync State")
                        .font(.callout)
                    Text("Clears the cached sync baseline and any pending conflict markers.")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Spacer()
                Button("Reset…", role: .destructive) {
                    isConfirmingReset = true
                }
            }
            .settingAnchor(.syncReset)
        }
    }

    private var canSync: Bool {
        !repo.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && !pat.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && !passphrase.isEmpty
    }

    private func loadCredentialsIfNeeded() {
        guard !credentialsLoaded else { return }
        credentialsLoaded = true
        pat = SyncKeychain.read(.githubPAT) ?? ""
        passphrase = SyncKeychain.read(.passphrase) ?? ""
    }

    private func saveCredentials() {
        SyncKeychain.write(pat.trimmingCharacters(in: .whitespacesAndNewlines), for: .githubPAT)
        SyncKeychain.write(passphrase, for: .passphrase)
    }

    private func runTestConnection() {
        guard let sync = model?.syncController else { return }
        saveCredentials()
        isTesting = true
        testResult = nil
        let targetRepo = repo
        let token = pat
        Task {
            let result = await sync.testConnection(repo: targetRepo, token: token)
            isTesting = false
            switch result {
            case .success(let message):
                testResult = (true, message)
            case .failure(let error):
                testResult = (false, error.userMessage)
            }
        }
    }
}

/// Direct one-click manual Sync Now button & status indicator in the sidebar bottom bar (`SpaceBar`).
struct SyncBarIndicator: View {
    let model: AppModel
    @ViewState private var isHovered = false

    private var sync: SyncController { model.syncController }

    var body: some View {
        Button {
            if sync.hasPendingConflicts {
                model.isResolvingConflicts = true
            } else if !sync.isConfigured {
                model.showSyncSettings()
            } else {
                sync.syncNow()
            }
        } label: {
            HStack(spacing: 4) {
                if sync.state.isSyncing {
                    ProgressView()
                        .controlSize(.mini)
                } else {
                    Image(systemName: buttonSymbol)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(iconColor)
                }
                if sync.hasPendingConflicts {
                    Text("Conflicts")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(.orange)
                } else if sync.isConfigured {
                    Text(sync.state.isSyncing ? "Syncing" : "Sync")
                        .font(.caption2.weight(.medium))
                        .foregroundStyle(iconColor)
                }
            }
            .padding(.horizontal, sync.isConfigured || sync.hasPendingConflicts ? 8 : 6)
            .frame(height: 26)
            .contentShape(Capsule())
        }
        .glassButton()
        .controlSize(.mini)
        .disabled(sync.state.isSyncing)
        .focusEffectDisabled()
        .onHover { isHovered = $0 }
        .overlay(alignment: .topTrailing) {
            if sync.hasPendingConflicts {
                Circle()
                    .fill(.orange)
                    .frame(width: 7, height: 7)
                    .offset(x: -1, y: 1)
                    .allowsHitTesting(false)
            } else if case .error = sync.state {
                Circle()
                    .fill(.red)
                    .frame(width: 7, height: 7)
                    .offset(x: -1, y: 1)
                    .allowsHitTesting(false)
            }
        }
        .help(tooltip)
        .contextMenu {
            Button("Sync Now") { sync.syncNow() }
                .disabled(sync.state.isSyncing || !sync.isConfigured)
            if sync.hasPendingConflicts {
                Button("Resolve Conflicts…") { model.isResolvingConflicts = true }
            }
            Divider()
            Button("Sync Settings…") { model.showSyncSettings() }
        }
    }

    private var buttonSymbol: String {
        if !sync.isConfigured { return "arrow.triangle.2.circlepath" }
        switch sync.state {
        case .conflicts: return "exclamationmark.triangle.fill"
        case .error: return "exclamationmark.icloud"
        case .offline: return "icloud.slash"
        default: return "arrow.triangle.2.circlepath"
        }
    }

    private var iconColor: Color {
        switch sync.state {
        case .conflicts: .orange
        case .error: .red
        default: isHovered ? .primary : .secondary
        }
    }

    private var tooltip: String {
        switch sync.state {
        case .idle: "GitHub Sync (⇧⌘S)"
        case .syncing: "Syncing with GitHub…"
        case .synced:
            if let last = sync.lastSyncedDate {
                "Synced \(last.formatted(.relative(presentation: .named))) · Click to sync (⇧⌘S)"
            } else {
                "Synced · Click to sync (⇧⌘S)"
            }
        case .conflicts(let count): "\(count) sync conflict\(count == 1 ? "" : "s") · Click to resolve"
        case .offline: "Offline · Click to retry sync"
        case .error(let message): "Sync error: \(message)"
        }
    }
}
