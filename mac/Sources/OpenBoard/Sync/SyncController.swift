import AppKit
import Foundation
import Network
import OpenBoardCore
import SwiftUI

enum SyncState: Equatable {
    case idle
    case syncing
    case synced
    case conflicts(Int)
    case offline
    case error(String)

    var isSyncing: Bool {
        if case .syncing = self { return true }
        return false
    }

    var conflictCount: Int {
        if case .conflicts(let count) = self { return count }
        return 0
    }

    var label: String {
        switch self {
        case .idle: "Not synced yet"
        case .syncing: "Syncing…"
        case .synced: "Synced"
        case .conflicts(let count): "\(count) conflict\(count == 1 ? "" : "s")"
        case .offline: "Offline"
        case .error: "Sync error"
        }
    }

    var symbol: String {
        switch self {
        case .idle: "icloud"
        case .syncing: "arrow.triangle.2.circlepath"
        case .synced: "checkmark.icloud"
        case .conflicts: "exclamationmark.triangle.fill"
        case .offline: "icloud.slash"
        case .error: "exclamationmark.icloud"
        }
    }

    var tint: Color {
        switch self {
        case .idle, .offline: .secondary
        case .syncing: .accentColor
        case .synced: .green
        case .conflicts: .orange
        case .error: .red
        }
    }
}

/// Coordinates encrypted GitHub sync between `ProjectStore` (Rust core) and `GitHubSyncClient`.
@Observable
final class SyncController {
    private let store: ProjectStore
    private let defaults: UserDefaults
    private let client: GitHubSyncClient
    private let onStoreUpdated: () -> Void
    var onSyncFinished: (() -> Void)?

    private(set) var state: SyncState = .idle
    private(set) var statusInfo: SyncStatusInfo?
    private(set) var pendingConflicts: [SyncConflictRecord] = []
    private(set) var isOnline: Bool = true

    @ObservationIgnored private var activeSyncTask: Task<Void, Never>?
    @ObservationIgnored private var debounceTask: Task<Void, Never>?
    @ObservationIgnored private var pollTask: Task<Void, Never>?
    @ObservationIgnored private var pendingSyncAfterCurrent = false
    @ObservationIgnored private var lastSyncCompletedAt: Date?
    @ObservationIgnored private var lastKnownETag: String?
    @ObservationIgnored private var activationTask: Task<Void, Never>?
    @ObservationIgnored private var pathMonitor: NWPathMonitor?
    @ObservationIgnored nonisolated(unsafe) private var backgroundActivity: (any NSObjectProtocol)?

    private static let maxConflictRetries = 3
    private static let debounceDelay = Duration.milliseconds(350)
    private static let pollInterval = Duration.seconds(8)
    private static let activationThrottle: TimeInterval = 30

    init(
        store: ProjectStore,
        defaults: UserDefaults,
        client: GitHubSyncClient = GitHubSyncClient(),
        onStoreUpdated: @escaping () -> Void
    ) {
        self.store = store
        self.defaults = defaults
        self.client = client
        self.onStoreUpdated = onStoreUpdated
        refreshStatus()
        guard !Launch.isTest else { return }
        setupNetworkMonitor()
        setupLifecycleHooks()
        startRemotePollingLoop()
        updateBackgroundActivity()
    }

    deinit {
        pathMonitor?.cancel()
        pollTask?.cancel()
        activationTask?.cancel()
        debounceTask?.cancel()
        activeSyncTask?.cancel()
        if let backgroundActivity {
            ProcessInfo.processInfo.endActivity(backgroundActivity)
        }
    }

    var repo: String {
        get { defaults.string(forKey: SettingKey.syncRepo) ?? "" }
        set { defaults.set(newValue.trimmingCharacters(in: .whitespacesAndNewlines), forKey: SettingKey.syncRepo) }
    }

    var autoSyncEnabled: Bool {
        get { defaults.bool(forKey: SettingKey.syncAutoEnabled) }
        set {
            defaults.set(newValue, forKey: SettingKey.syncAutoEnabled)
            updateBackgroundActivity()
        }
    }

