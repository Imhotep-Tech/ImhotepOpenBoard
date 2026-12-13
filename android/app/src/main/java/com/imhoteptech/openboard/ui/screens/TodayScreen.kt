package com.imhoteptech.openboard.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.imhoteptech.openboard.data.DateUtils
import com.imhoteptech.openboard.ui.OpenBoardUiState
import com.imhoteptech.openboard.ui.OpenBoardViewModel
import com.imhoteptech.openboard.ui.components.ObCapsulePill
import com.imhoteptech.openboard.ui.components.ObCard
import com.imhoteptech.openboard.ui.components.PriorityChip
import com.imhoteptech.openboard.ui.components.ProjectIconBadge
import com.imhoteptech.openboard.ui.components.SectionHeader
import com.imhoteptech.openboard.ui.components.displayTitle
import com.imhoteptech.openboard.ui.components.tintColor
import com.imhoteptech.openboard.ui.theme.ObTheme
import uniffi.openboard_core.PersonalTask
import uniffi.openboard_core.Priority
import uniffi.openboard_core.Project
import uniffi.openboard_core.TaskItem
import uniffi.openboard_core.TaskStatus

private enum class TodayScope(val title: String) {
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    UPCOMING("Upcoming"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    uiState: OpenBoardUiState,
    viewModel: OpenBoardViewModel,
    onOpenTask: (TaskItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = ObTheme.colors
    val today = DateUtils.todayIso()
    val tomorrow = DateUtils.daysFromTodayIso(1)

    var scope by remember { mutableStateOf(TodayScope.TODAY) }
    var showCompleted by remember { mutableStateOf(true) }
    var showProjectPicker by remember { mutableStateOf(false) }
    var editingPersonal by remember { mutableStateOf<PersonalTask?>(null) }

    // Inline Quick-Add state
    var newTitle by remember { mutableStateOf("") }
    var newDate by remember { mutableStateOf(today) }
    var newPriority by remember { mutableStateOf(Priority.NO_PRIORITY) }
    var showQuickDatePicker by remember { mutableStateOf(false) }

    // Derived lists matching macOS TodayView.swift
    val openPersonalToday = remember(uiState.personalTasks, today) {
        uiState.personalTasks
            .filter { it.completedAt == null && it.scheduledDate <= today }
            .sortedWith(compareBy<PersonalTask> { it.scheduledDate }.thenBy { it.sortOrder })
    }
    val completedPersonalToday = remember(uiState.personalTasks, today) {
        uiState.personalTasks
            .filter { it.completedAt != null && it.scheduledDate == today }
            .sortedByDescending { it.completedAt ?: 0L }
    }
    val openProjectToday = remember(uiState.todayTasks) {
        uiState.todayTasks.filter { it.status != TaskStatus.DONE }
    }
    val carriedOverProjectTasks = remember(openProjectToday, today) {
        openProjectToday.filter { (it.todayDate ?: today) < today }
    }
    val completedProjectToday = remember(uiState.todayTasks, today) {
        uiState.todayTasks.filter { it.status == TaskStatus.DONE && (it.todayDate ?: "") >= today }
    }
    val tomorrowTasks = remember(uiState.personalTasks, tomorrow) {
        uiState.personalTasks
            .filter { it.scheduledDate == tomorrow }
            .sortedWith(compareBy<PersonalTask> { if (it.completedAt != null) 1 else 0 }.thenBy { it.sortOrder })
    }
    val upcomingGrouped = remember(uiState.personalTasks, today) {
        uiState.personalTasks
            .filter { it.completedAt == null && it.scheduledDate > today }
            .sortedWith(compareBy<PersonalTask> { it.scheduledDate }.thenBy { it.sortOrder })
            .groupBy { it.scheduledDate }
            .entries
            .sortedBy { it.key }
    }

    val todayCount = openPersonalToday.size + openProjectToday.size
    val tomorrowCount = tomorrowTasks.count { it.completedAt == null }
    val upcomingCount = upcomingGrouped.sumOf { it.value.size }

    fun submitQuickAdd() {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        viewModel.createPersonalTask(trimmed, newDate, "", newPriority)
        newTitle = ""
        newPriority = Priority.NO_PRIORITY
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header + Actions
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = scope.title,
                            style = MaterialTheme.typography.headlineLarge,
                            color = c.textPrimary,
                        )
                        Text(
                            text = when (scope) {
                                TodayScope.TODAY -> DateUtils.fullTodayLabel()
                                TodayScope.TOMORROW -> DateUtils.fullTomorrowLabel()
                                TodayScope.UPCOMING -> "Auto-surfaces in Today when each date arrives"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textMuted,
                        )
                    }
                    if (scope == TodayScope.TODAY) {
                        OutlinedButton(
                            onClick = { showProjectPicker = true },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, c.borderStrong),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.FolderCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = c.accent)
                            Spacer(Modifier.width(6.dp))
                            Text("Projects", style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                        }
                    }
                }

