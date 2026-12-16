import OpenBoardCore
import SwiftUI

extension PersonalTask: Identifiable {}

private enum TodayScope: String, CaseIterable, Identifiable {
    case today
    case tomorrow
    case upcoming
    case routines

    var id: String { rawValue }

    var title: String {
        switch self {
        case .today: "Today"
        case .tomorrow: "Tomorrow"
        case .upcoming: "Upcoming"
        case .routines: "Routines"
        }
    }

    var symbol: String {
        switch self {
        case .today: "sun.max"
        case .tomorrow: "sunrise"
        case .upcoming: "calendar"
        case .routines: "repeat"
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
    @ViewState private var isManagingCategories = false
    @ViewState private var isCreatingRoutine = false
    @ViewState private var editingRoutine: Routine?
    @ViewState private var selectedCategoryFilter: String?
    @ViewState private var showCompleted = true

    // Inline quick-add state
    @ViewState private var newTitle = ""
    @ViewState private var newDate = Date.now
    @ViewState private var newPriority: Priority = .noPriority
    @ViewState private var newCategoryID: String?
    @ViewState private var editingPersonalTask: PersonalTask?

    private var today: String { Day.today }
    private var tomorrow: String { Day.string(daysFromToday: 1) }

    private func matchesCategory(_ task: PersonalTask) -> Bool {
        guard let filter = selectedCategoryFilter else { return true }
        return task.categoryId == filter
    }

    // MARK: Today data

    private var openPersonalToday: [PersonalTask] {
        model.personalTasks
            .filter { $0.completedAt == nil && $0.scheduledDate <= today && matchesCategory($0) }
            .sorted { ($0.scheduledDate, $0.sortOrder) < ($1.scheduledDate, $1.sortOrder) }
    }

    private var completedPersonalToday: [PersonalTask] {
        model.personalTasks
            .filter { $0.completedAt != nil && $0.scheduledDate == today && matchesCategory($0) }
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
            .filter { $0.scheduledDate == tomorrow && matchesCategory($0) }
            .sorted { ($0.completedAt != nil ? 1 : 0, $0.sortOrder) < ($1.completedAt != nil ? 1 : 0, $1.sortOrder) }
    }

    // MARK: Upcoming data

    private var upcomingByDate: [(date: String, tasks: [PersonalTask])] {
        let open = model.personalTasks
            .filter { $0.completedAt == nil && $0.scheduledDate > today && matchesCategory($0) }
            .sorted { ($0.scheduledDate, $0.sortOrder) < ($1.scheduledDate, $1.sortOrder) }
        let grouped = Dictionary(grouping: open, by: \.scheduledDate)
        return grouped.keys.sorted().map { date in (date, grouped[date] ?? []) }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                header
                if scope != .routines {
                    quickAddBar
                    if !model.todayCategories.isEmpty {
                        categoryFilterBar
                    }
                }

                switch scope {
                case .today:
                    todayContent
                case .tomorrow:
                    tomorrowContent
                case .upcoming:
                    upcomingContent
                case .routines:
                    routinesContent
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
            case .routines: break
            }
        }
        .sheet(item: $editingPersonalTask) { task in
            PersonalTaskEditSheet(model: model, task: task)
        }
        .sheet(isPresented: $isManagingCategories) {
            TodayCategoriesSheet(model: model)
        }
        .sheet(isPresented: $isCreatingRoutine) {
            RoutineEditorSheet(model: model, existing: nil)
        }
        .sheet(item: $editingRoutine) { routine in
            RoutineEditorSheet(model: model, existing: routine)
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
                Button {
                    isManagingCategories = true
                } label: {
                    Label("Categories", systemImage: "tag")
                }
                .glassButton()
                .controlSize(.small)
                .help("Manage Today task categories")

                if scope == .routines {
                    Button {
                        isCreatingRoutine = true
                    } label: {
                        Label("New Routine", systemImage: "plus")
                    }
                    .glassButton(prominent: true)
                    .controlSize(.small)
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
        case .routines:
            "Recurring routines — automatically create Today tasks on their scheduled days."
        }
    }

    private func badgeCount(for tab: TodayScope) -> Int {
        switch tab {
        case .today: openPersonalToday.count + openProjectToday.count
        case .tomorrow: tomorrowPersonalTasks.filter { $0.completedAt == nil }.count
        case .upcoming: upcomingByDate.reduce(0) { $0 + $1.tasks.count }
        case .routines: model.routines.filter(\.enabled).count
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
                Button {
                    newCategoryID = nil
                } label: {
                    Text("No Category")
                }
                if !model.todayCategories.isEmpty {
                    Divider()
                    ForEach(model.todayCategories, id: \.id) { cat in
                        Button {
                            newCategoryID = cat.id
                        } label: {
                            Label(cat.name, systemImage: newCategoryID == cat.id ? "checkmark" : "tag")
                        }
                    }
                }
            } label: {
                let selectedCat = model.todayCategories.first { $0.id == newCategoryID }
                HStack(spacing: 4) {
                    Circle()
                        .fill(selectedCat.map { Palette.color($0.color) } ?? .secondary.opacity(0.4))
                        .frame(width: 8, height: 8)
                    if let selectedCat {
                        Text(selectedCat.name)
                            .font(.caption.weight(.medium))
                            .lineLimit(1)
                    }
                }
            }
            .glassMenu()
            .controlSize(.regular)
            .help("Category")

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
            priority: newPriority,
            categoryId: newCategoryID
        )
        newTitle = ""
        newPriority = .noPriority
    }

    private var categoryFilterBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Button("All") {
                    selectedCategoryFilter = nil
                }
                .glassButton(prominent: selectedCategoryFilter == nil)
                .controlSize(.small)

                ForEach(model.todayCategories, id: \.id) { cat in
                    Button {
                        selectedCategoryFilter = (selectedCategoryFilter == cat.id) ? nil : cat.id
                    } label: {
                        HStack(spacing: 6) {
                            Circle()
                                .fill(Palette.color(cat.color))
                                .frame(width: 8, height: 8)
                            Text(cat.name)
                        }
                    }
                    .glassButton(prominent: selectedCategoryFilter == cat.id)
                    .controlSize(.small)
                }
            }
        }
    }

    @ViewBuilder
    private var routinesContent: some View {
        if model.routines.isEmpty {
            ContentUnavailableView {
                Label("No Routines Yet", systemImage: "repeat")
            } description: {
                Text("Create weekly, monthly, or yearly routines to automatically add Today tasks on their scheduled days.")
            } actions: {
                Button("New Routine") { isCreatingRoutine = true }
                    .glassButton(prominent: true)
            }
            .frame(maxWidth: .infinity, minHeight: 220)
            .liquidGlass(in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        } else {
            VStack(alignment: .leading, spacing: 10) {
                ForEach(model.routines, id: \.id) { routine in
                    RoutineRow(
                        model: model,
                        routine: routine,
                        onEdit: { editingRoutine = routine }
                    )
                }
            }
        }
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
    private var category: TodayCategory? {
        guard let id = task.categoryId else { return nil }
        return model.todayCategories.first { $0.id == id }
    }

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

                    if let category {
                        HStack(spacing: 5) {
                            Circle()
                                .fill(Palette.color(category.color))
                                .frame(width: 7, height: 7)
                            Text(category.name)
                        }
                        .font(.caption.weight(.medium))
                        .foregroundStyle(Palette.color(category.color))
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(Palette.color(category.color).opacity(0.14), in: Capsule())
                    }

                    if task.routineId != nil {
                        Label("Routine", systemImage: "repeat")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(.secondary)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 3)
                            .background(.secondary.opacity(0.12), in: Capsule())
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
    @ViewState private var categoryID: String?

    init(model: AppModel, task: PersonalTask) {
        self.model = model
        self.task = task
        _title = ViewState(wrappedValue: task.title)
        _notes = ViewState(wrappedValue: task.notes)
        _date = ViewState(wrappedValue: Day.date(from: task.scheduledDate) ?? .now)
        _priority = ViewState(wrappedValue: task.priority)
        _categoryID = ViewState(wrappedValue: task.categoryId)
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
                .frame(width: 150)
            }

            if !model.todayCategories.isEmpty {
                Picker("Category", selection: $categoryID) {
                    Text("No Category").tag(String?.none)
                    ForEach(model.todayCategories, id: \.id) { cat in
                        Text(cat.name).tag(String?.some(cat.id))
                    }
                }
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
                    updated.categoryId = categoryID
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

// MARK: Routines

extension Routine: Identifiable {}
extension TodayCategory: Identifiable {}

private struct RoutineRow: View {
    let model: AppModel
    let routine: Routine
    let onEdit: () -> Void
    @ViewState private var isHovered = false

    private var category: TodayCategory? {
        guard let id = routine.categoryId else { return nil }
        return model.todayCategories.first { $0.id == id }
    }

    private var scheduleSummary: String {
        switch routine.frequency {
        case .weekly:
            let names = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]
            let picked = routine.daysOfWeek.sorted().compactMap { day -> String? in
                guard (1...7).contains(day) else { return nil }
                return names[Int(day - 1)]
            }
            return picked.isEmpty ? "Weekly" : "Weekly · \(picked.joined(separator: ", "))"
        case .monthly:
            let day = routine.dayOfMonth ?? 1
            return "Monthly · Day \(day)"
        case .yearly:
            return routine.yearlyDates.isEmpty ? "Yearly" : "Yearly · \(routine.yearlyDates.joined(separator: ", "))"
        }
    }

    var body: some View {
        HStack(spacing: 14) {
            Toggle("", isOn: Binding(
                get: { routine.enabled },
                set: { _ in model.toggleRoutineEnabled(routine) }
            ))
            .toggleStyle(.switch)
            .labelsHidden()
            .controlSize(.small)

            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 8) {
                    Text(routine.title)
                        .font(.system(size: 15, weight: .medium))
                        .foregroundStyle(routine.enabled ? .primary : .secondary)

                    if let category {
                        HStack(spacing: 5) {
                            Circle()
                                .fill(Palette.color(category.color))
                                .frame(width: 7, height: 7)
                            Text(category.name)
                        }
                        .font(.caption.weight(.medium))
                        .foregroundStyle(Palette.color(category.color))
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(Palette.color(category.color).opacity(0.14), in: Capsule())
                    }
                }

                HStack(spacing: 10) {
                    Text(scheduleSummary)
                        .font(.callout)
                        .foregroundStyle(.secondary)
                    if let last = routine.lastGeneratedDate {
                        Text("· Last added \(Day.label(for: last))")
                            .font(.callout)
                            .foregroundStyle(.secondary)
                    }
                }
            }

            Spacer(minLength: 8)

            HStack(spacing: 8) {
                Button {
                    onEdit()
                } label: {
                    Image(systemName: "pencil")
                }
                .glassButton(circle: true)
                .controlSize(.small)
                .help("Edit routine")

                Button(role: .destructive) {
                    model.deleteRoutine(routine)
                } label: {
                    Image(systemName: "trash")
                }
                .glassButton(circle: true)
                .controlSize(.small)
                .help("Delete routine")
            }
            .opacity(isHovered ? 1 : 0.45)
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 14)
        .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .onTapGesture(count: 2) { onEdit() }
        .liquidGlass(in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .onHover { isHovered = $0 }
    }
}

private struct TodayCategoriesSheet: View {
    let model: AppModel
    @Environment(\.dismiss) private var dismiss
    @ViewState private var newName = ""
    @ViewState private var newColor = "blue"
    @ViewState private var editingID: String?
    @ViewState private var editName = ""
    @ViewState private var editColor = "blue"

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack {
                Text("Today Categories")
                    .font(.title3.weight(.semibold))
                Spacer()
                Button("Done") { dismiss() }
                    .glassButton(prominent: true)
                    .keyboardShortcut(.cancelAction)
            }

            HStack(spacing: 10) {
                TextField("New category name…", text: $newName)
                    .textFieldStyle(.roundedBorder)
                    .onSubmit { addCategory() }

                Menu {
                    ForEach(Palette.tokens, id: \.self) { token in
                        Button {
                            newColor = token
                        } label: {
                            Label(token.capitalized, systemImage: newColor == token ? "checkmark.circle.fill" : "circle.fill")
                        }
                    }
                } label: {
                    Circle()
                        .fill(Palette.color(newColor))
                        .frame(width: 14, height: 14)
                }
                .glassMenu(circle: true)
                .controlSize(.regular)

                Button("Add") { addCategory() }
                    .glassButton(prominent: true)
                    .disabled(newName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }

            if model.todayCategories.isEmpty {
                ContentUnavailableView {
                    Label("No Categories", systemImage: "tag")
                } description: {
                    Text("Add categories like Work, Health, or Finance to organize Today tasks and routines.")
                }
                .frame(maxWidth: .infinity, minHeight: 140)
            } else {
                ScrollView {
                    VStack(spacing: 8) {
                        ForEach(model.todayCategories, id: \.id) { cat in
                            HStack(spacing: 10) {
                                if editingID == cat.id {
                                    TextField("Name", text: $editName)
                                        .textFieldStyle(.roundedBorder)
                                    Menu {
                                        ForEach(Palette.tokens, id: \.self) { token in
                                            Button(token.capitalized) { editColor = token }
                                        }
                                    } label: {
                                        Circle()
                                            .fill(Palette.color(editColor))
                                            .frame(width: 14, height: 14)
                                    }
                                    .glassMenu(circle: true)
                                    Button("Save") {
                                        var updated = cat
                                        updated.name = editName.trimmingCharacters(in: .whitespacesAndNewlines)
                                        updated.color = editColor
                                        model.updateTodayCategory(updated)
                                        editingID = nil
                                    }
                                    .glassButton(prominent: true)
                                    .controlSize(.small)
                                    .disabled(editName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                                } else {
                                    Circle()
                                        .fill(Palette.color(cat.color))
                                        .frame(width: 10, height: 10)
                                    Text(cat.name)
                                        .font(.body)
                                    Spacer()
                                    Button {
                                        editingID = cat.id
                                        editName = cat.name
                                        editColor = cat.color
                                    } label: {
                                        Image(systemName: "pencil")
                                    }
                                    .glassButton(circle: true)
                                    .controlSize(.small)

                                    Button(role: .destructive) {
                                        model.deleteTodayCategory(cat)
                                    } label: {
                                        Image(systemName: "trash")
                                    }
                                    .glassButton(circle: true)
                                    .controlSize(.small)
                                }
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .liquidGlass(in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                    }
                }
                .frame(maxHeight: 280)
            }
        }
        .padding(22)
        .frame(width: 460)
    }

    private func addCategory() {
        let trimmed = newName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        model.createTodayCategory(name: trimmed, color: newColor)
        newName = ""
    }
}

private struct RoutineEditorSheet: View {
    let model: AppModel
    let existing: Routine?
    @Environment(\.dismiss) private var dismiss

    @ViewState private var title: String
    @ViewState private var notes: String
    @ViewState private var priority: Priority
    @ViewState private var categoryID: String?
    @ViewState private var frequency: RoutineFrequency
    @ViewState private var selectedWeekdays: Set<Int32>
    @ViewState private var dayOfMonth: Int32
    @ViewState private var yearlyDates: [String]
    @ViewState private var newYearlyMonth = 1
    @ViewState private var newYearlyDay = 1
    @ViewState private var enabled: Bool

    private let weekdayLabels: [(Int32, String)] = [
        (1, "Mon"), (2, "Tue"), (3, "Wed"), (4, "Thu"), (5, "Fri"), (6, "Sat"), (7, "Sun")
    ]

    init(model: AppModel, existing: Routine?) {
        self.model = model
        self.existing = existing
        _title = ViewState(wrappedValue: existing?.title ?? "")
        _notes = ViewState(wrappedValue: existing?.notes ?? "")
        _priority = ViewState(wrappedValue: existing?.priority ?? .noPriority)
        _categoryID = ViewState(wrappedValue: existing?.categoryId)
        _frequency = ViewState(wrappedValue: existing?.frequency ?? .weekly)
        _selectedWeekdays = ViewState(wrappedValue: Set(existing?.daysOfWeek ?? [1]))
        _dayOfMonth = ViewState(wrappedValue: existing?.dayOfMonth ?? 1)
        _yearlyDates = ViewState(wrappedValue: existing?.yearlyDates ?? [])
        _enabled = ViewState(wrappedValue: existing?.enabled ?? true)
    }

    private var isValid: Bool {
        guard !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return false }
        switch frequency {
        case .weekly: return !selectedWeekdays.isEmpty
        case .monthly: return (1...31).contains(dayOfMonth)
        case .yearly: return !yearlyDates.isEmpty
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text(existing == nil ? "New Routine" : "Edit Routine")
                .font(.title3.weight(.semibold))

            TextField("Routine title", text: $title)
                .textFieldStyle(.roundedBorder)

            HStack(spacing: 12) {
                Picker("Frequency", selection: $frequency) {
                    Text("Weekly").tag(RoutineFrequency.weekly)
                    Text("Monthly").tag(RoutineFrequency.monthly)
                    Text("Yearly").tag(RoutineFrequency.yearly)
                }
                .frame(width: 180)

                Picker("Priority", selection: $priority) {
                    ForEach(Priority.all, id: \.self) { level in
                        Text(level.title).tag(level)
                    }
                }
                .frame(width: 150)

                if !model.todayCategories.isEmpty {
                    Picker("Category", selection: $categoryID) {
                        Text("None").tag(String?.none)
                        ForEach(model.todayCategories, id: \.id) { cat in
                            Text(cat.name).tag(String?.some(cat.id))
                        }
                    }
                }
            }

            switch frequency {
            case .weekly:
                VStack(alignment: .leading, spacing: 6) {
                    Text("Repeat on days")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.secondary)
                    HStack(spacing: 6) {
                        ForEach(weekdayLabels, id: \.0) { day, label in
                            let selected = selectedWeekdays.contains(day)
                            Button(label) {
                                if selected {
                                    selectedWeekdays.remove(day)
                                } else {
                                    selectedWeekdays.insert(day)
                                }
                            }
                            .glassButton(prominent: selected)
                            .controlSize(.small)
                        }
                    }
                }
            case .monthly:
                HStack(spacing: 10) {
                    Text("Day of month:")
                        .font(.callout)
                    Picker("", selection: $dayOfMonth) {
                        ForEach(1...31, id: \.self) { d in
                            Text("Day \(d)").tag(Int32(d))
                        }
                    }
                    .labelsHidden()
                    .frame(width: 110)
                    Text("(Shorter months run on the last day)")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            case .yearly:
                VStack(alignment: .leading, spacing: 8) {
                    Text("Dates of the year")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.secondary)
                    HStack(spacing: 8) {
                        Picker("Month", selection: $newYearlyMonth) {
                            ForEach(1...12, id: \.self) { m in
                                Text(Calendar.current.monthSymbols[m - 1]).tag(m)
                            }
                        }
                        .frame(width: 150)
                        Picker("Day", selection: $newYearlyDay) {
                            ForEach(1...31, id: \.self) { d in
                                Text("\(d)").tag(d)
                            }
                        }
                        .frame(width: 80)
                        Button("Add Date") {
                            let mmdd = String(format: "%02d-%02d", newYearlyMonth, newYearlyDay)
                            if !yearlyDates.contains(mmdd) {
                                yearlyDates.append(mmdd)
                                yearlyDates.sort()
                            }
                        }
                        .glassButton()
                        .controlSize(.small)
                    }
                    if !yearlyDates.isEmpty {
                        FlowLayout(spacing: 6) {
                            ForEach(yearlyDates, id: \.self) { mmdd in
                                Button {
                                    yearlyDates.removeAll { $0 == mmdd }
                                } label: {
                                    HStack(spacing: 4) {
                                        Text(mmdd)
                                        Image(systemName: "xmark")
                                            .font(.caption2)
                                    }
                                }
                                .glassButton()
                                .controlSize(.mini)
                            }
                        }
                    }
                }
            }

            Toggle("Enabled", isOn: $enabled)

            VStack(alignment: .leading, spacing: 6) {
                Text("Notes (optional)")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.secondary)
                TextEditor(text: $notes)
                    .font(.body)
                    .frame(minHeight: 80)
                    .overlay(
                        RoundedRectangle(cornerRadius: 8)
                            .strokeBorder(.separator, lineWidth: 1)
                    )
            }

            HStack {
                Spacer()
                Button("Cancel") { dismiss() }
                    .glassButton()
                    .keyboardShortcut(.cancelAction)
                Button(existing == nil ? "Create Routine" : "Save") {
                    let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
                    let days = Array(selectedWeekdays).sorted()
                    if let existing {
                        var updated = existing
                        updated.title = trimmed
                        updated.notes = notes
                        updated.priority = priority
                        updated.categoryId = categoryID
                        updated.frequency = frequency
                        updated.daysOfWeek = days
                        updated.dayOfMonth = frequency == .monthly ? dayOfMonth : nil
                        updated.yearlyDates = yearlyDates
                        updated.enabled = enabled
                        model.updateRoutine(updated)
                    } else {
                        model.createRoutine(
                            title: trimmed,
                            notes: notes,
                            priority: priority,
                            categoryId: categoryID,
                            frequency: frequency,
                            daysOfWeek: days,
                            dayOfMonth: frequency == .monthly ? dayOfMonth : nil,
                            yearlyDates: yearlyDates,
                            enabled: enabled
                        )
                    }
                    dismiss()
                }
                .glassButton(prominent: true)
                .keyboardShortcut(.defaultAction)
                .disabled(!isValid)
            }
        }
        .padding(22)
        .frame(width: 540)
    }
}
