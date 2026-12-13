package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.RootFilePermissions
import com.example.model.FileItem

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RootPermissionsDialog(
    item: FileItem,
    loadPermissions: suspend (String) -> Result<RootFilePermissions>,
    onDismiss: () -> Unit,
    onApply: (octalMode: String, owner: String, group: String, recursive: Boolean) -> Unit,
) {
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var modeBits by remember { mutableIntStateOf(if (item.isDirectory) 0b000_111_101_101 else 0b000_110_100_100) }
    var owner by remember { mutableStateOf("root") }
    var group by remember { mutableStateOf("root") }
    var seLinuxContext by remember { mutableStateOf<String?>(null) }
    var recursive by remember { mutableStateOf(false) }

    LaunchedEffect(item.path) {
        isLoading = true
        loadError = null
        loadPermissions(item.path)
            .onSuccess { perms ->
                val parsed = perms.octal.toIntOrNull(8)
                if (parsed != null) modeBits = parsed and 0xFFF
                owner = perms.owner
                group = perms.group
                seLinuxContext = perms.seLinuxContext
                isLoading = false
            }
            .onFailure { err ->
                loadError = err.message ?: "Unable to read current permissions"
                isLoading = false
            }
    }

    val octalString = remember(modeBits) {
        val special = (modeBits shr 9) and 7
        val u = (modeBits shr 6) and 7
        val g = (modeBits shr 3) and 7
        val o = modeBits and 7
        "$special$u$g$o"
    }

    val symbolicString = remember(modeBits, item.isDirectory) {
        buildString {
            append(if (item.isDirectory) 'd' else '-')
            append(if ((modeBits and 0x100) != 0) 'r' else '-')
            append(if ((modeBits and 0x080) != 0) 'w' else '-')
            append(
                when {
                    (modeBits and 0x800) != 0 && (modeBits and 0x040) != 0 -> 's'
                    (modeBits and 0x800) != 0 -> 'S'
                    (modeBits and 0x040) != 0 -> 'x'
                    else -> '-'
                }
            )
            append(if ((modeBits and 0x020) != 0) 'r' else '-')
            append(if ((modeBits and 0x010) != 0) 'w' else '-')
            append(
                when {
                    (modeBits and 0x400) != 0 && (modeBits and 0x008) != 0 -> 's'
                    (modeBits and 0x400) != 0 -> 'S'
                    (modeBits and 0x008) != 0 -> 'x'
                    else -> '-'
                }
            )
            append(if ((modeBits and 0x004) != 0) 'r' else '-')
            append(if ((modeBits and 0x002) != 0) 'w' else '-')
            append(
                when {
                    (modeBits and 0x200) != 0 && (modeBits and 0x001) != 0 -> 't'
                    (modeBits and 0x200) != 0 -> 'T'
                    (modeBits and 0x001) != 0 -> 'x'
                    else -> '-'
                }
            )
        }
    }

    fun toggleBit(mask: Int) {
        modeBits = modeBits xor mask
    }

    val presets = remember {
        listOf(
            "0644" to "rw-r--r--",
            "0755" to "rwxr-xr-x",
            "0600" to "rw-------",
            "0700" to "rwx------",
            "0666" to "rw-rw-rw-",
            "0777" to "rwxrwxrwx",
        )
    }

    FolioOperationDialog(
        onDismissRequest = onDismiss,
        title = "Permissions & Owner",
        categoryLabel = "Superuser (chmod / chown)",
        subtitle = item.path,
        icon = Icons.Rounded.AdminPanelSettings,
        accent = MaterialTheme.colorScheme.error,
        footer = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    onApply(octalString, owner.trim(), group.trim(), recursive && item.isDirectory)
                    onDismiss()
                },
                enabled = !isLoading,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.testTag("root_permissions_apply_button"),
            ) {
                Text("Apply ($octalString)")
            }
        },
    ) {
        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Text("Reading mode via su…", style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!loadError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = loadError ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                // Live octal & symbolic summary card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = symbolicString,
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                            ) {
                                Text(
                                    text = octalString,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                )
                            }
                        }
                        seLinuxContext?.let { ctx ->
                            Text(
                                text = "SELinux: $ctx",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Quick presets
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FolioSectionLabel("Quick Presets")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        presets.forEach { (octal, _) ->
                            val selected = octalString == octal
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    octal.toIntOrNull(8)?.let { modeBits = it }
                                },
                                label = {
                                    Text(
                                        text = octal,
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                },
                                modifier = Modifier.testTag("chmod_preset_$octal"),
                            )
                        }
                    }
                }

                // Permission Matrix
                FolioDialogSectionCard {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Scope",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1.2f),
                            )
                            Text("Read", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            Text("Write", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            Text("Exec", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PermissionMatrixRow(
                            label = "Owner",
                            read = (modeBits and 0x100) != 0,
                            write = (modeBits and 0x080) != 0,
                            exec = (modeBits and 0x040) != 0,
                            onToggleRead = { toggleBit(0x100) },
                            onToggleWrite = { toggleBit(0x080) },
                            onToggleExec = { toggleBit(0x040) },
                        )
                        PermissionMatrixRow(
                            label = "Group",
                            read = (modeBits and 0x020) != 0,
                            write = (modeBits and 0x010) != 0,
                            exec = (modeBits and 0x008) != 0,
                            onToggleRead = { toggleBit(0x020) },
                            onToggleWrite = { toggleBit(0x010) },
                            onToggleExec = { toggleBit(0x008) },
                        )
                        PermissionMatrixRow(
                            label = "Other",
                            read = (modeBits and 0x004) != 0,
                            write = (modeBits and 0x002) != 0,
                            exec = (modeBits and 0x001) != 0,
                            onToggleRead = { toggleBit(0x004) },
                            onToggleWrite = { toggleBit(0x002) },
                            onToggleExec = { toggleBit(0x001) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PermissionMatrixRow(
                            label = "Special",
                            read = (modeBits and 0x800) != 0,
                            write = (modeBits and 0x400) != 0,
                            exec = (modeBits and 0x200) != 0,
                            readTag = "SUID",
                            writeTag = "SGID",
                            execTag = "Sticky",
                            onToggleRead = { toggleBit(0x800) },
                            onToggleWrite = { toggleBit(0x400) },
                            onToggleExec = { toggleBit(0x200) },
                        )
                    }
                }

                // Ownership inputs
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = owner,
                        onValueChange = { owner = it },
                        singleLine = true,
                        label = { Text("Owner (uid)") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("root_owner_input"),
                    )
                    OutlinedTextField(
                        value = group,
                        onValueChange = { group = it },
                        singleLine = true,
                        label = { Text("Group (gid)") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("root_group_input"),
                    )
                }

                if (item.isDirectory) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Apply recursively",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "Apply chmod & chown to all files inside this folder",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = recursive,
                            onCheckedChange = { recursive = it },
                            modifier = Modifier.testTag("root_permissions_recursive_switch"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionMatrixRow(
    label: String,
    read: Boolean,
    write: Boolean,
    exec: Boolean,
    onToggleRead: () -> Unit,
    onToggleWrite: () -> Unit,
    onToggleExec: () -> Unit,
    readTag: String? = null,
    writeTag: String? = null,
    execTag: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1.2f),
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = read, onCheckedChange = { onToggleRead() })
                if (readTag != null) Text(readTag, style = MaterialTheme.typography.labelSmall)
            }
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = write, onCheckedChange = { onToggleWrite() })
                if (writeTag != null) Text(writeTag, style = MaterialTheme.typography.labelSmall)
            }
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = exec, onCheckedChange = { onToggleExec() })
                if (execTag != null) Text(execTag, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
