package com.imhoteptech.openboard.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.imhoteptech.openboard.AppContainer
import com.imhoteptech.openboard.data.DateUtils
import com.imhoteptech.openboard.data.SyncSettings
import com.imhoteptech.openboard.data.SyncUiState
import com.imhoteptech.openboard.ui.theme.AppThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.openboard_core.Lane
import uniffi.openboard_core.Module
import uniffi.openboard_core.NewProject
import uniffi.openboard_core.PersonalTask
import uniffi.openboard_core.Priority
import uniffi.openboard_core.Project
import uniffi.openboard_core.Routine
import uniffi.openboard_core.RoutineFrequency
import uniffi.openboard_core.SearchResults
import uniffi.openboard_core.SyncConflictRecord
import uniffi.openboard_core.SyncConflictResolution
import uniffi.openboard_core.SyncStatusInfo
import uniffi.openboard_core.TaskItem
import uniffi.openboard_core.TaskKind
import uniffi.openboard_core.TaskLabel
import uniffi.openboard_core.TaskStatus
import uniffi.openboard_core.ThemeMode
import uniffi.openboard_core.TodayCategory

data class OpenBoardUiState(
    val projects: List<Project> = emptyList(),
    val lanesByProject: Map<String, List<Lane>> = emptyMap(),
    val tasksByProject: Map<String, List<TaskItem>> = emptyMap(),
    val labelsByProject: Map<String, List<TaskLabel>> = emptyMap(),
    val modulesByProject: Map<String, List<Module>> = emptyMap(),
    val personalTasks: List<PersonalTask> = emptyList(),
    val todayCategories: List<TodayCategory> = emptyList(),
    val routines: List<Routine> = emptyList(),
    val todayTasks: List<TaskItem> = emptyList(),
    val syncState: SyncUiState = SyncUiState.Idle,
    val syncStatusInfo: SyncStatusInfo? = null,
    val pendingConflicts: List<SyncConflictRecord> = emptyList(),
    val syncSettings: SyncSettings = SyncSettings("", "", "", true),
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val searchQuery: String = "",
    val searchResults: SearchResults? = null,
    val matchingPersonalTasks: List<PersonalTask> = emptyList(),
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val isLoading: Boolean = true,
) {
    val allTasks: List<TaskItem>
        get() = tasksByProject.values.flatten()

    fun projectById(id: String): Project? = projects.firstOrNull { it.id == id }
    fun lanesFor(projectId: String): List<Lane> = lanesByProject[projectId].orEmpty()
    fun tasksFor(projectId: String): List<TaskItem> = tasksByProject[projectId].orEmpty()
    fun labelsFor(projectId: String): List<TaskLabel> = labelsByProject[projectId].orEmpty()
    fun modulesFor(projectId: String): List<Module> = modulesByProject[projectId].orEmpty()
}

class OpenBoardViewModel(private val container: AppContainer) : ViewModel() {
    private val appContext = container.appContext
    private val store = container.store
    private val syncManager = container.syncManager
    private val prefs = container.prefs

    private val _uiState = MutableStateFlow(
        OpenBoardUiState(
            syncSettings = prefs.loadSyncSettings(),
            themeMode = prefs.themeMode,
        )
    )
    val uiState: StateFlow<OpenBoardUiState> = _uiState.asStateFlow()

    init {
        reloadAll()
        if (!_uiState.value.syncSettings.isConfigured || !prefs.autoSync) {
            applyDueRoutinesIfNeeded()
        }
        viewModelScope.launch {
            syncManager.state.collect { st ->
                _uiState.update { it.copy(syncState = st) }
                if ((st is SyncUiState.Synced || st is SyncUiState.Offline || st is SyncUiState.Error) &&
                    _uiState.value.pendingConflicts.isEmpty()
                ) {
                    applyDueRoutinesIfNeeded()
                }
            }
        }
        viewModelScope.launch {
            syncManager.statusInfo.collect { info -> _uiState.update { it.copy(syncStatusInfo = info) } }
        }
        viewModelScope.launch {
            syncManager.pendingConflicts.collect { conflicts ->
                _uiState.update { it.copy(pendingConflicts = conflicts) }
            }
        }
        viewModelScope.launch {
            container.storeChanged.collect { reloadAll() }
        }
    }

