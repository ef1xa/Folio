package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.FileItem
import com.example.model.FileListDensity
import com.example.model.FileType
import com.example.model.FilesTabConfig
import com.example.model.formatFileSize
import com.example.model.formatTimestamp
import com.example.ui.dragdrop.DropTarget
import com.example.ui.dragdrop.LocalDragDropController
import com.example.ui.dragdrop.RegisterDropTargetEffect
import com.example.ui.dragdrop.dropTargetBounds
import com.example.ui.theme.LocalThemeConfig
import kotlin.math.roundToInt

@Composable
fun DraggableFileListRow(
    item: FileItem,
    isSelected: Boolean,
    isMultiSelectMode: Boolean,
    dragBatchProvider: () -> List<FileItem>,
    onClick: () -> Unit,
    onToggleSelect: () -> Unit,
    onMoreClick: () -> Unit,
    onDropComplete: (List<FileItem>, DropTarget) -> Unit,
    modifier: Modifier = Modifier,
    selectionEnabled: Boolean = true,
    dragEnabled: Boolean = true,
    isPinned: Boolean = false,
    showTimestamp: Boolean = false,
    filesTabConfig: FilesTabConfig = FilesTabConfig(),
) {
    val controller = LocalDragDropController.current
    val themeConfig = LocalThemeConfig.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val swipeThresholdPx = remember(density) { with(density) { 44.dp.toPx() } }
    val maxSwipePx = remember(density) { with(density) { 64.dp.toPx() } }

    val currentBatchProvider by rememberUpdatedState(dragBatchProvider)
    val currentDropCallback by rememberUpdatedState(onDropComplete)
    val currentToggleSelect by rememberUpdatedState(onToggleSelect)

    var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var handleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var rawSwipeOffset by remember { mutableFloatStateOf(0f) }
    var swipeTriggered by remember { mutableStateOf(false) }

    val animatedSwipeX by animateFloatAsState(
        targetValue = rawSwipeOffset,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "row_swipe_x",
    )

    val folderTarget = remember(item.path, item.name, item.isDirectory, dragEnabled) {
        if (dragEnabled && item.isDirectory) {
            DropTarget.FolderTarget(
                key = "list_folder_${item.path}",
                folderPath = item.path,
                folderName = item.name,
                priority = 1,
            )
        } else {
            null
        }
    }
    if (folderTarget != null) {
        RegisterDropTargetEffect(target = folderTarget)
    }

    val isHovered = dragEnabled && folderTarget != null && controller.isTargetHovered(folderTarget.key)
    val isBeingDragged = dragEnabled && controller.isItemBeingDragged(item.path)

    val scale by animateFloatAsState(
        targetValue = if (isHovered) 1.02f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "row_hover_scale",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            isHovered -> MaterialTheme.colorScheme.primaryContainer
            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            else -> MaterialTheme.colorScheme.surface
        },
        label = "row_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isHovered -> MaterialTheme.colorScheme.primary
            isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        label = "row_border",
    )

    val rowBorder = if (isHovered || isSelected) {
        BorderStroke(1.75.dp, borderColor)
    } else if (filesTabConfig.showItemBorders) {
        BorderStroke(1.dp, borderColor)
    } else {
        null
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = rowBorder,
        tonalElevation = if (isHovered) 4.dp else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .offset { IntOffset(animatedSwipeX.roundToInt(), 0) }
            .scale(scale)
            .alpha(if (isBeingDragged) 0.35f else 1f)
            .onGloballyPositioned { rowCoords = it }
            .then(
                if (folderTarget != null) {
                    Modifier.dropTargetBounds(controller, folderTarget)
                } else {
                    Modifier
                }
            )
            // Swipe-right gesture for effortless multi-file selection without conflicting with vertical scroll
            .then(
                if (selectionEnabled) {
                    Modifier.pointerInput(item.path) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                rawSwipeOffset = 0f
                                swipeTriggered = false
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                val next = (rawSwipeOffset + dragAmount).coerceIn(0f, maxSwipePx)
                                if (next > 0f || rawSwipeOffset > 0f) {
                                    change.consume()
                                    rawSwipeOffset = next
                                    if (!swipeTriggered && rawSwipeOffset >= swipeThresholdPx) {
                                        swipeTriggered = true
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        currentToggleSelect()
                                    }
                                }
                            },
                            onDragEnd = {
                                rawSwipeOffset = 0f
                                swipeTriggered = false
                            },
                            onDragCancel = {
                                rawSwipeOffset = 0f
                                swipeTriggered = false
                            },
                        )
                    }
                } else {
                    Modifier
                }
            )
            .then(
                if (dragEnabled) {
                    Modifier.pointerInput(item.path) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { localOffset ->
                                val rootPos = rowCoords?.takeIf { it.isAttached }?.localToRoot(localOffset) ?: Offset.Zero
                                controller.startDrag(currentBatchProvider(), rootPos)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                controller.updateDrag(dragAmount)
                            },
                            onDragEnd = { controller.endDrag(currentDropCallback) },
                            onDragCancel = { controller.cancelDrag() },
                        )
                    }
                } else {
                    Modifier
                }
            )
            .clickable {
                if (selectionEnabled && isMultiSelectMode) onToggleSelect() else onClick()
            }
            .testTag("file_row_${item.name}"),
    ) {
        val verticalPad = when (filesTabConfig.listDensity) {
            FileListDensity.COMPACT -> 2.dp
            FileListDensity.COMFORTABLE -> if (themeConfig.compactListDensity) 3.dp else 6.dp
            FileListDensity.SPACIOUS -> 11.dp
        }
        val badgeSize = filesTabConfig.iconSize.sizeDp.dp
        val showCheckbox = selectionEnabled && (filesTabConfig.showSelectionCheckboxes || isMultiSelectMode)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (showCheckbox) 4.dp else 12.dp, end = 2.dp, top = verticalPad, bottom = verticalPad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showCheckbox) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    modifier = Modifier.testTag("select_checkbox_${item.name}"),
                )
            }

            FileThumbnailBadge(
                item = item,
                size = badgeSize,
                cornerRadius = 11.dp,
                showThumbnail = filesTabConfig.showImageThumbnails,
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = filesTabConfig.displayNameFor(item),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = filesTabConfig.maxNameLines,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isPinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "Pinned folder",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }

                val subtitle = if (item.isDirectory) {
                    val countText = if (item.childCount == 1) "1 item" else "${item.childCount} items"
                    val sizePart = if (filesTabConfig.showFileSizes) {
                        when {
                            item.sizeBytes > 0L -> formatFileSize(item.sizeBytes)
                            item.childCount == 0 -> "0 B"
                            else -> null
                        }
                    } else {
                        null
                    }
                    buildList {
                        add(countText)
                        if (sizePart != null) add(sizePart)
                        if (showTimestamp) add(formatTimestamp(item.lastModified))
                    }.joinToString(" · ")
                } else {
                    buildList {
                        if (filesTabConfig.showFileTypeBadge) add(item.type.label.uppercase())
                        if (filesTabConfig.showFileSizes) add(formatFileSize(item.sizeBytes))
                        if (showTimestamp) add(formatTimestamp(item.lastModified))
                    }.joinToString(" · ")
                }
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                AnimatedVisibility(visible = isHovered) {
                    Text(
                        text = stringResource(R.string.drop_into_folder, item.name),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Instant drag handle separated on the right (hidden when Drag & Drop is disabled)
            if (dragEnabled) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp)
                        .onGloballyPositioned { handleCoords = it }
                        .pointerInput(item.path) {
                            detectDragGestures(
                                onDragStart = { localOffset ->
                                    val rootPos = handleCoords?.takeIf { it.isAttached }
                                        ?.localToRoot(localOffset) ?: Offset.Zero
                                    controller.startDrag(currentBatchProvider(), rootPos)
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    controller.updateDrag(dragAmount)
                                },
                                onDragEnd = { controller.endDrag(currentDropCallback) },
                                onDragCancel = { controller.cancelDrag() },
                            )
                        }
                        .testTag("drag_handle_${item.name}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragIndicator,
                        contentDescription = "Drag ${item.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            IconButton(
                onClick = onMoreClick,
                modifier = Modifier.testTag("more_button_${item.name}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Options for ${item.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun DraggableFileGridCard(
    item: FileItem,
    isSelected: Boolean,
    isMultiSelectMode: Boolean,
    dragBatchProvider: () -> List<FileItem>,
    onClick: () -> Unit,
    onToggleSelect: () -> Unit,
    onMoreClick: () -> Unit,
    onDropComplete: (List<FileItem>, DropTarget) -> Unit,
    modifier: Modifier = Modifier,
    dragEnabled: Boolean = true,
    isPinned: Boolean = false,
    showTimestamp: Boolean = false,
    filesTabConfig: FilesTabConfig = FilesTabConfig(),
) {
    val controller = LocalDragDropController.current
    val currentBatchProvider by rememberUpdatedState(dragBatchProvider)
    val currentDropCallback by rememberUpdatedState(onDropComplete)
    var cardCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var handleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val folderTarget = remember(item.path, item.name, item.isDirectory, dragEnabled) {
        if (dragEnabled && item.isDirectory) {
            DropTarget.FolderTarget(
                key = "grid_folder_${item.path}",
                folderPath = item.path,
                folderName = item.name,
                priority = 1,
            )
        } else {
            null
        }
    }
    if (folderTarget != null) {
        RegisterDropTargetEffect(target = folderTarget)
    }

    val isHovered = dragEnabled && folderTarget != null && controller.isTargetHovered(folderTarget.key)
    val isBeingDragged = dragEnabled && controller.isItemBeingDragged(item.path)

    val scale by animateFloatAsState(
        targetValue = if (isHovered) 1.04f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "grid_hover_scale",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            isHovered -> MaterialTheme.colorScheme.primaryContainer
            isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            else -> MaterialTheme.colorScheme.surface
        },
        label = "grid_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isHovered -> MaterialTheme.colorScheme.primary
            isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        label = "grid_border",
    )

    val cardBorder = if (isHovered || isSelected) {
        BorderStroke(2.dp, borderColor)
    } else if (filesTabConfig.showItemBorders) {
        BorderStroke(1.dp, borderColor)
    } else {
        null
    }

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = cardBorder,
        tonalElevation = if (isHovered) 5.dp else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .alpha(if (isBeingDragged) 0.35f else 1f)
            .onGloballyPositioned { cardCoords = it }
            .then(
                if (folderTarget != null) {
                    Modifier.dropTargetBounds(controller, folderTarget)
                } else {
                    Modifier
                }
            )
            .then(
                if (dragEnabled) {
                    Modifier.pointerInput(item.path) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { localOffset ->
                                val rootPos = cardCoords?.takeIf { it.isAttached }?.localToRoot(localOffset) ?: Offset.Zero
                                controller.startDrag(currentBatchProvider(), rootPos)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                controller.updateDrag(dragAmount)
                            },
                            onDragEnd = { controller.endDrag(currentDropCallback) },
                            onDragCancel = { controller.cancelDrag() },
                        )
                    }
                } else {
                    Modifier
                }
            )
            .clickable {
                if (isMultiSelectMode) onToggleSelect() else onClick()
            }
            .testTag("file_card_${item.name}"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Visual header preview area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.38f)
                    .background(fileTypeAccent(item.type).copy(alpha = 0.11f)),
                contentAlignment = Alignment.Center,
            ) {
                if (filesTabConfig.showImageThumbnails && item.type == FileType.IMAGE && item.file.exists()) {
                    AsyncImage(
                        model = item.file,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = fileTypeIcon(item.type),
                        contentDescription = item.type.label,
                        tint = fileTypeAccent(item.type),
                        modifier = Modifier.size(44.dp),
                    )
                }

                // Top-left drag handle pill (hidden when Drag & Drop is disabled)
                if (dragEnabled) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f))
                            .onGloballyPositioned { handleCoords = it }
                            .pointerInput(item.path) {
                                detectDragGestures(
                                    onDragStart = { localOffset ->
                                        val rootPos = handleCoords?.takeIf { it.isAttached }
                                            ?.localToRoot(localOffset) ?: Offset.Zero
                                        controller.startDrag(currentBatchProvider(), rootPos)
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        controller.updateDrag(dragAmount)
                                    },
                                    onDragEnd = { controller.endDrag(currentDropCallback) },
                                    onDragCancel = { controller.cancelDrag() },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DragIndicator,
                            contentDescription = "Drag ${item.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                // Top-right selection checkbox pill (always visible or multi-select only per customization)
                if (filesTabConfig.showSelectionCheckboxes || isMultiSelectMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
                            .clickable(onClick = onToggleSelect)
                            .testTag("grid_select_${item.name}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = if (isSelected) "Deselect ${item.name}" else "Select ${item.name}",
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }

                if (isHovered) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.drop_to_parent_breadcrumb),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = filesTabConfig.displayNameFor(item),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = filesTabConfig.maxNameLines,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isPinned) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "Pinned folder",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    val meta = if (item.isDirectory) {
                        val countText = if (item.childCount == 1) "1 item" else "${item.childCount} items"
                        val sizePart = if (filesTabConfig.showFileSizes) {
                            when {
                                item.sizeBytes > 0L -> formatFileSize(item.sizeBytes)
                                item.childCount == 0 -> "0 B"
                                else -> null
                            }
                        } else {
                            null
                        }
                        buildList {
                            add(countText)
                            if (sizePart != null) add(sizePart)
                            if (showTimestamp) add(formatTimestamp(item.lastModified))
                        }.joinToString(" · ")
                    } else {
                        buildList {
                            if (filesTabConfig.showFileTypeBadge) add(item.type.label.uppercase())
                            if (filesTabConfig.showFileSizes) add(formatFileSize(item.sizeBytes))
                            if (showTimestamp) add(formatTimestamp(item.lastModified))
                        }.joinToString(" · ")
                    }
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                IconButton(
                    onClick = onMoreClick,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("grid_more_${item.name}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Options for ${item.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
