package com.imhoteptech.openboard.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.imhoteptech.openboard.ui.OpenBoardViewModel
import com.imhoteptech.openboard.ui.components.ObCapsulePill
import com.imhoteptech.openboard.ui.components.ObCard
import com.imhoteptech.openboard.ui.theme.ObTheme
import uniffi.openboard_core.SyncConflictChoice
import uniffi.openboard_core.SyncConflictRecord
import uniffi.openboard_core.SyncConflictResolution

private enum class ResolutionMode { LOCAL, REMOTE, CUSTOM }

@Composable
fun ConflictResolutionDialog(
    conflicts: List<SyncConflictRecord>,
    viewModel: OpenBoardViewModel,
    onDismiss: () -> Unit,
) {
    val c = ObTheme.colors
    val modeById = remember(conflicts) {
        mutableStateMapOf<String, ResolutionMode>().apply {
            conflicts.forEach { put(it.id, ResolutionMode.LOCAL) }
        }
    }
    val customTextById = remember(conflicts) {
        mutableStateMapOf<String, String>().apply {
            conflicts.forEach { put(it.id, it.localValue ?: it.remoteValue ?: "") }
        }
    }
    var resolving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = { if (!resolving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(22.dp),
            color = c.bgElevated,
            border = BorderStroke(1.dp, c.borderStrong),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Resolve Sync Conflicts (${conflicts.size})", style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                Text(
                    "Choose whether to keep your local edit, the remote edit from another device, or custom text.",
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textMuted,
                )

                errorMsg?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = c.danger)
                }

                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(conflicts, key = { it.id }) { conflict ->
                        val mode = modeById[conflict.id] ?: ResolutionMode.LOCAL
                        val customVal = customTextById[conflict.id] ?: ""

                        ObCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        conflict.entityLabel.ifBlank { conflict.entityId },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = c.textPrimary,
                                    )
                                    Text(
                                        "${conflict.entityKind.name} · ${conflict.field}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = c.accent,
                                    )
                                }

                                // Base / Local / Remote comparison blocks
                                conflict.baseValue?.let { base ->
                                    ValueBlock("Base (last synced)", base, c.bgInput, c.textDim)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ValueBlock(
                                        title = "Local (this device)",
                                        value = conflict.localValue ?: "(deleted)",
                                        bg = if (mode == ResolutionMode.LOCAL) c.accentSoft else c.bgInput,
                                        textColor = c.textPrimary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    ValueBlock(
                                        title = "Remote (GitHub)",
                                        value = conflict.remoteValue ?: "(deleted)",
                                        bg = if (mode == ResolutionMode.REMOTE) c.accentSoft else c.bgInput,
                                        textColor = c.textPrimary,
                                        modifier = Modifier.weight(1f),
                                    )
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ObCapsulePill("Keep Local", selected = mode == ResolutionMode.LOCAL, onClick = { modeById[conflict.id] = ResolutionMode.LOCAL })
                                    ObCapsulePill("Keep Remote", selected = mode == ResolutionMode.REMOTE, onClick = { modeById[conflict.id] = ResolutionMode.REMOTE })
                                    ObCapsulePill("Custom", selected = mode == ResolutionMode.CUSTOM, onClick = { modeById[conflict.id] = ResolutionMode.CUSTOM })
                                }

                                if (mode == ResolutionMode.CUSTOM) {
                                    OutlinedTextField(
                                        value = customVal,
                                        onValueChange = { customTextById[conflict.id] = it },
                                        label = { Text("Custom value") },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss, enabled = !resolving) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            resolving = true
                            errorMsg = null
                            val resolutions = conflicts.map { item ->
                                val choice = when (modeById[item.id] ?: ResolutionMode.LOCAL) {
                                    ResolutionMode.LOCAL -> SyncConflictChoice.UseLocal
                                    ResolutionMode.REMOTE -> SyncConflictChoice.UseRemote
                                    ResolutionMode.CUSTOM -> SyncConflictChoice.UseCustom(customTextById[item.id] ?: "")
                                }
                                SyncConflictResolution(conflictId = item.id, choice = choice)
                            }
                            viewModel.resolveConflicts(resolutions) { err ->
                                resolving = false
                                if (err == null) onDismiss() else errorMsg = err
                            }
                        },
                        enabled = !resolving,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentFg),
                    ) {
                        Text(if (resolving) "Resolving…" else "Apply & Push", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ValueBlock(
    title: String,
    value: String,
    bg: androidx.compose.ui.graphics.Color,
    textColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(bg, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = ObTheme.colors.textMuted)
        Text(value.ifEmpty { "(empty)" }, style = MaterialTheme.typography.bodySmall, color = textColor)
    }
}
