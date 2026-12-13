package com.imhoteptech.openboard.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.imhoteptech.openboard.data.DateUtils
import com.imhoteptech.openboard.ui.OpenBoardUiState
import com.imhoteptech.openboard.ui.OpenBoardViewModel
import com.imhoteptech.openboard.ui.components.ObCapsulePill
import com.imhoteptech.openboard.ui.components.SimpleMarkdownPreview
import com.imhoteptech.openboard.ui.components.displayTitle
import com.imhoteptech.openboard.ui.components.labelColorFromToken
import com.imhoteptech.openboard.ui.theme.ObTheme
import uniffi.openboard_core.Priority
import uniffi.openboard_core.TaskItem
import uniffi.openboard_core.TaskKind

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskDetailSheet(
    task: TaskItem,
    uiState: OpenBoardUiState,
    viewModel: OpenBoardViewModel,
    onDismiss: () -> Unit,
) {
    val c = ObTheme.colors
    val project = uiState.projectById(task.projectId)
    val lanes = uiState.lanesFor(task.projectId)
    val labels = uiState.labelsFor(task.projectId)
    val modules = uiState.modulesFor(task.projectId)

    var title by remember(task.id) { mutableStateOf(task.title) }
    var notes by remember(task.id) { mutableStateOf(task.notes) }
    var previewNotes by remember(task.id) { mutableStateOf(false) }
    var laneId by remember(task.id) { mutableStateOf(task.laneId) }
    var priority by remember(task.id) { mutableStateOf(task.priority) }
    var kind by remember(task.id) { mutableStateOf(task.kind) }
    var dueDate by remember(task.id) { mutableStateOf(task.dueDate) }
    var selectedLabelIds by remember(task.id) { mutableStateOf(task.labelIds.toSet()) }
    var moduleId by remember(task.id) { mutableStateOf(task.moduleId) }
    var inToday by remember(task.id) { mutableStateOf(task.todayDate != null) }
    var showDueDatePicker by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.bgElevated,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top bar: Task code + Today toggle + Save
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${project?.key ?: "TASK"}-${task.number}",
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = FontFamily.Monospace,
                    color = c.accent,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ObCapsulePill(
                        label = if (inToday) "In Today" else "Add to Today",
                        icon = Icons.Rounded.WbSunny,
                        selected = inToday,
                        onClick = { inToday = !inToday },
                    )
                    Button(
                        onClick = {
                            val selectedLane = lanes.firstOrNull { it.id == laneId }
                            val updated = task.copy(
                                title = title.trim().ifEmpty { task.title },
                                notes = notes,
                                laneId = laneId,
                                status = selectedLane?.status ?: task.status,
                                priority = priority,
                                kind = kind,
                                dueDate = dueDate,
                                moduleId = moduleId,
                            )
                            viewModel.updateTask(updated, labelIds = selectedLabelIds.toList())
                            val desiredToday = if (inToday) (task.todayDate ?: DateUtils.todayIso()) else null
                            if (desiredToday != task.todayDate) {
                                viewModel.setTaskToday(task, desiredToday)
                            }
                            onDismiss()
                        },
                        enabled = title.trim().isNotEmpty(),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentFg),
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                modifier = Modifier.fillMaxWidth(),
            )

            // Lane / Status
            if (lanes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("LANE", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        lanes.forEach { lane ->
                            ObCapsulePill(
                                label = lane.name,
                                selected = lane.id == laneId,
                                onClick = { laneId = lane.id },
                            )
                        }
                    }
                }
            }

            // Priority
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("PRIORITY", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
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
            }

            // Kind
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("TYPE", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TaskKind.entries.forEach { tk ->
                        ObCapsulePill(
                            label = tk.displayTitle(),
                            selected = kind == tk,
                            onClick = { kind = tk },
                        )
                    }
                }
            }

            // Due Date
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { showDueDatePicker = true },
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp), tint = c.accent)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = dueDate?.let { "Due: ${DateUtils.friendlyLabel(it)} ($it)" } ?: "Set Due Date",
                        color = c.textPrimary,
                    )
                }
                if (dueDate != null) {
                    IconButton(onClick = { dueDate = null }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear due date", tint = c.textMuted)
                    }
                }
            }

            // Labels
            if (labels.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("LABELS", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        labels.forEach { lbl ->
                            val isSelected = selectedLabelIds.contains(lbl.id)
                            val tint = labelColorFromToken(lbl.color)
                            Surface(
                                shape = CircleShape,
                                color = if (isSelected) tint.copy(alpha = 0.22f) else c.bgCard,
                                border = BorderStroke(1.dp, if (isSelected) tint else c.border),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        selectedLabelIds = if (isSelected) selectedLabelIds - lbl.id else selectedLabelIds + lbl.id
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(tint))
                                    Text(lbl.name, style = MaterialTheme.typography.labelMedium, color = c.textPrimary)
                                }
                            }
                        }
                    }
                }
            }

            // Module
            if (modules.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("MODULE", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ObCapsulePill(label = "None", selected = moduleId == null, onClick = { moduleId = null })
                        modules.forEach { mod ->
                            ObCapsulePill(
                                label = mod.name,
                                selected = moduleId == mod.id,
                                onClick = { moduleId = mod.id },
                            )
                        }
                    }
                }
            }

            // Markdown Notes (Write / Preview)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("NOTES (MARKDOWN)", style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ObCapsulePill("Write", selected = !previewNotes, onClick = { previewNotes = false })
                        ObCapsulePill("Preview", selected = previewNotes, onClick = { previewNotes = true })
                    }
                }
                if (previewNotes) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = c.bgCard,
                        border = BorderStroke(1.dp, c.border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SimpleMarkdownPreview(
                            markdown = notes,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        placeholder = { Text("Write Markdown notes (headings, - [ ] checklists, `code`, **bold**)…") },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Archive / Delete footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = {
                    viewModel.archiveTask(task)
                    onDismiss()
                }) {
                    Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp), tint = c.textMuted)
                    Spacer(Modifier.width(4.dp))
                    Text("Archive", color = c.textMuted)
                }
                TextButton(onClick = {
                    viewModel.deleteTask(task)
                    onDismiss()
                }) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp), tint = c.danger)
                    Spacer(Modifier.width(4.dp))
                    Text("Delete", color = c.danger)
                }
            }
        }
    }

    if (showDueDatePicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = DateUtils.isoToUtcMillis(dueDate ?: DateUtils.todayIso())
        )
        DatePickerDialog(
            onDismissRequest = { showDueDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { dueDate = DateUtils.utcMillisToIso(it) }
                    showDueDatePicker = false
                }) { Text("Select") }
            },
            dismissButton = {
                TextButton(onClick = { showDueDatePicker = false }) { Text("Cancel") }
            },
        ) { DatePicker(state = state) }
    }
}