    var runInBackground: Bool {
        get { defaults.bool(forKey: SettingKey.syncBackgroundEnabled) }
        set {
            defaults.set(newValue, forKey: SettingKey.syncBackgroundEnabled)
            updateBackgroundActivity()
        }
    }

    var hasPAT: Bool {
        !(SyncKeychain.read(.githubPAT)?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true)
    }

    var hasPassphrase: Bool {
        !(SyncKeychain.read(.passphrase)?.isEmpty ?? true)
    }

    var isConfigured: Bool {
        !repo.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && hasPAT && hasPassphrase
    }

    var hasPendingConflicts: Bool {
        !pendingConflicts.isEmpty || (statusInfo?.hasPendingConflicts ?? false)
    }

    var lastSyncedDate: Date? {
        guard let millis = statusInfo?.lastSyncedAt, millis > 0 else { return nil }
        return Date(timeIntervalSince1970: Double(millis) / 1000.0)
    }

    func refreshStatus() {
        statusInfo = try? store.syncStatus()
        pendingConflicts = (try? store.syncPendingConflicts()) ?? []
        if !pendingConflicts.isEmpty {
            state = .conflicts(pendingConflicts.count)
        } else if state.conflictCount > 0 {
            state = statusInfo?.lastSyncedAt != nil ? .synced : .idle
        } else if case .idle = state, statusInfo?.lastSyncedAt != nil {
            state = .synced
        }
    }

    /// Triggers a manual sync immediately.
    func syncNow() {
        startSync(isAutomatic: false)
    }

    /// Schedules an immediate coalesced auto-sync (~350 ms) after a local mutation when online.
    /// If offline, marks status as offline so local edits continue normally and sync on reconnect.
    func notifyLocalMutation() {
        guard !Launch.isTest, autoSyncEnabled, isConfigured, !hasPendingConflicts else { return }
        if state.isSyncing {
            pendingSyncAfterCurrent = true
            return
        }
        debounceTask?.cancel()
        guard isOnline else {
            refreshStatus()
            if !hasPendingConflicts {
                state = .offline
                onSyncFinished?()
            }
            return
        }
        debounceTask = Task { [weak self] in
            try? await Task.sleep(for: Self.debounceDelay)
            guard !Task.isCancelled else { return }
            self?.startSync(isAutomatic: true)
        }
    }

    func testConnection(repo: String, token: String) async -> Result<String, Error> {
        do {
            let message = try await client.testConnection(repo: repo, token: token)
            return .success(message)
        } catch {
            return .failure(error)
        }
    }

    /// Applies user conflict resolutions, reloads the app store, and pushes the resolved encrypted snapshot.
    func resolveConflicts(_ resolutions: [SyncConflictResolution]) async -> String? {
        guard isConfigured,
              let token = SyncKeychain.read(.githubPAT),
              let passphrase = SyncKeychain.read(.passphrase) else {
            return "Sync is not configured. Add your repository, PAT, and passphrase in Settings › Sync."
        }
        let repoName = repo
        let storeRef = store
        state = .syncing

        do {
            let encryptedPayload = try await Task.detached {
                try storeRef.syncResolveConflicts(resolutions: resolutions, passphrase: passphrase)
            }.value
            onStoreUpdated()

            var shaToReplace = statusInfo?.pendingRemoteSha
            if shaToReplace == nil {
                shaToReplace = try await client.fetchFile(repo: repoName, token: token)?.sha
            }

            var pushedSha: String?
            var currentPayload = encryptedPayload
            for attemptIndex in 0..<Self.maxConflictRetries {
                do {
                    pushedSha = try await client.putFile(
                        repo: repoName,
                        token: token,
                        content: currentPayload,
                        sha: shaToReplace,
                        message: "Resolve OpenBoard sync conflicts"
                    )
                    break
                } catch GitHubSyncError.conflict {
                    if attemptIndex + 1 == Self.maxConflictRetries { throw GitHubSyncError.conflict }
                    guard let latest = try await client.fetchFile(repo: repoName, token: token) else {
                        shaToReplace = nil
                        continue
                    }
                    let outcome = try await Task.detached {
                        try storeRef.syncMergeRemote(
                            remoteEncrypted: latest.content,
                            remoteSha: latest.sha,
                            passphrase: passphrase
                        )
                    }.value
                    if outcome.hasConflicts {
                        pendingConflicts = outcome.conflicts
                        statusInfo = try? store.syncStatus()
                        state = .conflicts(outcome.conflicts.count)
                        return "Remote changed while pushing. New conflicts need to be resolved."
                    }
                    onStoreUpdated()
                    shaToReplace = latest.sha
                    if outcome.needsPush, let nextPayload = outcome.encryptedPayload {
                        currentPayload = nextPayload
                    } else {
                        refreshStatus()
                        state = .synced
                        lastSyncCompletedAt = .now
                        return nil
                    }
                }
            }

            if let pushedSha {
                try store.syncMarkPushed(newRemoteSha: pushedSha)
            }
            refreshStatus()
            state = .synced
            lastSyncCompletedAt = .now
            flushPendingSyncIfNeeded()
            return nil
        } catch let error as GitHubSyncError where isOfflineError(error) {
            state = .offline
            return error.localizedDescription
        } catch {
            let message = error.userMessage
            state = .error(message)
            return message
        }
    }

