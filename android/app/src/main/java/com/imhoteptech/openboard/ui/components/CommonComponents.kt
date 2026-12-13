package com.imhoteptech.openboard.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imhoteptech.openboard.data.SyncUiState
import com.imhoteptech.openboard.ui.theme.ObTheme
import uniffi.openboard_core.Priority
import uniffi.openboard_core.TaskKind
import uniffi.openboard_core.TaskStatus

@Composable
fun ObCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = ObTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = c.bgCard,
        border = BorderStroke(
            width = if (highlighted) 1.5.dp else 1.dp,
            color = if (highlighted) c.accent else c.border,
        ),
        tonalElevation = 0.dp,
    ) {
        Column(content = content)
    }
}

@Composable
fun ObCapsulePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    badgeCount: Int? = null,
) {
    val c = ObTheme.colors
    val bg = if (selected) c.accent else c.bgCard
    val fg = if (selected) c.accentFg else c.textPrimary
    val borderColor = if (selected) c.accentStrong else c.border

    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = bg,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (badgeCount != null && badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) c.accentFg.copy(alpha = 0.16f) else c.border)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = badgeCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = fg,
                    )
                }
            }
        }
    }
}

@Composable
fun SyncStatusPill(
    state: SyncUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = ObTheme.colors
    val (icon, tint, bg) = when (state) {
        SyncUiState.Idle -> Triple(Icons.Rounded.Cloud, c.textMuted, c.bgCard)
        SyncUiState.Syncing -> Triple(Icons.Rounded.Sync, c.accent, c.accentSoft)
        SyncUiState.Synced -> Triple(Icons.Rounded.CloudDone, c.success, c.successSoft)
        is SyncUiState.Conflicts -> Triple(Icons.Rounded.Warning, c.warning, c.warningSoft)
        SyncUiState.Offline -> Triple(Icons.Rounded.CloudOff, c.textMuted, c.bgCard)
        is SyncUiState.Error -> Triple(Icons.Rounded.ErrorOutline, c.danger, c.dangerSoft)
    }

    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = bg,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.32f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(icon, contentDescription = state.label, tint = tint, modifier = Modifier.size(15.dp))
            Text(
                text = state.label,
                style = MaterialTheme.typography.labelMedium,
                color = tint,
                maxLines = 1,
            )
        }
    }
}

fun Priority.displayTitle(): String = when (this) {
    Priority.NO_PRIORITY -> "None"
    Priority.LOW -> "Low"
    Priority.MEDIUM -> "Medium"
    Priority.HIGH -> "High"
    Priority.URGENT -> "Urgent"
}

@Composable
fun Priority.tintColor(): Color {
    val c = ObTheme.colors
    return when (this) {
        Priority.NO_PRIORITY -> c.textDim
        Priority.LOW -> Color(0xFF60A5FA)
        Priority.MEDIUM -> c.accent
        Priority.HIGH -> Color(0xFFFB923C)
        Priority.URGENT -> c.danger
    }
}

@Composable
fun PriorityChip(priority: Priority, modifier: Modifier = Modifier) {
    if (priority == Priority.NO_PRIORITY) return
    val tint = priority.tintColor()
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(Icons.Rounded.Flag, contentDescription = null, tint = tint, modifier = Modifier.size(12.dp))
        Text(
            text = priority.displayTitle(),
            style = MaterialTheme.typography.labelSmall,
            color = tint,
        )
    }
}

fun TaskKind.displayTitle(): String = when (this) {
    TaskKind.TASK -> "Task"
    TaskKind.BUG -> "Bug"
    TaskKind.FEATURE -> "Feature"
    TaskKind.IMPROVEMENT -> "Improvement"
}

fun TaskStatus.displayTitle(): String = when (this) {
    TaskStatus.BACKLOG -> "Backlog"
    TaskStatus.TODO -> "To Do"
    TaskStatus.DOING -> "In Progress"
    TaskStatus.DONE -> "Done"
}

fun labelColorFromToken(token: String): Color = when (token.lowercase()) {
    "red", "rose" -> Color(0xFFF87171)
    "orange", "amber" -> Color(0xFFFB923C)
    "yellow", "gold" -> Color(0xFFFACC15)
    "green", "emerald" -> Color(0xFF4ADE80)
    "teal", "cyan" -> Color(0xFF2DD4BF)
    "blue", "sky" -> Color(0xFF60A5FA)
    "indigo", "purple", "violet" -> Color(0xFFA78BFA)
    "pink", "magenta" -> Color(0xFFF472B6)
    else -> Color(0xFF9CA3AF)
}

