package com.example.ui.dragdrop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.FileItem
import com.example.ui.components.fileTypeAccent
import com.example.ui.components.fileTypeIcon
import kotlin.math.roundToInt

sealed interface DropTarget {
    val key: String
    val priority: Int

    data class FolderTarget(
        override val key: String,
        val folderPath: String,
        val folderName: String,
        override val priority: Int = 1,
    ) : DropTarget

    data object MoveUpDock : DropTarget {
        override val key: String = "dock_move_up"
        override val priority: Int = 3
    }

    data object CutDock : DropTarget {
        override val key: String = "dock_cut"
        override val priority: Int = 3
    }

    data object CopyDock : DropTarget {
        override val key: String = "dock_copy"
        override val priority: Int = 3
    }

    data object StarDock : DropTarget {
        override val key: String = "dock_star"
        override val priority: Int = 3
    }

    data object TrashDock : DropTarget {
        override val key: String = "dock_trash"
        override val priority: Int = 3
    }
}

@Stable
class DragDropController(private val haptic: HapticFeedback) {
    var isDragging by mutableStateOf(false)
        private set

    var draggedItems by mutableStateOf<List<FileItem>>(emptyList())
        private set

    var pointerInRoot by mutableStateOf(Offset.Zero)
        private set

    var hoveredTarget by mutableStateOf<DropTarget?>(null)
        private set

    private val targets = LinkedHashMap<String, Pair<DropTarget, Rect>>()

    fun registerTarget(target: DropTarget, boundsInRoot: Rect) {
        targets[target.key] = target to boundsInRoot
    }

    fun unregisterTarget(key: String) {
        targets.remove(key)
        if (hoveredTarget?.key == key) {
            hoveredTarget = null
        }
    }

