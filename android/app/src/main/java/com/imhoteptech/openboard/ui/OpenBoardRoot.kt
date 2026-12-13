package com.imhoteptech.openboard.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.imhoteptech.openboard.R
import com.imhoteptech.openboard.ui.components.ProjectIconBadge
import com.imhoteptech.openboard.ui.components.SyncStatusPill
import com.imhoteptech.openboard.ui.screens.ConflictResolutionDialog
import com.imhoteptech.openboard.ui.screens.ProjectDetailScreen
import com.imhoteptech.openboard.ui.screens.ProjectsListScreen
import com.imhoteptech.openboard.ui.screens.SearchScreen
import com.imhoteptech.openboard.ui.screens.SettingsSyncScreen
import com.imhoteptech.openboard.ui.screens.TaskDetailSheet
import com.imhoteptech.openboard.ui.screens.TodayScreen
import com.imhoteptech.openboard.ui.theme.ObTheme
import uniffi.openboard_core.TaskItem

private enum class TopDestination(val label: String, val icon: ImageVector) {
    TODAY("Today", Icons.Rounded.WbSunny),
    PROJECTS("Projects", Icons.Rounded.Folder),
    SEARCH("Search", Icons.Rounded.Search),
    SETTINGS("Settings", Icons.Rounded.Settings),
}

@Composable
fun OpenBoardRoot(
    viewModel: OpenBoardViewModel,
    uiState: OpenBoardUiState,
    windowSizeClass: WindowSizeClass,
) {
    val c = ObTheme.colors
    val isExpanded = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact

    var currentDest by remember { mutableStateOf(TopDestination.TODAY) }
    var selectedProjectId by remember { mutableStateOf<String?>(null) }
    var activeTaskId by remember { mutableStateOf<String?>(null) }
    var showConflictDialog by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.errorMessage, uiState.infoMessage) {
        val msg = uiState.errorMessage ?: uiState.infoMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    val activeTask: TaskItem? = remember(activeTaskId, uiState.tasksByProject) {
        activeTaskId?.let { id -> uiState.allTasks.firstOrNull { it.id == id } }
    }

    fun onSyncPillClick() {
        val configured = uiState.syncSettings.repo.isNotBlank() &&
            uiState.syncSettings.pat.isNotBlank() &&
            uiState.syncSettings.passphrase.isNotEmpty()
        if (uiState.pendingConflicts.isNotEmpty()) {
            showConflictDialog = true
        } else if (!configured) {
            currentDest = TopDestination.SETTINGS
        } else {
            viewModel.syncNow()
        }
    }

    if (isExpanded) {
        // Tablet / Landscape: Persistent macOS-style left sidebar + content pane
        Scaffold(
            containerColor = c.bg,
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                TabletSidebar(
                    uiState = uiState,
                    currentDest = currentDest,
                    selectedProjectId = selectedProjectId,
                    onSelectDest = { dest ->
                        currentDest = dest
                        if (dest != TopDestination.PROJECTS) selectedProjectId = null
                    },
                    onSelectProject = { pid ->
                        currentDest = TopDestination.PROJECTS
                        selectedProjectId = pid
                    },
                    onSyncClick = { onSyncPillClick() },
                )

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    DestinationContent(
                        dest = currentDest,
                        selectedProjectId = selectedProjectId,
                        isTablet = true,
                        uiState = uiState,
                        viewModel = viewModel,
                        onSelectProject = { pid ->
                            currentDest = TopDestination.PROJECTS
                            selectedProjectId = pid
                        },
                        onClearProject = { selectedProjectId = null },
                        onOpenTask = { activeTaskId = it.id },
                        onOpenConflicts = { showConflictDialog = true },
                    )
                }
            }
        }
    } else {
        // Phone (Compact): Compact branded top bar with Sync pill + sleek Bottom Navigation Bar
        Scaffold(
            containerColor = c.bg,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Surface(
                    color = c.bgElevated,
                    border = BorderStroke(0.5.dp, c.border),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.imhotep_logo),
                                contentDescription = "ImhotepOpenBoard",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(7.dp)),
                            )
                            Text(
                                text = "ImhotepOpenBoard",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = c.textPrimary,
                            )
                        }
                        SyncStatusPill(state = uiState.syncState, onClick = { onSyncPillClick() })
                    }
                }
            },
            bottomBar = {
                NavigationBar(
                    containerColor = c.bgElevated,
                    tonalElevation = 0.dp,
                ) {
                    TopDestination.entries.forEach { dest ->
                        val selected = currentDest == dest
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (dest == TopDestination.PROJECTS && currentDest == TopDestination.PROJECTS) {
                                    selectedProjectId = null
                                }
                                currentDest = dest
                            },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = c.accentFg,
                                selectedTextColor = c.accent,
                                indicatorColor = c.accent,
                                unselectedIconColor = c.textMuted,
                                unselectedTextColor = c.textMuted,
                            ),
                        )
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                DestinationContent(
                    dest = currentDest,
                    selectedProjectId = selectedProjectId,
                    isTablet = false,
                    uiState = uiState,
                    viewModel = viewModel,
                    onSelectProject = { pid ->
                        currentDest = TopDestination.PROJECTS
                        selectedProjectId = pid
                    },
                    onClearProject = { selectedProjectId = null },
                    onOpenTask = { activeTaskId = it.id },
                    onOpenConflicts = { showConflictDialog = true },
                )
            }
        }
    }

    activeTask?.let { task ->
        TaskDetailSheet(
            task = task,
            uiState = uiState,
            viewModel = viewModel,
            onDismiss = { activeTaskId = null },
        )
    }

    if (showConflictDialog && uiState.pendingConflicts.isNotEmpty()) {
        ConflictResolutionDialog(
            conflicts = uiState.pendingConflicts,
            viewModel = viewModel,
            onDismiss = { showConflictDialog = false },
        )
    }
}