    func resetSyncState() {
        debounceTask?.cancel()
        activeSyncTask?.cancel()
        pendingSyncAfterCurrent = false
        lastKnownETag = nil
        try? store.syncResetState()
        pendingConflicts = []
        statusInfo = try? store.syncStatus()
        state = .idle
    }

    // MARK: Private

    func updateBackgroundActivity() {
        let shouldKeepAlive = !Launch.isTest && autoSyncEnabled && isConfigured && runInBackground
        if shouldKeepAlive {
            if backgroundActivity == nil {
                backgroundActivity = ProcessInfo.processInfo.beginActivity(
                    options: [.userInitiatedAllowingIdleSystemSleep],
                    reason: "Keep GitHub sync active in menu bar"
                )
            }
        } else if let activity = backgroundActivity {
            ProcessInfo.processInfo.endActivity(activity)
            backgroundActivity = nil
        }
    }

    private func setupNetworkMonitor() {
        let monitor = NWPathMonitor()
        monitor.pathUpdateHandler = { [weak self] path in
            let reachable = path.status == .satisfied
            Task { @MainActor [weak self] in
                guard let self else { return }
                let wasOnline = self.isOnline
                self.isOnline = reachable
                if !reachable {
                    if self.isConfigured, !self.hasPendingConflicts, !self.state.isSyncing {
                        self.state = .offline
                    }
                } else if !wasOnline {
                    // Internet came back: pull latest from GitHub, check conflicts, and push any local changes.
                    if self.autoSyncEnabled, self.isConfigured, !self.hasPendingConflicts {
                        self.startSync(isAutomatic: true)
                    } else if case .offline = self.state {
                        self.refreshStatus()
                        if !self.hasPendingConflicts {
                            self.state = self.statusInfo?.lastSyncedAt != nil ? .synced : .idle
                        }
                    }
                }
            }
        }
        monitor.start(queue: DispatchQueue.global(qos: .utility))
        pathMonitor = monitor
    }

