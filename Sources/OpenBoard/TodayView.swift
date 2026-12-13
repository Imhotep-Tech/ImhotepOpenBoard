import OpenBoardCore
import SwiftUI

extension PersonalTask: Identifiable {}

private enum TodayScope: String, CaseIterable, Identifiable {
    case today
    case tomorrow
    case upcoming

    var id: String { rawValue }

    var title: String {
        switch self {
        case .today: "Today"
        case .tomorrow: "Tomorrow"
        case .upcoming: "Upcoming"
        }
    }

    var symbol: String {
        switch self {
        case .today: "sun.max"
        case .tomorrow: "sunrise"
        case .upcoming: "calendar"
        }
    }
}

/// Global "Today" ("My Day" & standalone personal tasks) view.
/// Supports standalone personal tasks (no project needed) scheduled for Today, Tomorrow, or any future
/// date — automatically surfacing in Today once their date arrives — alongside project tasks pulled into Today.
struct TodayView: View {
    let model: AppModel
    @ViewState private var scope: TodayScope = .today
    @ViewState private var isPickingProjectTasks = false
    @ViewState private var showCompleted = true

    // Inline quick-add state
    @ViewState private var newTitle = ""
    @ViewState private var newDate = Date.now
    @ViewState private var newPriority: Priority = .noPriority
    @ViewState private var editingPersonalTask: PersonalTask?

    private var today: String { Day.today }
    private var tomorrow: String { Day.string(daysFromToday: 1) }

    // MARK: Today data

    private var openPersonalToday: [PersonalTask] {
        model.personalTasks
            .filter { $0.completedAt == nil && $0.scheduledDate <= today }
            .sorted { ($0.scheduledDate, $0.sortOrder) < ($1.scheduledDate, $1.sortOrder) }
    }

    private var completedPersonalToday: [PersonalTask] {
        model.personalTasks
            .filter { $0.completedAt != nil && $0.scheduledDate == today }
            .sorted { ($0.completedAt ?? 0) > ($1.completedAt ?? 0) }
    }

    private var openProjectToday: [TaskItem] {
        model.todayTasks.filter { $0.status != .done }
    }

    private var carriedOverProjectTasks: [TaskItem] {
        openProjectToday.filter { ($0.todayDate ?? today) < today }
    }

    private var completedProjectToday: [TaskItem] {
        model.todayTasks.filter { $0.status == .done && ($0.todayDate ?? "") >= today }
    }

    // MARK: Tomorrow data

    private var tomorrowPersonalTasks: [PersonalTask] {
        model.personalTasks
            .filter { $0.scheduledDate == tomorrow }
            .sorted { ($0.completedAt != nil ? 1 : 0, $0.sortOrder) < ($1.completedAt != nil ? 1 : 0, $1.sortOrder) }
    }

    // MARK: Upcoming data

