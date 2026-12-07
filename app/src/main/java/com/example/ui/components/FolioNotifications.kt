package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.model.FolioNotificationCategory
import com.example.model.FolioNotificationItem
import com.example.model.FolioNotificationSeverity
import com.example.model.NotificationGroupMode
import com.example.model.formatTimestamp
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
private fun notificationAccentColor(item: FolioNotificationItem): Color {
    return when (item.severity) {
        FolioNotificationSeverity.ERROR -> MaterialTheme.colorScheme.error
        FolioNotificationSeverity.WARNING -> MaterialTheme.colorScheme.tertiary
        FolioNotificationSeverity.SUCCESS, FolioNotificationSeverity.INFO -> when (item.category) {
            FolioNotificationCategory.TRASH -> MaterialTheme.colorScheme.error
            FolioNotificationCategory.STORAGE -> MaterialTheme.colorScheme.tertiary
            FolioNotificationCategory.NETWORK -> MaterialTheme.colorScheme.secondary
            FolioNotificationCategory.ARCHIVE -> MaterialTheme.colorScheme.secondary
            FolioNotificationCategory.TRANSFER -> MaterialTheme.colorScheme.primary
            FolioNotificationCategory.SETTINGS -> MaterialTheme.colorScheme.secondary
            FolioNotificationCategory.FILES -> MaterialTheme.colorScheme.primary
        }
    }
}

private fun notificationIcon(item: FolioNotificationItem): ImageVector {
    return when (item.severity) {
        FolioNotificationSeverity.ERROR -> Icons.Rounded.ErrorOutline
        FolioNotificationSeverity.WARNING -> Icons.Rounded.WarningAmber
        else -> when (item.category) {
            FolioNotificationCategory.FILES -> if (item.severity == FolioNotificationSeverity.SUCCESS) {
                Icons.Rounded.CheckCircle
            } else {
                Icons.Rounded.Folder
            }
            FolioNotificationCategory.TRANSFER -> Icons.AutoMirrored.Rounded.DriveFileMove
            FolioNotificationCategory.ARCHIVE -> Icons.Rounded.FolderZip
            FolioNotificationCategory.STORAGE -> Icons.Rounded.Usb
            FolioNotificationCategory.NETWORK -> Icons.Rounded.Wifi
            FolioNotificationCategory.TRASH -> Icons.Rounded.DeleteOutline
            FolioNotificationCategory.SETTINGS -> Icons.Rounded.Tune
        }
    }
}

/**
 * Floating elevated notification banner with structured title + category pill,
 * swipe-to-dismiss gesture, animated auto-dismiss progress bar, and optional Undo button.
 */
@Composable
fun FolioFloatingNotificationOverlay(
    notification: FolioNotificationItem?,
    onDismiss: () -> Unit,
    onUndo: (Long) -> Unit,
    onOpenCenter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Remember last non-null notification during exit animation so content doesn't blink out
    var displayed by remember { mutableStateOf<FolioNotificationItem?>(null) }
    if (notification != null) {
        displayed = notification
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = notification != null,
            enter = slideInVertically(
                initialOffsetY = { it / 2 },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ) + fadeIn(tween(180)) + scaleIn(initialScale = 0.95f, animationSpec = tween(180)),
            exit = slideOutVertically(
                targetOffsetY = { it / 2 },
                animationSpec = tween(180),
            ) + fadeOut(tween(160)),
        ) {
            displayed?.let { item ->
                FloatingToastCard(
                    item = item,
                    onDismiss = onDismiss,
                    onUndo = { onUndo(item.id) },
                    onOpenCenter = onOpenCenter,
                )
            }
        }
    }
}

