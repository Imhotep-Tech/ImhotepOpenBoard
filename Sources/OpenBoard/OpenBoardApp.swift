import AppKit
import OpenBoardCore
import SwiftUI

struct OpenBoardApp: App {
    @NSApplicationDelegateAdaptor private var appDelegate: AppDelegate
    @Environment(\.openWindow) private var openWindow
    @Environment(\.openSettings) private var openSettings
    @ViewState private var launch = Launch.start()
    @AppStorage(SettingKey.syncBackgroundEnabled, store: Launch.defaults) private var runInBackground = true

    var body: some Scene {
        Window("ImhotepOpenBoard", id: "main") {
            Group {
                switch launch {
                case .ready(let model):
                    ContentView(model: model)
                        .runsTestTools(model)
                case .failed(let message):
                    ContentUnavailableView(
                        "Can’t Open Your Data",
                        systemImage: "exclamationmark.triangle",
                        description: Text(message)
                    )
                    .frame(minWidth: 480, minHeight: 320)
                }
            }
            .modifier(Themed())
            .defaultAppStorage(Launch.defaults)
            .onAppear {
                appDelegate.reopenMainWindow = {
                    NSApp.activate(ignoringOtherApps: true)
                    openWindow(id: "main")
                }
            }
        }
        .defaultSize(width: 1280, height: 800)
        .windowStyle(.hiddenTitleBar)
        .restorationBehavior(.disabled)
        .commands {
            AppCommands(model: launch.model)
        }

        Settings {
            SettingsView(model: launch.model)
                .modifier(Themed())
                .defaultAppStorage(Launch.defaults)
        }
        .defaultSize(width: 720, height: 560)

        MenuBarExtra(isInserted: .constant(!Launch.isTest && runInBackground)) {
            MenuBarSyncContent(
                model: launch.model,
                openMainWindow: {
                    NSApp.activate(ignoringOtherApps: true)
                    openWindow(id: "main")
                },
                openSyncSettings: {
                    NSApp.activate(ignoringOtherApps: true)
                    openWindow(id: "main")
                    launch.model?.showSyncSettings()
                    openSettings()
                }
            )
        } label: {
            MenuBarSyncLabel(model: launch.model)
        }
    }
}

private struct MenuBarSyncLabel: View {
    let model: AppModel?

    var body: some View {
        let symbol = model?.syncController.state.symbol ?? "icloud"
        Image(systemName: symbol)
            .accessibilityLabel("ImhotepOpenBoard Sync")
    }
}

private struct MenuBarSyncContent: View {
    let model: AppModel?
    let openMainWindow: () -> Void
    let openSyncSettings: () -> Void

    var body: some View {
        if let model {
            let sync = model.syncController
            Text(statusHeadline(sync))
            if let subtitle = statusSubtitle(sync) {
                Text(subtitle)
            }
            Divider()

            Button("Open ImhotepOpenBoard") {
                openMainWindow()
            }

            if sync.hasPendingConflicts {
                Button("Resolve Conflicts (\(sync.pendingConflicts.count))…") {
                    openMainWindow()
                    model.isResolvingConflicts = true
                }
            }

            Button("Sync Now") {
                sync.syncNow()
            }
            .disabled(!sync.isConfigured || sync.state.isSyncing)

            Toggle(
                "Auto-Sync",
                isOn: Binding(
                    get: { sync.autoSyncEnabled },
                    set: { sync.autoSyncEnabled = $0 }
                )
            )

            Button("Sync Settings…") {
                openSyncSettings()
            }

            Divider()
        } else {
            Button("Open ImhotepOpenBoard") {
                openMainWindow()
            }
            Divider()
        }

        Button("Quit ImhotepOpenBoard") {
            NSApplication.shared.terminate(nil)
        }
        .keyboardShortcut("q")
    }

    private func statusHeadline(_ sync: SyncController) -> String {
        switch sync.state {
        case .idle: "GitHub Sync: Not synced yet"
        case .syncing: "GitHub Sync: Syncing…"
        case .synced: "GitHub Sync: Up to date"
        case .conflicts(let count): "GitHub Sync: \(count) conflict\(count == 1 ? "" : "s")"
        case .offline: "GitHub Sync: Offline"
        case .error: "GitHub Sync: Error"
        }
    }

    private func statusSubtitle(_ sync: SyncController) -> String? {
        if !sync.isConfigured {
            return "Configure repository in Settings › Sync"
        }
        if case .error(let detail) = sync.state {
            return detail
        }
        if case .offline = sync.state {
            return sync.statusInfo?.localDirty == true
                ? "Local edits saved — will sync when online"
                : "Waiting for internet connection"
        }
        if let last = sync.lastSyncedDate {
            return "Last synced \(last.formatted(.relative(presentation: .named)))"
        }
        return nil
    }
}