    fun startDrag(items: List<FileItem>, startPosInRoot: Offset) {
        if (items.isEmpty()) return
        draggedItems = items
        pointerInRoot = startPosInRoot
        isDragging = true
        hoveredTarget = findHitTarget(startPosInRoot, items)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun updateDrag(delta: Offset) {
        if (!isDragging) return
        val nextPos = pointerInRoot + delta
        pointerInRoot = nextPos
        val nextHit = findHitTarget(nextPos, draggedItems)
        if (nextHit?.key != hoveredTarget?.key) {
            hoveredTarget = nextHit
            if (nextHit != null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    fun endDrag(onDrop: (List<FileItem>, DropTarget) -> Unit) {
        if (!isDragging) return
        val items = draggedItems
        val target = hoveredTarget
        reset()
        if (target != null && items.isNotEmpty()) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onDrop(items, target)
        }
    }

    fun cancelDrag() {
        reset()
    }

    fun isItemBeingDragged(path: String): Boolean {
        return isDragging && draggedItems.any { it.path == path }
    }

    fun isTargetHovered(key: String): Boolean {
        return isDragging && hoveredTarget?.key == key
    }

    private fun reset() {
        isDragging = false
        draggedItems = emptyList()
        hoveredTarget = null
        pointerInRoot = Offset.Zero
    }

    private fun findHitTarget(point: Offset, items: List<FileItem>): DropTarget? {
        val candidates = targets.values
            .filter { (target, rect) ->
                rect.inflate(10f).contains(point) && canDropOnto(items, target)
            }
            .sortedByDescending { it.first.priority }
        return candidates.firstOrNull()?.first
    }

    private fun canDropOnto(items: List<FileItem>, target: DropTarget): Boolean {
        if (target !is DropTarget.FolderTarget) return true
        val targetPath = target.folderPath
        return items.none { item ->
            item.path == targetPath ||
                (item.isDirectory && targetPath.startsWith("${item.path}/"))
        }
    }
}

val LocalDragDropController = compositionLocalOf<DragDropController> {
    error("LocalDragDropController not provided")
}

@Composable
fun rememberDragDropController(): DragDropController {
    val haptic = LocalHapticFeedback.current
    return remember(haptic) { DragDropController(haptic) }
}

@Composable
fun RegisterDropTargetEffect(
    target: DropTarget,
    enabled: Boolean = true,
) {
    val controller = LocalDragDropController.current
    DisposableEffect(target.key, enabled) {
        if (!enabled) controller.unregisterTarget(target.key)
        onDispose { controller.unregisterTarget(target.key) }
    }
}

fun Modifier.dropTargetBounds(
    controller: DragDropController,
    target: DropTarget,
    enabled: Boolean = true,
): Modifier = onGloballyPositioned { coords ->
    if (enabled && coords.isAttached) {
        controller.registerTarget(target, coords.boundsInRoot())
    } else {
        controller.unregisterTarget(target.key)
    }
}

@Composable
fun DragDropOverlay(
    controller: DragDropController,
    canMoveUp: Boolean,
    modifier: Modifier = Modifier,
) {
    var overlayCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { overlayCoords = it },
    ) {
        // Bottom Quick-Action Drop Dock (slides up smoothly during drag)
        AnimatedVisibility(
            visible = controller.isDragging,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                tonalElevation = 8.dp,
                shadowElevation = 14.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .testTag("drag_action_dock"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (canMoveUp) {
                        DockZoneTile(
                            controller = controller,
                            target = DropTarget.MoveUpDock,
                            icon = Icons.Rounded.ArrowUpward,
                            label = stringResource(R.string.drop_move_up),
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("drop_zone_parent"),
                        )
                    }
                    DockZoneTile(
                        controller = controller,
                        target = DropTarget.CutDock,
                        icon = Icons.Rounded.ContentCut,
                        label = stringResource(R.string.drop_cut_dock),
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("drop_zone_cut"),
                    )
                    DockZoneTile(
                        controller = controller,
                        target = DropTarget.CopyDock,
                        icon = Icons.Rounded.ContentCopy,
                        label = stringResource(R.string.drop_copy_dock),
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("drop_zone_copy"),
                    )
                    DockZoneTile(
                        controller = controller,
                        target = DropTarget.StarDock,
                        icon = Icons.Rounded.StarOutline,
                        label = stringResource(R.string.drop_star_toggle),
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("drop_zone_star"),
                    )
                    DockZoneTile(
                        controller = controller,
                        target = DropTarget.TrashDock,
                        icon = Icons.Rounded.DeleteOutline,
                        label = stringResource(R.string.drop_move_trash),
                        accentColor = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("drop_zone_trash"),
                    )
                }
            }
        }

        // Floating Elevated Ghost Card tracking pointer position
        if (controller.isDragging && controller.draggedItems.isNotEmpty()) {
            val localPos = overlayCoords?.takeIf { it.isAttached }?.let { coords ->
                controller.pointerInRoot - coords.positionInRoot()
            } ?: controller.pointerInRoot
            val primaryItem = controller.draggedItems.first()
            val count = controller.draggedItems.size
            val hovered = controller.hoveredTarget

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (localPos.x - 110.dp.toPx()).roundToInt(),
                            y = (localPos.y - 68.dp.toPx()).roundToInt(),
                        )
                    },
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 18.dp,
                    tonalElevation = 6.dp,
                    border = BorderStroke(
                        width = 2.dp,
                        color = when (hovered) {
                            is DropTarget.TrashDock -> MaterialTheme.colorScheme.error
                            is DropTarget.StarDock -> MaterialTheme.colorScheme.secondary
                            null -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.primary
                        },
                    ),
                    modifier = Modifier.widthIn(min = 180.dp, max = 250.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .background(
                                        color = fileTypeAccent(primaryItem.type).copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(10.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = fileTypeIcon(primaryItem.type),
                                    contentDescription = null,
                                    tint = fileTypeAccent(primaryItem.type),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = primaryItem.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (count > 1) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = "+${count - 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }

                        if (hovered != null) {
                            val hintText = when (hovered) {
                                is DropTarget.FolderTarget -> "Drop into ${hovered.folderName} (Move / Copy / Cut)"
                                DropTarget.MoveUpDock -> "Move to Parent Folder"
                                DropTarget.CutDock -> "Cut to Clipboard"
                                DropTarget.CopyDock -> "Copy to Clipboard"
                                DropTarget.StarDock -> "Toggle Star"
                                DropTarget.TrashDock -> "Move to Trash"
                            }
                            val hintColor = when (hovered) {
                                DropTarget.TrashDock -> MaterialTheme.colorScheme.error
                                DropTarget.CopyDock -> MaterialTheme.colorScheme.tertiary
                                DropTarget.CutDock, DropTarget.StarDock -> MaterialTheme.colorScheme.secondary
                                else -> MaterialTheme.colorScheme.primary
                            }
                            Text(
                                text = hintText,
                                style = MaterialTheme.typography.labelMedium,
                                color = hintColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockZoneTile(
    controller: DragDropController,
    target: DropTarget,
    icon: ImageVector,
    label: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    RegisterDropTargetEffect(target = target)
    val isHovered = controller.isTargetHovered(target.key)
    val scale by animateFloatAsState(
        targetValue = if (isHovered) 1.05f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dock_scale",
    )

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isHovered) accentColor.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isHovered) 2.dp else 1.dp,
            color = if (isHovered) accentColor else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier
            .scale(scale)
            .dropTargetBounds(controller, target),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isHovered) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (isHovered) accentColor else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (isHovered) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