@Composable
fun ProjectIconBadge(icon: String, size: Dp = 28.dp) {
    val c = ObTheme.colors
    val isEmoji = icon.isNotBlank() && !icon.all { it.isLetterOrDigit() || it == '.' || it == '_' || it == '-' }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(c.accentSoft)
            .border(1.dp, c.accent.copy(alpha = 0.3f), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (isEmoji) {
            Text(text = icon, fontSize = (size.value * 0.54f).sp)
        } else {
            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = c.accent,
                modifier = Modifier.size(size * 0.56f),
            )
        }
    }
}

@Composable
fun SectionHeader(title: String, count: Int? = null, modifier: Modifier = Modifier) {
    val c = ObTheme.colors
    Row(
        modifier = modifier.padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = c.textMuted,
            letterSpacing = 0.8.sp,
        )
        if (count != null) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = c.textDim,
            )
        }
    }
}

/**
 * Clean lightweight Markdown preview for task notes (headings, checklists, bullets, code, bold/italic).
 */
@Composable
fun SimpleMarkdownPreview(markdown: String, modifier: Modifier = Modifier) {
    val c = ObTheme.colors
    if (markdown.isBlank()) {
        Text(
            text = "No notes yet.",
            style = MaterialTheme.typography.bodyMedium,
            color = c.textDim,
            modifier = modifier,
        )
        return
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val lines = markdown.lines()
        var inCodeFence = false
        val codeLines = mutableListOf<String>()

        for (rawLine in lines) {
            if (rawLine.trimStart().startsWith("```")) {
                if (inCodeFence) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = c.bgInput,
                        border = BorderStroke(1.dp, c.border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = codeLines.joinToString("\n"),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            color = c.textPrimary,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                    codeLines.clear()
                    inCodeFence = false
                } else {
                    inCodeFence = true
                }
                continue
            }
            if (inCodeFence) {
                codeLines.add(rawLine)
                continue
            }

            val trimmed = rawLine.trimStart()
            when {
                trimmed.startsWith("### ") -> Text(
                    text = trimmed.removePrefix("### "),
                    style = MaterialTheme.typography.titleSmall,
                    color = c.textPrimary,
                )
                trimmed.startsWith("## ") -> Text(
                    text = trimmed.removePrefix("## "),
                    style = MaterialTheme.typography.titleMedium,
                    color = c.textPrimary,
                )
                trimmed.startsWith("# ") -> Text(
                    text = trimmed.removePrefix("# "),
                    style = MaterialTheme.typography.titleLarge,
                    color = c.textPrimary,
                )
                trimmed.startsWith("- [x] ") || trimmed.startsWith("- [X] ") -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = c.success, modifier = Modifier.size(16.dp))
                    Text(
                        text = trimmed.drop(6),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textMuted,
                        textDecoration = TextDecoration.LineThrough,
                    )
                }
                trimmed.startsWith("- [ ] ") -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .border(1.5.dp, c.textMuted, CircleShape)
                    )
                    Text(
                        text = renderInlineMarkdown(trimmed.drop(6), c.accent, c.bgInput),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textPrimary,
                    )
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("•", color = c.accent, fontWeight = FontWeight.Bold)
                    Text(
                        text = renderInlineMarkdown(trimmed.drop(2), c.accent, c.bgInput),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textPrimary,
                    )
                }
                trimmed.startsWith("> ") -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.bgInput, RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .background(c.accent)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = trimmed.removePrefix("> "),
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = c.textMuted,
                    )
                }
                trimmed.isEmpty() -> Spacer(Modifier.size(4.dp))
                else -> Text(
                    text = renderInlineMarkdown(rawLine, c.accent, c.bgInput),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textPrimary,
                )
            }
        }
    }
}

private fun renderInlineMarkdown(line: String, accent: Color, codeBg: Color) = buildAnnotatedString {
    var i = 0
    while (i < line.length) {
        when {
            line.startsWith("**", i) -> {
                val end = line.indexOf("**", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(line.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(line[i++])
                }
            }
            line[i] == '`' -> {
                val end = line.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg, color = accent)) {
                        append(" ${line.substring(i + 1, end)} ")
                    }
                    i = end + 1
                } else {
                    append(line[i++])
                }
            }
            line[i] == '*' && (i + 1 < line.length && line[i + 1] != ' ') -> {
                val end = line.indexOf('*', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(line.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(line[i++])
                }
            }
            else -> append(line[i++])
        }
    }
}