final class AppDelegate: NSObject, NSApplicationDelegate {
    var reopenMainWindow: (() -> Void)?

    func applicationDidFinishLaunching(_ notification: Notification) {
        DockIcon.follow(Launch.defaults)
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool {
        if Launch.isTest { return true }
        return !Launch.defaults.bool(forKey: SettingKey.syncBackgroundEnabled)
    }

    func applicationShouldHandleReopen(_ sender: NSApplication, hasVisibleWindows flag: Bool) -> Bool {
        if !flag {
            reopenMainWindow?()
        }
        return true
    }
}

enum Launch {
    case ready(AppModel)
    case failed(String)

    var model: AppModel? {
        guard case .ready(let model) = self else { return nil }
        return model
    }

    private static let testStore: String? = {
        #if TEST_TOOLS
        if ProcessInfo.processInfo.environment["APP_DRAG_RETURN_TEST"] == "1" {
            // Ignore caller-provided stores for this fixture, even reused paths or symlinks in /tmp.
            let directory = "/tmp/openboard-return-\(UUID().uuidString)"
            do { try FileManager.default.createDirectory(atPath: directory, withIntermediateDirectories: false) }
            catch { fatalError("Cannot create isolated drag fixture: \(error)") }
            return directory + "/store.sqlite"
        }
        #endif
        return ProcessInfo.processInfo.environment["APP_STORE"]
    }()

    /// Test runs (a store in /tmp) get their own, freshly cleared settings, so they never touch the user's.
    static let defaults: UserDefaults = {
        let defaults: UserDefaults
        if let testStore, isTemporary(testStore) {
            let suite = "com.igorsyrbu.openboard.test"
            defaults = UserDefaults(suiteName: suite) ?? .standard
            defaults.removePersistentDomain(forName: suite)
            // `APP_SET=cardStyle=solid,workLayout=list` starts a test run with other settings.
            for pair in (ProcessInfo.processInfo.environment["APP_SET"] ?? "").split(separator: ",") {
                let parts = pair.split(separator: "=", maxSplits: 1).map(String.init)
                if parts.count == 2 { defaults.set(parts[1], forKey: parts[0]) }
            }
        } else {
            defaults = .standard
            adoptPreviousSettings(into: defaults)
        }
        SettingKey.registerDefaults(in: defaults)
        return defaults
    }()

    static func start() -> Launch {
        let environment = ProcessInfo.processInfo.environment
        let path = testStore ?? defaultStorePath()
        // Test runs keep connector secrets in a file beside their store, never in the Keychain.
        if testStore != nil { setenv("OPENBOARD_SECRETS", "file", 1) }
        // Data kept under the app's previous name (OpenAgile) comes along the first time.
        if testStore == nil { _ = adoptPreviousData(storePath: path) }
        do {
            let store = try ProjectStore.open(path: path)
            if environment["APP_SEED"] == "1" {
                guard let testStore, isTemporary(testStore) else {
                    return .failed("Sample data is only written to a store in /tmp (set APP_STORE).")
                }
                try TestTools.seed(store)
            }
            let model = AppModel(store: store, storePath: path, defaults: defaults)
            if testStore == nil {
                Backups.runIfDue(model: model)
            }
            return .ready(model)
        } catch {
            return .failed(error.userMessage)
        }
    }

    /// Started on a store in /tmp: tests, seed data, and snapshots.
    static var isTest: Bool { testStore.map(isTemporary) ?? false }

    static func isTemporary(_ path: String) -> Bool {
        path.hasPrefix("/tmp/") || path.hasPrefix("/private/tmp/")
    }

    /// Settings kept under the app's previous name (OpenAgile) come along once; ones already set stay.
    private static func adoptPreviousSettings(into defaults: UserDefaults) {
        let adopted = "adoptedPreviousSettings"
        guard !defaults.bool(forKey: adopted),
              let previous = defaults.persistentDomain(forName: "com.igorsyrbu.openagile") else { return }
        for (key, value) in previous where defaults.object(forKey: key) == nil {
            defaults.set(value, forKey: key)
        }
        defaults.set(true, forKey: adopted)
    }

    private static func defaultStorePath() -> String {
        URL.applicationSupportDirectory
            .appending(path: "OpenBoard", directoryHint: .isDirectory)
            .appending(path: "OpenBoard.sqlite")
            .path(percentEncoded: false)
    }
}