    private var upcomingByDate: [(date: String, tasks: [PersonalTask])] {
        let open = model.personalTasks
            .filter { $0.completedAt == nil && $0.scheduledDate > today }
            .sorted { ($0.scheduledDate, $0.sortOrder) < ($1.scheduledDate, $1.sortOrder) }
        let grouped = Dictionary(grouping: open, by: \.scheduledDate)
        return grouped.keys.sorted().map { date in (date, grouped[date] ?? []) }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                header
                quickAddBar

                switch scope {
                case .today:
                    todayContent
                case .tomorrow:
                    tomorrowContent
                case .upcoming:
                    upcomingContent
                }
            }
            .padding(32)
            .frame(maxWidth: 1080, alignment: .leading)
        }
        .onChange(of: scope) { _, next in
            switch next {
            case .today: newDate = .now
            case .tomorrow: newDate = Calendar.current.date(byAdding: .day, value: 1, to: .now) ?? .now
            case .upcoming: newDate = Calendar.current.date(byAdding: .day, value: 7, to: .now) ?? .now
            }
        }
        .sheet(item: $editingPersonalTask) { task in
            PersonalTaskEditSheet(model: model, task: task)
        }
    }

    // MARK: Header

    private var header: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .bottom, spacing: 12) {
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 10) {
                        Image(systemName: scope == .today ? "sun.max.fill" : scope.symbol)
                            .font(.title)
                            .foregroundStyle(scope == .today ? .orange : .accentColor)
                        Text(scope.title)
                            .font(.largeTitle.weight(.semibold))
                    }
                    Text(subtitle)
                        .foregroundStyle(.secondary)
                }
                Spacer()
                if scope == .today && !carriedOverProjectTasks.isEmpty {
                    Button {
                        model.clearCarriedOverToday()
                    } label: {
                        Label("Clear carried over", systemImage: "arrow.uturn.backward")
                    }
                    .glassButton()
                    .controlSize(.small)
                    .help("Remove unfinished project tasks carried over from previous days")
                }
                if scope == .today {
                    Button {
                        isPickingProjectTasks.toggle()
                    } label: {
                        Label("Add from projects", systemImage: "folder.badge.plus")
                    }
                    .glassButton()
                    .controlSize(.small)
                    .appKitPopover(isPresented: $isPickingProjectTasks, arrowEdge: .bottom) {
                        TodayTaskPickerPopover(model: model, isPresented: $isPickingProjectTasks)
                    }
                    .help("Pull open tasks from your projects into Today")
                }
            }

            HStack(spacing: 8) {
                ForEach(TodayScope.allCases) { tab in
                    Button {
                        withAnimation(.snappy(duration: 0.18)) { scope = tab }
                    } label: {
                        HStack(spacing: 7) {
                            Image(systemName: tab.symbol)
                                .font(.callout.weight(.semibold))
                            Text(tab.title)
                                .font(.callout.weight(.medium))
                            let count = badgeCount(for: tab)
                            if count > 0 {
                                Text("\(count)")
                                    .font(.caption.monospacedDigit().weight(.semibold))
                                    .foregroundStyle(.secondary)
                            }
                        }
                        .padding(.horizontal, 4)
                        .padding(.vertical, 2)
                    }
                    .glassButton(prominent: scope == tab)
                    .controlSize(.regular)
                }
            }
        }
    }

    private var subtitle: String {
        switch scope {
        case .today:
            Date.now.formatted(date: .complete, time: .omitted)
        case .tomorrow:
            (Calendar.current.date(byAdding: .day, value: 1, to: .now) ?? .now)
                .formatted(date: .complete, time: .omitted)
        case .upcoming:
            "Scheduled personal tasks — they appear in Today automatically when their date arrives."
        }
    }

    private func badgeCount(for tab: TodayScope) -> Int {
        switch tab {
        case .today: openPersonalToday.count + openProjectToday.count
        case .tomorrow: tomorrowPersonalTasks.filter { $0.completedAt == nil }.count
        case .upcoming: upcomingByDate.reduce(0) { $0 + $1.tasks.count }
        }
    }

    // MARK: Inline Quick-Add Bar (No Project Needed)

    private var quickAddBar: some View {
        HStack(spacing: 12) {
            Image(systemName: "plus.circle.fill")
                .font(.title2)
                .foregroundStyle(Color.accentColor)

            TextField("Add a task for \(Day.label(for: Day.string(from: newDate)))…", text: $newTitle)
                .textFieldStyle(.plain)
                .font(.system(size: 15))
                .onSubmit { submitQuickAdd() }

            HStack(spacing: 6) {
                dateQuickButton("Today", offset: 0)
                dateQuickButton("Tomorrow", offset: 1)
                dateQuickButton("+1 wk", offset: 7)
                DatePicker("", selection: $newDate, displayedComponents: .date)
                    .labelsHidden()
                    .datePickerStyle(.compact)
                    .controlSize(.regular)
                    .help("Pick any date")
            }

            Menu {
                ForEach(Priority.all, id: \.self) { level in
                    Button {
                        newPriority = level
                    } label: {
                        Text(level.title)
                    }
                }
            } label: {
                PriorityIcon(priority: newPriority)
            }
            .glassMenu(circle: true)
            .controlSize(.regular)
            .help("Priority: \(newPriority.title)")

            Button("Add") { submitQuickAdd() }
                .glassButton(prominent: true)
                .controlSize(.regular)
                .disabled(newTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 14)
        .liquidGlass(in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    private func dateQuickButton(_ label: String, offset: Int) -> some View {
        let target = Day.string(daysFromToday: offset)
        let active = Day.string(from: newDate) == target
        return Button(label) {
            newDate = Calendar.current.date(byAdding: .day, value: offset, to: .now) ?? .now
        }
        .glassButton(prominent: active)
        .controlSize(.small)
    }

    private func submitQuickAdd() {
        let trimmed = newTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        model.createPersonalTask(
            title: trimmed,
            scheduledDate: Day.string(from: newDate),
            priority: newPriority
        )
        newTitle = ""
        newPriority = .noPriority
    }

    // MARK: Today Content

    @ViewBuilder
    private var todayContent: some View {
        if openPersonalToday.isEmpty && openProjectToday.isEmpty {
            ContentUnavailableView {
                Label("Nothing Planned for Today", systemImage: "sun.max")
            } description: {
                Text("Type above to add a personal task for today, tomorrow, or any date — or pull in tasks from your projects.")
            } actions: {
                Button("Add from Projects") { isPickingProjectTasks = true }
                    .glassButton()
            }
            .frame(maxWidth: .infinity, minHeight: 220)
            .liquidGlass(in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        } else {
            if !openPersonalToday.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    sectionLabel("My Tasks", count: openPersonalToday.count)
                    ForEach(openPersonalToday, id: \.id) { task in
                        PersonalTaskRow(
                            model: model,
                            task: task,
                            showCarriedOverBadge: task.scheduledDate < today,
                            onEdit: { editingPersonalTask = task }
                        )
                    }
                }
            }

            if !openProjectToday.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    sectionLabel("From Projects", count: openProjectToday.count)
                    ForEach(openProjectToday, id: \.id) { task in
                        TodayTaskRow(
                            model: model,
                            task: task,
                            isCarriedOver: (task.todayDate ?? today) < today,
                            isSelected: model.selectedTaskID == task.id
                        )
                    }
                }
            }
        }

        let totalCompleted = completedPersonalToday.count + completedProjectToday.count
        if totalCompleted > 0 {
            completedSection(totalCount: totalCompleted)
        }
    }

    // MARK: Tomorrow Content

    @ViewBuilder
    private var tomorrowContent: some View {
        if tomorrowPersonalTasks.isEmpty {
            ContentUnavailableView {
                Label("Nothing Scheduled for Tomorrow", systemImage: "sunrise")
            } description: {
                Text("Add a task above — it will automatically move into Today tomorrow morning.")
            }
            .frame(maxWidth: .infinity, minHeight: 220)
            .liquidGlass(in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        } else {
            VStack(spacing: 8) {
                ForEach(tomorrowPersonalTasks, id: \.id) { task in
                    PersonalTaskRow(
                        model: model,
                        task: task,
                        showCarriedOverBadge: false,
                        onEdit: { editingPersonalTask = task }
                    )
                }
            }
        }
    }

    // MARK: Upcoming Content

    @ViewBuilder
    private var upcomingContent: some View {
        if upcomingByDate.isEmpty {
            ContentUnavailableView {
                Label("No Upcoming Tasks", systemImage: "calendar")
            } description: {
                Text("Schedule a personal task for tomorrow, next week, or any future date using the bar above.")
            }
            .frame(maxWidth: .infinity, minHeight: 220)
            .liquidGlass(in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        } else {
            VStack(alignment: .leading, spacing: 18) {
                ForEach(upcomingByDate, id: \.date) { group in
                    VStack(alignment: .leading, spacing: 8) {
                        HStack(spacing: 8) {
                            Text(Day.label(for: group.date))
                                .font(.subheadline.weight(.semibold))
                            Text(group.date)
                                .font(.caption.monospaced())
                                .foregroundStyle(.tertiary)
                            Spacer()
                            Text("\(group.tasks.count)")
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(.secondary)
                        }
                        ForEach(group.tasks, id: \.id) { task in
                            PersonalTaskRow(
                                model: model,
                                task: task,
                                showCarriedOverBadge: false,
                                onEdit: { editingPersonalTask = task }
                            )
                        }
                    }
                }
            }
        }
    }

    private func sectionLabel(_ title: String, count: Int) -> some View {
        HStack(spacing: 6) {
            Text(title)
                .font(.caption.weight(.semibold))
                .foregroundStyle(.secondary)
                .textCase(.uppercase)
            Text("\(count)")
                .font(.caption2.monospacedDigit())
                .foregroundStyle(.tertiary)
        }
        .padding(.horizontal, 4)
    }

    private func completedSection(totalCount: Int) -> some View {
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
                    Text("\(totalCount)")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(.secondary)
                }
                .padding(.vertical, 4)
            }
            .glassButton()
            .controlSize(.small)

            if showCompleted {
                VStack(spacing: 6) {
                    ForEach(completedPersonalToday, id: \.id) { task in
                        PersonalTaskRow(
                            model: model,
                            task: task,
                            showCarriedOverBadge: false,
                            onEdit: { editingPersonalTask = task }
                        )
                    }
                    ForEach(completedProjectToday, id: \.id) { task in
                        TodayTaskRow(
                            model: model,
                            task: task,
                            isCarriedOver: false,
                            isSelected: model.selectedTaskID == task.id
                        )
                    }
                }
                .opacity(0.75)
            }
        }
        .padding(.top, 8)
    }
}

