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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.ViewKanban
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
import com.imhoteptech.openboard.ui.components.displayTitle
import com.imhoteptech.openboard.ui.components.labelColorFromToken
import com.imhoteptech.openboard.ui.theme.ObTheme
import uniffi.openboard_core.Lane
import uniffi.openboard_core.Priority
import uniffi.openboard_core.Project
import uniffi.openboard_core.TaskItem
import uniffi.openboard_core.TaskKind
import uniffi.openboard_core.TaskStatus

@Composable
fun ProjectsListScreen(
    uiState: OpenBoardUiState,
    viewModel: OpenBoardViewModel,
    onSelectProject: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = ObTheme.colors
    var showNewProject by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "hdr") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Projects", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                    Text("${uiState.projects.size} active project${if (uiState.projects.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                }
                Button(
                    onClick = { showNewProject = true },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentFg),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Project", fontWeight = FontWeight.Bold)
                }
            }
        }

        if (uiState.projects.isEmpty()) {
            item(key = "empty") {
                ObCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = c.accent, modifier = Modifier.size(36.dp))
                        Text("No Projects Yet", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text("Create your first project or sync with GitHub in Settings.", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                    }
                }
            }
        } else {
            items(uiState.projects, key = { it.id }) { project ->
                val tasks = uiState.tasksFor(project.id)
                val doneCount = tasks.count { it.status == TaskStatus.DONE }
                val progress = if (tasks.isEmpty()) 0f else doneCount.toFloat() / tasks.size.toFloat()

                ObCard(onClick = { onSelectProject(project.id) }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ProjectIconBadge(project.icon, size = 38.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(project.name, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                                Text(
                                    "${project.key} · ${tasks.size - doneCount} open · $doneCount done",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.textMuted,
                                )
                            }
                            Text(
                                "${(progress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.accent,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = c.accent,
                            trackColor = c.bgInput,
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }

    if (showNewProject) {
        NewProjectDialog(
            onDismiss = { showNewProject = false },
            onCreate = { name, key, icon ->
                viewModel.createProject(name, key, icon)
                showNewProject = false
            },
        )
    }
}

@Composable
fun ProjectDetailScreen(
    project: Project,
    uiState: OpenBoardUiState,
    viewModel: OpenBoardViewModel,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onOpenTask: (TaskItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = ObTheme.colors
    val lanes = uiState.lanesFor(project.id)
    val allProjectTasks = uiState.tasksFor(project.id)
    val labels = uiState.labelsFor(project.id)
    val modules = uiState.modulesFor(project.id)

    var isBoardView by remember(project.id) { mutableStateOf(true) }
    var selectedLabelId by remember(project.id) { mutableStateOf<String?>(null) }
    var selectedModuleId by remember(project.id) { mutableStateOf<String?>(null) }
    var showAddTaskDialog by remember(project.id) { mutableStateOf(false) }
    var addTaskDefaultLaneId by remember(project.id) { mutableStateOf<String?>(null) }

    val filteredTasks = remember(allProjectTasks, selectedLabelId, selectedModuleId) {
        allProjectTasks.filter { t ->
            (selectedLabelId == null || t.labelIds.contains(selectedLabelId)) &&
                (selectedModuleId == null || t.moduleId == selectedModuleId)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Project Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showBackButton) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = c.textPrimary)
                }
            }
            ProjectIconBadge(project.icon, size = 32.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(project.name, style = MaterialTheme.typography.titleLarge, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${project.key} · ${filteredTasks.size} tasks", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
            }
            Button(
                onClick = {
                    addTaskDefaultLaneId = lanes.firstOrNull { it.status == TaskStatus.TODO }?.id ?: lanes.firstOrNull()?.id
                    showAddTaskDialog = true
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentFg),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Task", fontWeight = FontWeight.Bold)
            }
        }

        // View toggle + Labels & Modules filter strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ObCapsulePill("Board", icon = Icons.Rounded.ViewKanban, selected = isBoardView, onClick = { isBoardView = true })
            ObCapsulePill("List", icon = Icons.AutoMirrored.Rounded.List, selected = !isBoardView, onClick = { isBoardView = false })

            if (labels.isNotEmpty() || modules.isNotEmpty()) {
                Spacer(Modifier.width(4.dp))
            }
            labels.forEach { lbl ->
                ObCapsulePill(
                    label = "#${lbl.name}",
                    selected = selectedLabelId == lbl.id,
                    onClick = { selectedLabelId = if (selectedLabelId == lbl.id) null else lbl.id },
                )
            }
            modules.forEach { mod ->
                ObCapsulePill(
                    label = mod.name,
                    selected = selectedModuleId == mod.id,
                    onClick = { selectedModuleId = if (selectedModuleId == mod.id) null else mod.id },
                )
            }
        }

        if (isBoardView) {
            // Horizontal swipeable Kanban lanes
            LazyRow(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(lanes, key = { it.id }) { lane ->
                    val laneTasks = filteredTasks.filter { it.laneId == lane.id }
                    KanbanLaneColumn(
                        lane = lane,
                        allLanes = lanes,
                        project = project,
                        tasks = laneTasks,
                        labelsById = labels.associateBy { it.id },
                        onAddTask = {
                            addTaskDefaultLaneId = lane.id
                            showAddTaskDialog = true
                        },
                        onMoveTask = { task, targetLaneId -> viewModel.moveTaskToLane(task, targetLaneId) },
                        onToggleToday = { task ->
                            viewModel.setTaskToday(task, if (task.todayDate != null) null else DateUtils.todayIso())
                        },
                        onOpenTask = onOpenTask,
                    )
                }
            }
        } else {
            // List view grouped by lane
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                lanes.forEach { lane ->
                    val laneTasks = filteredTasks.filter { it.laneId == lane.id }
                    if (laneTasks.isNotEmpty()) {
                        item(key = "list-hdr-${lane.id}") {
                            Text(
                                "${lane.name.uppercase()} (${laneTasks.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = c.textMuted,
                                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                            )
                        }
                        items(laneTasks, key = { "list-${it.id}" }) { task ->
                            ProjectTaskListRow(
                                task = task,
                                project = project,
                                onToggleDone = {
                                    viewModel.setTaskStatus(
                                        task,
                                        if (task.status == TaskStatus.DONE) TaskStatus.TODO else TaskStatus.DONE,
                                    )
                                },
                                onToggleToday = {
                                    viewModel.setTaskToday(task, if (task.todayDate != null) null else DateUtils.todayIso())
                                },
                                onOpen = { onOpenTask(task) },
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }
    }

    if (showAddTaskDialog && lanes.isNotEmpty()) {
        NewTaskDialog(
            lanes = lanes,
            initialLaneId = addTaskDefaultLaneId ?: lanes.first().id,
            onDismiss = { showAddTaskDialog = false },
            onCreate = { title, laneId, priority, kind, addToday ->
                viewModel.createTask(
                    projectId = project.id,
                    laneId = laneId,
                    title = title,
                    priority = priority,
                    kind = kind,
                    addToToday = addToday,
                )
                showAddTaskDialog = false
            },
        )
    }
}

@Composable
private fun KanbanLaneColumn(
    lane: Lane,
    allLanes: List<Lane>,
    project: Project,
    tasks: List<TaskItem>,
    labelsById: Map<String, uniffi.openboard_core.TaskLabel>,
    onAddTask: () -> Unit,
    onMoveTask: (TaskItem, String) -> Unit,
    onToggleToday: (TaskItem) -> Unit,
    onOpenTask: (TaskItem) -> Unit,
) {
    val c = ObTheme.colors
    Surface(
        modifier = Modifier
            .width(290.dp)
            .fillMaxHeight()
            .padding(bottom = 12.dp),
        shape = RoundedCornerShape(18.dp),
        color = c.bgElevated,
        border = BorderStroke(1.dp, c.border),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(lane.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(c.bgInput)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("${tasks.size}", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                    }
                }
                IconButton(onClick = onAddTask, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add task to ${lane.name}", tint = c.accent, modifier = Modifier.size(18.dp))
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(tasks, key = { it.id }) { task ->
                    var moveMenuOpen by remember { mutableStateOf(false) }
                    ObCard(cornerRadius = 14.dp, onClick = { onOpenTask(task) }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${project.key}-${task.number}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = c.textDim,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { onToggleToday(task) }, modifier = Modifier.size(28.dp)) {
                                        Icon(
                                            Icons.Rounded.WbSunny,
                                            contentDescription = "Toggle Today",
                                            tint = if (task.todayDate != null) c.accent else c.textDim,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Box {
                                        IconButton(onClick = { moveMenuOpen = true }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Rounded.DriveFileMove, contentDescription = "Move lane", tint = c.textDim, modifier = Modifier.size(16.dp))
                                        }
                                        DropdownMenu(expanded = moveMenuOpen, onDismissRequest = { moveMenuOpen = false }) {
                                            allLanes.filter { it.id != lane.id }.forEach { target ->
                                                DropdownMenuItem(
                                                    text = { Text("Move to ${target.name}") },
                                                    onClick = {
                                                        moveMenuOpen = false
                                                        onMoveTask(task, target.id)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Text(
                                task.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = if (task.status == TaskStatus.DONE) c.textMuted else c.textPrimary,
                                textDecoration = if (task.status == TaskStatus.DONE) TextDecoration.LineThrough else TextDecoration.None,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )

                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PriorityChip(task.priority)
                                task.dueDate?.let { due ->
                                    Text(
                                        DateUtils.friendlyLabel(due),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (DateUtils.isOverdue(due) && task.status != TaskStatus.DONE) c.danger else c.textMuted,
                                    )
                                }
                                task.labelIds.mapNotNull { labelsById[it] }.take(2).forEach { lbl ->
                                    val tint = labelColorFromToken(lbl.color)
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(tint.copy(alpha = 0.16f))
                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                    ) {
                                        Text(lbl.name, style = MaterialTheme.typography.labelSmall, color = tint)
                                    }
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun ProjectTaskListRow(
    task: TaskItem,
    project: Project,
    onToggleDone: () -> Unit,
    onToggleToday: () -> Unit,
    onOpen: () -> Unit,
) {
    val c = ObTheme.colors
    val isDone = task.status == TaskStatus.DONE
    ObCard(onClick = onOpen) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconButton(onClick = onToggleDone, modifier = Modifier.size(30.dp)) {
                Icon(
                    if (isDone) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (isDone) c.success else c.textMuted,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (isDone) c.textMuted else c.textPrimary,
                    textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${project.key}-${task.number}", style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = c.textDim)
                    PriorityChip(task.priority)
                }
            }
            IconButton(onClick = onToggleToday, modifier = Modifier.size(30.dp)) {
                Icon(
                    Icons.Rounded.WbSunny,
                    contentDescription = "Toggle Today",
                    tint = if (task.todayDate != null) c.accent else c.textDim,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun NewProjectDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, key: String, icon: String) -> Unit,
) {
    val c = ObTheme.colors
    var name by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("🚀") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.bgElevated,
        title = { Text("New Project", color = c.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it.uppercase().take(6) },
                        label = { Text("Key (optional)") },
                        placeholder = { Text("WEB") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = icon,
                        onValueChange = { icon = it.take(4) },
                        label = { Text("Emoji") },
                        singleLine = true,
                        modifier = Modifier.width(96.dp),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, key, icon) },
                enabled = name.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentFg),
            ) { Text("Create", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun NewTaskDialog(
    lanes: List<Lane>,
    initialLaneId: String,
    onDismiss: () -> Unit,
    onCreate: (title: String, laneId: String, priority: Priority, kind: TaskKind, addToToday: Boolean) -> Unit,
) {
    val c = ObTheme.colors
    var title by remember { mutableStateOf("") }
    var laneId by remember { mutableStateOf(initialLaneId) }
    var priority by remember { mutableStateOf(Priority.NO_PRIORITY) }
    var kind by remember { mutableStateOf(TaskKind.TASK) }
    var addToday by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.bgElevated,
        title = { Text("New Task", color = c.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    lanes.forEach { l ->
                        ObCapsulePill(l.name, selected = l.id == laneId, onClick = { laneId = l.id })
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Priority.entries.forEach { p ->
                        ObCapsulePill(p.displayTitle(), selected = p == priority, onClick = { priority = p })
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TaskKind.entries.forEach { k ->
                        ObCapsulePill(k.displayTitle(), selected = k == kind, onClick = { kind = k })
                    }
                }
                ObCapsulePill(
                    label = if (addToday) "Added to Today" else "Also add to Today",
                    icon = Icons.Rounded.WbSunny,
                    selected = addToday,
                    onClick = { addToday = !addToday },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title, laneId, priority, kind, addToday) },
                enabled = title.trim().isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentFg),
            ) { Text("Create", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
