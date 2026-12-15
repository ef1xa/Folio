package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.RootAvailability
import com.example.data.RootStatus

@Composable
fun RootSettingsSubmenu(
    rootModeEnabled: Boolean,
    rootStatus: RootStatus,
    isCheckingRoot: Boolean,
    onToggleRootMode: (Boolean) -> Unit,
    onTestRootAccess: () -> Unit,
    onOpenRootDrive: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxSize()
            .testTag("root_settings_submenu"),
    ) {
        // 1. Safety Warning Card
        item(key = "root_safety_warning") {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .testTag("root_warning_card"),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = "Root safety warning",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Use With Caution (Superuser / uid=0)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = "Advanced system access for rooted devices only",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                            )
                        }
                    }

                    Text(
                        text = "Root Explorer grants unrestricted superuser access to /, /system, /vendor, and /data. Modifying, moving, or deleting system files—or setting incorrect permissions (chmod/chown)—can cause app crashes, bootloops, or permanent data loss.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        text = "Deletions inside Root (/) are permanent and bypass the Recycle Bin. Always double-check paths and back up important files before making changes.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }

        // 2. Root Access Controls
        item(key = "root_access_controls") {
            SettingsSectionCard(
                icon = Icons.Rounded.AdminPanelSettings,
                title = "Superuser Access",
                subtitle = "Mount Root (/) in the Files drive bar via su",
            ) {
                val (statusLabel, statusBg, statusFg) = when {
                    isCheckingRoot -> Triple(
                        "Checking su…",
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    rootStatus.availability == RootAvailability.GRANTED -> Triple(
                        "Granted · ${rootStatus.managerName ?: "Superuser"} (uid=0)",
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    rootStatus.availability == RootAvailability.DENIED -> Triple(
                        "Denied by Superuser",
                        MaterialTheme.colorScheme.errorContainer,
                        MaterialTheme.colorScheme.onErrorContainer,
                    )
                    rootStatus.availability == RootAvailability.NOT_ROOTED -> Triple(
                        "Not Rooted (no su found)",
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> Triple(
                        "Not Checked",
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = statusBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_root_status_banner"),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (isCheckingRoot) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = statusFg,
                                )
                            }
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = statusFg,
                            )
                        }
                        val detail = rootStatus.suVersion?.let { "su: $it" }
                            ?: rootStatus.errorMessage
                            ?: "Supports Magisk, KernelSU, APatch, and SuperSU"
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = statusFg.copy(alpha = 0.85f),
                        )
                    }
                }

                SettingsSwitchRow(
                    title = "Enable Root Explorer",
                    subtitle = if (rootModeEnabled && rootStatus.isGranted) {
                        "Root (/) drive is active in Files with full su access and chmod/chown tools"
                    } else {
                        "Request superuser (su) permission to mount Root (/) in the Files drive bar"
                    },
                    checked = rootModeEnabled,
                    enabled = !isCheckingRoot,
                    onCheckedChange = onToggleRootMode,
                    testTagName = "settings_root_mode_switch",
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onTestRootAccess,
                        enabled = !isCheckingRoot,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_test_root_button"),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test Root", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (rootModeEnabled && rootStatus.isGranted) {
                        FilledTonalButton(
                            onClick = onOpenRootDrive,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_open_root_button"),
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Browse /", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // 3. Usage Instructions Card
        item(key = "root_usage_instructions") {
            SettingsSectionCard(
                icon = Icons.Rounded.Info,
                title = "Instructions for Use",
                subtitle = "Step-by-step guide for safe root file management",
            ) {
                RootInstructionStep(
                    number = "1",
                    title = "Approve Superuser Prompt",
                    body = "Enable Root Explorer above and allow Folio in Magisk, KernelSU, APatch, or SuperSU. Use Test Root if you previously denied permission.",
                )
                RootInstructionStep(
                    number = "2",
                    title = "Switch to Root (/) in Files",
                    body = "Tap the Root (/) chip in the Files tab drive bar. Folio remembers your last opened folder per drive so you can copy between Internal Storage and Root without losing your place.",
                )
                RootInstructionStep(
                    number = "3",
                    title = "Remount Partitions (R/O ↔ R/W)",
                    body = "Use the mount banner at the top of a root directory to toggle Read-Only / Read-Write when editing writable partitions. Dynamic or EROFS system partitions on newer Android builds may remain read-only by kernel design.",
                )
                RootInstructionStep(
                    number = "4",
                    title = "Edit Permissions & Ownership",
                    body = "Open any file or folder's 3-dot menu and choose Permissions (chmod / chown) to inspect or update octal modes (e.g. 0644, 0755) and owner:group.",
                )
                RootInstructionStep(
                    number = "5",
                    title = "Turn Off When Finished",
                    body = "Toggle Root Explorer off here when you are done with system edits to hide Root (/) from the drive bar and avoid accidental system changes.",
                )
            }
        }
    }
}

@Composable
private fun RootInstructionStep(
    number: String,
    title: String,
    body: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