// MARK: Standalone Personal Task Row

private struct PersonalTaskRow: View {
    let model: AppModel
    let task: PersonalTask
    let showCarriedOverBadge: Bool
    let onEdit: () -> Void
    @ViewState private var isHovered = false

    private var isDone: Bool { task.completedAt != nil }

    var body: some View {
        HStack(spacing: 14) {
            Button {
                model.togglePersonalTaskCompleted(task)
            } label: {
                Image(systemName: isDone ? "checkmark.circle.fill" : "circle")
                    .font(.title2)
                    .foregroundStyle(isDone ? .green : .secondary)
            }
            .buttonStyle(.plain)
            .help(isDone ? "Mark incomplete" : "Complete task")

            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 8) {
                    Text(task.title)
                        .font(.system(size: 15, weight: .medium))
                        .strikethrough(isDone)
                        .foregroundStyle(isDone ? .secondary : .primary)
                        .lineLimit(2)

                    if showCarriedOverBadge && !isDone {
                        Text(task.scheduledDate == Day.string(daysFromToday: -1) ? "From yesterday" : "From \(Day.label(for: task.scheduledDate))")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(.orange)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(.orange.opacity(0.14), in: Capsule())
                    }
                }

                if !task.notes.isEmpty || task.priority != .noPriority {
                    HStack(spacing: 10) {
                        if task.priority != .noPriority {
                            HStack(spacing: 4) {
                                PriorityIcon(priority: task.priority)
                                Text(task.priority.title)
                                    .foregroundStyle(.secondary)
                            }
                            .font(.callout)
                        }
                        if !task.notes.isEmpty {
                            Text(task.notes)
                                .font(.callout)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    }
                }
            }

            Spacer(minLength: 8)

            HStack(spacing: 8) {
                if showCarriedOverBadge && !isDone {
                    Button("Today") {
                        model.reschedulePersonalTask(task, to: Day.today)
                    }
                    .glassButton()
                    .controlSize(.small)
                    .help("Move to Today")
                }

                Menu {
                    Button {
                        model.reschedulePersonalTask(task, to: Day.today)
                    } label: {
                        Label("Move to Today", systemImage: "sun.max")
                    }
                    Button {
                        model.reschedulePersonalTask(task, to: Day.string(daysFromToday: 1))
                    } label: {
                        Label("Move to Tomorrow", systemImage: "sunrise")
                    }
                    Button {
                        model.reschedulePersonalTask(task, to: Day.string(daysFromToday: 7))
                    } label: {
                        Label("Move to Next Week", systemImage: "calendar")
                    }
                    Divider()
                    Button {
                        onEdit()
                    } label: {
                        Label("Edit / Pick Date…", systemImage: "pencil")
                    }
                    Divider()
                    Button(role: .destructive) {
                        model.deletePersonalTask(task)
                    } label: {
                        Label("Delete", systemImage: "trash")
                    }
                } label: {
                    Image(systemName: "ellipsis")
                }
                .glassMenu(circle: true)
                .controlSize(.small)
            }
            .opacity(isHovered || showCarriedOverBadge ? 1 : 0.45)
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 14)
        .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .onTapGesture(count: 2) { onEdit() }
        .liquidGlass(in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .onHover { isHovered = $0 }
    }
}

