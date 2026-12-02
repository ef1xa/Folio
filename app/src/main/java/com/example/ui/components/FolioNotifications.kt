package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private enum class FolioNotificationTone {
    INFO,
    DELETE,
    USB,
    ERROR,
}

private fun classifyNotificationTone(message: String): FolioNotificationTone {
    val lower = message.lowercase()
    return when {
        lower.contains("failed") ||
            lower.contains("could not") ||
            lower.contains("unable") ||
            lower.contains("error") ||
            lower.contains("cancelled") ||
            lower.contains("not mounted") -> FolioNotificationTone.ERROR
        lower.contains("deleted") ||
            lower.contains("trash") ||
            lower.contains("recycle bin") ||
            lower.contains("erased") ||
            lower.contains("cleared") -> FolioNotificationTone.DELETE
        lower.contains("usb") ||
            lower.contains("mounted") ||
            lower.contains("formatted") -> FolioNotificationTone.USB
        else -> FolioNotificationTone.INFO
    }
}

@Composable
fun FolioNotificationHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    SnackbarHost(
        hostState = hostState,
        modifier = modifier.fillMaxWidth(),
    ) { snackbarData ->
        FolioNotificationCard(data = snackbarData)
    }
}

@Composable
private fun FolioNotificationCard(
    data: SnackbarData,
    modifier: Modifier = Modifier,
) {
    val message = data.visuals.message
    val actionLabel = data.visuals.actionLabel
    val tone = classifyNotificationTone(message)

    val accentColor: Color
    val icon: ImageVector
    when (tone) {
        FolioNotificationTone.ERROR -> {
            accentColor = MaterialTheme.colorScheme.error
            icon = Icons.Rounded.ErrorOutline
        }
        FolioNotificationTone.DELETE -> {
            accentColor = MaterialTheme.colorScheme.error
            icon = Icons.Rounded.DeleteOutline
        }
        FolioNotificationTone.USB -> {
            accentColor = MaterialTheme.colorScheme.tertiary
            icon = Icons.Rounded.Usb
        }
        FolioNotificationTone.INFO -> {
            accentColor = MaterialTheme.colorScheme.primary
            icon = Icons.Rounded.CheckCircle
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.25.dp, accentColor.copy(alpha = 0.55f)),
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("folio_notification_banner"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                if (actionLabel != null) {
                    TextButton(
                        onClick = { data.performAction() },
                        modifier = Modifier.testTag("folio_notification_action"),
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                IconButton(
                    onClick = { data.dismiss() },
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("folio_notification_dismiss"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss notification",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
}
