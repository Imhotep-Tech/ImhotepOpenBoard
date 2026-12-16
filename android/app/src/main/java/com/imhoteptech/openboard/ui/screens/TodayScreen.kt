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
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Repeat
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
import androidx.compose.material3.Switch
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
import com.imhoteptech.openboard.ui.components.labelColorFromToken
import com.imhoteptech.openboard.ui.components.tintColor
import com.imhoteptech.openboard.ui.theme.ObTheme
import uniffi.openboard_core.PersonalTask
import uniffi.openboard_core.Priority
import uniffi.openboard_core.Project
import uniffi.openboard_core.Routine
import uniffi.openboard_core.RoutineFrequency
import uniffi.openboard_core.TaskItem
import uniffi.openboard_core.TaskStatus
import uniffi.openboard_core.TodayCategory

private enum class TodayScope(val title: String) {
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    UPCOMING("Upcoming"),
    ROUTINES("Routines"),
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
    var showCategoriesSheet by remember { mutableStateOf(false) }
    var editingRoutine by remember { mutableStateOf<Routine?>(null) }
    var showNewRoutineSheet by remember { mutableStateOf(false) }
    var selectedCategoryFilter by remember { mutableStateOf<String?>(null) }
    var editingPersonal by remember { mutableStateOf<PersonalTask?>(null) }

    // Inline Quick-Add state
    var newTitle by remember { mutableStateOf("") }
    var newDate by remember { mutableStateOf(today) }
    var newPriority by remember { mutableStateOf(Priority.NO_PRIORITY) }
    var newCategoryId by remember { mutableStateOf<String?>(null) }
    var showQuickDatePicker by remember { mutableStateOf(false) }

    val categoryMap = remember(uiState.todayCategories) {
        uiState.todayCategories.associateBy { it.id }
    }