// MARK: Edit Personal Task Sheet

private struct PersonalTaskEditSheet: View {
    let model: AppModel
    let task: PersonalTask
    @Environment(\.dismiss) private var dismiss

    @ViewState private var title: String
    @ViewState private var notes: String
    @ViewState private var date: Date
    @ViewState private var priority: Priority

    init(model: AppModel, task: PersonalTask) {
        self.model = model
        self.task = task
        _title = ViewState(wrappedValue: task.title)
        _notes = ViewState(wrappedValue: task.notes)
        _date = ViewState(wrappedValue: Day.date(from: task.scheduledDate) ?? .now)
        _priority = ViewState(wrappedValue: task.priority)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("Edit Task")
                .font(.title3.weight(.semibold))

            TextField("Title", text: $title)
                .textFieldStyle(.roundedBorder)

            HStack(spacing: 12) {
                DatePicker("Scheduled Date", selection: $date, displayedComponents: .date)
                Picker("Priority", selection: $priority) {
                    ForEach(Priority.all, id: \.self) { level in
                        Text(level.title).tag(level)
                    }
                }
                .frame(width: 170)
            }

            VStack(alignment: .leading, spacing: 6) {
                Text("Notes")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.secondary)
                TextEditor(text: $notes)
                    .font(.body)
                    .frame(minHeight: 110)
                    .overlay(
                        RoundedRectangle(cornerRadius: 8)
                            .strokeBorder(.separator, lineWidth: 1)
                    )
            }

