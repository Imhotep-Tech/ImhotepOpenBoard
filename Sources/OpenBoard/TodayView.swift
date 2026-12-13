import OpenBoardCore
import SwiftUI

/// Global "Today" ("My Day") focus view across all active projects.
struct TodayView: View {
    let model: AppModel
    @ViewState private var isPickingTasks = false
    @ViewState private var showCompleted = true

    private var today: String { Day.today }

    private var openTasks: [TaskItem] {
        model.todayTasks.filter { $0.status != .done }
    }

    private var carriedOverTasks: [TaskItem] {
        openTasks.filter { ($0.todayDate ?? today) < today }
    }

    private var completedTodayTasks: [TaskItem] {
        model.todayTasks.filter { $0.status == .done && ($0.todayDate ?? "") >= today }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                header

                if openTasks.isEmpty {
                    ContentUnavailableView {
                        Label("Nothing Planned for Today", systemImage: "sun.max")
                    } description: {
                        Text("Pick tasks from your projects to build your focus list for the day.")
                    } actions: {
                        Button("Add Tasks to Today") { isPickingTasks = true }
                            .glassButton(prominent: true)
                    }
                    .frame(maxWidth: .infinity, minHeight: 240)
                    .liquidGlass(in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                } else {
                    VStack(spacing: 8) {
                        ForEach(openTasks, id: \.id) { task in
                            TodayTaskRow(
                                model: model,
                                task: task,
                                isCarriedOver: (task.todayDate ?? today) < today,
                                isSelected: model.selectedTaskID == task.id
                            )
                        }
                    }
                }

                if !completedTodayTasks.isEmpty {
                    completedSection
                }
            }
            .padding(28)
            .frame(maxWidth: 960, alignment: .leading)
        }
    }

    private var header: some View {
        HStack(alignment: .bottom, spacing: 12) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 10) {
                    Image(systemName: "sun.max.fill")
                        .font(.title)
                        .foregroundStyle(.orange)
                    Text("Today")
                        .font(.largeTitle.weight(.semibold))
                }
                Text(Date.now.formatted(date: .complete, time: .omitted))
                    .foregroundStyle(.secondary)
            }
            Spacer()
            if !carriedOverTasks.isEmpty {
                Button {
                    model.clearCarriedOverToday()
                } label: {
                    Label("Clear carried over", systemImage: "arrow.uturn.backward")
                }
                .glassButton()
                .controlSize(.small)
                .help("Remove unfinished tasks carried over from previous days")
            }
            Button {
                isPickingTasks.toggle()
            } label: {
                Label("Add tasks", systemImage: "plus")
            }
            .glassButton(prominent: true)
            .controlSize(.small)
            .appKitPopover(isPresented: $isPickingTasks, arrowEdge: .bottom) {
                TodayTaskPickerPopover(model: model, isPresented: $isPickingTasks)
            }
            .help("Pick open tasks from any project to add to Today")
        }
    }

    private var completedSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Button {
                withAnimation(.snappy(duration: 0.2)) { showCompleted.toggle() }
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: showCompleted ? "chevron.down" : "chevron.right")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .frame(width: 12)
                    Text("Completed today")
                        .font(.subheadline.weight(.semibold))
                    Text("\(completedTodayTasks.count)")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(.secondary)
                }
                .padding(.vertical, 4)
            }
            .glassButton()
            .controlSize(.small)

            if showCompleted {
                VStack(spacing: 6) {
                    ForEach(completedTodayTasks, id: \.id) { task in
                        TodayTaskRow(
                            model: model,
                            task: task,
                            isCarriedOver: false,
                            isSelected: model.selectedTaskID == task.id
                        )
                    }
                }
            }
        }
        .padding(.top, 6)
    }
}

private struct TodayTaskRow: View {
    let model: AppModel
    let task: TaskItem
    let isCarriedOver: Bool
    let isSelected: Bool
    @ViewState private var isHovered = false

    private var isDone: Bool { task.status == .done }

