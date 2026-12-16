import OpenBoardCore
import SwiftUI

/// Side-by-side resolution UI for 3-way sync conflicts (`Local` vs `Remote` vs `Base`).
/// Registered as `AppModel.Presentation.syncConflicts` so only one modal opens at a time.
struct ConflictResolutionSheet: View {
    let model: AppModel
    @Environment(\.dismiss) private var dismiss

    @ViewState private var selections: [String: ConflictSelection] = [:]
    @ViewState private var customValues: [String: String] = [:]
    @ViewState private var isApplying = false
    @ViewState private var errorText: String?

    enum ConflictSelection: Equatable {
        case local
        case remote
        case custom
    }

    private var conflicts: [SyncConflictRecord] {
        model.syncController.pendingConflicts
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            header

            if conflicts.isEmpty {
                ContentUnavailableView(
                    "No Pending Conflicts",
                    systemImage: "checkmark.circle",
                    description: Text("Your local data and remote snapshot are in sync.")
                )
                .frame(maxWidth: .infinity, minHeight: 220)
            } else {
                ScrollView {
                    VStack(alignment: .leading, spacing: 12) {
                        ForEach(conflicts, id: \.id) { conflict in
                            ConflictCard(
                                conflict: conflict,
                                selection: selectionBinding(for: conflict),
                                customText: customTextBinding(for: conflict)
                            )
                        }
                    }
                    .padding(.vertical, 2)
                }
                .frame(minHeight: 260, maxHeight: 460)
            }

            if let errorText {
                Label(errorText, systemImage: "exclamationmark.triangle.fill")
                    .font(.caption)
                    .foregroundStyle(.red)
            }

            Divider()

            HStack {
                if !conflicts.isEmpty {
                    Button("Keep All Local") {
                        for c in conflicts { selections[c.id] = .local }
                    }
                    .glassButton()
                    .controlSize(.small)

                    Button("Keep All Remote") {
                        for c in conflicts { selections[c.id] = .remote }
                    }
                    .glassButton()
                    .controlSize(.small)
                }
                Spacer()
                Button("Cancel", role: .cancel) { dismiss() }
                    .keyboardShortcut(.cancelAction)
                    .glassButton()
                if !conflicts.isEmpty {
                    Button {
                        applyResolutions()
                    } label: {
                        HStack(spacing: 6) {
                            if isApplying {
                                ProgressView().controlSize(.mini)
                            }
                            Text(isApplying ? "Applying…" : "Apply & Push")
                        }
                    }
                    .keyboardShortcut(.return, modifiers: .command)
                    .glassButton(prominent: true)
                    .disabled(isApplying)
                }
            }
        }
        .padding(20)
        .frame(width: 780)
        .onAppear { seedDefaults() }
    }

    private var header: some View {
        HStack(alignment: .firstTextBaseline) {
            VStack(alignment: .leading, spacing: 4) {
                Label("Resolve Sync Conflicts", systemImage: "exclamationmark.triangle.fill")
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(.primary)
                Text("Choose whether to keep your local version, accept the remote version, or enter a custom value for each conflict.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer()
            if !conflicts.isEmpty {
                Text("\(conflicts.count) remaining")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(.orange)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(Capsule().fill(.orange.opacity(0.14)))
            }
        }
    }

    private func seedDefaults() {
        for c in conflicts {
            if selections[c.id] == nil {
                selections[c.id] = .local
            }
            if customValues[c.id] == nil {
                customValues[c.id] = c.localValue ?? c.remoteValue ?? ""
            }
        }
    }

    private func selectionBinding(for conflict: SyncConflictRecord) -> Binding<ConflictSelection> {
        Binding(
            get: { selections[conflict.id] ?? .local },
            set: { selections[conflict.id] = $0 }
        )
    }

    private func customTextBinding(for conflict: SyncConflictRecord) -> Binding<String> {
        Binding(
            get: { customValues[conflict.id] ?? conflict.localValue ?? "" },
            set: { customValues[conflict.id] = $0 }
        )
    }

    private func applyResolutions() {
        isApplying = true
        errorText = nil
        let resolutions: [SyncConflictResolution] = conflicts.map { conflict in
            let choice: SyncConflictChoice = switch selections[conflict.id] ?? .local {
            case .local: .useLocal
            case .remote: .useRemote
            case .custom: .useCustom(value: customValues[conflict.id] ?? "")
            }
            return SyncConflictResolution(conflictId: conflict.id, choice: choice)
        }
        Task {
            let error = await model.syncController.resolveConflicts(resolutions)
            isApplying = false
            if let error {
                errorText = error
                seedDefaults()
            } else {
                dismiss()
            }
        }
    }
}

private struct ConflictCard: View {
    let conflict: SyncConflictRecord
    @Binding var selection: ConflictResolutionSheet.ConflictSelection
    @Binding var customText: String

    private var supportsCustom: Bool {
        guard conflict.kind == .fieldConflict else { return false }
        let editableFields: Set<String> = ["title", "notes", "name", "description", "due_date", "today_date", "key"]
        return editableFields.contains(conflict.field)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                Text(conflict.entityKind.displayTitle)
                    .font(.caption2.weight(.semibold))
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(Capsule().fill(.secondary.opacity(0.15)))
                Text(conflict.entityLabel)
                    .font(.callout.weight(.semibold))
                    .lineLimit(1)
                Text("·")
                    .foregroundStyle(.tertiary)
                Text(conflict.kind == .deleteVsEdit ? "Deleted vs Edited" : conflict.field)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(.secondary)
                Spacer()
                choiceControls
            }

            HStack(alignment: .top, spacing: 10) {
                ValueColumn(
                    title: "Local (This Mac)",
                    value: conflict.localValue,
                    isChosen: selection == .local
                ) { selection = .local }

                ValueColumn(
                    title: "Remote (GitHub)",
                    value: conflict.remoteValue,
                    isChosen: selection == .remote
                ) { selection = .remote }

                if let base = conflict.baseValue {
                    ValueColumn(
                        title: "Last Synced Base",
                        value: base,
                        isChosen: false,
                        isMuted: true,
                        onSelect: nil
                    )
                }
            }

            if selection == .custom && supportsCustom {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Custom value")
                        .font(.caption.weight(.medium))
                        .foregroundStyle(.secondary)
                    if conflict.field == "notes" || conflict.field == "description" {
                        TextEditor(text: $customText)
                            .font(.callout)
                            .frame(minHeight: 72, maxHeight: 140)
                            .padding(6)
                            .background(RoundedRectangle(cornerRadius: 8, style: .continuous).fill(Color(nsColor: .textBackgroundColor)))
                            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(.separator))
                    } else {
                        TextField("Custom value", text: $customText)
                            .textFieldStyle(.roundedBorder)
                    }
                }
            }
        }
        .padding(14)
        .liquidGlass(in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private var choiceControls: some View {
        HStack(spacing: 6) {
            Button("Keep Local") { selection = .local }
                .glassButton(prominent: selection == .local)
                .controlSize(.small)
            Button("Keep Remote") { selection = .remote }
                .glassButton(prominent: selection == .remote)
                .controlSize(.small)
            if supportsCustom {
                Button("Custom") { selection = .custom }
                    .glassButton(prominent: selection == .custom)
                    .controlSize(.small)
            }
        }
    }
}