    fun reloadAll() {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val projects = store.projects(includeArchived = false)
                    val lanesMap = mutableMapOf<String, List<Lane>>()
                    val tasksMap = mutableMapOf<String, List<TaskItem>>()
                    val labelsMap = mutableMapOf<String, List<TaskLabel>>()
                    val modulesMap = mutableMapOf<String, List<Module>>()
                    for (p in projects) {
                        lanesMap[p.id] = store.lanes(p.id)
                        tasksMap[p.id] = store.tasks(p.id)
                        labelsMap[p.id] = store.labels(p.id)
                        modulesMap[p.id] = store.modules(p.id)
                    }
                    val personal = store.allPersonalTasks()
                    val categories = store.allTodayCategories()
                    val routines = store.allRoutines()
                    val today = store.todayTasks(DateUtils.todayIso())
                    LoadedSnapshot(projects, lanesMap, tasksMap, labelsMap, modulesMap, personal, categories, routines, today)
                }
            }.onSuccess { snap ->
                _uiState.update { cur ->
                    cur.copy(
                        projects = snap.projects,
                        lanesByProject = snap.lanes,
                        tasksByProject = snap.tasks,
                        labelsByProject = snap.labels,
                        modulesByProject = snap.modules,
                        personalTasks = snap.personal,
                        todayCategories = snap.todayCategories,
                        routines = snap.routines,
                        todayTasks = snap.today,
                        isLoading = false,
                    )
                }
                val q = _uiState.value.searchQuery
                if (q.isNotBlank()) runSearch(q)
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Failed to load data", isLoading = false) }
            }
        }
    }

    private data class LoadedSnapshot(
        val projects: List<Project>,
        val lanes: Map<String, List<Lane>>,
        val tasks: Map<String, List<TaskItem>>,
        val labels: Map<String, List<TaskLabel>>,
        val modules: Map<String, List<Module>>,
        val personal: List<PersonalTask>,
        val todayCategories: List<TodayCategory>,
        val routines: List<Routine>,
        val today: List<TaskItem>,
    )

    private fun mutate(action: () -> Unit) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { action() }
            }.onSuccess {
                reloadAll()
                syncManager.refreshStatus()
                syncManager.notifyLocalMutation()
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.message ?: "Operation failed") }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    // MARK: Personal Tasks

    fun createPersonalTask(
        title: String,
        scheduledDate: String,
        notes: String = "",
        priority: Priority = Priority.NO_PRIORITY,
        categoryId: String? = null,
    ) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        mutate { store.createPersonalTask(trimmed, scheduledDate, notes, priority, categoryId) }
    }

    // MARK: Today Categories

    fun createTodayCategory(name: String, color: String = "blue") {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        mutate { store.createTodayCategory(trimmed, color) }
    }

    fun updateTodayCategory(category: TodayCategory) {
        mutate { store.updateTodayCategory(category) }
    }

    fun deleteTodayCategory(category: TodayCategory) {
        mutate { store.deleteTodayCategory(category.id) }
    }

    // MARK: Routines

    fun createRoutine(
        title: String,
        notes: String = "",
        priority: Priority = Priority.NO_PRIORITY,
        categoryId: String? = null,
        frequency: RoutineFrequency,
        daysOfWeek: List<Int> = emptyList(),
        dayOfMonth: Int? = null,
        yearlyDates: List<String> = emptyList(),
        enabled: Boolean = true,
    ) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        mutate {
            store.createRoutine(
                title = trimmed,
                notes = notes,
                priority = priority,
                categoryId = categoryId,
                frequency = frequency,
                daysOfWeek = daysOfWeek,
                dayOfMonth = dayOfMonth,
                yearlyDates = yearlyDates,
                enabled = enabled,
            )
            store.applyDueRoutines(DateUtils.todayIso())
        }
    }

    fun updateRoutine(routine: Routine) {
        mutate {
            store.updateRoutine(routine)
            store.applyDueRoutines(DateUtils.todayIso())
        }
    }

    fun setRoutineEnabled(routine: Routine, enabled: Boolean) {
        mutate {
            store.setRoutineEnabled(routine.id, enabled)
            store.applyDueRoutines(DateUtils.todayIso())
        }
    }

    fun deleteRoutine(routine: Routine) {
        mutate { store.deleteRoutine(routine.id) }
    }

    fun applyDueRoutinesIfNeeded() {
        viewModelScope.launch {
            val created = runCatching {
                withContext(Dispatchers.IO) {
                    store.applyDueRoutines(DateUtils.todayIso())
                }
            }.getOrNull().orEmpty()
            if (created.isNotEmpty()) {
                reloadAll()
                syncManager.refreshStatus()
                syncManager.notifyLocalMutation()
            }
        }
    }

    fun togglePersonalTaskCompleted(task: PersonalTask) {
        mutate { store.setPersonalTaskCompleted(task.id, task.completedAt == null) }
    }

    fun reschedulePersonalTask(task: PersonalTask, newDate: String) {
        mutate { store.reschedulePersonalTask(task.id, newDate) }
    }

    fun updatePersonalTask(task: PersonalTask) {
        mutate { store.updatePersonalTask(task) }
    }

    fun deletePersonalTask(task: PersonalTask) {
        mutate { store.deletePersonalTask(task.id) }
    }

    // MARK: Today Project Tasks

    fun setTaskToday(task: TaskItem, date: String?) {
        mutate { store.setTaskToday(task.id, date) }
    }

    fun clearCarriedOverToday() {
        mutate { store.clearCarriedOverToday(DateUtils.todayIso()) }
    }

    // MARK: Projects & Project Tasks

    fun createProject(name: String, key: String = "", icon: String = "", color: String = "") {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        mutate {
            store.createProjectFrom(
                NewProject(
                    name = trimmed,
                    key = key.trim().uppercase(),
                    icon = icon.trim(),
                    color = color.trim(),
                    themeColors = emptyList(),
                    themeMode = ThemeMode.AUTO,
                    themeIntensity = 50L,
                    themeGrain = 0L,
                )
            )
        }
    }

    fun createTask(
        projectId: String,
        laneId: String,
        title: String,
        priority: Priority = Priority.NO_PRIORITY,
        kind: TaskKind = TaskKind.TASK,
        dueDate: String? = null,
        notes: String = "",
        addToToday: Boolean = false,
    ) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        mutate {
            val created = store.createTask(laneId = laneId, title = trimmed, atTop = true)
            val needsUpdate = priority != Priority.NO_PRIORITY || kind != TaskKind.TASK || dueDate != null || notes.isNotEmpty()
            if (needsUpdate) {
                store.updateTask(
                    created.copy(
                        priority = priority,
                        kind = kind,
                        dueDate = dueDate,
                        notes = notes,
                    )
                )
            }
            if (addToToday) {
                store.setTaskToday(created.id, DateUtils.todayIso())
            }
        }
    }

    fun setTaskStatus(task: TaskItem, status: TaskStatus) {
        mutate { store.setTaskStatus(task.id, status) }
    }

    fun moveTaskToLane(task: TaskItem, laneId: String) {
        mutate { store.moveTask(task.id, laneId, 0u) }
    }

    fun updateTask(task: TaskItem, labelIds: List<String>? = null) {
        mutate {
            store.updateTask(task)
            if (labelIds != null && labelIds != task.labelIds) {
                store.setTaskLabels(task.id, labelIds)
            }
        }
    }

    fun archiveTask(task: TaskItem) {
        mutate { store.archiveTask(task.id) }
    }

    fun deleteTask(task: TaskItem) {
        mutate { store.deleteTask(task.id) }
    }

    fun createLabel(projectId: String, name: String, color: String = "yellow") {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        mutate { store.createLabel(projectId, trimmed, color) }
    }

    fun createModule(projectId: String, name: String, description: String = "") {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        mutate { store.createModule(projectId, trimmed, description) }
    }

    // MARK: Search

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        runSearch(query)
    }

    private fun runSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(searchResults = null, matchingPersonalTasks = emptyList()) }
            return
        }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val res = store.search(trimmed, 40u)
                    val lower = trimmed.lowercase()
                    val personal = _uiState.value.personalTasks.filter {
                        it.title.lowercase().contains(lower) || it.notes.lowercase().contains(lower)
                    }
                    res to personal
                }
            }.onSuccess { (res, personal) ->
                _uiState.update { it.copy(searchResults = res, matchingPersonalTasks = personal) }
            }
        }
    }

    // MARK: Settings & Sync

    fun setThemeMode(mode: AppThemeMode) {
        prefs.themeMode = mode
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun saveSyncSettings(
        repo: String,
        pat: String,
        passphrase: String,
        autoSync: Boolean,
        backgroundSync: Boolean = uiState.value.syncSettings.backgroundSync,
    ) {
        prefs.saveSyncSettings(repo, pat, passphrase, autoSync, backgroundSync)
        com.imhoteptech.openboard.data.SyncForegroundService.updateServiceState(appContext, prefs)
        _uiState.update {
            it.copy(
                syncSettings = prefs.loadSyncSettings(),
                infoMessage = "Sync settings saved securely.",
            )
        }
    }

    fun testGitHubConnection(repo: String, pat: String, onResult: (Result<String>) -> Unit) {
        viewModelScope.launch {
            val res = syncManager.testConnection(repo, pat)
            onResult(res)
        }
    }

    fun syncNow() {
        syncManager.syncNow()
    }

    fun onAppResumed() {
        com.imhoteptech.openboard.data.SyncForegroundService.updateServiceState(appContext, prefs)
        syncManager.onAppResumed()
    }

    fun resolveConflicts(resolutions: List<SyncConflictResolution>, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val err = syncManager.resolveConflicts(resolutions)
            reloadAll()
            onDone(err)
        }
    }

    fun resetSyncState() {
        syncManager.resetSyncState()
        _uiState.update { it.copy(infoMessage = "Sync state reset. Next sync will perform a fresh merge.") }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return OpenBoardViewModel(container) as T
        }
    }
}
