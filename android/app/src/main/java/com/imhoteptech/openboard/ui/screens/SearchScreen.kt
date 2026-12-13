package com.imhoteptech.openboard.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.imhoteptech.openboard.data.DateUtils
import com.imhoteptech.openboard.ui.OpenBoardUiState
import com.imhoteptech.openboard.ui.OpenBoardViewModel
import com.imhoteptech.openboard.ui.components.ObCard
import com.imhoteptech.openboard.ui.components.PriorityChip
import com.imhoteptech.openboard.ui.components.ProjectIconBadge
import com.imhoteptech.openboard.ui.components.SectionHeader
import com.imhoteptech.openboard.ui.theme.ObTheme
import uniffi.openboard_core.TaskItem

@Composable
fun SearchScreen(
    uiState: OpenBoardUiState,
    viewModel: OpenBoardViewModel,
    onSelectProject: (String) -> Unit,
    onOpenTask: (TaskItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = ObTheme.colors
    val query = uiState.searchQuery
    val results = uiState.searchResults
    val personalMatches = uiState.matchingPersonalTasks

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Search", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)

        OutlinedTextField(
            value = query,
            onValueChange = { viewModel.updateSearchQuery(it) },
            placeholder = { Text("Search tasks, personal tasks, projects…", color = c.textDim) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = c.accent) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = c.textMuted)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = c.accent,
                unfocusedBorderColor = c.border,
                focusedContainerColor = c.bgCard,
                unfocusedContainerColor = c.bgCard,
                focusedTextColor = c.textPrimary,
                unfocusedTextColor = c.textPrimary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        if (query.isBlank()) {
            ObCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = c.accent, modifier = Modifier.size(34.dp))
                    Text("Instant Local Search", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Text(
                        "Type any word, task key (e.g. WEB-12), label, or personal task title.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textMuted,
                    )
                }
            }
        } else {
            val projCount = results?.projects?.size ?: 0
            val taskCount = results?.tasks?.size ?: 0
            val total = projCount + taskCount + personalMatches.size

            if (total == 0) {
                ObCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No matches for \"$query\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textMuted,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 72.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (personalMatches.isNotEmpty()) {
                        item(key = "s-pt-hdr") { SectionHeader("My Tasks", count = personalMatches.size) }
                        items(personalMatches, key = { "spt-${it.id}" }) { pt ->
                            ObCard(onClick = { viewModel.togglePersonalTaskCompleted(pt) }) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        if (pt.completedAt != null) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (pt.completedAt != null) c.success else c.textMuted,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pt.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(DateUtils.friendlyLabel(pt.scheduledDate), style = MaterialTheme.typography.labelSmall, color = c.textMuted)
                                    }
                                    PriorityChip(pt.priority)
                                }
                            }
                        }
                    }

                    val matchedProjects = results?.projects.orEmpty()
                    if (matchedProjects.isNotEmpty()) {
                        item(key = "s-proj-hdr") { SectionHeader("Projects", count = matchedProjects.size) }
                        items(matchedProjects, key = { "sproj-${it.id}" }) { p ->
                            ObCard(onClick = { onSelectProject(p.id) }) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    ProjectIconBadge(p.icon, size = 30.dp)
                                    Column {
                                        Text(p.name, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                        Text(p.key, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = c.textMuted)
                                    }
                                }
                            }
                        }
                    }

                    val matchedTasks = results?.tasks.orEmpty()
                    if (matchedTasks.isNotEmpty()) {
                        item(key = "s-task-hdr") { SectionHeader("Project Tasks", count = matchedTasks.size) }
                        items(matchedTasks, key = { "stask-${it.id}" }) { t ->
                            val proj = uiState.projectById(t.projectId)
                            ObCard(onClick = { onOpenTask(t) }) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(t.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (proj != null) {
                                            Text(
                                                "${proj.name} · ${proj.key}-${t.number}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = FontFamily.Monospace,
                                                color = c.textMuted,
                                            )
                                        }
                                    }
                                    PriorityChip(t.priority)
                                }
                            }
                        }
                    }

                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}