                // Segmented capsule tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ObCapsulePill(
                        label = "Today",
                        icon = Icons.Rounded.WbSunny,
                        badgeCount = todayCount,
                        selected = scope == TodayScope.TODAY,
                        onClick = {
                            scope = TodayScope.TODAY
                            newDate = today
                        },
                    )
                    ObCapsulePill(
                        label = "Tomorrow",
                        icon = Icons.Rounded.WbTwilight,
                        badgeCount = tomorrowCount,
                        selected = scope == TodayScope.TOMORROW,
                        onClick = {
                            scope = TodayScope.TOMORROW
                            newDate = tomorrow
                        },
                    )
                    ObCapsulePill(
                        label = "Upcoming",
                        icon = Icons.Rounded.CalendarMonth,
                        badgeCount = upcomingCount,
                        selected = scope == TodayScope.UPCOMING,
                        onClick = {
                            scope = TodayScope.UPCOMING
                            newDate = DateUtils.daysFromTodayIso(7)
                        },
                    )
                }

                if (scope == TodayScope.TODAY && carriedOverProjectTasks.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { viewModel.clearCarriedOverToday() }) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp), tint = c.warning)
                            Spacer(Modifier.width(4.dp))
                            Text("Clear carried over (${carriedOverProjectTasks.size})", color = c.warning)
                        }
                    }
                }
            }
        }

        // Inline Quick-Add Card
        item(key = "quick-add") {
            ObCard(cornerRadius = 18.dp) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        placeholder = {
                            Text(
                                "Add a task for ${DateUtils.friendlyLabel(newDate)}…",
                                color = c.textDim,
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.AddCircle, contentDescription = null, tint = c.accent)
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submitQuickAdd() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = c.accent,
                            unfocusedBorderColor = c.border,
                            focusedContainerColor = c.bgInput,
                            unfocusedContainerColor = c.bgInput,
                            focusedTextColor = c.textPrimary,
                            unfocusedTextColor = c.textPrimary,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val plusWeek = DateUtils.daysFromTodayIso(7)
                            QuickDateChip("Today", newDate == today) { newDate = today }
                            QuickDateChip("Tomorrow", newDate == tomorrow) { newDate = tomorrow }
                            QuickDateChip("+1 wk", newDate == plusWeek) { newDate = plusWeek }
                            val customSelected = newDate != today && newDate != tomorrow && newDate != plusWeek
                            if (customSelected) {
                                QuickDateChip(
                                    label = DateUtils.friendlyLabel(newDate),
                                    selected = true,
                                    onClick = { showQuickDatePicker = true },
                                )
                            }
                        }

                        Spacer(Modifier.width(6.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = c.bgInput,
                                border = BorderStroke(1.dp, c.border),
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickable { showQuickDatePicker = true },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.CalendarMonth,
                                        contentDescription = "Pick Date",
                                        tint = c.textDim,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            var priorityMenuExpanded by remember { mutableStateOf(false) }
                            Box {
                                Surface(
                                    shape = CircleShape,
                                    color = c.bgInput,
                                    border = BorderStroke(1.dp, c.border),
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .clickable { priorityMenuExpanded = true },
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.Flag,
                                            contentDescription = "Priority",
                                            tint = newPriority.tintColor(),
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = priorityMenuExpanded,
                                    onDismissRequest = { priorityMenuExpanded = false },
                                ) {
                                    Priority.entries.forEach { level ->
                                        DropdownMenuItem(
                                            text = { Text(level.displayTitle()) },
                                            leadingIcon = {
                                                Icon(Icons.Rounded.Flag, contentDescription = null, tint = level.tintColor())
                                            },
                                            onClick = {
                                                newPriority = level
                                                priorityMenuExpanded = false
                                            },
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = { submitQuickAdd() },
                                enabled = newTitle.trim().isNotEmpty(),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = c.accent,
                                    contentColor = c.accentFg,
                                    disabledContainerColor = c.accentSoft,
                                    disabledContentColor = c.textDim,
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Text("Add", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Content by Scope
        when (scope) {
            TodayScope.TODAY -> {
                if (openPersonalToday.isEmpty() && openProjectToday.isEmpty()) {
                    item(key = "empty-today") {
                        ObCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.WbSunny, contentDescription = null, tint = c.accent, modifier = Modifier.size(36.dp))
                                Text("Nothing Planned for Today", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                                Text(
                                    "Add a personal task above or pull open tasks from your projects.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.textMuted,
                                )
                                Spacer(Modifier.height(4.dp))
                                OutlinedButton(
                                    onClick = { showProjectPicker = true },
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, c.accent),
                                ) {
                                    Text("Add from Projects", color = c.accent)
                                }
                            }
                        }
                    }
                } else {
                    if (openPersonalToday.isNotEmpty()) {
                        item(key = "my-tasks-header") {
                            SectionHeader("My Tasks", count = openPersonalToday.size)
                        }
                        items(openPersonalToday, key = { "pt-${it.id}" }) { task ->
                            PersonalTaskCard(
                                task = task,
                                showCarriedOver = task.scheduledDate < today,
                                onToggleDone = { viewModel.togglePersonalTaskCompleted(task) },
                                onReschedule = { date -> viewModel.reschedulePersonalTask(task, date) },
                                onEdit = { editingPersonal = task },
                                onDelete = { viewModel.deletePersonalTask(task) },
                            )
                        }
                    }

                    if (openProjectToday.isNotEmpty()) {
                        item(key = "from-projects-header") {
                            SectionHeader("From Projects", count = openProjectToday.size)
                        }
                        items(openProjectToday, key = { "proj-${it.id}" }) { task ->
                            TodayProjectTaskCard(
                                task = task,
                                project = uiState.projectById(task.projectId),
                                isCarriedOver = (task.todayDate ?: today) < today,
                                onToggleDone = {
                                    viewModel.setTaskStatus(
                                        task,
                                        if (task.status == TaskStatus.DONE) TaskStatus.TODO else TaskStatus.DONE,
                                    )
                                },
                                onKeepToday = { viewModel.setTaskToday(task, today) },
                                onRemoveToday = { viewModel.setTaskToday(task, null) },
                                onOpen = { onOpenTask(task) },
                            )
                        }
                    }
                }

                val totalCompleted = completedPersonalToday.size + completedProjectToday.size
                if (totalCompleted > 0) {
                    item(key = "completed-header") {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { showCompleted = !showCompleted }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                if (showCompleted) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                                contentDescription = null,
                                tint = c.textMuted,
                                modifier = Modifier.size(18.dp),
                            )
                            Text("Completed today ($totalCompleted)", style = MaterialTheme.typography.titleSmall, color = c.textMuted)
                        }
                    }
                    if (showCompleted) {
                        items(completedPersonalToday, key = { "cpt-${it.id}" }) { task ->
                            PersonalTaskCard(
                                task = task,
                                showCarriedOver = false,
                                onToggleDone = { viewModel.togglePersonalTaskCompleted(task) },
                                onReschedule = { date -> viewModel.reschedulePersonalTask(task, date) },
                                onEdit = { editingPersonal = task },
                                onDelete = { viewModel.deletePersonalTask(task) },
                                modifier = Modifier.alpha(0.72f),
                            )
                        }
                        items(completedProjectToday, key = { "cproj-${it.id}" }) { task ->
                            TodayProjectTaskCard(
                                task = task,
                                project = uiState.projectById(task.projectId),
                                isCarriedOver = false,
                                onToggleDone = { viewModel.setTaskStatus(task, TaskStatus.TODO) },
                                onKeepToday = {},
                                onRemoveToday = { viewModel.setTaskToday(task, null) },
                                onOpen = { onOpenTask(task) },
                                modifier = Modifier.alpha(0.72f),
                            )
                        }
                    }
                }
            }

            TodayScope.TOMORROW -> {
                if (tomorrowTasks.isEmpty()) {
                    item(key = "empty-tomorrow") {
                        ObCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.WbTwilight, contentDescription = null, tint = c.accent, modifier = Modifier.size(36.dp))
                                Text("Nothing Scheduled for Tomorrow", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                                Text(
                                    "Add a task above — it will automatically appear in Today tomorrow morning.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.textMuted,
                                )
                            }
                        }
                    }
                } else {
                    items(tomorrowTasks, key = { "tm-${it.id}" }) { task ->
                        PersonalTaskCard(
                            task = task,
                            showCarriedOver = false,
                            onToggleDone = { viewModel.togglePersonalTaskCompleted(task) },
                            onReschedule = { date -> viewModel.reschedulePersonalTask(task, date) },
                            onEdit = { editingPersonal = task },
                            onDelete = { viewModel.deletePersonalTask(task) },
                        )
                    }
                }
            }

            TodayScope.UPCOMING -> {
                if (upcomingGrouped.isEmpty()) {
                    item(key = "empty-upcoming") {
                        ObCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = c.accent, modifier = Modifier.size(36.dp))
                                Text("No Upcoming Tasks", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                                Text(
                                    "Schedule a personal task for tomorrow, next week, or any future date above.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.textMuted,
                                )
                            }
                        }
                    }
                } else {
                    upcomingGrouped.forEach { (date, tasks) ->
                        item(key = "up-hdr-$date") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, start = 4.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(DateUtils.friendlyLabel(date), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                Text(date, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = c.textDim)
                                Spacer(Modifier.weight(1f))
                                Text("${tasks.size}", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                            }
                        }
                        items(tasks, key = { "up-${it.id}" }) { task ->
                            PersonalTaskCard(
                                task = task,
                                showCarriedOver = false,
                                onToggleDone = { viewModel.togglePersonalTaskCompleted(task) },
                                onReschedule = { d -> viewModel.reschedulePersonalTask(task, d) },
                                onEdit = { editingPersonal = task },
                                onDelete = { viewModel.deletePersonalTask(task) },
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }

    // Quick-Add DatePickerDialog
    if (showQuickDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = DateUtils.isoToUtcMillis(newDate))
        DatePickerDialog(
            onDismissRequest = { showQuickDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { newDate = DateUtils.utcMillisToIso(it) }
                    showQuickDatePicker = false
                }) { Text("Select") }
            },
            dismissButton = {
                TextButton(onClick = { showQuickDatePicker = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    // Edit Personal Task Modal
    editingPersonal?.let { task ->
        PersonalTaskEditModal(
            task = task,
            onDismiss = { editingPersonal = null },
            onSave = { updated ->
                viewModel.updatePersonalTask(updated)
                editingPersonal = null
            },
            onDelete = {
                viewModel.deletePersonalTask(task)
                editingPersonal = null
            },
        )
    }

    // Add from Projects Bottom Sheet
    if (showProjectPicker) {
        AddFromProjectsSheet(
            uiState = uiState,
            onPick = { task -> viewModel.setTaskToday(task, today) },
            onDismiss = { showProjectPicker = false },
        )
    }
}

@Composable
private fun QuickDateChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = ObTheme.colors
    Surface(
        shape = CircleShape,
        color = if (selected) c.accentSoft else c.bgInput,
        border = BorderStroke(1.dp, if (selected) c.accent else c.border),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) c.accent else c.textMuted,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun PersonalTaskCard(
    task: PersonalTask,
    showCarriedOver: Boolean,
    onToggleDone: () -> Unit,
    onReschedule: (String) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = ObTheme.colors
    val isDone = task.completedAt != null
    var menuOpen by remember { mutableStateOf(false) }

    ObCard(modifier = modifier.fillMaxWidth(), onClick = onEdit) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconButton(onClick = onToggleDone, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = if (isDone) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (isDone) "Mark incomplete" else "Complete task",
                    tint = if (isDone) c.success else c.textMuted,
                    modifier = Modifier.size(24.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = if (isDone) c.textMuted else c.textPrimary,
                        textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (showCarriedOver && !isDone) {
                        val badgeLabel = if (task.scheduledDate == DateUtils.daysFromTodayIso(-1)) {
                            "From yesterday"
                        } else {
                            "From ${DateUtils.friendlyLabel(task.scheduledDate)}"
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(c.warningSoft)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(badgeLabel, style = MaterialTheme.typography.labelSmall, color = c.warning)
                        }
                    }
                }

                if (task.priority != Priority.NO_PRIORITY || task.notes.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PriorityChip(task.priority)
                        if (task.notes.isNotBlank()) {
                            Text(
                                text = task.notes.lineSequence().firstOrNull().orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "More actions", tint = c.textMuted)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Move to Today") },
                        leadingIcon = { Icon(Icons.Rounded.WbSunny, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onReschedule(DateUtils.todayIso())
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Tomorrow") },
                        leadingIcon = { Icon(Icons.Rounded.WbTwilight, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onReschedule(DateUtils.daysFromTodayIso(1))
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Next Week") },
                        leadingIcon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onReschedule(DateUtils.daysFromTodayIso(7))
                        },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Edit / Pick Date…") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = c.danger) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = c.danger) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TodayProjectTaskCard(
    task: TaskItem,
    project: Project?,
    isCarriedOver: Boolean,
    onToggleDone: () -> Unit,
    onKeepToday: () -> Unit,
    onRemoveToday: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = ObTheme.colors
    val isDone = task.status == TaskStatus.DONE

    ObCard(modifier = modifier.fillMaxWidth(), onClick = onOpen) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconButton(onClick = onToggleDone, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = if (isDone) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (isDone) "Move to To Do" else "Mark Done",
                    tint = if (isDone) c.success else c.textMuted,
                    modifier = Modifier.size(24.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = if (isDone) c.textMuted else c.textPrimary,
                        textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isCarriedOver && !isDone) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(c.warningSoft)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text("From yesterday", style = MaterialTheme.typography.labelSmall, color = c.warning)
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (project != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            ProjectIconBadge(project.icon, size = 18.dp)
                            Text(project.name, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                            Text(
                                "${project.key}-${task.number}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = c.textDim,
                            )
                        }
                    }
                    PriorityChip(task.priority)
                    task.dueDate?.let { due ->
                        Text(
                            text = DateUtils.friendlyLabel(due),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (DateUtils.isOverdue(due) && !isDone) c.danger else c.textMuted,
                        )
                    }
                }
            }

            if (isCarriedOver && !isDone) {
                TextButton(
                    onClick = onKeepToday,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("Today", color = c.accent, style = MaterialTheme.typography.labelMedium)
                }
            }
            IconButton(onClick = onRemoveToday, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Remove from Today", tint = c.textDim, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PersonalTaskEditModal(
    task: PersonalTask,
    onDismiss: () -> Unit,
    onSave: (PersonalTask) -> Unit,
    onDelete: () -> Unit,
) {
    val c = ObTheme.colors
    var title by remember(task.id) { mutableStateOf(task.title) }
    var notes by remember(task.id) { mutableStateOf(task.notes) }
    var scheduledDate by remember(task.id) { mutableStateOf(task.scheduledDate) }
    var priority by remember(task.id) { mutableStateOf(task.priority) }
    var showDatePicker by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.bgElevated,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Edit Personal Task", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp), tint = c.accent)
                    Spacer(Modifier.width(6.dp))
                    Text("${DateUtils.friendlyLabel(scheduledDate)} ($scheduledDate)", color = c.textPrimary)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Priority.entries.forEach { level ->
                    ObCapsulePill(
                        label = level.displayTitle(),
                        selected = priority == level,
                        onClick = { priority = level },
                    )
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, tint = c.danger, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Delete", color = c.danger)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(
                        onClick = {
                            onSave(
                                task.copy(
                                    title = title.trim(),
                                    notes = notes,
                                    scheduledDate = scheduledDate,
                                    priority = priority,
                                )
                            )
                        },
                        enabled = title.trim().isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentFg),
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(initialSelectedDateMillis = DateUtils.isoToUtcMillis(scheduledDate))
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { scheduledDate = DateUtils.utcMillisToIso(it) }
                    showDatePicker = false
                }) { Text("Select") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            },
        ) { DatePicker(state = state) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddFromProjectsSheet(
    uiState: OpenBoardUiState,
    onPick: (TaskItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = ObTheme.colors
    var query by remember { mutableStateOf("") }
    val candidates = remember(uiState.allTasks, query) {
        val q = query.trim().lowercase()
        uiState.allTasks.filter { t ->
            t.status != TaskStatus.DONE && t.todayDate == null && (q.isEmpty() || run {
                val p = uiState.projectById(t.projectId)
                val code = "${p?.key.orEmpty()}-${t.number}".lowercase()
                t.title.lowercase().contains(q) || (p?.name?.lowercase()?.contains(q) == true) || code.contains(q)
            })
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.bgElevated,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Add from Projects", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Filter by title, project, or key…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (candidates.isEmpty()) {
                Text(
                    "No open project tasks available to add.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textMuted,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(candidates, key = { it.id }) { task ->
                        val project = uiState.projectById(task.projectId)
                        ObCard(onClick = { onPick(task) }) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(task.title, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (project != null) {
                                        Text("${project.name} · ${project.key}-${task.number}", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                                    }
                                }
                                Icon(Icons.Rounded.Add, contentDescription = "Add to Today", tint = c.accent)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
