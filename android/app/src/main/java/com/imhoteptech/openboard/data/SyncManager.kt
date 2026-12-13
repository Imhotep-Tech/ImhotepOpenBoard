package com.imhoteptech.openboard.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uniffi.openboard_core.ProjectStore
import uniffi.openboard_core.SyncConflictRecord
import uniffi.openboard_core.SyncConflictResolution
import uniffi.openboard_core.SyncStatusInfo

sealed class SyncUiState {
    data object Idle : SyncUiState()
    data object Syncing : SyncUiState()
    data object Synced : SyncUiState()
    data class Conflicts(val count: Int) : SyncUiState()
    data object Offline : SyncUiState()
    data class Error(val message: String) : SyncUiState()

    val label: String
        get() = when (this) {
            Idle -> "Not synced"
            Syncing -> "Syncing…"
            Synced -> "Synced"
            is Conflicts -> "$count conflict${if (count == 1) "" else "s"}"
            Offline -> "Offline"
            is Error -> "Sync error"
        }
}

class SyncManager(
    context: Context,
    private val store: ProjectStore,
    val prefs: SyncPreferences,
    private val client: GitHubSyncClient = GitHubSyncClient(),
    private val onStoreUpdated: () -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()

    private val _state = MutableStateFlow<SyncUiState>(SyncUiState.Idle)
    val state: StateFlow<SyncUiState> = _state.asStateFlow()

    private val _statusInfo = MutableStateFlow<SyncStatusInfo?>(null)
    val statusInfo: StateFlow<SyncStatusInfo?> = _statusInfo.asStateFlow()

    private val _pendingConflicts = MutableStateFlow<List<SyncConflictRecord>>(emptyList())
    val pendingConflicts: StateFlow<List<SyncConflictRecord>> = _pendingConflicts.asStateFlow()

    private val _isOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private var debounceJob: Job? = null
    private var pollJob: Job? = null
    private var lastSyncCompletedAtMs: Long = 0L
    @Volatile private var lastKnownETag: String? = null

    companion object {
        private const val MAX_CONFLICT_RETRIES = 3
        private const val DEBOUNCE_DELAY_MS = 350L
        private const val POLL_INTERVAL_MS = 8_000L
        private const val RESUME_THROTTLE_MS = 30_000L
    }

    init {
        refreshStatus()
        registerConnectivityCallback(context.applicationContext)
        startRemotePollingLoop()
    }

    private fun checkCurrentConnectivity(cm: ConnectivityManager): Boolean {
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun registerConnectivityCallback(appContext: Context) {
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            _isOnline.value = checkCurrentConnectivity(cm)
            if (!_isOnline.value && prefs.loadSyncSettings().isConfigured && _pendingConflicts.value.isEmpty()) {
                _state.value = SyncUiState.Offline
            }
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val wasOnline = _isOnline.value
                    _isOnline.value = true
                    if (!wasOnline && prefs.autoSync && prefs.loadSyncSettings().isConfigured && _pendingConflicts.value.isEmpty()) {
                        scope.launch { performSync(isAutomatic = true) }
                    } else if (!wasOnline && _state.value is SyncUiState.Offline) {
                        refreshStatus()
                        if (_pendingConflicts.value.isEmpty()) {
                            _state.value = if (_statusInfo.value?.lastSyncedAt != null) SyncUiState.Synced else SyncUiState.Idle
                        }
                    }
                }

                override fun onLost(network: Network) {
                    val stillOnline = checkCurrentConnectivity(cm)
                    _isOnline.value = stillOnline
                    if (!stillOnline && prefs.loadSyncSettings().isConfigured && _pendingConflicts.value.isEmpty()) {
                        if (_state.value !is SyncUiState.Syncing) {
                            _state.value = SyncUiState.Offline
                        }
                    }
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    val reachable = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    val wasOnline = _isOnline.value
                    _isOnline.value = reachable
                    if (reachable && !wasOnline && prefs.autoSync && prefs.loadSyncSettings().isConfigured && _pendingConflicts.value.isEmpty()) {
                        scope.launch { performSync(isAutomatic = true) }
                    }
                }
            })
        }
    }

    private fun startRemotePollingLoop() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                checkRemoteForUpdates()
            }
        }
    }

    private suspend fun checkRemoteForUpdates() {
        val settings = prefs.loadSyncSettings()
        if (!prefs.autoSync || !settings.isConfigured || _pendingConflicts.value.isNotEmpty() || syncMutex.isLocked) {
            return
        }
        if (!_isOnline.value) {
            if (_pendingConflicts.value.isEmpty() && _state.value !is SyncUiState.Syncing) {
                _state.value = SyncUiState.Offline
            }
            return
        }

        refreshStatus()
        if (_pendingConflicts.value.isNotEmpty()) {
            _state.value = SyncUiState.Conflicts(_pendingConflicts.value.size)
            return
        }

        if (_statusInfo.value?.localDirty == true) {
            performSync(isAutomatic = true)
            return
        }

        try {
            when (val result = client.fetchFileIfChanged(settings.repo, settings.pat, lastKnownETag)) {
                RemoteFetchResult.NotModified -> {
                    lastSyncCompletedAtMs = System.currentTimeMillis()
                    if (_state.value is SyncUiState.Offline || _state.value is SyncUiState.Error) {
                        _state.value = SyncUiState.Synced
                    }
                }
                is RemoteFetchResult.Modified -> {
                    lastKnownETag = result.file.etag
                    if (result.file.sha == _statusInfo.value?.lastRemoteSha) {
                        lastSyncCompletedAtMs = System.currentTimeMillis()
                        if (_state.value is SyncUiState.Offline || _state.value is SyncUiState.Error) {
                            _state.value = SyncUiState.Synced
                        }
                        return
                    }
                    syncMutex.withLock {
                        if (_pendingConflicts.value.isNotEmpty()) return@withLock
                        _state.value = SyncUiState.Syncing
                        try {
                            val outcome = withContext(Dispatchers.IO) {
                                store.syncMergeRemote(
                                    remoteEncrypted = result.file.content,
                                    remoteSha = result.file.sha,
                                    passphrase = settings.passphrase,
                                )
                            }
                            if (outcome.hasConflicts) {
                                _pendingConflicts.value = outcome.conflicts
                                _statusInfo.value = runCatching { store.syncStatus() }.getOrNull()
                                _state.value = SyncUiState.Conflicts(outcome.conflicts.size)
                                return@withLock
                            }
                            onStoreUpdated()
                            val payload = outcome.encryptedPayload
                            if (outcome.needsPush && payload != null) {
                                try {
                                    val newSha = client.putFile(
                                        repo = settings.repo,
                                        token = settings.pat,
                                        content = payload,
                                        sha = result.file.sha,
                                    )
                                    lastKnownETag = null
                                    store.syncMarkPushed(newRemoteSha = newSha)
                                } catch (_: GitHubSyncException.Conflict) {
                                    runSyncLoop(settings.repo, settings.pat, settings.passphrase)
                                }
                            }
                            refreshStatus()
                            if (_pendingConflicts.value.isEmpty()) {
                                _state.value = SyncUiState.Synced
                                lastSyncCompletedAtMs = System.currentTimeMillis()
                            }
                        } catch (e: GitHubSyncException.Offline) {
                            _state.value = SyncUiState.Offline
                        } catch (e: Exception) {
                            _state.value = SyncUiState.Error(e.message ?: "Sync failed.")
                        }
                    }
                }
                RemoteFetchResult.NotFound -> {
                    if (_statusInfo.value?.lastSyncedAt == null) {
                        performSync(isAutomatic = true)
                    }
                }
            }
        } catch (_: GitHubSyncException.Offline) {
            _state.value = SyncUiState.Offline
        } catch (e: Exception) {
            if (_state.value is SyncUiState.Idle) {
                _state.value = SyncUiState.Error(e.message ?: "Sync failed.")
            }
        }
    }

    fun refreshStatus() {
        val status = runCatching { store.syncStatus() }.getOrNull()
        val conflicts = runCatching { store.syncPendingConflicts() }.getOrDefault(emptyList())
        _statusInfo.value = status
        _pendingConflicts.value = conflicts

        val current = _state.value
        when {
            conflicts.isNotEmpty() -> _state.value = SyncUiState.Conflicts(conflicts.size)
            current is SyncUiState.Conflicts -> _state.value =
                if (status?.lastSyncedAt != null) SyncUiState.Synced else SyncUiState.Idle
            current is SyncUiState.Idle && status?.lastSyncedAt != null ->
                _state.value = SyncUiState.Synced
        }
    }

    fun notifyLocalMutation() {
        if (!prefs.autoSync || !prefs.loadSyncSettings().isConfigured || _pendingConflicts.value.isNotEmpty()) {
            return
        }
        debounceJob?.cancel()
        if (!_isOnline.value) {
            refreshStatus()
            if (_pendingConflicts.value.isEmpty()) {
                _state.value = SyncUiState.Offline
            }
            return
        }
        debounceJob = scope.launch {
            delay(DEBOUNCE_DELAY_MS)
            performSync(isAutomatic = true)
        }
    }

    fun onAppResumed() {
        if (!prefs.autoSync || !prefs.loadSyncSettings().isConfigured || _pendingConflicts.value.isNotEmpty()) {
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastSyncCompletedAtMs < RESUME_THROTTLE_MS) return
        scope.launch { performSync(isAutomatic = true) }
    }

    fun syncNow() {
        scope.launch { performSync(isAutomatic = false) }
    }

    suspend fun testConnection(repo: String, token: String): Result<String> = runCatching {
        client.testConnection(repo, token)
    }

    suspend fun performSync(isAutomatic: Boolean): Boolean = syncMutex.withLock {
        val settings = prefs.loadSyncSettings()
        if (!settings.isConfigured) {
            if (!isAutomatic) {
                _state.value = SyncUiState.Error("Configure repository, GitHub PAT, and passphrase in Settings.")
            }
            return@withLock false
        }

        refreshStatus()
        if (_pendingConflicts.value.isNotEmpty()) {
            _state.value = SyncUiState.Conflicts(_pendingConflicts.value.size)
            return@withLock false
        }

        if (!_isOnline.value) {
            refreshStatus()
            if (_pendingConflicts.value.isEmpty()) {
                _state.value = SyncUiState.Offline
            }
            return@withLock false
        }

        debounceJob?.cancel()
        _state.value = SyncUiState.Syncing

        try {
            runSyncLoop(settings.repo, settings.pat, settings.passphrase)
            refreshStatus()
            if (_pendingConflicts.value.isEmpty()) {
                _state.value = SyncUiState.Synced
                lastSyncCompletedAtMs = System.currentTimeMillis()
                true
            } else {
                false
            }
        } catch (e: GitHubSyncException.Offline) {
            _state.value = SyncUiState.Offline
            false
        } catch (e: Exception) {
            _state.value = SyncUiState.Error(e.message ?: "Sync failed.")
            false
        }
    }

    private suspend fun runSyncLoop(repo: String, token: String, passphrase: String) {
        for (attempt in 0 until MAX_CONFLICT_RETRIES) {
            val remoteFile = client.fetchFile(repo, token)
            if (remoteFile != null) {
                lastKnownETag = remoteFile.etag
                val outcome = withContext(Dispatchers.IO) {
                    store.syncMergeRemote(
                        remoteEncrypted = remoteFile.content,
                        remoteSha = remoteFile.sha,
                        passphrase = passphrase,
                    )
                }

                if (outcome.hasConflicts) {
                    _pendingConflicts.value = outcome.conflicts
                    _statusInfo.value = runCatching { store.syncStatus() }.getOrNull()
                    _state.value = SyncUiState.Conflicts(outcome.conflicts.size)
                    return
                }

                onStoreUpdated()

                val payload = outcome.encryptedPayload
                if (outcome.needsPush && payload != null) {
                    try {
                        val newSha = client.putFile(
                            repo = repo,
                            token = token,
                            content = payload,
                            sha = remoteFile.sha,
                        )
                        lastKnownETag = null
                        store.syncMarkPushed(newRemoteSha = newSha)
                        return
                    } catch (e: GitHubSyncException.Conflict) {
                        if (attempt + 1 == MAX_CONFLICT_RETRIES) throw e
                        continue
                    }
                } else {
                    return
                }
            } else {
                // Fresh repository: push initial encrypted snapshot.
                val payload = withContext(Dispatchers.IO) {
                    store.syncExportEncrypted(passphrase = passphrase)
                }
                try {
                    val newSha = client.putFile(
                        repo = repo,
                        token = token,
                        content = payload,
                        sha = null,
                        message = "Initialize encrypted OpenBoard sync snapshot",
                    )
                    store.syncMarkPushed(newRemoteSha = newSha)
                    return
                } catch (e: GitHubSyncException.Conflict) {
                    if (attempt + 1 == MAX_CONFLICT_RETRIES) throw e
                    continue
                }
            }
        }
    }

    suspend fun resolveConflicts(resolutions: List<SyncConflictResolution>): String? = syncMutex.withLock {
        val settings = prefs.loadSyncSettings()
        if (!settings.isConfigured) {
            return@withLock "Sync is not configured. Add your repository, PAT, and passphrase in Settings."
        }
        _state.value = SyncUiState.Syncing

        try {
            var currentPayload = withContext(Dispatchers.IO) {
                store.syncResolveConflicts(resolutions = resolutions, passphrase = settings.passphrase)
            }
            onStoreUpdated()

            var shaToReplace = _statusInfo.value?.pendingRemoteSha
            if (shaToReplace == null) {
                shaToReplace = client.fetchFile(settings.repo, settings.pat)?.sha
            }

            var pushedSha: String? = null
            for (attempt in 0 until MAX_CONFLICT_RETRIES) {
                try {
                    pushedSha = client.putFile(
                        repo = settings.repo,
                        token = settings.pat,
                        content = currentPayload,
                        sha = shaToReplace,
                        message = "Resolve OpenBoard sync conflicts",
                    )
                    break
                } catch (e: GitHubSyncException.Conflict) {
                    if (attempt + 1 == MAX_CONFLICT_RETRIES) throw e
                    val latest = client.fetchFile(settings.repo, settings.pat)
                    if (latest == null) {
                        shaToReplace = null
                        continue
                    }
                    val outcome = withContext(Dispatchers.IO) {
                        store.syncMergeRemote(
                            remoteEncrypted = latest.content,
                            remoteSha = latest.sha,
                            passphrase = settings.passphrase,
                        )
                    }
                    if (outcome.hasConflicts) {
                        _pendingConflicts.value = outcome.conflicts
                        _statusInfo.value = runCatching { store.syncStatus() }.getOrNull()
                        _state.value = SyncUiState.Conflicts(outcome.conflicts.size)
                        return@withLock "Remote changed while pushing. New conflicts need to be resolved."
                    }
                    onStoreUpdated()
                    shaToReplace = latest.sha
                    val nextPayload = outcome.encryptedPayload
                    if (outcome.needsPush && nextPayload != null) {
                        currentPayload = nextPayload
                    } else {
                        refreshStatus()
                        _state.value = SyncUiState.Synced
                        lastSyncCompletedAtMs = System.currentTimeMillis()
                        return@withLock null
                    }
                }
            }

            if (pushedSha != null) {
                store.syncMarkPushed(newRemoteSha = pushedSha)
            }
            refreshStatus()
            _state.value = SyncUiState.Synced
            lastSyncCompletedAtMs = System.currentTimeMillis()
            null
        } catch (e: GitHubSyncException.Offline) {
            _state.value = SyncUiState.Offline
            e.message ?: "Offline"
        } catch (e: Exception) {
            val msg = e.message ?: "Failed to resolve conflicts."
            _state.value = SyncUiState.Error(msg)
            msg
        }
    }

    fun resetSyncState() {
        debounceJob?.cancel()
        lastKnownETag = null
        runCatching { store.syncResetState() }
        _pendingConflicts.value = emptyList()
        _statusInfo.value = runCatching { store.syncStatus() }.getOrNull()
        _state.value = SyncUiState.Idle
    }
}