    private func startRemotePollingLoop() {
        pollTask?.cancel()
        pollTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: Self.pollInterval)
                guard !Task.isCancelled, let self else { return }
                await self.checkRemoteForUpdates()
            }
        }
    }

    /// Smart 8-second remote check: skips when offline, pushes immediately if `localDirty`,
    /// otherwise sends a conditional `If-None-Match` GET (HTTP 304 = zero work, zero rate-limit cost).
    private func checkRemoteForUpdates() async {
        guard autoSyncEnabled, isConfigured, !hasPendingConflicts, !state.isSyncing else { return }
        guard isOnline else {
            if !hasPendingConflicts { state = .offline }
            return
        }
        guard let token = SyncKeychain.read(.githubPAT),
              let passphrase = SyncKeychain.read(.passphrase) else { return }

        refreshStatus()
        if hasPendingConflicts {
            state = .conflicts(pendingConflicts.count)
            return
        }

        if statusInfo?.localDirty == true {
            startSync(isAutomatic: true)
            return
        }

        do {
            let result = try await client.fetchFileIfChanged(
                repo: repo,
                token: token,
                ifNoneMatch: lastKnownETag
            )
            switch result {
            case .notModified:
                lastSyncCompletedAt = .now
                if case .offline = state { state = .synced }
                else if case .error = state { state = .synced }
                onSyncFinished?()
            case .modified(let remoteFile):
                lastKnownETag = remoteFile.etag
                if remoteFile.sha == statusInfo?.lastRemoteSha {
                    lastSyncCompletedAt = .now
                    if case .offline = state { state = .synced }
                    else if case .error = state { state = .synced }
                    onSyncFinished?()
                    return
                }
                // Remote changed on another device: merge and push if needed.
                guard !state.isSyncing else { return }
                let repoName = repo
                let storeRef = store
                state = .syncing
                activeSyncTask = Task { [weak self] in
                    guard let self else { return }
                    defer { self.activeSyncTask = nil }
                    do {
                        let outcome = try await Task.detached {
                            try storeRef.syncMergeRemote(
                                remoteEncrypted: remoteFile.content,
                                remoteSha: remoteFile.sha,
                                passphrase: passphrase
                            )
                        }.value
                        if outcome.hasConflicts {
                            self.pendingConflicts = outcome.conflicts
                            self.statusInfo = try? self.store.syncStatus()
                            self.state = .conflicts(outcome.conflicts.count)
                            return
                        }
                        self.onStoreUpdated()
                        if outcome.needsPush, let payload = outcome.encryptedPayload {
                            do {
                                let newSha = try await self.client.putFile(
                                    repo: repoName,
                                    token: token,
                                    content: payload,
                                    sha: remoteFile.sha
                                )
                                self.lastKnownETag = nil
                                try self.store.syncMarkPushed(newRemoteSha: newSha)
                            } catch GitHubSyncError.conflict {
                                try await self.performSyncLoop(
                                    repo: repoName,
                                    token: token,
                                    passphrase: passphrase,
                                    storeRef: storeRef
                                )
                            }
                        }
                        self.refreshStatus()
                        if !self.hasPendingConflicts {
                            self.state = .synced
                            self.lastSyncCompletedAt = .now
                            self.onSyncFinished?()
                            self.flushPendingSyncIfNeeded()
                        }
                    } catch let error as GitHubSyncError where self.isOfflineError(error) {
                        self.state = .offline
                        self.onSyncFinished?()
                    } catch {
                        self.state = .error(error.userMessage)
                        self.onSyncFinished?()
                    }
                }
            case .notFound:
                if statusInfo?.lastSyncedAt == nil {
                    startSync(isAutomatic: true)
                }
            }
        } catch let error as GitHubSyncError where isOfflineError(error) {
            state = .offline
        } catch {
            // Keep existing state on transient poll errors unless we were idle/syncing.
            if case .idle = state {
                state = .error(error.userMessage)
            }
        }
    }

    private func setupLifecycleHooks() {
        activationTask = Task { [weak self] in
            for await _ in NotificationCenter.default.notifications(named: NSApplication.didBecomeActiveNotification) {
                guard let self else { return }
                guard self.autoSyncEnabled, self.isConfigured, !self.hasPendingConflicts else { continue }
                if let last = self.lastSyncCompletedAt, Date.now.timeIntervalSince(last) < Self.activationThrottle {
                    continue
                }
                self.startSync(isAutomatic: true)
            }
        }

        // Launch sync after the window settles.
        Task { [weak self] in
            try? await Task.sleep(for: .seconds(1.5))
            guard let self, self.autoSyncEnabled, self.isConfigured, !self.hasPendingConflicts else { return }
            self.startSync(isAutomatic: true)
        }
    }

    private func flushPendingSyncIfNeeded() {
        guard pendingSyncAfterCurrent else { return }
        pendingSyncAfterCurrent = false
        guard !Launch.isTest, autoSyncEnabled, isConfigured, isOnline, !hasPendingConflicts else { return }
        notifyLocalMutation()
    }

    private func startSync(isAutomatic: Bool) {
        guard !state.isSyncing else {
            if isAutomatic {
                pendingSyncAfterCurrent = true
            }
            return
        }
        guard isConfigured,
              let token = SyncKeychain.read(.githubPAT),
              let passphrase = SyncKeychain.read(.passphrase) else {
            if !isAutomatic {
                state = .error("Configure repository, GitHub PAT, and passphrase in Settings › Sync.")
            }
            return
        }

        refreshStatus()
        if hasPendingConflicts {
            state = .conflicts(pendingConflicts.count)
            return
        }

        guard isOnline else {
            refreshStatus()
            if !hasPendingConflicts {
                state = .offline
                onSyncFinished?()
            }
            return
        }

        debounceTask?.cancel()
        let repoName = repo
        let storeRef = store
        state = .syncing

        activeSyncTask = Task { [weak self] in
            guard let self else { return }
            defer { self.activeSyncTask = nil }
            do {
                try await self.performSyncLoop(repo: repoName, token: token, passphrase: passphrase, storeRef: storeRef)
                self.refreshStatus()
                if !self.hasPendingConflicts {
                    self.state = .synced
                    self.lastSyncCompletedAt = .now
                    self.onSyncFinished?()
                    self.flushPendingSyncIfNeeded()
                }
            } catch let error as GitHubSyncError where self.isOfflineError(error) {
                self.state = .offline
                self.onSyncFinished?()
            } catch {
                self.state = .error(error.userMessage)
                self.onSyncFinished?()
            }
        }
    }

    private func performSyncLoop(
        repo: String,
        token: String,
        passphrase: String,
        storeRef: ProjectStore
    ) async throws {
        for attemptIndex in 0..<Self.maxConflictRetries {
            let remoteFile = try await client.fetchFile(repo: repo, token: token)

            if let remoteFile {
                lastKnownETag = remoteFile.etag
                let outcome = try await Task.detached {
                    try storeRef.syncMergeRemote(
                        remoteEncrypted: remoteFile.content,
                        remoteSha: remoteFile.sha,
                        passphrase: passphrase
                    )
                }.value

                if outcome.hasConflicts {
                    pendingConflicts = outcome.conflicts
                    statusInfo = try? store.syncStatus()
                    state = .conflicts(outcome.conflicts.count)
                    return
                }

                onStoreUpdated()

                if outcome.needsPush, let payload = outcome.encryptedPayload {
                    do {
                        let newSha = try await client.putFile(
                            repo: repo,
                            token: token,
                            content: payload,
                            sha: remoteFile.sha
                        )
                        lastKnownETag = nil
                        try store.syncMarkPushed(newRemoteSha: newSha)
                        return
                    } catch GitHubSyncError.conflict {
                        if attemptIndex + 1 == Self.maxConflictRetries {
                            throw GitHubSyncError.conflict
                        }
                        continue
                    }
                } else {
                    return
                }
            } else {
                // Fresh repository: push initial encrypted snapshot.
                let payload = try await Task.detached {
                    try storeRef.syncExportEncrypted(passphrase: passphrase)
                }.value
                do {
                    let newSha = try await client.putFile(
                        repo: repo,
                        token: token,
                        content: payload,
                        sha: nil,
                        message: "Initialize encrypted OpenBoard sync snapshot"
                    )
                    try store.syncMarkPushed(newRemoteSha: newSha)
                    return
                } catch GitHubSyncError.conflict {
                    if attemptIndex + 1 == Self.maxConflictRetries {
                        throw GitHubSyncError.conflict
                    }
                    continue
                }
            }
        }
    }

    private func isOfflineError(_ error: GitHubSyncError) -> Bool {
        if case .offline = error { return true }
        return false
    }
}
