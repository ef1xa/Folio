package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.SpeedTestPhase
import com.example.model.SpeedTestSizePreset
import com.example.model.SpeedTestSizeUnit
import com.example.model.StorageDrive
import com.example.model.StorageSpeedTestResult
import com.example.model.formatFileSize
import com.example.model.formatIops
import com.example.model.formatLatencyMs
import com.example.model.formatSpeedMBps
import com.example.model.formatTimestamp
import com.example.ui.components.StorageSpeedGauge
import com.example.ui.components.ThroughputSparklineChart
import com.example.viewmodel.StorageSpeedTestUiState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageSpeedTestScreen(
    drives: List<StorageDrive>,
    state: StorageSpeedTestUiState,
    onSelectDrive: (String) -> Unit,
    onSelectPreset: (SpeedTestSizePreset) -> Unit,
    onUpdateSizeInput: (String) -> Unit,
    onSelectSizeUnit: (SpeedTestSizeUnit) -> Unit,
    onToggleRandom4k: (Boolean) -> Unit,
    onToggleFlushCache: (Boolean) -> Unit,
    onStartSingleTest: (StorageDrive) -> Unit,
    onStartAllDrivesTest: (List<StorageDrive>) -> Unit,
    onCancelTest: () -> Unit,
    onRefreshDrives: () -> Unit,
    onUnlockDrive: (StorageDrive) -> Unit,
    onClearHistory: () -> Unit,
    onDismissError: () -> Unit,
    onCopySummary: (StorageSpeedTestResult) -> String,
    onNotify: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler {
        if (state.isRunning) {
            onCancelTest()
        } else {
            onClose()
        }
    }

    val context = LocalContext.current
    val selectedDrive = remember(drives, state.selectedDriveId) {
        drives.firstOrNull { it.id == state.selectedDriveId } ?: drives.firstOrNull()
    }
    LaunchedEffect(drives, selectedDrive?.id) {
        val id = selectedDrive?.id
        if (id != null && id != state.selectedDriveId && !state.isRunning) {
            onSelectDrive(id)
        }
    }

    val testableDrives = remember(drives) {
        drives.filter { drive ->
            drive.isMounted &&
                !drive.stateLabel.equals("Read-only", ignoreCase = true) &&
                (drive.isInternal || drive.isDirectlyAccessible)
        }
    }
    val activeResult = remember(state.latestByDriveId, state.selectedDriveId, state.history) {
        state.latestByDriveId[state.selectedDriveId] ?: state.activeResult
    }
    val progress = state.progress

    val gaugeSpeed = when {
        progress != null -> progress.currentSpeedMBps
        activeResult != null -> if (activeResult.readCacheAffected) activeResult.seqWriteMBps else activeResult.seqReadMBps
        else -> 0.0
    }
    val gaugePeak = when {
        progress != null -> progress.peakSpeedMBps
        activeResult != null -> if (activeResult.readCacheAffected) {
            activeResult.seqWriteMBps
        } else {
            maxOf(activeResult.seqReadMBps, activeResult.seqWriteMBps)
        }
        else -> 0.0
    }
    val gaugePhaseLabel = when {
        progress != null -> progress.phase.shortLabel
        activeResult != null -> if (activeResult.readCacheAffected) "SEQ WRITE" else "SEQ READ"
        else -> "READY"
    }
    val gaugeSubtitle = when {
        progress != null -> progress.driveLabel
        activeResult != null -> activeResult.driveLabel
        selectedDrive != null -> selectedDrive.label
        else -> "Select a drive"
    }
    val gaugeAccent = when (progress?.phase) {
        SpeedTestPhase.SEQ_WRITE, SpeedTestPhase.RANDOM_WRITE -> MaterialTheme.colorScheme.primary
        SpeedTestPhase.SEQ_READ, SpeedTestPhase.RANDOM_READ -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("storage_speed_test_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (state.isRunning) onCancelTest()
                            onClose()
                        },
                        modifier = Modifier.testTag("speed_test_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close Storage Speed Test")
                    }
                },
                title = {
                    Column {
                        Text("Storage Speed Test", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (state.isRunning && progress != null) {
                                if (progress.batchTotal > 1) {
                                    "Drive ${progress.batchIndex + 1} of ${progress.batchTotal} · ${progress.phase.label}"
                                } else {
                                    progress.phase.label
                                }
                            } else {
                                "${drives.size} storage drive${if (drives.size == 1) "" else "s"} detected"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefreshDrives,
                        enabled = !state.isRunning,
                        modifier = Modifier.testTag("speed_test_refresh_drives"),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh connected drives")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 1. Hero Speedometer + Start / Test All Controls
            item(key = "hero_gauge_card") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .testTag("speed_test_hero_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        StorageSpeedGauge(
                            speedMBps = gaugeSpeed,
                            peakSpeedMBps = gaugePeak,
                            phaseShortLabel = gaugePhaseLabel,
                            statusSubtitle = gaugeSubtitle,
                            iops = progress?.currentIops ?: 0.0,
                            isActive = state.isRunning,
                            accentColor = gaugeAccent,
                        )

                        if (state.isRunning && progress != null) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = progress.phase.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "${(progress.overallProgress * 100).toInt()}% · Peak ${formatSpeedMBps(progress.peakSpeedMBps)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { progress.overallProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = gaugeAccent,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                )
                            }
                        } else if (activeResult != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CompactSummaryPill(
                                    label = "Seq Write",
                                    value = formatSpeedMBps(activeResult.seqWriteMBps),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                CompactSummaryPill(
                                    label = "Seq Read",
                                    value = formatSpeedMBps(activeResult.seqReadMBps),
                                    color = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        // Action Buttons
                        if (state.isRunning) {
                            OutlinedButton(
                                onClick = onCancelTest,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("speed_test_cancel_button"),
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Stop Benchmark")
                            }
                        } else {
                            val hasValidSize = state.resolvedTestSizeBytes != null
                            val canTestSelected = selectedDrive != null &&
                                hasValidSize &&
                                selectedDrive.isMounted &&
                                !selectedDrive.stateLabel.equals("Read-only", ignoreCase = true) &&
                                (selectedDrive.isInternal || selectedDrive.isDirectlyAccessible)

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (selectedDrive != null && selectedDrive.needsSafGrant) {
                                    Button(
                                        onClick = { onUnlockDrive(selectedDrive) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("speed_test_unlock_selected_button"),
                                    ) {
                                        Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Unlock \"${selectedDrive.label}\" to Test")
                                    }
                                } else {
                                    Button(
                                        onClick = { selectedDrive?.let(onStartSingleTest) },
                                        enabled = canTestSelected,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("speed_test_start_button"),
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (selectedDrive != null) {
                                                "Test ${selectedDrive.label}"
                                            } else {
                                                "Start Speed Test"
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                if (testableDrives.size > 1) {
                                    FilledTonalButton(
                                        onClick = { onStartAllDrivesTest(drives) },
                                        enabled = hasValidSize,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("speed_test_all_drives_button"),
                                    ) {
                                        Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Test All ${testableDrives.size} Connected Drives")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Error Banner (if any)
            state.lastError?.let { errorMsg ->
                item(key = "speed_test_error_banner") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxWidth()
                            .testTag("speed_test_error_banner"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onDismissError) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss error",
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Drive Selector Card (Internal + All Connected External Drives)
            item(key = "drives_selector_card") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .testTag("speed_test_drives_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Storage Drives",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "${testableDrives.size}/${drives.size} ready",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        drives.forEach { drive ->
                            val isSelected = drive.id == selectedDrive?.id
                            val driveResult = state.latestByDriveId[drive.id]
                            val isCurrentlyTesting = state.isRunning && state.progress?.driveId == drive.id
                            DriveBenchmarkItemCard(
                                drive = drive,
                                isSelected = isSelected,
                                isTesting = isCurrentlyTesting,
                                latestResult = driveResult,
                                enabled = !state.isRunning,
                                onSelect = { onSelectDrive(drive.id) },
                                onUnlock = { onUnlockDrive(drive) },
                            )
                        }
                    }
                }
            }

            // 3. Test Configuration Card
            item(key = "benchmark_settings_card") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .testTag("speed_test_config_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Benchmark Settings",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Test File Size",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = state.resolvedTestSizeBytes?.let { formatFileSize(it) } ?: "Invalid size",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (state.sizeValidationError == null) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                )
                            }

                            // User-enterable custom test file size + MB / GB unit switcher
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                val resolvedBytes = state.resolvedTestSizeBytes
                                val driveFreeBytes = selectedDrive?.freeBytes ?: 0L
                                val exceedsDriveSpace = resolvedBytes != null &&
                                    driveFreeBytes > 0L &&
                                    resolvedBytes > (driveFreeBytes - 64L * 1024L * 1024L).coerceAtLeast(0L)

                                OutlinedTextField(
                                    value = state.sizeInputText,
                                    onValueChange = onUpdateSizeInput,
                                    enabled = !state.isRunning,
                                    singleLine = true,
                                    isError = state.sizeValidationError != null,
                                    label = { Text("Custom size (${state.sizeUnit.label})") },
                                    placeholder = {
                                        Text(if (state.sizeUnit == SpeedTestSizeUnit.GB) "e.g. 1.5" else "e.g. 256")
                                    },
                                    supportingText = {
                                        val sizeError = state.sizeValidationError
                                        val msg = when {
                                            sizeError != null -> sizeError
                                            exceedsDriveSpace -> "Exceeds free space — will auto-scale to preserve 64 MB free"
                                            else -> "Range: 16 MB – 16 GB (temp file is auto-deleted after test)"
                                        }
                                        Text(msg)
                                    },
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = if (state.sizeUnit == SpeedTestSizeUnit.GB) {
                                            KeyboardType.Decimal
                                        } else {
                                            KeyboardType.Number
                                        },
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("speed_custom_size_input"),
                                )

                                Row(
                                    modifier = Modifier.padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    SpeedTestSizeUnit.entries.forEach { unit ->
                                        FilterChip(
                                            selected = state.sizeUnit == unit,
                                            enabled = !state.isRunning,
                                            onClick = { onSelectSizeUnit(unit) },
                                            label = { Text(unit.label, fontWeight = FontWeight.SemiBold) },
                                            modifier = Modifier.testTag("speed_unit_${unit.label.lowercase()}"),
                                        )
                                    }
                                }
                            }

                            // Quick size presets
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SpeedTestSizePreset.entries.forEach { preset ->
                                    val selected = state.matchingPreset == preset
                                    FilterChip(
                                        selected = selected,
                                        enabled = !state.isRunning,
                                        onClick = { onSelectPreset(preset) },
                                        label = {
                                            Text(
                                                text = preset.label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("speed_preset_${preset.sizeMb}"),
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Random 4K I/O Test",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "Measures small-file IOPS & average latency",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.includeRandom4k,
                                enabled = !state.isRunning,
                                onCheckedChange = onToggleRandom4k,
                                modifier = Modifier.testTag("speed_toggle_random4k"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Flush Write Cache (fsync)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "Forces real flash writes instead of RAM buffering",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.flushWriteCache,
                                enabled = !state.isRunning,
                                onCheckedChange = onToggleFlushCache,
                                modifier = Modifier.testTag("speed_toggle_fsync"),
                            )
                        }
                    }
                }
            }

            // 4. Detailed Result Breakdown Card
            if (activeResult != null) {
                item(key = "detailed_result_card") {
                    DetailedResultCard(
                        result = activeResult,
                        onCopy = {
                            val summary = onCopySummary(activeResult)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Storage Speed Test", summary))
                            onNotify("Copied speed test results")
                        },
                    )
                }
            }

            // 5. Multi-Drive Side-by-Side Comparison Card (when 2+ drives tested)
            if (state.latestByDriveId.size >= 2) {
                item(key = "drive_comparison_card") {
                    DriveComparisonCard(
                        results = state.latestByDriveId.values.sortedByDescending { it.seqReadMBps },
                    )
                }
            }

            // 6. Recent Test Runs History
            if (state.history.isNotEmpty()) {
                item(key = "speed_test_history_card") {
                    SpeedTestHistoryCard(
                        history = state.history,
                        isRunning = state.isRunning,
                        onClear = onClearHistory,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactSummaryPill(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = color.copy(alpha = 0.1f),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DriveBenchmarkItemCard(
    drive: StorageDrive,
    isSelected: Boolean,
    isTesting: Boolean,
    latestResult: StorageSpeedTestResult?,
    enabled: Boolean,
    onSelect: () -> Unit,
    onUnlock: () -> Unit,
) {
    val accessLabel = when {
        drive.isInternal -> "Internal"
        drive.stateLabel.equals("Read-only", ignoreCase = true) -> "Read-only"
        !drive.isMounted -> drive.stateLabel
        !drive.rootPath.isNullOrBlank() -> "USB POSIX"
        drive.isSafDrive -> "USB SAF"
        drive.needsSafGrant -> "Unlock Required"
        else -> drive.stateLabel
    }

    val borderColor = when {
        isTesting -> MaterialTheme.colorScheme.tertiary
        isSelected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(if (isSelected || isTesting) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onSelect)
            .testTag("speed_drive_card_${drive.id}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (drive.isInternal) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (drive.isInternal) Icons.Rounded.Storage else Icons.Rounded.Usb,
                        contentDescription = null,
                        tint = if (drive.isInternal) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = drive.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Text(
                                text = accessLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    val spaceText = if (drive.totalBytes > 0L) {
                        "${formatFileSize(drive.freeBytes)} free of ${formatFileSize(drive.totalBytes)}"
                    } else {
                        drive.stateLabel
                    }
                    Text(
                        text = spaceText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (drive.needsSafGrant && enabled) {
                    TextButton(
                        onClick = onUnlock,
                        modifier = Modifier.testTag("speed_unlock_drive_${drive.id}"),
                    ) {
                        Text("Unlock")
                    }
                } else if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected drive",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (drive.totalBytes > 0L) {
                val ratio = (drive.usedBytes.toFloat() / drive.totalBytes.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { ratio },
                    color = if (drive.isInternal) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                )
            }

            if (latestResult != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MiniSpeedBadge(
                        icon = Icons.Rounded.Upload,
                        label = "W ${formatSpeedMBps(latestResult.seqWriteMBps)}",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    MiniSpeedBadge(
                        icon = Icons.Rounded.Download,
                        label = if (latestResult.readCacheAffected) {
                            "R Cached (RAM)"
                        } else {
                            "R ${formatSpeedMBps(latestResult.seqReadMBps)}"
                        },
                        tint = if (latestResult.readCacheAffected) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniSpeedBadge(
    icon: ImageVector,
    label: String,
    tint: Color,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = tint.copy(alpha = 0.12f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = tint,
            )
        }
    }
}

@Composable
private fun DetailedResultCard(
    result: StorageSpeedTestResult,
    onCopy: () -> Unit,
) {
    val tier = result.speedTier
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth()
            .testTag("speed_test_result_card"),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${result.driveLabel} Results",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${result.accessModeLabel} · ${formatFileSize(result.testSizeBytes)} · ${String.format(Locale.US, "%.1fs", result.durationMs / 1000.0)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.testTag("speed_test_copy_result"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy benchmark summary",
                    )
                }
            }

            // Tier Rating Banner
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tier.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = tier.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        )
                    }
                }
            }

            // 2x2 Metrics Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MetricTile(
                    title = "Sequential Write",
                    primaryValue = formatSpeedMBps(result.seqWriteMBps),
                    secondaryValue = if (result.flushWriteCache) "Direct / fsync verified" else "OS buffered",
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                MetricTile(
                    title = "Sequential Read",
                    primaryValue = formatSpeedMBps(result.seqReadMBps),
                    secondaryValue = when {
                        result.usedDirectIoRead -> "Direct I/O (uncached)"
                        result.accessModeLabel.contains("Cold Read") -> "Cold USB file (uncached)"
                        result.readCacheAffected -> "OS RAM cache (not raw USB)"
                        else -> "Cache evicted"
                    },
                    accent = if (result.readCacheAffected) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.tertiary
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            if (result.random4kWriteMBps != null && result.random4kReadMBps != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MetricTile(
                        title = "Random 4K Write",
                        primaryValue = formatSpeedMBps(result.random4kWriteMBps),
                        secondaryValue = formatIops(result.random4kWriteIops),
                        accent = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f),
                    )
                    MetricTile(
                        title = "Random 4K Read",
                        primaryValue = formatSpeedMBps(result.random4kReadMBps),
                        secondaryValue = "${formatIops(result.random4kReadIops)} · ${formatLatencyMs(result.avgRandomLatencyMs)}",
                        accent = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Stability Chart
            ThroughputSparklineChart(
                writeSamples = result.writeSamples,
                readSamples = result.readSamples,
            )

            result.note?.let { noteText ->
                Text(
                    text = noteText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MetricTile(
    title: String,
    primaryValue: String,
    secondaryValue: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = primaryValue,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
            )
            Text(
                text = secondaryValue,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DriveComparisonCard(
    results: List<StorageSpeedTestResult>,
) {
    val maxSpeed = results.maxOf { maxOf(it.seqWriteMBps, it.seqReadMBps) }.coerceAtLeast(10.0)
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth()
            .testTag("speed_test_comparison_card"),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Drive Comparison",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            results.forEach { res ->
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = res.driveLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "W ${formatSpeedMBps(res.seqWriteMBps)} · R ${formatSpeedMBps(res.seqReadMBps)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (res.seqWriteMBps / maxSpeed).toFloat().coerceIn(0.03f, 1f) },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                    )
                    LinearProgressIndicator(
                        progress = { (res.seqReadMBps / maxSpeed).toFloat().coerceIn(0.03f, 1f) },
                        color = MaterialTheme.colorScheme.tertiary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeedTestHistoryCard(
    history: List<StorageSpeedTestResult>,
    isRunning: Boolean,
    onClear: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth()
            .testTag("speed_test_history_card"),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Recent Runs (${history.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(
                    onClick = onClear,
                    enabled = !isRunning,
                    modifier = Modifier.testTag("speed_test_clear_history"),
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Clear")
                }
            }

            history.take(8).forEachIndexed { idx, run ->
                if (idx > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (run.isInternal) Icons.Rounded.Storage else Icons.Rounded.Usb,
                        contentDescription = null,
                        tint = if (run.isInternal) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = run.driveLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${formatFileSize(run.testSizeBytes)} · ${formatTimestamp(run.testedAtMillis)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "W ${formatSpeedMBps(run.seqWriteMBps)}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "R ${formatSpeedMBps(run.seqReadMBps)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }
        }
    }
}