@Composable
private fun DestinationContent(
    dest: TopDestination,
    selectedProjectId: String?,
    isTablet: Boolean,
    uiState: OpenBoardUiState,
    viewModel: OpenBoardViewModel,
    onSelectProject: (String) -> Unit,
    onClearProject: () -> Unit,
    onOpenTask: (TaskItem) -> Unit,
    onOpenConflicts: () -> Unit,
) {
    when (dest) {
        TopDestination.TODAY -> TodayScreen(
            uiState = uiState,
            viewModel = viewModel,
            onOpenTask = onOpenTask,
        )
        TopDestination.PROJECTS -> {
            val selectedProject = selectedProjectId?.let { uiState.projectById(it) }
            if (selectedProject != null) {
                ProjectDetailScreen(
                    project = selectedProject,
                    uiState = uiState,
                    viewModel = viewModel,
                    showBackButton = !isTablet,
                    onBack = onClearProject,
                    onOpenTask = onOpenTask,
                )
            } else {
                ProjectsListScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onSelectProject = onSelectProject,
                )
            }
        }
        TopDestination.SEARCH -> SearchScreen(
            uiState = uiState,
            viewModel = viewModel,
            onSelectProject = onSelectProject,
            onOpenTask = onOpenTask,
        )
        TopDestination.SETTINGS -> SettingsSyncScreen(
            uiState = uiState,
            viewModel = viewModel,
            onOpenConflicts = onOpenConflicts,
        )
    }
}

@Composable
private fun TabletSidebar(
    uiState: OpenBoardUiState,
    currentDest: TopDestination,
    selectedProjectId: String?,
    onSelectDest: (TopDestination) -> Unit,
    onSelectProject: (String) -> Unit,
    onSyncClick: () -> Unit,
) {
    val c = ObTheme.colors
    Surface(
        modifier = Modifier
            .width(256.dp)
            .fillMaxHeight(),
        color = c.bgElevated,
        border = BorderStroke(0.5.dp, c.border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.imhotep_logo),
                    contentDescription = "ImhotepOpenBoard",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Text(
                    "ImhotepOpenBoard",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = c.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            SidebarNavRow("Today", Icons.Rounded.WbSunny, currentDest == TopDestination.TODAY) {
                onSelectDest(TopDestination.TODAY)
            }
            SidebarNavRow("All Projects", Icons.Rounded.Folder, currentDest == TopDestination.PROJECTS && selectedProjectId == null) {
                onSelectDest(TopDestination.PROJECTS)
            }
            SidebarNavRow("Search", Icons.Rounded.Search, currentDest == TopDestination.SEARCH) {
                onSelectDest(TopDestination.SEARCH)
            }
            SidebarNavRow("Settings & Sync", Icons.Rounded.Settings, currentDest == TopDestination.SETTINGS) {
                onSelectDest(TopDestination.SETTINGS)
            }

            HorizontalDivider(color = c.border, modifier = Modifier.padding(vertical = 4.dp))

            Text(
                "PROJECTS",
                style = MaterialTheme.typography.labelSmall,
                color = c.textDim,
                modifier = Modifier.padding(horizontal = 8.dp),
            )

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(uiState.projects, key = { it.id }) { proj ->
                    val active = currentDest == TopDestination.PROJECTS && selectedProjectId == proj.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) c.accentSoft else c.bgElevated)
                            .clickable { onSelectProject(proj.id) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ProjectIconBadge(proj.icon, size = 22.dp)
                        Text(
                            proj.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) c.accent else c.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            SyncStatusPill(
                state = uiState.syncState,
                onClick = onSyncClick,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun SidebarNavRow(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = ObTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) c.accent else c.bgElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) c.accentFg else c.textMuted, modifier = Modifier.size(18.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) c.accentFg else c.textPrimary,
        )
    }
}
