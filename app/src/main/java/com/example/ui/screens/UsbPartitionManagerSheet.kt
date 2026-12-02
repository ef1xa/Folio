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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.formatFileSize
import com.example.usb.PartitionScheme
import com.example.usb.UsbDiskInspection
import com.example.usb.UsbFilesystem
import com.example.usb.UsbFormatMode
import com.example.usb.UsbFormatProgress
import com.example.usb.UsbHardwareDeviceInfo
import com.example.usb.UsbPartitionDraft

private val PartitionSegmentColors = listOf(
    Color(0xFF2563EB),
    Color(0xFF0D9488),
    Color(0xFFD97706),
    Color(0xFF7C3AED),
    Color(0xFFDB2777),
    Color(0xFF059669),
    Color(0xFFEA580C),
    Color(0xFF4F46E5),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsbPartitionManagerScreen(
    hardwareDevices: List<UsbHardwareDeviceInfo>,
    inspection: UsbDiskInspection?,
    isInspecting: Boolean,
    formatProgress: UsbFormatProgress?,
    completedSummary: String?,
    errorMessage: String?,
    onClose: () -> Unit,
    onRefreshHardware: () -> Unit,
    onRequestUsbPermission: (UsbHardwareDeviceInfo) -> Unit,
    onInspectDevice: (Int) -> Unit,
    onStartPartitionAndFormat: (
        deviceId: Int,
        scheme: PartitionScheme,
        drafts: List<UsbPartitionDraft>,
        mode: UsbFormatMode,
    ) -> Unit,
    onCancelFormat: () -> Unit,
    onDismissCompleted: () -> Unit,
    onDismissError: () -> Unit,
) {
    BackHandler(enabled = formatProgress == null) { onClose() }

    var selectedScheme by remember { mutableStateOf(PartitionScheme.MBR) }
    val drafts = remember { mutableStateListOf<UsbPartitionDraft>() }
    var confirmFormatDialog by remember { mutableStateOf(false) }

    LaunchedEffect(inspection?.hardware?.deviceId, inspection?.totalBytes) {
        val info = inspection ?: return@LaunchedEffect
        val totalMb = ((info.totalBytes / (1024L * 1024L)) - 2L).coerceAtLeast(64L)
        selectedScheme = if (info.detectedScheme.equals("GPT", ignoreCase = true) || info.totalBytes > 2_000_000_000_000L) {
            PartitionScheme.GPT
        } else {
            PartitionScheme.MBR
        }
        drafts.clear()
        if (info.partitions.isNotEmpty()) {
            info.partitions.take(if (selectedScheme == PartitionScheme.MBR) 4 else 8).forEachIndexed { idx, existing ->
                val fs = when {
                    existing.detectedFilesystem.contains("FAT32", ignoreCase = true) -> UsbFilesystem.FAT32
                    existing.detectedFilesystem.contains("NTFS", ignoreCase = true) -> UsbFilesystem.NTFS
                    else -> UsbFilesystem.EXFAT
                }
                val partMb = (existing.sizeBytes / (1024L * 1024L)).coerceIn(64L, totalMb)
                drafts.add(
                    UsbPartitionDraft(
                        label = existing.label.ifBlank { "USB_${idx + 1}" },
                        filesystem = fs,
                        sizeMegabytes = partMb,
                    )
                )
            }
        } else {
            drafts.add(
                UsbPartitionDraft(
                    label = "FOLIO_USB",
                    filesystem = UsbFilesystem.EXFAT,
                    sizeMegabytes = totalMb,
                )
            )
        }
    }

    val maxUsableMb = remember(inspection?.totalBytes) {
        val bytes = inspection?.totalBytes ?: 0L
        ((bytes / (1024L * 1024L)) - 2L).coerceAtLeast(64L)
    }
    val allocatedMb = drafts.sumOf { it.sizeMegabytes }
    val unallocatedMb = (maxUsableMb - allocatedMb).coerceAtLeast(0L)
    val maxPartitionsForScheme = if (selectedScheme == PartitionScheme.MBR) 4 else 8

    LaunchedEffect(selectedScheme) {
        while (drafts.size > maxPartitionsForScheme) {
            drafts.removeAt(drafts.lastIndex)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = { if (formatProgress == null) onClose() },
                        modifier = Modifier.testTag("close_partition_manager_button"),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close Format Manager")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "USB Format Manager",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Quick Format · FAT32, exFAT & NTFS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefreshHardware,
                        enabled = formatProgress == null && !isInspecting,
                        modifier = Modifier.testTag("refresh_usb_hardware_button"),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Scan USB drive")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("usb_partition_manager_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 1. Connected USB Drive Card
            item(key = "usb_hw_section") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Usb,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "Connected USB Drive",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        if (hardwareDevices.isEmpty()) {
                            Text(
                                text = "Plug in a USB-C / OTG flash drive and tap Refresh to inspect and quick format it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(
                                onClick = onRefreshHardware,
                                modifier = Modifier.testTag("scan_usb_hw_empty_button"),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scan USB Port")
                            }
                        } else {
                            hardwareDevices.forEach { hw ->
                                val isSelected = inspection?.hardware?.deviceId == hw.deviceId
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Memory,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = hw.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (isSelected && inspection != null) {
                                                Text(
                                                    text = "${formatFileSize(inspection.totalBytes)} · ${inspection.detectedScheme}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        if (!hw.hasPermission) {
                                            Button(
                                                onClick = { onRequestUsbPermission(hw) },
                                                modifier = Modifier.testTag("grant_usb_hw_permission_${hw.deviceId}"),
                                            ) {
                                                Text("Grant Access")
                                            }
                                        } else {
                                            FilledTonalButton(
                                                onClick = { onInspectDevice(hw.deviceId) },
                                                enabled = !isInspecting,
                                                modifier = Modifier.testTag("inspect_usb_hw_${hw.deviceId}"),
                                            ) {
                                                Text(if (isSelected) "Re-Read" else "Inspect")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (isInspecting) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "Reading USB drive layout…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Partition Bar & Scheme Card
            if (inspection != null) {
                item(key = "disk_layout_card") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            // Visual Proportional Partition Layout Bar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(26.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                drafts.forEachIndexed { idx, draft ->
                                    val weight = (draft.sizeMegabytes.toFloat() / maxUsableMb.toFloat()).coerceAtLeast(0.05f)
                                    Box(
                                        modifier = Modifier
                                            .weight(weight)
                                            .fillMaxHeight()
                                            .background(PartitionSegmentColors[idx % PartitionSegmentColors.size]),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = draft.filesystem.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Clip,
                                        )
                                    }
                                }
                                if (unallocatedMb > 32L) {
                                    val freeWeight = (unallocatedMb.toFloat() / maxUsableMb.toFloat()).coerceAtLeast(0.03f)
                                    Box(
                                        modifier = Modifier
                                            .weight(freeWeight)
                                            .fillMaxHeight()
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Used: ${formatFileSize(allocatedMb * 1024L * 1024L)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "Free: ${formatFileSize(unallocatedMb * 1024L * 1024L)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Table",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                PartitionScheme.entries.forEach { scheme ->
                                    FilterChip(
                                        selected = selectedScheme == scheme,
                                        onClick = { selectedScheme = scheme },
                                        label = { Text(scheme.label) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("scheme_chip_${scheme.name.lowercase()}"),
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Partitions Header
                item(key = "partition_plan_header") {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Partitions (${drafts.size}/$maxPartitionsForScheme)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(
                                onClick = {
                                    drafts.clear()
                                    drafts.add(
                                        UsbPartitionDraft(
                                            label = "FOLIO_USB",
                                            filesystem = UsbFilesystem.EXFAT,
                                            sizeMegabytes = maxUsableMb,
                                        )
                                    )
                                },
                                modifier = Modifier.testTag("reset_single_partition_button"),
                            ) {
                                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Single")
                            }
                            if (drafts.size < maxPartitionsForScheme) {
                                FilledTonalButton(
                                    onClick = {
                                        if (unallocatedMb >= 128L) {
                                            drafts.add(
                                                UsbPartitionDraft(
                                                    label = "USB_${drafts.size + 1}",
                                                    filesystem = UsbFilesystem.EXFAT,
                                                    sizeMegabytes = unallocatedMb,
                                                )
                                            )
                                        } else {
                                            val largestIdx = drafts.indices.maxByOrNull { drafts[it].sizeMegabytes } ?: 0
                                            val largest = drafts[largestIdx]
                                            if (largest.sizeMegabytes >= 256L) {
                                                val half = largest.sizeMegabytes / 2L
                                                drafts[largestIdx] = largest.copy(sizeMegabytes = half)
                                                drafts.add(
                                                    UsbPartitionDraft(
                                                        label = "USB_${drafts.size + 1}",
                                                        filesystem = UsbFilesystem.FAT32,
                                                        sizeMegabytes = largest.sizeMegabytes - half,
                                                    )
                                                )
                                            }
                                        }
                                    },
                                    modifier = Modifier.testTag("add_partition_button"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Add")
                                }
                            }
                        }
                    }
                }

                // 4. Editable Partition Cards (Label, FAT32/exFAT/NTFS, Size)
                itemsIndexed(drafts, key = { _, item -> item.id }) { idx, draft ->
                    val otherAllocated = drafts.filterIndexed { i, _ -> i != idx }.sumOf { it.sizeMegabytes }
                    val maxForThis = (maxUsableMb - otherAllocated).coerceAtLeast(64L)
                    val color = PartitionSegmentColors[idx % PartitionSegmentColors.size]

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxWidth()
                            .testTag("partition_card_$idx"),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(color),
                                    )
                                    Text(
                                        text = "Partition ${idx + 1}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "· ${formatFileSize(draft.sizeMegabytes * 1024L * 1024L)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                if (drafts.size > 1) {
                                    IconButton(
                                        onClick = { drafts.removeAt(idx) },
                                        modifier = Modifier.testTag("delete_partition_$idx"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete Partition ${idx + 1}",
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = draft.label,
                                onValueChange = { newLabel ->
                                    drafts[idx] = draft.copy(label = newLabel.take(15))
                                },
                                singleLine = true,
                                label = { Text("Label") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("partition_label_input_$idx"),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                UsbFilesystem.entries.forEach { fs ->
                                    FilterChip(
                                        selected = draft.filesystem == fs,
                                        onClick = { drafts[idx] = draft.copy(filesystem = fs) },
                                        label = { Text(fs.label) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("fs_chip_${idx}_${fs.name.lowercase()}"),
                                    )
                                }
                            }

                            if (drafts.size > 1 || unallocatedMb > 32L) {
                                Column {
                                    Slider(
                                        value = draft.sizeMegabytes.coerceIn(64L, maxForThis).toFloat(),
                                        onValueChange = { value ->
                                            drafts[idx] = draft.copy(sizeMegabytes = value.toLong().coerceIn(64L, maxForThis))
                                        },
                                        valueRange = 64f..maxForThis.coerceAtLeast(65L).toFloat(),
                                        modifier = Modifier.testTag("partition_size_slider_$idx"),
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        TextButton(
                                            onClick = { drafts[idx] = draft.copy(sizeMegabytes = (maxForThis / 2L).coerceAtLeast(64L)) },
                                        ) {
                                            Text("50%")
                                        }
                                        Spacer(modifier = Modifier.weight(1f))
                                        TextButton(
                                            onClick = { drafts[idx] = draft.copy(sizeMegabytes = maxForThis) },
                                        ) {
                                            Text("Fill Max")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 5. Primary Quick Format Action Button
                item(key = "quick_format_action") {
                    Button(
                        onClick = { confirmFormatDialog = true },
                        enabled = drafts.isNotEmpty() && formatProgress == null,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .widthIn(max = 680.dp)
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("apply_partition_format_button"),
                    ) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Quick Format USB Drive")
                    }
                }
            }
        }
    }

    // Confirmation Dialog
    if (confirmFormatDialog && inspection != null) {
        AlertDialog(
            onDismissRequest = { confirmFormatDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text("Quick Format USB Drive?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "All data on \"${inspection.hardware.displayName}\" (${formatFileSize(inspection.totalBytes)}) will be permanently erased.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = "Partition Table: ${selectedScheme.label}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    drafts.forEachIndexed { idx, d ->
                        Text(
                            text = "• #${idx + 1}: \"${d.label.ifBlank { "USB_${idx + 1}" }}\" — ${d.filesystem.label} (${formatFileSize(d.sizeMegabytes * 1024L * 1024L)})",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmFormatDialog = false
                        onStartPartitionAndFormat(
                            inspection.hardware.deviceId,
                            selectedScheme,
                            drafts.toList(),
                            UsbFormatMode.QUICK_FORMAT,
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_execute_usb_format"),
                ) {
                    Text("Quick Format")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmFormatDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    // Progress Dialog
    formatProgress?.let { prog ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(text = prog.stageTitle, style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = prog.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "Keep the USB drive connected until formatting completes.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = onCancelFormat,
                    modifier = Modifier.testTag("cancel_usb_format_button"),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    // Completion Dialog
    completedSummary?.let { summary ->
        AlertDialog(
            onDismissRequest = onDismissCompleted,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            },
            title = { Text("Quick Format Complete") },
            text = {
                Text(
                    text = "$summary\n\nUnplug and reconnect your USB drive so Android mounts the formatted partition(s).",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDismissCompleted()
                        onClose()
                    },
                    modifier = Modifier.testTag("usb_format_done_button"),
                ) {
                    Text("Done")
                }
            },
        )
    }

    // Error Dialog
    errorMessage?.let { err ->
        AlertDialog(
            onDismissRequest = onDismissError,
            icon = {
                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            },
            title = { Text("USB Format Failed") },
            text = { Text(err, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(onClick = onDismissError) {
                    Text("OK")
                }
            },
        )
    }
}