    var body: some View {
        HStack(spacing: 12) {
            Button {
                model.setStatus(isDone ? .todo : .done, of: task)
            } label: {
                StatusIcon(status: task.status)
                    .font(.system(size: 16))
                    .frame(width: 24, height: 24)
                    .contentShape(Circle())
            }
            .buttonStyle(.plain)
            .help(isDone ? "Mark as To Do" : "Mark as Done")

            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Text(task.title)
                        .font(.system(size: 14, weight: .medium))
                        .strikethrough(isDone)
                        .foregroundStyle(isDone ? .secondary : .primary)
                        .lineLimit(2)
                    if isCarriedOver {
                        Text("From yesterday")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(.orange)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(Capsule().fill(.orange.opacity(0.14)))
                    }
                }
                HStack(spacing: 8) {
                    if let project = model.project(of: task) {
                        HStack(spacing: 4) {
                            ProjectTile(icon: project.icon, size: 14)
                            Text(project.name)
                                .lineLimit(1)
                        }
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    }
                    Text(model.identifier(of: task))
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(.tertiary)
                    if task.priority != .noPriority {
                        PriorityIcon(priority: task.priority)
                            .font(.caption)
                    }
                    if let dueDate = task.dueDate {
                        DueChip(dueDate: dueDate, isDone: isDone)
                    }
                }
            }
            Spacer(minLength: 8)

            if isCarriedOver {
                HStack(spacing: 6) {
                    Button("Keep for today") {
                        model.setToday(task, date: Day.today)
                    }
                    .glassButton()
                    .controlSize(.small)

                    Button("Remove") {
                        model.setToday(task, date: nil)
                    }
                    .glassButton()
                    .controlSize(.small)
                }
            } else if !isDone {
                Button {
                    model.setToday(task, date: nil)
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 10, weight: .semibold))
                }
                .glassButton(circle: true)
                .controlSize(.mini)
                .opacity(isHovered || isSelected ? 1 : 0.45)
                .help("Remove from Today")
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .liquidGlass(in: RoundedRectangle(cornerRadius: 12, style: .continuous), interactive: true)
        .overlay {
            if isSelected {
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(.tint, lineWidth: 1.5)
            }
        }
        .contentShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        .onHover { isHovered = $0 }
        .onTapGesture { model.selectedTaskID = task.id }
        .contextMenu { TaskMenu(model: model, task: task) }
    }
}

private struct TodayTaskPickerPopover: View {
    let model: AppModel
    @Binding var isPresented: Bool
    @ViewState private var query = ""

    private var candidates: [TaskItem] {
        let openNotInToday = model.tasks.filter { $0.status != .done && $0.todayDate == nil }
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !trimmed.isEmpty else { return openNotInToday }
        return openNotInToday.filter { task in
            task.title.lowercased().contains(trimmed)
                || model.identifier(of: task).lowercased().contains(trimmed)
                || (model.project(of: task)?.name.lowercased().contains(trimmed) ?? false)
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Add to Today")
                    .font(.headline)
                Spacer()
                Button {
                    isPresented = false
                } label: {
                    Image(systemName: "xmark")
                        .font(.caption.weight(.semibold))
                }
                .glassButton(circle: true)
                .controlSize(.mini)
            }

            TextField("Filter open tasks…", text: $query)
                .textFieldStyle(.roundedBorder)

            if candidates.isEmpty {
                ContentUnavailableView(
                    query.isEmpty ? "All Open Tasks Are in Today" : "No Matching Tasks",
                    systemImage: "checkmark.circle"
                )
                .frame(maxWidth: .infinity, minHeight: 160)
            } else {
                ScrollView {
                    VStack(spacing: 4) {
                        ForEach(candidates.prefix(60), id: \.id) { task in
                            HStack(spacing: 8) {
                                if let project = model.project(of: task) {
                                    ProjectTile(icon: project.icon, size: 15)
                                }
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(task.title)
                                        .font(.callout)
                                        .lineLimit(1)
                                    Text(model.identifier(of: task))
                                        .font(.caption2.monospacedDigit())
                                        .foregroundStyle(.secondary)
                                }
                                Spacer(minLength: 6)
                                Button {
                                    model.setToday(task, date: Day.today)
                                } label: {
                                    Image(systemName: "plus")
                                        .font(.caption.weight(.semibold))
                                }
                                .glassButton(circle: true)
                                .controlSize(.mini)
                                .help("Add to Today")
                            }
                            .padding(.horizontal, 8)
                            .padding(.vertical, 6)
                            .background(RoundedRectangle(cornerRadius: 8, style: .continuous).fill(.primary.opacity(0.04)))
                        }
                    }
                }
                .frame(maxHeight: 280)
            }
        }
        .padding(14)
        .frame(width: 360)
    }
}
