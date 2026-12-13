package com.imhoteptech.openboard.ui.screens

import androidx.compose.foundation.BorderStroke
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.imhoteptech.openboard.data.DateUtils
import com.imhoteptech.openboard.data.SyncUiState
import com.imhoteptech.openboard.ui.OpenBoardUiState
import com.imhoteptech.openboard.ui.OpenBoardViewModel
import com.imhoteptech.openboard.ui.components.ObCapsulePill
import com.imhoteptech.openboard.ui.components.ObCard
import com.imhoteptech.openboard.ui.components.SectionHeader
import com.imhoteptech.openboard.ui.components.SyncStatusPill
import com.imhoteptech.openboard.ui.theme.AppThemeMode
import com.imhoteptech.openboard.ui.theme.ObTheme

@Composable
fun SettingsSyncScreen(
    uiState: OpenBoardUiState,
    viewModel: OpenBoardViewModel,
    onOpenConflicts: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = ObTheme.colors
    val context = LocalContext.current
    var repo by remember(uiState.syncSettings.repo) { mutableStateOf(uiState.syncSettings.repo) }
    var pat by remember(uiState.syncSettings.pat) { mutableStateOf(uiState.syncSettings.pat) }
    var passphrase by remember(uiState.syncSettings.passphrase) { mutableStateOf(uiState.syncSettings.passphrase) }
    var autoSync by remember(uiState.syncSettings.autoSync) { mutableStateOf(uiState.syncSettings.autoSync) }
    var backgroundSync by remember(uiState.syncSettings.backgroundSync) { mutableStateOf(uiState.syncSettings.backgroundSync) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    var showPat by remember { mutableStateOf(false) }
    var showPassphrase by remember { mutableStateOf(false) }
    var testingConnection by remember { mutableStateOf(false) }
    var testMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "hdr") {
            Column {
                Text("Settings & Sync", style = MaterialTheme.typography.headlineLarge, color = c.textPrimary)
                Text("End-to-end encrypted GitHub sync (AES-256-GCM)", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
            }
        }

        // Sync Status Banner Card
        item(key = "sync-status") {
            ObCard(highlighted = uiState.pendingConflicts.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Sync Status", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                            val lastSynced = uiState.syncStatusInfo?.lastSyncedAt
                            Text(
                                text = if (lastSynced != null && lastSynced > 0L) {
                                    "Last synced: ${DateUtils.formatTimestampMillis(lastSynced)}"
                                } else {
                                    "Not synced yet"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textMuted,
                            )
                        }
                        SyncStatusPill(
                            state = uiState.syncState,
                            onClick = {
                                if (uiState.pendingConflicts.isNotEmpty()) onOpenConflicts() else viewModel.syncNow()
                            },
                        )
                    }

                    if (uiState.syncState is SyncUiState.Error) {
                        Text(
                            text = uiState.syncState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.danger,
                        )
                    }

                    if (uiState.pendingConflicts.isNotEmpty()) {
                        Button(
                            onClick = onOpenConflicts,
                            colors = ButtonDefaults.buttonColors(containerColor = c.warning, contentColor = c.accentFg),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Resolve ${uiState.pendingConflicts.size} Conflict(s)", fontWeight = FontWeight.Bold)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                viewModel.saveSyncSettings(repo, pat, passphrase, autoSync)
                                viewModel.syncNow()
                            },
                            enabled = uiState.syncState !is SyncUiState.Syncing,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentFg),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (uiState.syncState is SyncUiState.Syncing) "Syncing…" else "Sync Now", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                testingConnection = true
                                testMessage = null
                                viewModel.testGitHubConnection(repo, pat) { res ->
                                    testingConnection = false
                                    testMessage = res.fold(
                                        onSuccess = { true to it },
                                        onFailure = { false to (it.message ?: "Connection failed") },
                                    )
                                }
                            },
                            enabled = !testingConnection,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, c.borderStrong),
                        ) {
                            Text(if (testingConnection) "Testing…" else "Test", color = c.textPrimary)
                        }
                    }

                    testMessage?.let { (ok, msg) ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ok) c.success else c.danger,
                        )
                    }
                }
            }
        }

        // GitHub Credentials Card
        item(key = "github-config") {
            SectionHeader("GitHub Repository & Encryption")
            Spacer(Modifier.height(6.dp))
            ObCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = repo,
                        onValueChange = { repo = it },
                        label = { Text("Repository (owner/repo)") },
                        placeholder = { Text("username/my-openboard-sync") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = pat,
                        onValueChange = { pat = it },
                        label = { Text("GitHub Personal Access Token (PAT)") },
                        placeholder = { Text("github_pat_…") },
                        singleLine = true,
                        visualTransformation = if (showPat) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPat = !showPat }) {
                                Icon(if (showPat) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "Toggle PAT visibility")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it },
                        label = { Text("Sync Encryption Passphrase") },
                        placeholder = { Text("Same passphrase used on macOS & Web") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = c.accent, modifier = Modifier.size(18.dp)) },
                        visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassphrase = !showPassphrase }) {
                                Icon(if (showPassphrase) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "Toggle passphrase visibility")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-sync", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Text("Push edits immediately when online and check GitHub every 8s", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                        }
                        Switch(
                            checked = autoSync,
                            onCheckedChange = {
                                autoSync = it
                                if (it && backgroundSync) ensureNotificationPermission()
                                viewModel.saveSyncSettings(repo, pat, passphrase, it, backgroundSync)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = c.accentFg, checkedTrackColor = c.accent),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Background sync service", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Text("Keep 8s smart sync running in the background when app is closed", style = MaterialTheme.typography.bodySmall, color = c.textMuted)
                        }
                        Switch(
                            checked = backgroundSync,
                            onCheckedChange = {
                                backgroundSync = it
                                if (it) ensureNotificationPermission()
                                viewModel.saveSyncSettings(repo, pat, passphrase, autoSync, it)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = c.accentFg, checkedTrackColor = c.accent),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { viewModel.resetSyncState() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = c.textMuted)
                            Spacer(Modifier.width(4.dp))
                            Text("Reset Sync State", color = c.textMuted)
                        }
                        Button(
                            onClick = { viewModel.saveSyncSettings(repo, pat, passphrase, autoSync, backgroundSync) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentFg),
                        ) {
                            Text("Save Credentials", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Appearance Card
        item(key = "appearance") {
            SectionHeader("Appearance")
            Spacer(Modifier.height(6.dp))
            ObCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Theme", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppThemeMode.entries.forEach { mode ->
                            ObCapsulePill(
                                label = mode.label,
                                selected = uiState.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                            )
                        }
                    }
                }
            }
        }

        // About Footer
        item(key = "about") {
            ObCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("ImhotepOpenBoard for Android", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    Text(
                        "v1.0.0 · Local SQLite + Rust openboard-core (UniFFI) · Zero-backend encrypted GitHub sync",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textMuted,
                    )
                    uiState.syncStatusInfo?.lastRemoteSha?.let { sha ->
                        Text(
                            "Remote SHA: ${sha.take(10)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = c.textDim,
                        )
                    }
                }
            }
            Spacer(Modifier.height(72.dp))
        }
    }
}