    // Derived lists matching macOS TodayView.swift
    val openPersonalToday = remember(uiState.personalTasks, today, selectedCategoryFilter) {
        uiState.personalTasks
            .filter {
                it.completedAt == null &&
                    it.scheduledDate <= today &&
                    (selectedCategoryFilter == null || it.categoryId == selectedCategoryFilter)
            }
            .sortedWith(compareBy<PersonalTask> { it.scheduledDate }.thenBy { it.sortOrder })
    }
    val completedPersonalToday = remember(uiState.personalTasks, today, selectedCategoryFilter) {
        uiState.personalTasks
            .filter {
                it.completedAt != null &&
                    it.scheduledDate == today &&
                    (selectedCategoryFilter == null || it.categoryId == selectedCategoryFilter)
            }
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
    val tomorrowTasks = remember(uiState.personalTasks, tomorrow, selectedCategoryFilter) {
        uiState.personalTasks
            .filter {
                it.scheduledDate == tomorrow &&
                    (selectedCategoryFilter == null || it.categoryId == selectedCategoryFilter)
            }
            .sortedWith(compareBy<PersonalTask> { if (it.completedAt != null) 1 else 0 }.thenBy { it.sortOrder })
    }
    val upcomingGrouped = remember(uiState.personalTasks, today, selectedCategoryFilter) {
        uiState.personalTasks
            .filter {
                it.completedAt == null &&
                    it.scheduledDate > today &&
                    (selectedCategoryFilter == null || it.categoryId == selectedCategoryFilter)
            }
            .sortedWith(compareBy<PersonalTask> { it.scheduledDate }.thenBy { it.sortOrder })
            .groupBy { it.scheduledDate }
            .entries
            .sortedBy { it.key }
    }

    val todayCount = openPersonalToday.size + openProjectToday.size
    val tomorrowCount = tomorrowTasks.count { it.completedAt == null }
    val upcomingCount = upcomingGrouped.sumOf { it.value.size }
    val activeRoutinesCount = uiState.routines.count { it.enabled }

    fun submitQuickAdd() {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        viewModel.createPersonalTask(trimmed, newDate, "", newPriority, newCategoryId)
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
                                TodayScope.ROUTINES -> "Automatically creates Today tasks on scheduled days"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textMuted,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showCategoriesSheet = true },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, c.borderStrong),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Label, contentDescription = null, modifier = Modifier.size(16.dp), tint = c.accent)
                            Spacer(Modifier.width(4.dp))
                            Text("Categories", style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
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
                        } else if (scope == TodayScope.ROUTINES) {
                            Button(
                                onClick = { showNewRoutineSheet = true },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentFg),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("New Routine", style = MaterialTheme.typography.labelMedium)
                            }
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
                    ObCapsulePill(
                        label = "Routines",
                        icon = Icons.Rounded.Repeat,
                        badgeCount = activeRoutinesCount,
                        selected = scope == TodayScope.ROUTINES,
                        onClick = { scope = TodayScope.ROUTINES },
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
        if (scope != TodayScope.ROUTINES) {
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
                            if (uiState.todayCategories.isNotEmpty()) {
                                var catMenuExpanded by remember { mutableStateOf(false) }
                                val selectedCat = newCategoryId?.let { categoryMap[it] }
                                Box {
                                    Surface(
                                        shape = CircleShape,
                                        color = c.bgInput,
                                        border = BorderStroke(1.dp, c.border),
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .clickable { catMenuExpanded = true },
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Rounded.Label,
                                                contentDescription = "Category",
                                                tint = selectedCat?.let { labelColorFromToken(it.color) } ?: c.textDim,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = catMenuExpanded,
                                        onDismissRequest = { catMenuExpanded = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("No Category") },
                                            onClick = {
                                                newCategoryId = null
                                                catMenuExpanded = false
                                            },
                                        )
                                        uiState.todayCategories.forEach { cat ->
                                            DropdownMenuItem(
                                                text = { Text(cat.name) },
                                                leadingIcon = {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(10.dp)
                                                            .clip(CircleShape)
                                                            .background(labelColorFromToken(cat.color)),
                                                    )
                                                },
                                                onClick = {
                                                    newCategoryId = cat.id
                                                    catMenuExpanded = false
                                                },
                                            )
                                        }
                                    }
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
        }

        if (scope != TodayScope.ROUTINES && uiState.todayCategories.isNotEmpty()) {
            item(key = "category-filter") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuickDateChip("All", selectedCategoryFilter == null) { selectedCategoryFilter = null }
                    uiState.todayCategories.forEach { cat ->
                        val active = selectedCategoryFilter == cat.id
                        Surface(
                            shape = CircleShape,
                            color = if (active) c.accentSoft else c.bgInput,
                            border = BorderStroke(1.dp, if (active) c.accent else c.border),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { selectedCategoryFilter = if (active) null else cat.id },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(labelColorFromToken(cat.color)),
                                )
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) c.accent else c.textMuted,
                                )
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
                                category = task.categoryId?.let { categoryMap[it] },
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
                                category = task.categoryId?.let { categoryMap[it] },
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
                            category = task.categoryId?.let { categoryMap[it] },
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
                                category = task.categoryId?.let { categoryMap[it] },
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
            TodayScope.ROUTINES -> {
                if (uiState.routines.isEmpty()) {
                    item(key = "empty-routines") {
                        ObCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.Repeat, contentDescription = null, tint = c.accent, modifier = Modifier.size(36.dp))
                                Text("No Routines Yet", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                                Text(
                                    "Create weekly, monthly, or yearly routines to automatically add Today tasks on scheduled days.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.textMuted,
                                )
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = { showNewRoutineSheet = true },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentFg),
                                ) {
                                    Text("New Routine")
                                }
                            }
                        }
                    }
                } else {
                    items(uiState.routines, key = { "rt-${it.id}" }) { routine ->
                        RoutineCard(
                            routine = routine,
                            category = routine.categoryId?.let { categoryMap[it] },
                            onToggleEnabled = { viewModel.setRoutineEnabled(routine, !routine.enabled) },
                            onEdit = { editingRoutine = routine },
                            onDelete = { viewModel.deleteRoutine(routine) },
                        )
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
            categories = uiState.todayCategories,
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

    // Today Categories Bottom Sheet
    if (showCategoriesSheet) {
        TodayCategoriesSheet(
            categories = uiState.todayCategories,
            onAdd = { name, color -> viewModel.createTodayCategory(name, color) },
            onUpdate = { cat -> viewModel.updateTodayCategory(cat) },
            onDelete = { cat -> viewModel.deleteTodayCategory(cat) },
            onDismiss = { showCategoriesSheet = false },
        )
    }

    // Routine Editor Bottom Sheet
    if (showNewRoutineSheet || editingRoutine != null) {
        RoutineEditorSheet(
            routine = editingRoutine,
            categories = uiState.todayCategories,
            onSave = { title, notes, priority, categoryId, frequency, daysOfWeek, dayOfMonth, yearlyDates, enabled ->
                val existing = editingRoutine
                if (existing == null) {
                    viewModel.createRoutine(
                        title = title,
                        notes = notes,
                        priority = priority,
                        categoryId = categoryId,
                        frequency = frequency,
                        daysOfWeek = daysOfWeek,
                        dayOfMonth = dayOfMonth,
                        yearlyDates = yearlyDates,
                        enabled = enabled,
                    )
                } else {
                    viewModel.updateRoutine(
                        existing.copy(
                            title = title,
                            notes = notes,
                            priority = priority,
                            categoryId = categoryId,
                            frequency = frequency,
                            daysOfWeek = daysOfWeek,
                            dayOfMonth = dayOfMonth,
                            yearlyDates = yearlyDates,
                            enabled = enabled,
                        )
                    )
                }
                showNewRoutineSheet = false
                editingRoutine = null
            },
            onDismiss = {
                showNewRoutineSheet = false
                editingRoutine = null
            },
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
    category: TodayCategory? = null,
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

                if (task.priority != Priority.NO_PRIORITY || task.notes.isNotBlank() || category != null || task.routineId != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (category != null) {
                            val tint = labelColorFromToken(category.color)
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(tint.copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(tint),
                                )
                                Text(category.name, style = MaterialTheme.typography.labelSmall, color = tint)
                            }
                        }
                        if (task.routineId != null) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(c.bgInput)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(Icons.Rounded.Repeat, contentDescription = null, modifier = Modifier.size(11.dp), tint = c.textMuted)
                                Text("Routine", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                            }
                        }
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
    categories: List<TodayCategory>,
    onDismiss: () -> Unit,
    onSave: (PersonalTask) -> Unit,
    onDelete: () -> Unit,
) {
    val c = ObTheme.colors
    var title by remember(task.id) { mutableStateOf(task.title) }
    var notes by remember(task.id) { mutableStateOf(task.notes) }
    var scheduledDate by remember(task.id) { mutableStateOf(task.scheduledDate) }
    var priority by remember(task.id) { mutableStateOf(task.priority) }
    var categoryId by remember(task.id) { mutableStateOf(task.categoryId) }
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

            if (categories.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    QuickDateChip("No Category", categoryId == null) { categoryId = null }
                    categories.forEach { cat ->
                        QuickDateChip(cat.name, categoryId == cat.id) { categoryId = cat.id }
                    }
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
                                    categoryId = categoryId,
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

@Composable
private fun RoutineCard(
    routine: Routine,
    category: TodayCategory?,
    onToggleEnabled: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = ObTheme.colors
    val weekdayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val scheduleText = when (routine.frequency) {
        RoutineFrequency.WEEKLY -> {
            val days = routine.daysOfWeek.sorted().mapNotNull { weekdayNames.getOrNull(it - 1) }
            if (days.isEmpty()) "Weekly" else "Weekly · ${days.joinToString(", ")}"
        }
        RoutineFrequency.MONTHLY -> "Monthly · Day ${routine.dayOfMonth ?: 1}"
        RoutineFrequency.YEARLY -> {
            if (routine.yearlyDates.isEmpty()) "Yearly" else "Yearly · ${routine.yearlyDates.joinToString(", ")}"
        }
    }

    ObCard(modifier = Modifier.fillMaxWidth(), onClick = onEdit) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Switch(checked = routine.enabled, onCheckedChange = { onToggleEnabled() })
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = routine.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (routine.enabled) c.textPrimary else c.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(scheduleText, style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    if (category != null) {
                        val tint = labelColorFromToken(category.color)
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(tint.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(tint),
                            )
                            Text(category.name, style = MaterialTheme.typography.labelSmall, color = tint)
                        }
                    }
                }
                routine.lastGeneratedDate?.let { last ->
                    Text(
                        text = "Last added ${DateUtils.friendlyLabel(last)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textDim,
                    )
                }
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Edit, contentDescription = "Edit routine", tint = c.textMuted, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Delete, contentDescription = "Delete routine", tint = c.danger, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TodayCategoriesSheet(
    categories: List<TodayCategory>,
    onAdd: (String, String) -> Unit,
    onUpdate: (TodayCategory) -> Unit,
    onDelete: (TodayCategory) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = ObTheme.colors
    val colorTokens = listOf("indigo", "blue", "teal", "green", "yellow", "orange", "red", "pink", "purple", "gray")
    var newName by remember { mutableStateOf("") }
    var newColor by remember { mutableStateOf("blue") }
    var colorMenuOpen by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.bgElevated,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Today Categories", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("New category…") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Box {
                    Surface(
                        shape = CircleShape,
                        color = c.bgInput,
                        border = BorderStroke(1.dp, c.border),
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { colorMenuOpen = true },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(labelColorFromToken(newColor)),
                            )
                        }
                    }
                    DropdownMenu(expanded = colorMenuOpen, onDismissRequest = { colorMenuOpen = false }) {
                        colorTokens.forEach { tok ->
                            DropdownMenuItem(
                                text = { Text(tok.replaceFirstChar { it.uppercase() }) },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(labelColorFromToken(tok)),
                                    )
                                },
                                onClick = {
                                    newColor = tok
                                    colorMenuOpen = false
                                },
                            )
                        }
                    }
                }
                Button(
                    onClick = {
                        val t = newName.trim()
                        if (t.isNotEmpty()) {
                            onAdd(t, newColor)
                            newName = ""
                        }
                    },
                    enabled = newName.trim().isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentFg),
                ) {
                    Text("Add")
                }
            }

            if (categories.isEmpty()) {
                Text(
                    "No categories yet. Add categories like Work, Health, or Finance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textMuted,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(categories, key = { it.id }) { cat ->
                        var editing by remember(cat.id) { mutableStateOf(false) }
                        var editName by remember(cat.id, cat.name) { mutableStateOf(cat.name) }
                        ObCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(labelColorFromToken(cat.color)),
                                )
                                if (editing) {
                                    OutlinedTextField(
                                        value = editName,
                                        onValueChange = { editName = it },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = {
                                        val trimmed = editName.trim()
                                        if (trimmed.isNotEmpty()) {
                                            onUpdate(cat.copy(name = trimmed))
                                        }
                                        editing = false
                                    }) { Text("Save") }
                                } else {
                                    Text(cat.name, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, modifier = Modifier.weight(1f))
                                    IconButton(onClick = { editing = true }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Rename", tint = c.textMuted, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { onDelete(cat) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = c.danger, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoutineEditorSheet(
    routine: Routine?,
    categories: List<TodayCategory>,
    onSave: (
        title: String,
        notes: String,
        priority: Priority,
        categoryId: String?,
        frequency: RoutineFrequency,
        daysOfWeek: List<Int>,
        dayOfMonth: Int?,
        yearlyDates: List<String>,
        enabled: Boolean,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = ObTheme.colors
    var title by remember(routine?.id) { mutableStateOf(routine?.title ?: "") }
    var notes by remember(routine?.id) { mutableStateOf(routine?.notes ?: "") }
    var priority by remember(routine?.id) { mutableStateOf(routine?.priority ?: Priority.NO_PRIORITY) }
    var categoryId by remember(routine?.id) { mutableStateOf(routine?.categoryId) }
    var frequency by remember(routine?.id) { mutableStateOf(routine?.frequency ?: RoutineFrequency.WEEKLY) }
    var daysOfWeek by remember(routine?.id) { mutableStateOf(routine?.daysOfWeek?.toSet() ?: setOf(1)) }
    var dayOfMonth by remember(routine?.id) { mutableStateOf((routine?.dayOfMonth ?: 1).toString()) }
    var yearlyDates by remember(routine?.id) { mutableStateOf(routine?.yearlyDates ?: emptyList()) }
    var newYearlyInput by remember { mutableStateOf("") }
    var enabled by remember(routine?.id) { mutableStateOf(routine?.enabled ?: true) }

    val weekdayNames = listOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun")
    val parsedDom = dayOfMonth.toIntOrNull()?.coerceIn(1, 31)
    val isValid = title.trim().isNotEmpty() && when (frequency) {
        RoutineFrequency.WEEKLY -> daysOfWeek.isNotEmpty()
        RoutineFrequency.MONTHLY -> parsedDom != null
        RoutineFrequency.YEARLY -> yearlyDates.isNotEmpty()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.bgElevated,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (routine == null) "New Routine" else "Edit Routine", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                QuickDateChip("Weekly", frequency == RoutineFrequency.WEEKLY) { frequency = RoutineFrequency.WEEKLY }
                QuickDateChip("Monthly", frequency == RoutineFrequency.MONTHLY) { frequency = RoutineFrequency.MONTHLY }
                QuickDateChip("Yearly", frequency == RoutineFrequency.YEARLY) { frequency = RoutineFrequency.YEARLY }
            }

            when (frequency) {
                RoutineFrequency.WEEKLY -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        weekdayNames.forEach { (d, label) ->
                            val selected = daysOfWeek.contains(d)
                            QuickDateChip(label, selected) {
                                daysOfWeek = if (selected) daysOfWeek - d else daysOfWeek + d
                            }
                        }
                    }
                }
                RoutineFrequency.MONTHLY -> {
                    OutlinedTextField(
                        value = dayOfMonth,
                        onValueChange = { dayOfMonth = it.filter { ch -> ch.isDigit() }.take(2) },
                        label = { Text("Day of month (1-31)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                RoutineFrequency.YEARLY -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = newYearlyInput,
                            onValueChange = { newYearlyInput = it },
                            label = { Text("Add MM-DD (e.g. 12-25)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                val v = newYearlyInput.trim()
                                if (Regex("^\\d{2}-\\d{2}$").matches(v) && !yearlyDates.contains(v)) {
                                    yearlyDates = (yearlyDates + v).sorted()
                                    newYearlyInput = ""
                                }
                            },
                        ) { Text("Add") }
                    }
                    if (yearlyDates.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            yearlyDates.forEach { d ->
                                QuickDateChip("$d ✕", true) {
                                    yearlyDates = yearlyDates.filterNot { it == d }
                                }
                            }
                        }
                    }
                }
            }

            if (categories.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    QuickDateChip("No Category", categoryId == null) { categoryId = null }
                    categories.forEach { cat ->
                        QuickDateChip(cat.name, categoryId == cat.id) { categoryId = cat.id }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Enabled", style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                Switch(checked = enabled, onCheckedChange = { enabled = it })
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes (optional)") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        onSave(
                            title.trim(),
                            notes,
                            priority,
                            categoryId,
                            frequency,
                            daysOfWeek.sorted(),
                            if (frequency == RoutineFrequency.MONTHLY) parsedDom else null,
                            yearlyDates,
                            enabled,
                        )
                    },
                    enabled = isValid,
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentFg),
                ) {
                    Text(if (routine == null) "Create" else "Save")
                }
            }
        }
    }
}