@Composable
private fun FloatingToastCard(
    item: FolioNotificationItem,
    onDismiss: () -> Unit,
    onUndo: () -> Unit,
    onOpenCenter: () -> Unit,
) {
    val accent = notificationAccentColor(item)
    val icon = notificationIcon(item)
    val durationMs = remember(item.id) {
        when {
            item.isUndoable -> 5600
            item.severity == FolioNotificationSeverity.ERROR -> 5200
            else -> 3600
        }
    }

    val progress = remember(item.id) { Animatable(1f) }
    var dragOffsetX by remember(item.id) { mutableFloatStateOf(0f) }
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    LaunchedEffect(item.id) {
        val elapsedMs = (System.currentTimeMillis() - item.timestampMs).coerceAtLeast(0L)
        val remainingMs = (durationMs - elapsedMs).coerceAtLeast(0L)
        if (remainingMs <= 0L) {
            currentOnDismiss()
            return@LaunchedEffect
        }
        val startFraction = (remainingMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        progress.snapTo(startFraction)
        progress.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = remainingMs.toInt(), easing = LinearEasing),
        )
        currentOnDismiss()
    }

    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val tintBrush = Brush.horizontalGradient(
        colors = listOf(
            accent.copy(alpha = 0.14f),
            surfaceBg,
            surfaceBg,
        ),
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = surfaceBg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        modifier = Modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .offset { IntOffset(dragOffsetX.roundToInt(), 0) }
            .pointerInput(item.id) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragOffsetX += dragAmount
                    },
                    onDragEnd = {
                        if (abs(dragOffsetX) > 120f) {
                            onDismiss()
                        } else {
                            dragOffsetX = 0f
                        }
                    },
                    onDragCancel = { dragOffsetX = 0f },
                )
            }
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpenCenter)
            .testTag("folio_notification_banner"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().background(tintBrush)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 6.dp, top = 11.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Crisp left accent indicator bar
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accent),
                )

                // Category / severity icon squircle
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp),
                    )
                }

                // Structured Title + Category Chip + Message
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = accent.copy(alpha = 0.13f),
                        ) {
                            Text(
                                text = item.category.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = accent,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Text(
                        text = item.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (item.isUndoable && item.actionLabel != null) {
                    FilledTonalButton(
                        onClick = onUndo,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("folio_notification_action"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Undo,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = item.actionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("folio_notification_dismiss"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss notification",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Smooth draining auto-dismiss progress bar along the bottom edge
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(accent.copy(alpha = 0.12f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                        .height(2.5.dp)
                        .background(accent.copy(alpha = 0.85f)),
                )
            }
        }
    }
}

/**
 * Organized Notification Center bottom sheet with category filters,
 * By-Time / By-Category grouping, unread badges, inline Undo, and clear controls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolioNotificationCenterSheet(
    notifications: List<FolioNotificationItem>,
    onDismissSheet: () -> Unit,
    onMarkAllRead: () -> Unit,
    onDismissNotification: (Long) -> Unit,
    onClearAll: () -> Unit,
    onUndo: (Long) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedCategory by remember { mutableStateOf<FolioNotificationCategory?>(null) }
    var groupMode by remember { mutableStateOf(NotificationGroupMode.TIME) }

    val activeCategories = remember(notifications) {
        val present = notifications.map { it.category }.toSet()
        FolioNotificationCategory.entries.filter { it in present }
    }
    val countsByCategory = remember(notifications) {
        notifications.groupingBy { it.category }.eachCount()
    }
    val filtered = remember(notifications, selectedCategory) {
        if (selectedCategory == null) notifications else notifications.filter { it.category == selectedCategory }
    }

    val groupedSections: List<Pair<String, List<FolioNotificationItem>>> = remember(filtered, groupMode) {
        if (filtered.isEmpty()) {
            emptyList()
        } else if (groupMode == NotificationGroupMode.CATEGORY) {
            FolioNotificationCategory.entries.mapNotNull { cat ->
                val list = filtered.filter { it.category == cat }
                if (list.isEmpty()) null else cat.label to list
            }
        } else {
            val now = System.currentTimeMillis()
            val justNow = mutableListOf<FolioNotificationItem>()
            val recent = mutableListOf<FolioNotificationItem>()
            val earlier = mutableListOf<FolioNotificationItem>()
            filtered.forEach { n ->
                val ageMs = (now - n.timestampMs).coerceAtLeast(0L)
                when {
                    ageMs < 5 * 60_000L -> justNow.add(n)
                    ageMs < 60 * 60_000L -> recent.add(n)
                    else -> earlier.add(n)
                }
            }
            buildList {
                if (justNow.isNotEmpty()) add("Just Now" to justNow)
                if (recent.isNotEmpty()) add("Past Hour" to recent)
                if (earlier.isNotEmpty()) add("Earlier" to earlier)
            }
        }
    }

    val unreadCount = remember(notifications) { notifications.count { !it.isRead } }

    ModalBottomSheet(
        onDismissRequest = onDismissSheet,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("folio_notification_center_sheet"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Notifications",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    if (unreadCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = "$unreadCount new",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }

                if (notifications.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (unreadCount > 0) {
                            IconButton(
                                onClick = onMarkAllRead,
                                modifier = Modifier.testTag("notifications_mark_all_read"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DoneAll,
                                    contentDescription = "Mark all notifications read",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        TextButton(
                            onClick = onClearAll,
                            modifier = Modifier.testTag("notifications_clear_all"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Clear all")
                        }
                    }
                }
            }

            // Grouping Toggle + Category Filter Strip
            if (notifications.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    item(key = "group_mode_toggle") {
                        FilterChip(
                            selected = groupMode == NotificationGroupMode.CATEGORY,
                            onClick = {
                                groupMode = if (groupMode == NotificationGroupMode.TIME) {
                                    NotificationGroupMode.CATEGORY
                                } else {
                                    NotificationGroupMode.TIME
                                }
                            },
                            label = { Text(groupMode.label) },
                            modifier = Modifier.testTag("notifications_group_mode_chip"),
                        )
                    }
                    item(key = "filter_all") {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("All (${notifications.size})") },
                            modifier = Modifier.testTag("notifications_filter_all"),
                        )
                    }
                    items(activeCategories, key = { it.name }) { cat ->
                        val count = countsByCategory[cat] ?: 0
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                            label = { Text("${cat.label} ($count)") },
                            modifier = Modifier.testTag("notifications_filter_${cat.name.lowercase()}"),
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            if (groupedSections.isEmpty()) {
                // Clean Empty State
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsNone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    Text(
                        text = "All caught up",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "File transfers, USB mounts, speed tests, and alerts will appear neatly organized here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    groupedSections.forEach { (sectionTitle, sectionItems) ->
                        item(key = "section_header_$sectionTitle") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = sectionTitle.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${sectionItems.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        items(sectionItems, key = { it.id }) { item ->
                            NotificationInboxCard(
                                item = item,
                                onUndo = { onUndo(item.id) },
                                onDismiss = { onDismissNotification(item.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationInboxCard(
    item: FolioNotificationItem,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
) {
    val accent = notificationAccentColor(item)
    val icon = notificationIcon(item)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (!item.isRead) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (!item.isRead) 1.25.dp else 1.dp,
            color = if (!item.isRead) accent.copy(alpha = 0.42f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("notification_inbox_item_${item.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!item.isRead) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(accent),
                        )
                    }
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accent.copy(alpha = 0.12f),
                    ) {
                        Text(
                            text = item.category.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = formatTimestamp(item.timestampMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text(
                    text = item.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (item.isUndoable && item.actionLabel != null) {
                    FilledTonalButton(
                        onClick = onUndo,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(item.actionLabel, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dismiss_inbox_item_${item.id}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Remove notification",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
