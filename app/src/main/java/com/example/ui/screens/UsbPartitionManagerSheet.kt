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
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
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
import com.example.model.StorageDrive
import com.example.model.formatFileSize
import com.example.usb.PartitionScheme
import com.example.usb.UsbDiskInspection
import com.example.usb.UsbFilesystem
import com.example.usb.UsbFormatMode
import com.example.usb.UsbFormatProgress
import com.example.usb.UsbHardwareDeviceInfo
import com.example.usb.UsbPartitionDraft

private val PartitionSegmentColors = listOf(
    Color(0xFF2563EB), // Cobalt Blue
    Color(0xFF0D9488), // Teal
    Color(0xFFD97706), // Amber
    Color(0xFF7C3AED), // Violet
    Color(0xFFDB2777), // Rose
    Color(0xFF059669), // Emerald
    Color(0xFFEA580C), // Orange
    Color(0xFF4F46E5), // Indigo
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsbPartitionManagerScreen(
    hardwareDevices: List<UsbHardwareDeviceInfo>,
    mountedUsbDrives: List<StorageDrive>,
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
    onQuickEraseMountedDrive: (StorageDrive) -> Unit,
    onOpenSystemStorageSettings: () -> Unit,
    onCancelFormat: () -> Unit,
    onDismissCompleted: () -> Unit,
    onDismissError: () -> Unit,
) {
    BackHandler(enabled = formatProgress == null) { onClose() }

    var selectedScheme by remember { mutableStateOf(PartitionScheme.MBR) }
    var selectedMode by remember { mutableStateOf(UsbFormatMode.QUICK_FORMAT) }
    val drafts = remember { mutableStateListOf<UsbPartitionDraft>() }
    var confirmFormatDialog by remember { mutableStateOf(false) }
    var confirmQuickEraseDrive by remember { mutableStateOf<StorageDrive?>(null) }

    // Seed initial partition layout whenever a new USB disk inspection arrives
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

    // Trim excess partitions if switching from GPT (>4) to MBR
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
                        Icon(Icons.Rounded.Close, contentDescription = "Close Partition Manager")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "USB Partition & Format Manager",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "MBR / GPT · FAT32, exFAT & NTFS",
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
                        Icon(Icons.Rounded.Refresh, contentDescription = "Scan USB hardware")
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
            // 1. Hardware Device Detection & Permission Card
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
                                text = "Connected USB Block Devices",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        if (hardwareDevices.isEmpty()) {
                            Text(
                                text = "No USB Mass Storage hardware detected. Plug in a USB-C / OTG flash drive and tap Refresh.",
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
                                            Text(
                                                text = "VID: 0x${hw.vendorId.toString(16).uppercase()} · PID: 0x${hw.productId.toString(16).uppercase()}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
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
                                                Text(if (isSelected) "Re-Read Disk" else "Inspect Disk")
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
                                    text = "Reading USB block geometry and partition table…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Current Inspected Disk + Visual Partition Bar + Scheme Selector
            if (inspection != null) {
                item(key = "disk_summary_card") {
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
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = listOf(inspection.scsiVendor, inspection.scsiProduct)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" ")
                                            .ifBlank { inspection.hardware.displayName },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "${formatFileSize(inspection.totalBytes)} · ${inspection.blockSize}B sectors · Current: ${inspection.detectedScheme}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            // Current on-disk partitions summary
                            if (inspection.partitions.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Detected On-Disk Partitions (${inspection.partitions.size})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    inspection.partitions.forEach { p ->
                                        Text(
                                            text = "#${p.index}  ${p.label} · ${p.detectedFilesystem} · ${formatFileSize(p.sizeBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            // Visual Proportional Partition Layout Bar
                            Text(
                                text = "Planned Partition Layout",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(26.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                drafts.forEachIndexed { idx, draft ->
                                    val weight = (draft.sizeMegabytes.toFloat() / maxUsableMb.toFloat()).coerceAtLeast(0.04f)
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
                                    text = "Allocated: ${formatFileSize(allocatedMb * 1024L * 1024L)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "Unallocated: ${formatFileSize(unallocatedMb * 1024L * 1024L)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            // Partition Table Scheme Selector (MBR vs GPT)
                            Text(
                                text = "Partition Table Scheme",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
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
                            Text(
                                text = selectedScheme.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // 3. Editable Partition Plan Cards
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
                                Text("Single Full")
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
                                            // Split the largest existing partition in half so user can always add a partition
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
                                label = { Text("Volume Label") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("partition_label_input_$idx"),
                            )

                            // Filesystem selector: FAT32 / exFAT / NTFS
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
                            Text(
                                text = draft.filesystem.maxSingleFileHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            // Partition size slider & quick-size presets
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
                                    if (maxForThis >= 4096L) {
                                        TextButton(
                                            onClick = { drafts[idx] = draft.copy(sizeMegabytes = 4096L) },
                                        ) {
                                            Text("4 GB")
                                        }
                                    }
                                    if (maxForThis >= 16384L) {
                                        TextButton(
                                            onClick = { drafts[idx] = draft.copy(sizeMegabytes = 16384L) },
                                        ) {
                                            Text("16 GB")
                                        }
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

                // 4. Format Mode (Quick Format vs Full Format) & Apply Button
                item(key = "format_mode_section") {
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
                            Text(
                                text = "Format Method",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            UsbFormatMode.entries.forEach { mode ->
                                val selected = selectedMode == mode
                                Surface(
                                    onClick = { selectedMode = mode },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("format_mode_${mode.name.lowercase()}"),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = mode.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = { confirmFormatDialog = true },
                                enabled = drafts.isNotEmpty() && formatProgress == null,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("apply_partition_format_button"),
                            ) {
                                Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Partition & ${selectedMode.label} USB Drive")
                            }
                        }
                    }
                }
            }

            // 5. Quick Erase Files Only (Keep Current Filesystem) + System Storage Settings
            item(key = "quick_erase_files_section") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Quick Erase (Keep Current Filesystem)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            text = "Want to delete all files immediately without changing partitions or unplugging the drive?",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        mountedUsbDrives.filter { it.isDirectlyAccessible }.forEach { drive ->
                            OutlinedButton(
                                onClick = { confirmQuickEraseDrive = drive },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("quick_erase_files_${drive.id}"),
                            ) {
                                Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Quick Erase All Files on \"${drive.label}\"")
                            }
                        }
                        TextButton(
                            onClick = onOpenSystemStorageSettings,
                            modifier = Modifier.testTag("open_android_storage_settings_button"),
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Android Storage Settings")
                        }
                    }
                }
            }
        }
    }

    // Confirmation before destructive partition + format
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
            title = { Text("Confirm ${selectedMode.label}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "ALL DATA on \"${inspection.hardware.displayName}\" (${formatFileSize(inspection.totalBytes)}) will be permanently erased.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = "Partition Table: ${selectedScheme.label}  ·  Mode: ${selectedMode.label}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    drafts.forEachIndexed { idx, d ->
                        Text(
                            text = "• #${idx + 1}: \"${d.label.ifBlank { "USB_${idx + 1}" }}\" — ${d.filesystem.label} (${formatFileSize(d.sizeMegabytes * 1024L * 1024L)})",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (selectedMode == UsbFormatMode.FULL_FORMAT) {
                        Text(
                            text = "Full Format zero-fills every sector and may take several minutes on 16–64 GB drives. Do not unplug while formatting.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            selectedMode,
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_execute_usb_format"),
                ) {
                    Text("Erase & Format")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmFormatDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    // Confirmation for Quick Erase Files Only
    confirmQuickEraseDrive?.let { drive ->
        AlertDialog(
            onDismissRequest = { confirmQuickEraseDrive = null },
            icon = {
                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            },
            title = { Text("Quick Erase \"${drive.label}\"?") },
            text = {
                Text("This permanently deletes every file and folder on \"${drive.label}\" while keeping its existing filesystem intact.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmQuickEraseDrive = null
                        onQuickEraseMountedDrive(drive)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Erase Files")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmQuickEraseDrive = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    // Live Format Progress Dialog
    formatProgress?.let { prog ->
        AlertDialog(
            onDismissRequest = {},
            title = {
                Text(
                    text = prog.stageTitle,
                    style = MaterialTheme.typography.titleMedium,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = prog.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (prog.isIndeterminate) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(
                            progress = { prog.fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${formatFileSize(prog.bytesProcessed)} / ${formatFileSize(prog.totalBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                            )
                            val pct = (prog.fraction * 100f).toInt()
                            val speedLabel = if (prog.speedBytesPerSec > 0L) {
                                "${formatFileSize(prog.speedBytesPerSec)}/s · $pct%"
                            } else {
                                "$pct%"
                            }
                            Text(
                                text = speedLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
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
            title = { Text("USB Format Complete") },
            text = {
                Text(
                    text = "$summary\n\nUnplug and reconnect your USB drive so Android detects and mounts the newly formatted partition(s).",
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
            title = { Text("USB Operation Failed") },
            text = { Text(err, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(onClick = onDismissError) {
                    Text("OK")
                }
            },
        )
    }
}