            HStack {
                Button(role: .destructive) {
                    model.deletePersonalTask(task)
                    dismiss()
                } label: {
                    Label("Delete", systemImage: "trash")
                }
                .glassButton()

                Spacer()

                Button("Cancel") { dismiss() }
                    .glassButton()
                    .keyboardShortcut(.cancelAction)

                Button("Save") {
                    var updated = task
                    updated.title = title.trimmingCharacters(in: .whitespacesAndNewlines)
                    updated.notes = notes
                    updated.scheduledDate = Day.string(from: date)
                    updated.priority = priority
                    model.updatePersonalTask(updated)
                    dismiss()
                }
                .glassButton(prominent: true)
                .keyboardShortcut(.defaultAction)
                .disabled(title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }
        .padding(22)
        .frame(width: 480)
    }
}

// MARK: Project Task Row in Today

private struct TodayTaskRow: View {
    let model: AppModel
    let task: TaskItem
    let isCarriedOver: Bool
    let isSelected: Bool
    @ViewState private var isHovered = false

    private var project: Project? { model.project(withID: task.projectId) }
    private var isDone: Bool { task.status == .done }

    var body: some View {
        HStack(spacing: 14) {
            Button {
                model.setStatus(isDone ? .todo : .done, of: task)
            } label: {
                Image(systemName: isDone ? "checkmark.circle.fill" : "circle")
                    .font(.title2)
                    .foregroundStyle(isDone ? .green : .secondary)
            }
            .buttonStyle(.plain)
            .help(isDone ? "Move back to To Do" : "Mark done")

            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 8) {
                    Text(task.title)
                        .font(.system(size: 15, weight: .medium))
                        .strikethrough(isDone)
                        .foregroundStyle(isDone ? .secondary : .primary)
                        .lineLimit(2)

                    if isCarriedOver && !isDone {
                        Text("From yesterday")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(.orange)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(.orange.opacity(0.14), in: Capsule())
                    }
                }

                HStack(spacing: 10) {
                    if let project {
                        HStack(spacing: 4) {
                            ProjectTile(icon: project.icon, size: 14)
                            Text(project.name)
                                .font(.callout)
                                .foregroundStyle(.secondary)
                            Text("\(project.key)-\(task.number)")
                                .font(.caption.monospaced())
                                .foregroundStyle(.tertiary)
                        }
                    }

                    if task.priority != .noPriority {
                        HStack(spacing: 4) {
                            PriorityIcon(priority: task.priority)
                            Text(task.priority.title)
                                .foregroundStyle(.secondary)
                        }
                        .font(.callout)
                    }

                    if let due = task.dueDate {
                        Label(Day.label(for: due), systemImage: "calendar")
                            .font(.callout)
                            .foregroundStyle(Day.isOverdue(due) && !isDone ? .red : .secondary)
                    }
                }
            }

