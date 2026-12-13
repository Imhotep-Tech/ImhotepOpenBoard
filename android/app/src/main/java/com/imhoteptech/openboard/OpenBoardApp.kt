package com.imhoteptech.openboard

import android.app.Application
import com.imhoteptech.openboard.data.GitHubSyncClient
import com.imhoteptech.openboard.data.SyncManager
import com.imhoteptech.openboard.data.SyncPreferences
import com.imhoteptech.openboard.data.SyncWorker
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import uniffi.openboard_core.ProjectStore
import java.io.File

class AppContainer(application: Application) {
    val appContext: android.content.Context = application.applicationContext
    val dbFile: File = File(application.filesDir, "OpenBoard.sqlite")
    val store: ProjectStore = ProjectStore.open(dbFile.absolutePath)
    val prefs: SyncPreferences = SyncPreferences(application)

    private val _storeChanged = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val storeChanged: SharedFlow<Unit> = _storeChanged.asSharedFlow()

    val syncManager: SyncManager = SyncManager(
        context = application,
        store = store,
        prefs = prefs,
        client = GitHubSyncClient(),
        onStoreUpdated = { _storeChanged.tryEmit(Unit) },
    )
}

class OpenBoardApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        SyncWorker.schedule(this)
        com.imhoteptech.openboard.data.SyncForegroundService.updateServiceState(this, container.prefs)
    }
}
