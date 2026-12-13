package com.imhoteptech.openboard.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.imhoteptech.openboard.MainActivity
import com.imhoteptech.openboard.OpenBoardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class SyncForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastNotifiedConflictCount = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
        val app = applicationContext as? OpenBoardApp ?: return
        val syncManager = app.container.syncManager

        val initialNotification = buildStatusNotification(syncManager.state.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                STATUS_NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(STATUS_NOTIFICATION_ID, initialNotification)
        }

        serviceScope.launch {
            combine(syncManager.state, syncManager.pendingConflicts) { state, conflicts ->
                state to conflicts.size
            }.collect { (state, conflictCount) ->
                val nm = getSystemService(NotificationManager::class.java)
                nm?.notify(STATUS_NOTIFICATION_ID, buildStatusNotification(state))
                if (conflictCount > 0 && conflictCount != lastNotifiedConflictCount) {
                    nm?.notify(CONFLICT_NOTIFICATION_ID, buildConflictNotification(conflictCount))
                } else if (conflictCount == 0 && lastNotifiedConflictCount > 0) {
                    nm?.cancel(CONFLICT_NOTIFICATION_ID)
                }
                lastNotifiedConflictCount = conflictCount
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = applicationContext as? OpenBoardApp
        val prefs = app?.container?.prefs
        if (prefs == null || !prefs.autoSync || !prefs.backgroundSync || !prefs.loadSyncSettings().isConfigured) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ dataSync FGS time limit reached; WorkManager fallback continues periodic sync.
        stopSelf(startId)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val statusChannel = NotificationChannel(
            STATUS_CHANNEL_ID,
            "Background GitHub Sync",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps encrypted GitHub sync running in the background (8s smart check)."
            setShowBadge(false)
        }
        val conflictChannel = NotificationChannel(
            CONFLICT_CHANNEL_ID,
            "Sync Conflicts",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Alerts when a GitHub sync conflict needs manual resolution."
        }
        nm.createNotificationChannel(statusChannel)
        nm.createNotificationChannel(conflictChannel)
    }

    private fun contentPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildStatusNotification(state: SyncUiState): Notification {
        val text = when (state) {
            SyncUiState.Idle -> "Ready — checking GitHub every 8s when online"
            SyncUiState.Syncing -> "Syncing encrypted board with GitHub…"
            SyncUiState.Synced -> "Synced with GitHub • Monitoring every 8s"
            is SyncUiState.Conflicts -> "${state.count} conflict${if (state.count == 1) "" else "s"} — tap to resolve"
            SyncUiState.Offline -> "Offline — local changes saved, waiting for network"
            is SyncUiState.Error -> "Sync error: ${state.message}"
        }
        return NotificationCompat.Builder(this, STATUS_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("ImhotepOpenBoard Auto-Sync")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(contentPendingIntent())
            .build()
    }

    private fun buildConflictNotification(count: Int): Notification {
        return NotificationCompat.Builder(this, CONFLICT_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("GitHub Sync Conflict")
            .setContentText("$count conflict${if (count == 1) "" else "s"} detected. Tap to choose Keep Local or Keep Remote.")
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent())
            .build()
    }

    companion object {
        private const val STATUS_CHANNEL_ID = "openboard_sync_status"
        private const val CONFLICT_CHANNEL_ID = "openboard_sync_conflicts"
        private const val STATUS_NOTIFICATION_ID = 4101
        private const val CONFLICT_NOTIFICATION_ID = 4102

        fun updateServiceState(context: Context, prefs: SyncPreferences) {
            val shouldRun = prefs.autoSync && prefs.backgroundSync && prefs.loadSyncSettings().isConfigured
            val intent = Intent(context, SyncForegroundService::class.java)
            if (shouldRun) {
                runCatching {
                    context.startForegroundService(intent)
                }
            } else {
                runCatching {
                    context.stopService(intent)
                }
            }
        }
    }
}