            Spacer(minLength: 8)

            HStack(spacing: 8) {
                if isCarriedOver && !isDone {
                    Button("Keep for today") {
                        model.setToday(task, date: Day.today)
                    }
                    .glassButton()
                    .controlSize(.small)
                    .help("Update this task's Today date to today")
                }

                Button {
                    model.setToday(task, date: nil)
                } label: {
                    Image(systemName: "xmark")
                }
                .glassButton(circle: true)
                .controlSize(.small)
                .help("Remove from Today")
            }
            .opacity(isHovered || isCarriedOver ? 1 : 0.4)
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 14)
        .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .onTapGesture {
            model.selectedTaskID = task.id
        }
        .liquidGlass(in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(isSelected ? Color.accentColor : .clear, lineWidth: 1.5)
        )
        .onHover { isHovered = $0 }
    }
}

// MARK: Picker to Pull Project Tasks into Today

private struct TodayTaskPickerPopover: View {
    let model: AppModel
    @Binding var isPresented: Bool
    @ViewState private var query = ""

    private var candidates: [TaskItem] {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return model.tasks.filter { task in
            guard task.status != .done && task.todayDate == nil else { return false }
            guard !trimmed.isEmpty else { return true }
            let projectName = model.project(withID: task.projectId)?.name.lowercased() ?? ""
            let projectKey = model.project(withID: task.projectId)?.key.lowercased() ?? ""
            let code = "\(projectKey)-\(task.number)"
            return task.title.lowercased().contains(trimmed)
                || projectName.contains(trimmed)
                || code.contains(trimmed)
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Add from Projects")
                    .font(.headline)
                Spacer()
                Button {
                    isPresented = false
                } label: {
                    Image(systemName: "xmark")
                }
                .glassButton(circle: true)
                .controlSize(.mini)
            }

            TextField("Filter project tasks…", text: $query)
                .textFieldStyle(.roundedBorder)

            if candidates.isEmpty {
                ContentUnavailableView {
                    Label("No Tasks to Add", systemImage: "checkmark.circle")
                } description: {
                    Text(query.isEmpty ? "All open project tasks are already in Today." : "No matching open tasks.")
                }
                .frame(maxWidth: .infinity, minHeight: 160)
            } else {
                ScrollView {
                    LazyVStack(spacing: 4) {
                        ForEach(candidates, id: \.id) { task in
                            let project = model.project(withID: task.projectId)
                            Button {
                                model.setToday(task, date: Day.today)
                            } label: {
                                HStack(spacing: 10) {
                                    Image(systemName: "plus.circle")
                                        .foregroundStyle(Color.accentColor)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(task.title)
                                            .font(.callout)
                                            .lineLimit(1)
                                            .foregroundStyle(.primary)
                                        if let project {
                                            Text("\(project.name) · \(project.key)-\(task.number)")
                                                .font(.caption2)
                                                .foregroundStyle(.secondary)
                                        }
                                    }
                                    Spacer()
                                }
                                .padding(.horizontal, 8)
                                .padding(.vertical, 6)
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .frame(maxHeight: 280)
            }
        }
        .padding(14)
        .frame(width: 340)
    }
}