private struct ValueColumn: View {
    let title: String
    let value: String?
    let isChosen: Bool
    var isMuted = false
    let onSelect: (() -> Void)?

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 4) {
                Text(title)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(isChosen ? Color.accentColor : .secondary)
                Spacer()
                if isChosen {
                    Image(systemName: "checkmark.circle.fill")
                        .font(.caption)
                        .foregroundStyle(Color.accentColor)
                }
            }
            Text(displayText)
                .font(.callout)
                .foregroundStyle(value == nil ? .tertiary : (isMuted ? .secondary : .primary))
                .italic(value == nil)
                .frame(maxWidth: .infinity, alignment: .leading)
                .textSelection(.enabled)
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .topLeading)
        .background(
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .fill(isChosen ? Color.accentColor.opacity(0.08) : Color(nsColor: .controlBackgroundColor).opacity(isMuted ? 0.45 : 0.75))
        )
        .overlay(
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .strokeBorder(isChosen ? Color.accentColor : Color.secondary.opacity(0.25), lineWidth: isChosen ? 1.5 : 1)
        )
        .contentShape(Rectangle())
        .onTapGesture { onSelect?() }
    }

    private var displayText: String {
        guard let value else { return "Deleted / empty" }
        return value.isEmpty ? "(empty)" : value
    }
}

private extension SyncConflictEntityKind {
    var displayTitle: String {
        switch self {
        case .project: "Project"
        case .lane: "Lane"
        case .label: "Label"
        case .cycle: "Cycle"
        case .module: "Module"
        case .task: "Task"
        case .personalTask: "My Task"
        case .todayCategory: "Today Category"
        case .routine: "Routine"
        case .pin: "Pin"
        }
    }
}
