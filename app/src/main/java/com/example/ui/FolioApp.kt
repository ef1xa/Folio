package com.example.ui

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddToDrive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.ApkInstallEvent
import com.example.data.ApkStageResult
import com.example.data.LocalApkInstaller
import com.example.model.AppTab
import com.example.model.ClipboardMode
import com.example.model.FileItem
import com.example.model.FileTransferOperation
import com.example.model.SortOption
import com.example.model.StorageDrive
import com.example.model.ViewMode
import com.example.model.canPrintSelection
import com.example.model.inferMimeTypeFromName
import com.example.network.DriveDiskEntry
import com.example.network.DriveSection
import com.example.ui.components.BackgroundTransferPill
import com.example.ui.components.ClipboardActionBar
import com.example.ui.components.CompressArchiveDialog
import com.example.ui.components.CreateActionSheet
import com.example.ui.components.CreateFolderDialog
import com.example.ui.components.CreateTextFileDialog
import com.example.ui.components.DeleteConfirmationDialog
import com.example.ui.components.DriveClipboardActionBar
import com.example.ui.components.DropActionDialog
import com.example.ui.components.FileConflictDialog
import com.example.ui.components.FileDetailsInspectorSheet
import com.example.ui.components.FileOptionsSheet
import com.example.ui.components.FolioDialogSectionCard
import com.example.ui.components.FolioFloatingNotificationOverlay
import com.example.ui.components.FolioNotificationCenterSheet
import com.example.ui.components.FolioOperationDialog
import com.example.ui.components.FormatUsbDriveDialog
import com.example.ui.components.RenameItemDialog
import com.example.ui.components.RootPermissionsDialog
import com.example.ui.components.TransferProgressDialog
import com.example.ui.components.TransferToFolderDialog
import com.example.ui.dragdrop.DragDropOverlay
import com.example.ui.dragdrop.DropTarget
import com.example.ui.dragdrop.LocalDragDropController
import com.example.ui.dragdrop.rememberDragDropController
import com.example.ui.screens.AppLogsScreen
import com.example.ui.screens.FilesBrowserTab
import com.example.ui.screens.GoogleDrivePanel
import com.example.ui.screens.NetworkingTab
import com.example.ui.screens.RecycleBinTab
import com.example.ui.screens.SendToGoogleDriveDialog
import com.example.ui.screens.SettingsSubmenu
import com.example.ui.screens.SettingsTab
import com.example.ui.screens.StorageAndTrashTab
import com.example.ui.screens.StorageCleanerScreen
import com.example.ui.screens.StorageSpeedTestScreen
import com.example.ui.screens.UsbPartitionManagerScreen
import com.example.ui.theme.folioIconTint
import com.example.ui.theme.folioThemeBackdrop
import com.example.ui.theme.isFolioDarkTheme
import com.example.ui.viewer.FileViewerScreen
import com.example.usb.UsbBlockDevice
import com.example.usb.UsbHardwareDeviceInfo
import com.example.viewmodel.FileManagerViewModel
import com.example.viewmodel.GoogleDriveViewModel
import com.example.viewmodel.NetworkViewModel
import com.example.viewmodel.StorageSpeedTestViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class NavDestination(
    val tab: AppTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private data class PendingFolderDrop(
    val items: List<FileItem>,
    val folderPath: String,
    val folderName: String,
)

private data class PendingDriveUploadDrop(
    val items: List<FileItem>,
    val driveFolderName: String,
)

private data class PendingDriveFolderDrop(
    val entries: List<DriveDiskEntry>,
    val targetFolderId: String,
    val targetFolderName: String,
)

private data class PendingDriveDownloadDrop(
    val entries: List<DriveDiskEntry>,
    val destPath: String,
    val destSafTreeUri: String?,
    val destLabel: String,
    val driveId: String,
)

private fun DriveDiskEntry.toSummaryFileItem(): FileItem = FileItem(
    name = name,
    path = id,
    relativePath = "",
    isDirectory = isFolder,
    sizeBytes = sizeBytes,
    lastModified = modifiedTimeMs,
    type = fileType,
)

private data class PendingTransferRequest(
    val items: List<FileItem>,
    val operation: FileTransferOperation,
)

private data class PendingDeleteRequest(
    val items: List<FileItem>,
    val forcePermanent: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolioApp(
    viewModel: FileManagerViewModel = viewModel(),
    networkViewModel: NetworkViewModel = viewModel(),
    driveViewModel: GoogleDriveViewModel = viewModel(),
    speedTestViewModel: StorageSpeedTestViewModel = viewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val networkState by networkViewModel.uiState.collectAsStateWithLifecycle()
    val driveState by driveViewModel.uiState.collectAsStateWithLifecycle()
    val speedTestState by speedTestViewModel.uiState.collectAsStateWithLifecycle()
    val dragController = rememberDragDropController()

    // Sheet & Dialog state
    var showCreateSheet by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showCreateFileDialog by remember { mutableStateOf(false) }
    var showNotificationCenter by remember { mutableStateOf(false) }
    var isNavRailLayout by remember { mutableStateOf(false) }
    var optionsSheetItem by remember { mutableStateOf<FileItem?>(null) }
    var inspectingItem by remember { mutableStateOf<FileItem?>(null) }
    var permissionsDialogItem by remember { mutableStateOf<FileItem?>(null) }
    var renameDialogItem by remember { mutableStateOf<FileItem?>(null) }
    var transferRequest by remember { mutableStateOf<PendingTransferRequest?>(null) }
    var pendingFolderDrop by remember { mutableStateOf<PendingFolderDrop?>(null) }
    var pendingDriveUploadDrop by remember { mutableStateOf<PendingDriveUploadDrop?>(null) }
    var pendingDriveFolderDrop by remember { mutableStateOf<PendingDriveFolderDrop?>(null) }
    var pendingDriveDownloadDrop by remember { mutableStateOf<PendingDriveDownloadDrop?>(null) }
    var formatDriveDialogTarget by remember { mutableStateOf<StorageDrive?>(null) }
    var pendingExportItem by remember { mutableStateOf<FileItem?>(null) }
    var pendingInstallApkItem by remember { mutableStateOf<FileItem?>(null) }
    var compressDialogItems by remember { mutableStateOf<List<FileItem>?>(null) }
    var pendingDeleteRequest by remember { mutableStateOf<PendingDeleteRequest?>(null) }
    var pendingDriveSendItems by remember { mutableStateOf<List<FileItem>?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showUsbOptionsMenu by remember { mutableStateOf(false) }
    var showSelectionMenu by remember { mutableStateOf(false) }
    var showDriveSelectionMenu by remember { mutableStateOf(false) }
    var settingsSubmenu by remember { mutableStateOf(SettingsSubmenu.NONE) }
    var isViewingGoogleDrive by rememberSaveable { mutableStateOf(false) }
    var createTargetIsGoogleDrive by rememberSaveable { mutableStateOf(false) }

    val currentLocalBrowsedPath = state.currentDirPath.takeUnless { it.startsWith("content://") }
        ?: viewModel.activeRootPath()
    val activeLocalDestPath = state.currentDirPath
    val activeLocalSafTreeUri = if (state.currentDirPath.startsWith("content://")) {
        state.activeDrive?.safTreeUri
    } else {
        null
    }
    val activeLocalDestLabel = state.breadcrumbs.lastOrNull()?.name ?: state.activeRootLabel

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { /* Service still runs cleanly even if user denies notification display */ },
    )

    fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                runCatching {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    LaunchedEffect(state.backgroundFileOpsEnabled) {
        driveViewModel.setBackgroundFileOpsEnabled(state.backgroundFileOpsEnabled)
        networkViewModel.setBackgroundFileOpsEnabled(state.backgroundFileOpsEnabled)
    }

    var askedNotificationForTransfer by rememberSaveable { mutableStateOf(false) }
    val hasAnyActiveTransfer = state.transferProgress != null ||
        driveState.activeTransfer != null ||
        networkState.activeTransfer != null
    LaunchedEffect(hasAnyActiveTransfer, state.backgroundFileOpsEnabled) {
        if (hasAnyActiveTransfer && state.backgroundFileOpsEnabled && !askedNotificationForTransfer) {
            askedNotificationForTransfer = true
            requestNotificationPermissionIfNeeded()
        }
    }

    val usbHostPermissionAction = remember(context.packageName) {
        "${context.packageName}.ACTION_USB_HOST_PERMISSION"
    }

    // Real-time USB OTG & external volume attach/detach + explicit USB Host permission listener
    DisposableEffect(context, usbHostPermissionAction) {
        val usbReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                if (action == usbHostPermissionAction) {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                    }
                    val deviceId = device?.deviceId ?: intent.getIntExtra("folio_usb_device_id", -1)
                    if (deviceId >= 0) {
                        viewModel.onUsbHostPermissionResult(deviceId, granted)
                    } else {
                        viewModel.refreshUsbHardware(autoInspectFirstPermitted = granted)
                    }
                    return
                }
                viewModel.onUsbEventReceived(
                    action = action,
                    dataPath = intent.data?.path,
                )
                if (viewModel.uiState.value.showPartitionManager) {
                    viewModel.refreshUsbHardware(autoInspectFirstPermitted = false)
                }
            }
        }
        val mediaFilter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addDataScheme("file")
        }
        val usbFilter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        val permFilter = IntentFilter(usbHostPermissionAction)
        runCatching {
            ContextCompat.registerReceiver(context, usbReceiver, mediaFilter, ContextCompat.RECEIVER_EXPORTED)
            ContextCompat.registerReceiver(context, usbReceiver, usbFilter, ContextCompat.RECEIVER_EXPORTED)
            ContextCompat.registerReceiver(context, usbReceiver, permFilter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        onDispose {
            runCatching { context.unregisterReceiver(usbReceiver) }
        }
    }

    fun requestUsbHostPermission(hw: UsbHardwareDeviceInfo) {
        val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return
        val device = UsbBlockDevice.findDeviceById(context, hw.deviceId) ?: return
        if (usbManager.hasPermission(device)) {
            viewModel.inspectUsbHardware(hw.deviceId)
            return
        }
        // Explicit package-scoped Intent is required for FLAG_MUTABLE on Android 14–17 (API 34–37)
        val permIntent = Intent(usbHostPermissionAction).apply {
            setPackage(context.packageName)
            putExtra("folio_usb_device_id", hw.deviceId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val pendingIntent = PendingIntent.getBroadcast(context, hw.deviceId, permIntent, flags)
        runCatching { usbManager.requestPermission(device, pendingIntent) }
    }

    // Zero-permission Android Photo Picker (Google Play policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 12),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                if (createTargetIsGoogleDrive) {
                    driveViewModel.uploadPickedUrisToDisk(uris)
                } else {
                    viewModel.importUris(uris)
                }
            }
        },
    )

    // Zero-permission Storage Access Framework document importer
    val documentImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                if (createTargetIsGoogleDrive) {
                    driveViewModel.uploadPickedUrisToDisk(uris)
                } else {
                    viewModel.importUris(uris)
                }
            }
        },
    )

    // All Files Access (MANAGE_EXTERNAL_STORAGE) Settings launcher for full Internal Storage & USB access (API 30+)
    val allFilesAccessLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
        onResult = { viewModel.onCheckAllFilesPermission() },
    )

    // One-time Android Storage Access Framework volume unlock launcher for SELinux-restricted /mnt/media_rw USB drives
    var launchingSafDrive by remember { mutableStateOf<StorageDrive?>(null) }
    val safUsbTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
        onResult = { result ->
            val targetDrive = launchingSafDrive
            launchingSafDrive = null
            val treeUri = result.data?.data
            if (treeUri != null) {
                viewModel.onSafUsbPermissionGranted(targetDrive, treeUri)
            }
        },
    )

    // Automatically re-check permission & drives whenever returning to Folio
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onCheckAllFilesPermission()
    }

    fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val appIntent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            runCatching { allFilesAccessLauncher.launch(appIntent) }
                .onFailure {
                    runCatching {
                        allFilesAccessLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                }
        } else {
            viewModel.onCheckAllFilesPermission()
        }
    }

    fun openSystemStorageSettings() {
        runCatching {
            context.startActivity(viewModel.repository.usbStorageManager.buildSystemStorageSettingsIntent())
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    // Zero-permission Storage Access Framework exporter
    val exportDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
        onResult = { uri ->
            val targetItem = pendingExportItem
            pendingExportItem = null
            if (uri != null && targetItem != null) {
                viewModel.exportFile(targetItem, uri)
            }
        },
    )

    fun shareFile(item: FileItem) {
        if (item.isDirectory) return
        runCatching {
            val uri = if (item.isSafUri) {
                Uri.parse(item.path)
            } else {
                viewModel.repository.getShareUri(item.file)
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = inferMimeTypeFromName(item.name)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share ${item.name}"))
        }
    }

    fun shareAppLogReport(reportText: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Folio App Log")
                putExtra(Intent.EXTRA_TEXT, reportText)
            }
            context.startActivity(Intent.createChooser(intent, "Share Folio App Log"))
        }
    }

    fun exportFile(item: FileItem) {
        if (item.isDirectory) return
        pendingExportItem = item
        exportDocumentLauncher.launch(item.name)
    }

    val apkInstallScope = rememberCoroutineScope()
    var activeInstallingApkPath by remember { mutableStateOf<String?>(null) }
    var isStagingApk by remember { mutableStateOf(false) }

    val apkConfirmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
        onResult = { /* Final status arrives via ApkInstallResultReceiver */ },
    )

    DisposableEffect(Unit) {
        LocalApkInstaller.isForegroundCollectorActive = true
        onDispose {
            LocalApkInstaller.isForegroundCollectorActive = false
        }
    }

    LaunchedEffect(Unit) {
        LocalApkInstaller.events.collect { event ->
            when (event) {
                is ApkInstallEvent.RequireUserAction -> {
                    viewModel.dismissActiveNotification()
                    runCatching {
                        apkConfirmLauncher.launch(event.confirmIntent)
                    }.onFailure {
                        runCatching {
                            val fallback = Intent(event.confirmIntent).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(fallback)
                        }.onFailure {
                            activeInstallingApkPath = null
                            viewModel.notifyFeedback("Unable to open Android package installer confirmation")
                        }
                    }
                }
                is ApkInstallEvent.Completed -> {
                    val installedPath = event.apkPath.ifBlank { activeInstallingApkPath.orEmpty() }
                    activeInstallingApkPath = null
                    viewModel.dismissActiveNotification()
                    if (event.success &&
                        installedPath.isNotBlank() &&
                        state.viewingFile?.path == installedPath
                    ) {
                        viewModel.closeViewer()
                    }
                    viewModel.notifyFeedback(event.message)
                }
            }
        }
    }

    fun launchFallbackActionViewInstaller(item: FileItem) {
        runCatching {
            val apkUri = if (item.isSafUri) {
                Uri.parse(item.path)
            } else {
                viewModel.repository.getShareUri(item.file)
            }
            val fallbackIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallbackIntent)
        }.onFailure {
            viewModel.notifyFeedback("Unable to open Android package installer")
        }
    }

    fun launchSystemApkInstaller(item: FileItem) {
        if (isStagingApk) {
            viewModel.notifyFeedback("Preparing package installer…")
            return
        }
        viewModel.dismissActiveNotification()
        isStagingApk = true
        viewModel.notifyFeedback("Preparing installer for ${item.name}…")
        apkInstallScope.launch {
            val result = try {
                LocalApkInstaller.stageAndCommitApkItem(
                    context = context,
                    item = item,
                    rootShell = viewModel.rootShell,
                )
            } finally {
                isStagingApk = false
            }
            when (result) {
                is ApkStageResult.Staged -> {
                    activeInstallingApkPath = item.path
                }
                is ApkStageResult.Blocked -> {
                    activeInstallingApkPath = null
                    viewModel.notifyFeedback(result.reason)
                }
                is ApkStageResult.FallbackRequired -> {
                    activeInstallingApkPath = null
                    launchFallbackActionViewInstaller(item)
                }
            }
        }
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
        onResult = {
            val pending = pendingInstallApkItem
            pendingInstallApkItem = null
            viewModel.dismissActiveNotification()
            if (pending != null && (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls())) {
                launchSystemApkInstaller(pending)
            }
        },
    )

    val exportSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
        onResult = { uri ->
            if (uri != null) {
                viewModel.exportSettingsToUri(uri)
            }
        },
    )

    val importSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.importSettingsFromUri(uri)
            }
        },
    )

    fun installApk(item: FileItem) {
        if (item.isDirectory) return
        if (!item.isSafUri && !item.isRootItem && !item.file.exists()) return
        viewModel.dismissActiveNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            pendingInstallApkItem = item
            val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            runCatching { unknownSourcesLauncher.launch(settingsIntent) }
                .onFailure {
                    pendingInstallApkItem = null
                    launchSystemApkInstaller(item)
                }
        } else {
            launchSystemApkInstaller(item)
        }
    }

    fun handleDrop(items: List<FileItem>, target: DropTarget) {
        when (target) {
            is DropTarget.FolderTarget -> {
                pendingFolderDrop = PendingFolderDrop(
                    items = items,
                    folderPath = target.folderPath,
                    folderName = target.folderName,
                )
            }
            is DropTarget.DriveChipTarget -> {
                val destPath = if (target.driveId == state.activeDriveId) {
                    state.currentDirPath
                } else {
                    target.rootPath
                }
                val destLabel = if (target.driveId == state.activeDriveId) {
                    activeLocalDestLabel
                } else {
                    target.driveLabel
                }
                pendingFolderDrop = PendingFolderDrop(
                    items = items,
                    folderPath = destPath,
                    folderName = destLabel,
                )
            }
            is DropTarget.GoogleDriveChipTarget -> {
                if (!driveState.isConnected) {
                    pendingDriveSendItems = items
                } else {
                    pendingDriveUploadDrop = PendingDriveUploadDrop(
                        items = items,
                        driveFolderName = target.folderName,
                    )
                }
            }
            is DropTarget.DriveFolderTarget -> Unit
            DropTarget.MoveUpDock -> viewModel.moveItemsToParent(items)
            DropTarget.CutDock -> {
                driveViewModel.clearDriveClipboard()
                viewModel.stageClipboard(items, ClipboardMode.CUT)
            }
            DropTarget.CopyDock -> {
                driveViewModel.clearDriveClipboard()
                viewModel.stageClipboard(items, ClipboardMode.COPY)
            }
            DropTarget.TrashDock -> pendingDeleteRequest = PendingDeleteRequest(items)
        }
    }

    fun handleDriveDrop(entries: List<DriveDiskEntry>, target: DropTarget) {
        if (entries.isEmpty()) return
        when (target) {
            is DropTarget.DriveFolderTarget -> {
                pendingDriveFolderDrop = PendingDriveFolderDrop(
                    entries = entries,
                    targetFolderId = target.folderId,
                    targetFolderName = target.folderName,
                )
            }
            is DropTarget.DriveChipTarget -> {
                val useActiveFolder = target.driveId == state.activeDriveId
                val destPath = if (useActiveFolder) state.currentDirPath else target.rootPath
                val destSafTree = if (useActiveFolder) activeLocalSafTreeUri else target.safTreeUri
                val destLabel = if (useActiveFolder) activeLocalDestLabel else target.driveLabel
                pendingDriveDownloadDrop = PendingDriveDownloadDrop(
                    entries = entries,
                    destPath = destPath,
                    destSafTreeUri = destSafTree,
                    destLabel = destLabel,
                    driveId = target.driveId,
                )
            }
            DropTarget.MoveUpDock -> driveViewModel.moveDriveEntriesToParent(entries)
            DropTarget.CutDock -> {
                viewModel.clearClipboard()
                driveViewModel.stageDriveClipboard(entries, ClipboardMode.CUT)
            }
            DropTarget.CopyDock -> {
                viewModel.clearClipboard()
                driveViewModel.stageDriveClipboard(entries, ClipboardMode.COPY)
            }
            DropTarget.TrashDock -> driveViewModel.trashEntries(entries)
            is DropTarget.FolderTarget,
            is DropTarget.GoogleDriveChipTarget,
            -> Unit
        }
    }

    LaunchedEffect(networkState.feedbackMessage?.first) {
        val msg = networkState.feedbackMessage?.second ?: return@LaunchedEffect
        viewModel.notifyFeedback(msg)
        networkViewModel.clearFeedback()
    }

    LaunchedEffect(networkState.localFilesChangedNonce) {
        if (networkState.localFilesChangedNonce > 0L) {
            viewModel.refreshAll()
        }
    }

    LaunchedEffect(driveState.feedbackMessage?.first) {
        val msg = driveState.feedbackMessage?.second ?: return@LaunchedEffect
        viewModel.notifyFeedback(msg)
        driveViewModel.clearFeedback()
    }

    LaunchedEffect(driveState.localFilesChangedNonce) {
        if (driveState.localFilesChangedNonce > 0L) {
            viewModel.refreshAll()
        }
    }

    LaunchedEffect(driveState.previewReadyItem?.first) {
        val ready = driveState.previewReadyItem?.second ?: return@LaunchedEffect
        driveViewModel.consumePreviewReadyItem()
        viewModel.openItem(ready)
    }

    // Back navigation hierarchy
    BackHandler(
        enabled = state.viewingFile == null && !state.showPartitionManager && !state.showAppLogs && !state.showStorageCleaner &&
            !(state.currentTab == AppTab.SETTINGS && settingsSubmenu != SettingsSubmenu.NONE) &&
            (
                state.isMultiSelectMode ||
                    state.isSearchActive ||
                    (state.currentTab == AppTab.FILES && isViewingGoogleDrive) ||
                    state.canNavigateUp ||
                    state.currentTab != AppTab.FILES
                ),
    ) {
        when {
            state.currentTab == AppTab.FILES && isViewingGoogleDrive && driveState.isMultiSelectMode ->
                driveViewModel.clearSelection()
            state.currentTab == AppTab.FILES && isViewingGoogleDrive && driveState.isConnected && driveState.canNavigateUp ->
                driveViewModel.navigateUp()
            state.currentTab == AppTab.FILES && isViewingGoogleDrive ->
                isViewingGoogleDrive = false
            state.isMultiSelectMode -> viewModel.clearSelection()
            state.isSearchActive -> viewModel.setSearchActive(false)
            state.currentTab != AppTab.FILES -> viewModel.selectTab(AppTab.FILES)
            state.canNavigateUp -> viewModel.navigateUp()
        }
    }

    LaunchedEffect(state.currentTab) {
        if (state.currentTab != AppTab.SETTINGS) {
            settingsSubmenu = SettingsSubmenu.NONE
        }
    }

    LaunchedEffect(state.dragAndDropEnabled) {
        if (!state.dragAndDropEnabled) {
            dragController.cancelDrag()
        }
    }

    LaunchedEffect(state.fileInspectorEnabled) {
        if (!state.fileInspectorEnabled) {
            inspectingItem = null
        }
    }

    val destinations = remember {
        listOf(
            NavDestination(AppTab.FILES, R.string.nav_files, Icons.Rounded.Folder, Icons.Outlined.Folder),
            NavDestination(AppTab.NETWORK, R.string.nav_network, Icons.Rounded.Wifi, Icons.Outlined.Wifi),
            NavDestination(AppTab.RECYCLE_BIN, R.string.nav_recycle_bin_short, Icons.Rounded.Delete, Icons.Outlined.Delete),
            NavDestination(AppTab.STORAGE, R.string.nav_storage, Icons.Rounded.PieChart, Icons.Outlined.PieChart),
            NavDestination(AppTab.SETTINGS, R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings),
        )
    }

    val isDarkTheme = isFolioDarkTheme(state.themeConfig.themeMode)
    val customIconTint = folioIconTint(MaterialTheme.colorScheme.primary)
    val navRailItemColors = if (state.themeConfig.useCustomIconColor) {
        NavigationRailItemDefaults.colors(
            selectedIconColor = customIconTint,
            unselectedIconColor = customIconTint.copy(alpha = 0.65f),
        )
    } else {
        NavigationRailItemDefaults.colors()
    }
    val navBarItemColors = if (state.themeConfig.useCustomIconColor) {
        NavigationBarItemDefaults.colors(
            selectedIconColor = customIconTint,
            unselectedIconColor = customIconTint.copy(alpha = 0.65f),
        )
    } else {
        NavigationBarItemDefaults.colors()
    }

    CompositionLocalProvider(LocalDragDropController provides dragController) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .folioThemeBackdrop(
                    themeConfig = state.themeConfig,
                    colorScheme = MaterialTheme.colorScheme,
                    darkTheme = isDarkTheme,
                ),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 720.dp
                LaunchedEffect(useNavRail) {
                    isNavRailLayout = useNavRail
                }

                Row(modifier = Modifier.fillMaxSize()) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxHeight(),
                        ) {
                            destinations.forEach { dest ->
                                val selected = state.currentTab == dest.tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    colors = navRailItemColors,
                                    icon = {
                                        if (dest.tab == AppTab.RECYCLE_BIN && state.trashEntries.isNotEmpty()) {
                                            BadgedBox(
                                                badge = {
                                                    Badge { Text("${state.trashEntries.size}") }
                                                },
                                            ) {
                                                Icon(
                                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = stringResource(dest.labelRes),
                                                )
                                            }
                                        } else if (dest.tab == AppTab.NETWORK && networkState.wifiTransfer.isRunning) {
                                            BadgedBox(badge = { Badge() }) {
                                                Icon(
                                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = stringResource(dest.labelRes),
                                                )
                                            }
                                        } else {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = stringResource(dest.labelRes),
                                            )
                                        }
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    modifier = Modifier.testTag("nav_rail_${dest.tab.name.lowercase()}"),
                                )
                            }
                        }
                    }

                    Scaffold(
                        modifier = Modifier.weight(1f),
                        containerColor = Color.Transparent,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        topBar = {
                            if (state.currentTab == AppTab.FILES && isViewingGoogleDrive && driveState.isMultiSelectMode) {
                                TopAppBar(
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        titleContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        navigationIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        actionIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                    navigationIcon = {
                                        IconButton(onClick = driveViewModel::clearSelection) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Clear Drive selection")
                                        }
                                    },
                                    title = {
                                        Text(
                                            text = "${driveState.selectedEntryIds.size} selected",
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                    },
                                    actions = {
                                        val selectedDriveEntries = driveState.selectedEntries
                                        val canPasteInDrive = driveState.clipboard != null || state.clipboard != null
                                        IconButton(onClick = driveViewModel::selectAllEntries) {
                                            Icon(Icons.Rounded.SelectAll, contentDescription = "Select all Drive items")
                                        }
                                        IconButton(
                                            onClick = {
                                                if (driveState.activeSection == DriveSection.TRASH) {
                                                    driveViewModel.deleteEntriesPermanently(selectedDriveEntries)
                                                } else {
                                                    driveViewModel.trashEntries(selectedDriveEntries)
                                                }
                                            },
                                            modifier = Modifier.testTag("drive_multiselect_top_delete_button"),
                                        ) {
                                            Icon(
                                                imageVector = if (driveState.activeSection == DriveSection.TRASH) {
                                                    Icons.Rounded.DeleteForever
                                                } else {
                                                    Icons.Rounded.Delete
                                                },
                                                contentDescription = if (driveState.activeSection == DriveSection.TRASH) {
                                                    "Delete selected Drive items permanently"
                                                } else {
                                                    "Move selected to Drive Trash"
                                                },
                                                tint = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                        Box {
                                            IconButton(
                                                onClick = { showDriveSelectionMenu = true },
                                                modifier = Modifier.testTag("drive_multiselect_more_button"),
                                            ) {
                                                Icon(Icons.Rounded.MoreVert, contentDescription = "More Drive actions")
                                            }
                                            DropdownMenu(
                                                expanded = showDriveSelectionMenu,
                                                onDismissRequest = { showDriveSelectionMenu = false },
                                            ) {
                                                if (driveState.activeSection == DriveSection.TRASH) {
                                                    DropdownMenuItem(
                                                        text = { Text("Restore") },
                                                        leadingIcon = {
                                                            Icon(
                                                                Icons.Rounded.RestoreFromTrash,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.primary,
                                                            )
                                                        },
                                                        onClick = {
                                                            showDriveSelectionMenu = false
                                                            driveViewModel.restoreEntries(selectedDriveEntries)
                                                        },
                                                        modifier = Modifier.testTag("drive_multiselect_restore_button"),
                                                    )
                                                    HorizontalDivider()
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                "Delete permanently",
                                                                color = MaterialTheme.colorScheme.error,
                                                            )
                                                        },
                                                        leadingIcon = {
                                                            Icon(
                                                                Icons.Rounded.DeleteForever,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.error,
                                                            )
                                                        },
                                                        onClick = {
                                                            showDriveSelectionMenu = false
                                                            driveViewModel.deleteEntriesPermanently(selectedDriveEntries)
                                                        },
                                                        modifier = Modifier.testTag("drive_multiselect_delete_forever_button"),
                                                    )
                                                } else {
                                                    DropdownMenuItem(
                                                        text = { Text("Cut") },
                                                        leadingIcon = { Icon(Icons.Rounded.ContentCut, contentDescription = null) },
                                                        onClick = {
                                                            showDriveSelectionMenu = false
                                                            viewModel.clearClipboard()
                                                            driveViewModel.stageDriveClipboard(selectedDriveEntries, ClipboardMode.CUT)
                                                        },
                                                        modifier = Modifier.testTag("drive_multiselect_cut_button"),
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Copy") },
                                                        leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                                        onClick = {
                                                            showDriveSelectionMenu = false
                                                            viewModel.clearClipboard()
                                                            driveViewModel.stageDriveClipboard(selectedDriveEntries, ClipboardMode.COPY)
                                                        },
                                                        modifier = Modifier.testTag("drive_multiselect_copy_button"),
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Paste") },
                                                        leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null) },
                                                        enabled = canPasteInDrive && !driveState.isBusy,
                                                        onClick = {
                                                            showDriveSelectionMenu = false
                                                            driveViewModel.clearSelection()
                                                            val localClip = state.clipboard
                                                            if (driveState.clipboard != null) {
                                                                driveViewModel.pasteDriveClipboardInDrive()
                                                            } else if (localClip != null) {
                                                                driveViewModel.uploadLocalFileItemsToDisk(
                                                                    items = localClip.items,
                                                                    deleteLocalAfterUpload = localClip.mode == ClipboardMode.CUT,
                                                                    onFinished = { viewModel.clearClipboard() },
                                                                )
                                                            }
                                                        },
                                                        modifier = Modifier.testTag("drive_multiselect_paste_button"),
                                                    )
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                "Delete",
                                                                color = MaterialTheme.colorScheme.error,
                                                            )
                                                        },
                                                        leadingIcon = {
                                                            Icon(
                                                                Icons.Rounded.DeleteOutline,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.error,
                                                            )
                                                        },
                                                        onClick = {
                                                            showDriveSelectionMenu = false
                                                            driveViewModel.trashEntries(selectedDriveEntries)
                                                        },
                                                        modifier = Modifier.testTag("drive_multiselect_trash_button"),
                                                    )
                                                    HorizontalDivider()
                                                    DropdownMenuItem(
                                                        text = { Text("Download to Files") },
                                                        leadingIcon = { Icon(Icons.Rounded.CloudDownload, contentDescription = null) },
                                                        onClick = {
                                                            showDriveSelectionMenu = false
                                                            driveViewModel.downloadEntriesToLocal(
                                                                entries = selectedDriveEntries,
                                                                destinationDirPath = activeLocalDestPath,
                                                                moveFromDrive = false,
                                                                destinationSafTreeUri = activeLocalSafTreeUri,
                                                                destinationLabelOverride = activeLocalDestLabel,
                                                            )
                                                        },
                                                        modifier = Modifier.testTag("drive_multiselect_download_button"),
                                                    )
                                                }
                                            }
                                        }
                                    },
                                )
                            } else if (state.isMultiSelectMode) {
                                TopAppBar(
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ),
                                    navigationIcon = {
                                        IconButton(onClick = viewModel::clearSelection) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                                        }
                                    },
                                    title = {
                                        Text(
                                            text = "${state.selectedPaths.size} selected",
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                    },
                                    actions = {
                                        val selectedItems = state.items.filter { it.path in state.selectedPaths }
                                        val canPasteHere = state.clipboard != null || driveState.clipboard != null
                                        IconButton(onClick = viewModel::selectAllInCurrentView) {
                                            Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
                                        }
                                        IconButton(
                                            onClick = {
                                                pendingDeleteRequest = PendingDeleteRequest(
                                                    items = selectedItems,
                                                    forcePermanent = selectedItems.any { it.isRootItem },
                                                )
                                            },
                                            modifier = Modifier.testTag("multiselect_top_delete_button"),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Delete,
                                                contentDescription = "Delete selected",
                                                tint = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                        Box {
                                            IconButton(
                                                onClick = { showSelectionMenu = true },
                                                modifier = Modifier.testTag("multiselect_more_button"),
                                            ) {
                                                Icon(Icons.Rounded.MoreVert, contentDescription = "More file actions")
                                            }
                                            DropdownMenu(
                                                expanded = showSelectionMenu,
                                                onDismissRequest = { showSelectionMenu = false },
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text("Cut") },
                                                    leadingIcon = { Icon(Icons.Rounded.ContentCut, contentDescription = null) },
                                                    onClick = {
                                                        showSelectionMenu = false
                                                        driveViewModel.clearDriveClipboard()
                                                        viewModel.stageClipboard(selectedItems, ClipboardMode.CUT)
                                                    },
                                                    modifier = Modifier.testTag("multiselect_cut_button"),
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Copy") },
                                                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                                    onClick = {
                                                        showSelectionMenu = false
                                                        driveViewModel.clearDriveClipboard()
                                                        viewModel.stageClipboard(selectedItems, ClipboardMode.COPY)
                                                    },
                                                    modifier = Modifier.testTag("multiselect_copy_button"),
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Paste") },
                                                    leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null) },
                                                    enabled = canPasteHere,
                                                    onClick = {
                                                        showSelectionMenu = false
                                                        viewModel.clearSelection()
                                                        if (state.clipboard != null) {
                                                            viewModel.pasteClipboardHere()
                                                        } else if (driveState.clipboard != null) {
                                                            driveViewModel.pasteDriveClipboardToLocal(
                                                                destinationDirPath = activeLocalDestPath,
                                                                destinationSafTreeUri = activeLocalSafTreeUri,
                                                                destinationLabelOverride = activeLocalDestLabel,
                                                            )
                                                        }
                                                    },
                                                    modifier = Modifier.testTag("multiselect_paste_button"),
                                                )
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            "Delete",
                                                            color = MaterialTheme.colorScheme.error,
                                                        )
                                                    },
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.Rounded.DeleteOutline,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.error,
                                                        )
                                                    },
                                                    onClick = {
                                                        showSelectionMenu = false
                                                        pendingDeleteRequest = PendingDeleteRequest(
                                                            items = selectedItems,
                                                            forcePermanent = selectedItems.any { it.isRootItem },
                                                        )
                                                    },
                                                    modifier = Modifier.testTag("multiselect_delete_button"),
                                                )
                                                HorizontalDivider()
                                                DropdownMenuItem(
                                                    text = { Text("Move to folder…") },
                                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null) },
                                                    onClick = {
                                                        showSelectionMenu = false
                                                        transferRequest = PendingTransferRequest(selectedItems, FileTransferOperation.MOVE)
                                                    },
                                                    modifier = Modifier.testTag("multiselect_move_button"),
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Compress…") },
                                                    leadingIcon = { Icon(Icons.Rounded.FolderZip, contentDescription = null) },
                                                    onClick = {
                                                        showSelectionMenu = false
                                                        compressDialogItems = selectedItems
                                                    },
                                                    modifier = Modifier.testTag("multiselect_compress_button"),
                                                )
                                                if (canPrintSelection(selectedItems)) {
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                if (selectedItems.size > 1) {
                                                                    "Print (${selectedItems.size} photos)"
                                                                } else {
                                                                    stringResource(R.string.action_print)
                                                                },
                                                            )
                                                        },
                                                        leadingIcon = { Icon(Icons.Rounded.Print, contentDescription = null) },
                                                        onClick = {
                                                            showSelectionMenu = false
                                                            viewModel.printItems(context, selectedItems)
                                                            viewModel.clearSelection()
                                                        },
                                                        modifier = Modifier.testTag("multiselect_print_button"),
                                                    )
                                                }
                                                if (selectedItems.isNotEmpty()) {
                                                    DropdownMenuItem(
                                                        text = { Text("Send to Google Drive") },
                                                        leadingIcon = { Icon(Icons.Rounded.AddToDrive, contentDescription = null) },
                                                        onClick = {
                                                            showSelectionMenu = false
                                                            pendingDriveSendItems = selectedItems
                                                            viewModel.clearSelection()
                                                        },
                                                        modifier = Modifier.testTag("multiselect_send_drive_button"),
                                                    )
                                                }
                                            }
                                        }
                                    },
                                )
                            } else if (state.isSearchActive && state.currentTab == AppTab.FILES) {
                                TopAppBar(
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                    ),
                                    navigationIcon = {
                                        IconButton(onClick = { viewModel.setSearchActive(false) }) {
                                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Close search")
                                        }
                                    },
                                    title = {
                                        OutlinedTextField(
                                            value = state.searchQuery,
                                            onValueChange = viewModel::updateSearchQuery,
                                            singleLine = true,
                                            placeholder = { Text(stringResource(R.string.search_placeholder)) },
                                            trailingIcon = {
                                                if (state.searchQuery.isNotEmpty()) {
                                                    IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                                        Icon(Icons.Rounded.Close, contentDescription = "Clear query")
                                                    }
                                                }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("search_text_field"),
                                        )
                                    },
                                )
                            } else {
                                TopAppBar(
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = Color.Transparent,
                                        navigationIconContentColor = if (state.themeConfig.useCustomIconColor) {
                                            customIconTint
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        actionIconContentColor = if (state.themeConfig.useCustomIconColor) {
                                            customIconTint
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    ),
                                    navigationIcon = {
                                        if (state.currentTab == AppTab.FILES && isViewingGoogleDrive && driveState.isConnected && driveState.canNavigateUp) {
                                            IconButton(
                                                onClick = { driveViewModel.navigateUp() },
                                                modifier = Modifier.testTag("drive_navigate_up_button"),
                                            ) {
                                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Parent Drive folder")
                                            }
                                        } else if (state.currentTab == AppTab.FILES && !isViewingGoogleDrive && state.canNavigateUp) {
                                            IconButton(
                                                onClick = { viewModel.navigateUp() },
                                                modifier = Modifier.testTag("navigate_up_button"),
                                            ) {
                                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Parent folder")
                                            }
                                        } else if (state.currentTab == AppTab.SETTINGS && settingsSubmenu != SettingsSubmenu.NONE) {
                                            IconButton(
                                                onClick = { settingsSubmenu = SettingsSubmenu.NONE },
                                                modifier = Modifier.testTag("settings_submenu_back_button"),
                                            ) {
                                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Settings")
                                            }
                                        }
                                    },
                                    title = {
                                        val titleText = when (state.currentTab) {
                                            AppTab.FILES -> if (isViewingGoogleDrive) {
                                                if (driveState.isConnected) driveState.currentFolderName else "Google Drive"
                                            } else {
                                                state.breadcrumbs.lastOrNull()?.let {
                                                    if (it.isRoot) stringResource(R.string.app_name) else it.name
                                                } ?: stringResource(R.string.app_name)
                                            }
                                            AppTab.NETWORK -> stringResource(R.string.nav_network)
                                            AppTab.RECYCLE_BIN -> stringResource(R.string.nav_recycle_bin)
                                            AppTab.STORAGE -> stringResource(R.string.nav_storage)
                                            AppTab.SETTINGS -> when (settingsSubmenu) {
                                                SettingsSubmenu.THEME -> "Theme Studio"
                                                SettingsSubmenu.FILES_TAB -> "Files Tab Customization"
                                                SettingsSubmenu.ROOT -> "Root Explorer"
                                                SettingsSubmenu.NONE -> stringResource(R.string.nav_settings)
                                            }
                                        }
                                        Text(
                                            text = titleText,
                                            style = MaterialTheme.typography.headlineSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    actions = {
                                        if (state.currentTab == AppTab.FILES && !isViewingGoogleDrive && state.hasAllFilesAccess) {
                                            if (state.filesTabConfig.showToolbarSearch) {
                                                IconButton(
                                                    onClick = { viewModel.setSearchActive(true) },
                                                    modifier = Modifier.testTag("search_action_button"),
                                                ) {
                                                    Icon(Icons.Rounded.Search, contentDescription = "Search files")
                                                }
                                            }
                                            if (!useNavRail && state.dragAndDropEnabled) {
                                                IconButton(
                                                    onClick = viewModel::toggleQuickShelf,
                                                    modifier = Modifier.testTag("toggle_quick_shelf_button"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.ViewCarousel,
                                                        contentDescription = "Toggle quick drop shelf",
                                                        tint = if (state.showQuickShelf) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                    )
                                                }
                                            }
                                            if (state.filesTabConfig.showToolbarViewToggle) {
                                                IconButton(
                                                    onClick = viewModel::toggleViewMode,
                                                    modifier = Modifier.testTag("toggle_view_mode_button"),
                                                ) {
                                                    Icon(
                                                        imageVector = if (state.viewMode == ViewMode.LIST) {
                                                            Icons.Rounded.GridView
                                                        } else {
                                                            Icons.AutoMirrored.Rounded.ViewList
                                                        },
                                                        contentDescription = "Toggle list or grid view",
                                                    )
                                                }
                                            }
                                            if (state.filesTabConfig.showToolbarSort) {
                                                Box {
                                                    IconButton(
                                                        onClick = { showSortMenu = true },
                                                        modifier = Modifier.testTag("sort_menu_button"),
                                                    ) {
                                                        Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort files")
                                                    }
                                                    DropdownMenu(
                                                        expanded = showSortMenu,
                                                        onDismissRequest = { showSortMenu = false },
                                                    ) {
                                                        SortOption.entries.forEach { option ->
                                                            DropdownMenuItem(
                                                                text = { Text(option.label) },
                                                                trailingIcon = {
                                                                    if (state.sortOption == option) {
                                                                        Icon(Icons.Rounded.Check, contentDescription = null)
                                                                    }
                                                                },
                                                                onClick = {
                                                                    viewModel.setSortOption(option)
                                                                    showSortMenu = false
                                                                },
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            val activeUsbDrive = state.activeDrive?.takeIf { it.isRemovable }
                                            if (activeUsbDrive != null) {
                                                Box {
                                                    IconButton(
                                                        onClick = { showUsbOptionsMenu = true },
                                                        modifier = Modifier.testTag("usb_drive_more_menu"),
                                                    ) {
                                                        Icon(Icons.Rounded.MoreVert, contentDescription = "USB drive options")
                                                    }
                                                    DropdownMenu(
                                                        expanded = showUsbOptionsMenu,
                                                        onDismissRequest = { showUsbOptionsMenu = false },
                                                    ) {
                                                        DropdownMenuItem(
                                                            text = { Text(stringResource(R.string.action_refresh_drives)) },
                                                            leadingIcon = {
                                                                Icon(Icons.Rounded.Refresh, contentDescription = null)
                                                            },
                                                            onClick = {
                                                                showUsbOptionsMenu = false
                                                                viewModel.refreshDrives(notify = true)
                                                            },
                                                        )
                                                        HorizontalDivider()
                                                        DropdownMenuItem(
                                                            text = {
                                                                Text(
                                                                    text = stringResource(R.string.action_format_usb_option),
                                                                    color = MaterialTheme.colorScheme.error,
                                                                )
                                                            },
                                                            leadingIcon = {
                                                                Icon(
                                                                    Icons.Rounded.CleaningServices,
                                                                    contentDescription = null,
                                                                    tint = MaterialTheme.colorScheme.error,
                                                                )
                                                            },
                                                            onClick = {
                                                                showUsbOptionsMenu = false
                                                                viewModel.openPartitionManager()
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        if (!(state.currentTab == AppTab.SETTINGS && settingsSubmenu != SettingsSubmenu.NONE)) {
                                            IconButton(
                                                onClick = {
                                                    viewModel.dismissActiveNotification()
                                                    showNotificationCenter = true
                                                },
                                                modifier = Modifier.testTag("open_notifications_center_button"),
                                            ) {
                                                if (state.unreadNotificationCount > 0) {
                                                    BadgedBox(
                                                        badge = {
                                                            Badge {
                                                                Text(
                                                                    text = if (state.unreadNotificationCount > 9) {
                                                                        "9+"
                                                                    } else {
                                                                        "${state.unreadNotificationCount}"
                                                                    },
                                                                )
                                                            }
                                                        },
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Notifications,
                                                            contentDescription = "Notifications (${state.unreadNotificationCount} unread)",
                                                            tint = MaterialTheme.colorScheme.primary,
                                                        )
                                                    }
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Notifications,
                                                        contentDescription = "Notifications",
                                                    )
                                                }
                                            }
                                        }
                                    },
                                )
                            }
                        },
                        floatingActionButton = {
                            val showLocalAddFab = state.currentTab == AppTab.FILES &&
                                !isViewingGoogleDrive &&
                                state.hasAllFilesAccess &&
                                state.filesTabConfig.showAddFab &&
                                !dragController.isDragging &&
                                !state.isMultiSelectMode
                            val showDriveAddFab = state.currentTab == AppTab.FILES &&
                                isViewingGoogleDrive &&
                                driveState.isConnected &&
                                driveState.activeSection != DriveSection.TRASH &&
                                state.filesTabConfig.showAddFab &&
                                !driveState.isMultiSelectMode &&
                                !driveState.isBusy
                            if (showLocalAddFab || showDriveAddFab) {
                                ExtendedFloatingActionButton(
                                    onClick = {
                                        createTargetIsGoogleDrive = showDriveAddFab
                                        showCreateSheet = true
                                    },
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                    text = { Text("Add") },
                                    modifier = Modifier.testTag("fab_add_content"),
                                )
                            }
                        },
                        bottomBar = {
                            if (!dragController.isDragging) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    // Backgrounded Local/USB Transfer Pill
                                    val bgLocalProgress = state.transferProgress?.takeIf { state.isTransferBackgrounded }
                                    if (bgLocalProgress != null) {
                                        BackgroundTransferPill(
                                            progress = bgLocalProgress,
                                            onExpand = viewModel::expandBackgroundTransfer,
                                            onCancel = viewModel::cancelTransfer,
                                            modifier = if (useNavRail) Modifier.navigationBarsPadding() else Modifier,
                                        )
                                    }
                                    // Backgrounded Google Drive Transfer Pill
                                    val bgDriveProgress = driveState.activeTransfer?.takeIf { driveState.isTransferBackgrounded }
                                    if (bgDriveProgress != null) {
                                        BackgroundTransferPill(
                                            progress = bgDriveProgress,
                                            onExpand = driveViewModel::expandBackgroundTransfer,
                                            onCancel = driveViewModel::cancelActiveTransfer,
                                            modifier = if (useNavRail) Modifier.navigationBarsPadding() else Modifier,
                                        )
                                    }
                                    // Backgrounded Network (FTP / SMB) Transfer Pill
                                    val bgNetworkProgress = networkState.activeTransfer?.takeIf { networkState.isTransferBackgrounded }
                                    if (bgNetworkProgress != null) {
                                        BackgroundTransferPill(
                                            progress = bgNetworkProgress,
                                            onExpand = networkViewModel::expandBackgroundTransfer,
                                            onCancel = networkViewModel::cancelConflictTransfer,
                                            modifier = if (useNavRail) Modifier.navigationBarsPadding() else Modifier,
                                        )
                                    }
                                    // Persistent cross-storage clipboard bar (Local/USB <-> Local/USB or Local/USB -> Google Drive)
                                    state.clipboard?.let { clip ->
                                        val destName = state.breadcrumbs.lastOrNull()?.name ?: state.activeRootLabel
                                        ClipboardActionBar(
                                            clipboard = clip,
                                            destinationFolderName = destName,
                                            isInFilesBrowser = state.currentTab == AppTab.FILES,
                                            isViewingGoogleDrive = isViewingGoogleDrive,
                                            isGoogleDriveConnected = driveState.isConnected,
                                            googleDriveFolderName = driveState.currentFolderName,
                                            isBusy = driveState.isBusy,
                                            onPasteHere = {
                                                if (state.currentTab != AppTab.FILES) {
                                                    viewModel.selectTab(AppTab.FILES)
                                                } else if (isViewingGoogleDrive) {
                                                    driveViewModel.uploadLocalFileItemsToDisk(
                                                        items = clip.items,
                                                        deleteLocalAfterUpload = clip.mode == ClipboardMode.CUT,
                                                        onFinished = { viewModel.clearClipboard() },
                                                    )
                                                } else {
                                                    viewModel.pasteClipboardHere()
                                                }
                                            },
                                            onClear = viewModel::clearClipboard,
                                            modifier = if (useNavRail) Modifier.navigationBarsPadding() else Modifier,
                                        )
                                    }
                                    // Persistent Google Drive clipboard bar (Google Drive <-> Local/USB or Google Drive -> Google Drive)
                                    driveState.clipboard?.let { driveClip ->
                                        val localDestName = activeLocalDestLabel
                                        DriveClipboardActionBar(
                                            clipboard = driveClip,
                                            localDestinationName = localDestName,
                                            driveDestinationName = driveState.currentFolderName,
                                            isInFilesBrowser = state.currentTab == AppTab.FILES,
                                            isViewingGoogleDrive = isViewingGoogleDrive,
                                            isDriveTrashSection = driveState.activeSection == DriveSection.TRASH,
                                            isBusy = driveState.isBusy,
                                            onPasteHere = {
                                                if (state.currentTab != AppTab.FILES) {
                                                    viewModel.selectTab(AppTab.FILES)
                                                } else if (isViewingGoogleDrive) {
                                                    driveViewModel.pasteDriveClipboardInDrive()
                                                } else {
                                                    driveViewModel.pasteDriveClipboardToLocal(
                                                        destinationDirPath = activeLocalDestPath,
                                                        destinationSafTreeUri = activeLocalSafTreeUri,
                                                        destinationLabelOverride = activeLocalDestLabel,
                                                    )
                                                }
                                            },
                                            onClear = driveViewModel::clearDriveClipboard,
                                            modifier = if (useNavRail) Modifier.navigationBarsPadding() else Modifier,
                                        )
                                    }
                                    if (!useNavRail) {
                                        NavigationBar(
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            tonalElevation = 2.dp,
                                        ) {
                                            destinations.forEach { dest ->
                                                val selected = state.currentTab == dest.tab
                                                NavigationBarItem(
                                                    selected = selected,
                                                    onClick = { viewModel.selectTab(dest.tab) },
                                                    colors = navBarItemColors,
                                                    icon = {
                                                        if (dest.tab == AppTab.RECYCLE_BIN && state.trashEntries.isNotEmpty()) {
                                                            BadgedBox(
                                                                badge = {
                                                                    Badge { Text("${state.trashEntries.size}") }
                                                                },
                                                            ) {
                                                                Icon(
                                                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                                    contentDescription = stringResource(dest.labelRes),
                                                                )
                                                            }
                                                        } else if (dest.tab == AppTab.NETWORK && networkState.wifiTransfer.isRunning) {
                                                            BadgedBox(badge = { Badge() }) {
                                                                Icon(
                                                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                                    contentDescription = stringResource(dest.labelRes),
                                                                )
                                                            }
                                                        } else {
                                                            Icon(
                                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                                contentDescription = stringResource(dest.labelRes),
                                                            )
                                                        }
                                                    },
                                                    label = {
                                                        Text(
                                                            text = stringResource(dest.labelRes),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    },
                                                    modifier = Modifier.testTag("nav_bar_${dest.tab.name.lowercase()}"),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        },
                    ) { innerPadding ->
                        val tabBodyModifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)

                        when (state.currentTab) {
                            AppTab.FILES -> FilesBrowserTab(
                                state = state,
                                activeRootPath = viewModel.activeRootPath(),
                                onRequestAllFilesAccess = ::requestAllFilesAccess,
                                onSelectDrive = { drive ->
                                    isViewingGoogleDrive = false
                                    driveViewModel.clearSelection()
                                    viewModel.selectDrive(drive)
                                },
                                onNavigateFolder = viewModel::navigateToDirectory,
                                onOpenItem = viewModel::openItem,
                                onToggleSelect = viewModel::toggleSelection,
                                onOpenOptions = { optionsSheetItem = it },
                                onDropComplete = ::handleDrop,
                                onDismissDragTip = viewModel::dismissDragTip,
                                onRequestCreateFolder = { showCreateFolderDialog = true },
                                onQuickShelfHeightChange = viewModel::setQuickShelfHeightDp,
                                onToggleQuickShelfSizeLocked = viewModel::toggleQuickShelfSizeLocked,
                                onSelectQuickFilter = viewModel::setFilesQuickFilter,
                                onRemountRoot = viewModel::remountCurrentRootPartition,
                                isViewingGoogleDrive = isViewingGoogleDrive,
                                isGoogleDriveMounted = driveState.isConnected,
                                googleDriveFreeBytes = driveState.quota.freeBytes,
                                googleDriveFolderName = driveState.currentFolderName,
                                onOpenGoogleDriveDisk = {
                                    viewModel.clearSelection()
                                    viewModel.setSearchActive(false)
                                    isViewingGoogleDrive = true
                                },
                                googleDriveContent = {
                                    GoogleDrivePanel(
                                        state = driveState,
                                        currentBrowsedPath = currentLocalBrowsedPath,
                                        destinationFolderLabel = activeLocalDestLabel,
                                        dragAndDropEnabled = state.dragAndDropEnabled,
                                        onDropDriveEntries = ::handleDriveDrop,
                                        onRefreshStatus = driveViewModel::refreshDriveAppStatus,
                                        onConnectDisk = driveViewModel::connectDriveDisk,
                                        onConsumePendingConsent = driveViewModel::consumePendingConsent,
                                        onConsentResult = driveViewModel::onConsentActivityResult,
                                        onDisconnectDisk = driveViewModel::disconnectDriveDisk,
                                        onRefreshFolder = { driveViewModel.refreshCurrentFolder(refreshQuota = true) },
                                        onSelectSection = driveViewModel::selectSection,
                                        onOpenFolder = driveViewModel::openFolder,
                                        onNavigateBreadcrumb = driveViewModel::navigateBreadcrumb,
                                        onNavigateUp = { driveViewModel.navigateUp() },
                                        onSearchQueryChange = driveViewModel::setSearchQuery,
                                        onSelectSortOption = driveViewModel::setSortOption,
                                        onCreateFolder = driveViewModel::createFolder,
                                        onUploadPickedUrisToDisk = driveViewModel::uploadPickedUrisToDisk,
                                        onToggleEntrySelect = driveViewModel::toggleEntrySelection,
                                        onCopyEntry = { entry ->
                                            viewModel.clearClipboard()
                                            driveViewModel.stageDriveClipboard(listOf(entry), ClipboardMode.COPY)
                                        },
                                        onCutEntry = { entry ->
                                            viewModel.clearClipboard()
                                            driveViewModel.stageDriveClipboard(listOf(entry), ClipboardMode.CUT)
                                        },
                                        onDownloadEntry = { entry ->
                                            driveViewModel.downloadEntryToLocal(
                                                entry = entry,
                                                destinationDirPath = activeLocalDestPath,
                                                moveFromDrive = false,
                                                destinationSafTreeUri = activeLocalSafTreeUri,
                                                destinationLabelOverride = activeLocalDestLabel,
                                            )
                                        },
                                        onMoveEntryToLocal = { entry ->
                                            driveViewModel.downloadEntryToLocal(
                                                entry = entry,
                                                destinationDirPath = activeLocalDestPath,
                                                moveFromDrive = true,
                                                destinationSafTreeUri = activeLocalSafTreeUri,
                                                destinationLabelOverride = activeLocalDestLabel,
                                            )
                                        },
                                        onOpenEntryInViewer = driveViewModel::openEntryInFolioViewer,
                                        onRenameEntry = driveViewModel::renameEntry,
                                        onToggleStar = driveViewModel::toggleStar,
                                        onTrashEntry = driveViewModel::trashEntry,
                                        onRestoreEntry = driveViewModel::restoreEntry,
                                        onDeleteEntryPermanently = driveViewModel::deleteEntryPermanently,
                                        onOpenDriveApp = driveViewModel::openDriveApp,
                                        onSendPickedUris = driveViewModel::sendPickedUrisToDrive,
                                        onSendCurrentFolderAsZip = { folder ->
                                            driveViewModel.sendLocalTargetsAsZip(listOf(folder), viewModel.repository::getShareUri)
                                        },
                                        onSendCurrentFolderFiles = { folder ->
                                            driveViewModel.sendLocalTargetsAsFiles(listOf(folder), viewModel.repository::getShareUri)
                                        },
                                        onImportFromDrive = { uris ->
                                            driveViewModel.importFromGoogleDrive(uris, currentLocalBrowsedPath)
                                        },
                                        onOpenFileFromDrive = driveViewModel::openPickedDriveFileInViewer,
                                        onClearRecent = driveViewModel::clearRecentTransfers,
                                    )
                                },
                                modifier = tabBodyModifier,
                            )
                            AppTab.NETWORK -> NetworkingTab(
                                state = networkState,
                                networkViewModel = networkViewModel,
                                currentBrowsedPath = currentLocalBrowsedPath,
                                onNotify = viewModel::notifyFeedback,
                                modifier = tabBodyModifier,
                            )
                            AppTab.RECYCLE_BIN -> RecycleBinTab(
                                trashEntries = state.trashEntries,
                                recycleBinEnabled = state.recycleBinEnabled,
                                onToggleRecycleBin = viewModel::setRecycleBinEnabled,
                                onRestoreTrash = viewModel::restoreTrashEntry,
                                onDeleteForever = viewModel::deleteTrashEntryPermanently,
                                onEmptyTrash = viewModel::emptyTrash,
                                onRestoreTrashBatch = viewModel::restoreTrashEntries,
                                onDeleteForeverBatch = viewModel::deleteTrashEntriesPermanently,
                                modifier = tabBodyModifier,
                            )
                            AppTab.STORAGE -> StorageAndTrashTab(
                                totalBytes = state.storageTotalBytes,
                                breakdown = state.storageBreakdown,
                                hasAllFilesAccess = state.hasAllFilesAccess,
                                drives = state.drives,
                                onRequestAllFilesAccess = ::requestAllFilesAccess,
                                onRefreshDrives = { viewModel.refreshDrives(notify = true) },
                                onOpenDrive = { drive ->
                                    isViewingGoogleDrive = false
                                    viewModel.selectDrive(drive)
                                },
                                onFormatDrive = { viewModel.openPartitionManager() },
                                onOpenPartitionManager = viewModel::openPartitionManager,
                                storageCleanerEnabled = state.storageCleanerEnabled,
                                onOpenStorageCleaner = viewModel::openStorageCleaner,
                                latestSpeedTestResults = speedTestState.latestByDriveId,
                                onOpenSpeedTest = { targetDrive ->
                                    if (targetDrive != null) {
                                        speedTestViewModel.selectDrive(targetDrive.id)
                                    }
                                    viewModel.openStorageSpeedTest()
                                },
                                isGoogleDriveMounted = driveState.isConnected,
                                isGoogleDriveConnecting = driveState.isConnecting,
                                googleDriveEmail = driveState.account.emailAddress,
                                googleDriveUsedBytes = driveState.quota.usageBytes,
                                googleDriveTotalBytes = driveState.quota.limitBytes,
                                googleDriveFreeBytes = driveState.quota.freeBytes,
                                onOpenGoogleDrive = {
                                    isViewingGoogleDrive = true
                                    viewModel.selectTab(AppTab.FILES)
                                },
                                onMountGoogleDrive = {
                                    isViewingGoogleDrive = true
                                    viewModel.selectTab(AppTab.FILES)
                                    driveViewModel.connectDriveDisk()
                                },
                                onUnmountGoogleDrive = driveViewModel::disconnectDriveDisk,
                                modifier = tabBodyModifier,
                            )
                            AppTab.SETTINGS -> SettingsTab(
                                themeConfig = state.themeConfig,
                                filesTabConfig = state.filesTabConfig,
                                viewMode = state.viewMode,
                                sortOption = state.sortOption,
                                settingsLastSavedAt = state.settingsLastSavedAt,
                                hasSavedSettingsSnapshot = state.hasSavedSettingsSnapshot,
                                activeSubmenu = settingsSubmenu,
                                onSelectSubmenu = { settingsSubmenu = it },
                                dragAndDropEnabled = state.dragAndDropEnabled,
                                showQuickShelf = state.showQuickShelf,
                                recycleBinEnabled = state.recycleBinEnabled,
                                backgroundFileOpsEnabled = state.backgroundFileOpsEnabled,
                                appLoggingEnabled = state.appLoggingEnabled,
                                appLogCount = state.appLogEntries.size,
                                pinnedFoldersEnabled = state.pinnedFoldersEnabled,
                                storageCleanerEnabled = state.storageCleanerEnabled,
                                fileInspectorEnabled = state.fileInspectorEnabled,
                                showHiddenFiles = state.showHiddenFiles,
                                showFolderSizes = state.showFolderSizes,
                                showFileTimestamps = state.showFileTimestamps,
                                rootModeEnabled = state.rootModeEnabled,
                                rootStatus = state.rootStatus,
                                isCheckingRoot = state.isCheckingRoot,
                                onUpdateTheme = viewModel::updateThemeConfig,
                                onResetTheme = viewModel::resetThemeConfig,
                                onUpdateFilesTab = viewModel::updateFilesTabConfig,
                                onResetFilesTab = viewModel::resetFilesTabConfig,
                                onSaveAllSettings = viewModel::saveAllSettings,
                                onRestoreSavedSettings = viewModel::restoreSavedSettingsSnapshot,
                                onExportSettings = {
                                    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                                    runCatching { exportSettingsLauncher.launch("folio-settings-$stamp.json") }
                                        .onFailure { viewModel.notifyFeedback("Unable to open file picker") }
                                },
                                onImportSettings = {
                                    runCatching { importSettingsLauncher.launch(arrayOf("application/json", "*/*")) }
                                        .onFailure { viewModel.notifyFeedback("Unable to open file picker") }
                                },
                                onSetViewMode = viewModel::setViewMode,
                                onSetSortOption = viewModel::setSortOption,
                                onToggleDragAndDrop = viewModel::setDragAndDropEnabled,
                                onToggleQuickShelf = viewModel::toggleQuickShelf,
                                onToggleRecycleBin = viewModel::setRecycleBinEnabled,
                                onToggleBackgroundFileOps = { enabled ->
                                    if (enabled) requestNotificationPermissionIfNeeded()
                                    viewModel.setBackgroundFileOpsEnabled(enabled)
                                },
                                onToggleAppLogging = viewModel::setAppLoggingEnabled,
                                onOpenAppLogs = viewModel::openAppLogs,
                                onTogglePinnedFolders = viewModel::setPinnedFoldersEnabled,
                                onToggleStorageCleaner = viewModel::setStorageCleanerEnabled,
                                onToggleFileInspector = viewModel::setFileInspectorEnabled,
                                onToggleShowHiddenFiles = viewModel::setShowHiddenFiles,
                                onToggleShowFolderSizes = viewModel::setShowFolderSizes,
                                onToggleShowFileTimestamps = viewModel::setShowFileTimestamps,
                                onToggleRootMode = viewModel::setRootModeEnabled,
                                onTestRootAccess = { viewModel.recheckRootAccess(silent = false) },
                                onOpenRootDrive = {
                                    isViewingGoogleDrive = false
                                    viewModel.openRootDrive()
                                },
                                onNotify = viewModel::notifyFeedback,
                                modifier = tabBodyModifier,
                            )
                        }
                    }
                }
            }

            // Global Floating Drag Preview & Quick-Action Drop Dock Overlay
            if (state.dragAndDropEnabled) {
                DragDropOverlay(
                    controller = dragController,
                    canMoveUp = state.currentTab == AppTab.FILES && if (isViewingGoogleDrive) {
                        driveState.isConnected && driveState.canNavigateUp
                    } else {
                        state.canNavigateUp
                    },
                )
            }

            // Full-Screen Built-In Multi-Format File Viewer
            AnimatedVisibility(
                visible = state.viewingFile != null,
                enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut(),
            ) {
                state.viewingFile?.let { file ->
                    FileViewerScreen(
                        file = file,
                        siblingImages = state.viewerSiblingImages,
                        siblingAudioFiles = state.viewerSiblingAudio,
                        repository = viewModel.repository,
                        onBack = viewModel::closeViewer,
                        onSwitchImage = viewModel::switchViewerFile,
                        onInstallApk = ::installApk,
                        onExtractHere = { viewModel.extractArchive(it, extractToSubfolder = false) },
                        onExtractToFolder = { viewModel.extractArchive(it, extractToSubfolder = true) },
                        onPrint = { viewModel.printFile(context, it) },
                        onShare = ::shareFile,
                        onExport = ::exportFile,
                        onDelete = { pendingDeleteRequest = PendingDeleteRequest(listOf(it)) },
                        onFileModified = viewModel::onViewerFileModified,
                    )
                }
            }
            // Full-Screen USB Partition & Format Manager (MBR/GPT · FAT32 & exFAT · Quick Format)
            AnimatedVisibility(
                visible = state.showPartitionManager,
                enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut(),
            ) {
                UsbPartitionManagerScreen(
                    hardwareDevices = state.usbHardwareDevices,
                    inspection = state.usbInspection,
                    isInspecting = state.isInspectingUsb,
                    formatProgress = state.usbFormatProgress,
                    completedSummary = state.usbFormatCompletedSummary,
                    errorMessage = state.usbPartitionError,
                    onClose = viewModel::closePartitionManager,
                    onRefreshHardware = { viewModel.refreshUsbHardware(autoInspectFirstPermitted = false) },
                    onRequestUsbPermission = ::requestUsbHostPermission,
                    onInspectDevice = viewModel::inspectUsbHardware,
                    onStartPartitionAndFormat = viewModel::runUsbPartitionAndFormat,
                    onCancelFormat = viewModel::cancelUsbFormat,
                    onDismissCompleted = viewModel::dismissUsbFormatSummary,
                    onDismissError = viewModel::dismissUsbPartitionError,
                )
            }
            // Full-Screen Storage Cleaner (Duplicates, Large Files & Empty Folders)
            AnimatedVisibility(
                visible = state.showStorageCleaner && state.storageCleanerEnabled,
                enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut(),
            ) {
                StorageCleanerScreen(
                    drives = state.drives,
                    isScanning = state.isScanningCleaner,
                    progress = state.cleanerProgress,
                    report = state.cleanerReport,
                    recycleBinEnabled = state.recycleBinEnabled,
                    onStartScan = viewModel::startCleanerScan,
                    onCancelScan = viewModel::cancelCleanerScan,
                    onOpenItem = { item ->
                        if (item.isDirectory) {
                            viewModel.closeStorageCleaner()
                        }
                        viewModel.openItem(item)
                    },
                    onRequestDelete = { items ->
                        pendingDeleteRequest = PendingDeleteRequest(items)
                    },
                    onClose = viewModel::closeStorageCleaner,
                )
            }
            // Full-Screen Storage Speed Test (Internal & All Connected USB/SD Drives)
            AnimatedVisibility(
                visible = state.showStorageSpeedTest,
                enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut(),
            ) {
                StorageSpeedTestScreen(
                    drives = state.drives,
                    state = speedTestState,
                    onSelectDrive = speedTestViewModel::selectDrive,
                    onSelectPreset = speedTestViewModel::selectPreset,
                    onUpdateSizeInput = speedTestViewModel::updateSizeInput,
                    onSelectSizeUnit = speedTestViewModel::selectSizeUnit,
                    onToggleRandom4k = speedTestViewModel::setIncludeRandom4k,
                    onToggleFlushCache = speedTestViewModel::setFlushWriteCache,
                    onStartSingleTest = { drive ->
                        speedTestViewModel.startSingleTest(drive, onNotify = viewModel::notifyFeedback)
                    },
                    onStartAllDrivesTest = { driveList ->
                        speedTestViewModel.startAllDrivesTest(driveList, onNotify = viewModel::notifyFeedback)
                    },
                    onCancelTest = {
                        speedTestViewModel.cancelTest(onNotify = viewModel::notifyFeedback)
                    },
                    onRefreshDrives = { viewModel.refreshDrives(notify = true) },
                    onUnlockDrive = viewModel::requestSafUnlockForDrive,
                    onClearHistory = speedTestViewModel::clearHistory,
                    onDismissError = speedTestViewModel::dismissError,
                    onCopySummary = speedTestViewModel::buildSummaryText,
                    onNotify = viewModel::notifyFeedback,
                    onClose = viewModel::closeStorageSpeedTest,
                )
            }
            // Full-Screen Whole-App Logs Viewer & Toggle
            AnimatedVisibility(
                visible = state.showAppLogs,
                enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut(),
            ) {
                AppLogsScreen(
                    loggingEnabled = state.appLoggingEnabled,
                    entries = state.appLogEntries,
                    onToggleLogging = viewModel::setAppLoggingEnabled,
                    onClearLogs = viewModel::clearAppLogs,
                    onBuildLogReport = viewModel::buildFullAppLogReport,
                    onShareLogReport = ::shareAppLogReport,
                    onNotify = viewModel::notifyFeedback,
                    onClose = viewModel::closeAppLogs,
                )
            }

            // Global Floating Notification Banner (renders crisply above all tabs & full-screen tools)
            val anyFullScreenOpen = state.viewingFile != null ||
                state.showPartitionManager ||
                (state.showStorageCleaner && state.storageCleanerEnabled) ||
                state.showStorageSpeedTest ||
                state.showAppLogs
            val hasAnyClipboard = state.clipboard != null || driveState.clipboard != null
            val targetToastBottomPadding = when {
                anyFullScreenOpen -> 16.dp
                !isNavRailLayout && !dragController.isDragging -> {
                    if (hasAnyClipboard) 156.dp else 92.dp
                }
                hasAnyClipboard && !dragController.isDragging -> 76.dp
                else -> 18.dp
            }
            val animatedToastBottomPadding by animateDpAsState(
                targetValue = targetToastBottomPadding,
                label = "toast_bottom_padding",
            )
            FolioFloatingNotificationOverlay(
                notification = if (showNotificationCenter) null else state.activeNotification,
                onDismiss = viewModel::dismissActiveNotification,
                onUndo = viewModel::performNotificationUndo,
                onOpenCenter = {
                    viewModel.dismissActiveNotification()
                    showNotificationCenter = true
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = animatedToastBottomPadding),
            )
        }
    }

    // Bottom Sheets & Dialogs
    if (showNotificationCenter) {
        FolioNotificationCenterSheet(
            notifications = state.notifications,
            onDismissSheet = {
                showNotificationCenter = false
                if (state.unreadNotificationCount > 0) {
                    viewModel.markAllNotificationsRead()
                }
            },
            onMarkAllRead = viewModel::markAllNotificationsRead,
            onDismissNotification = viewModel::dismissNotification,
            onClearAll = viewModel::clearAllNotifications,
            onUndo = viewModel::performNotificationUndo,
        )
    }

    if (showCreateSheet) {
        CreateActionSheet(
            title = if (createTargetIsGoogleDrive) "Add to Google Drive" else "Add to Folder",
            subtitle = if (createTargetIsGoogleDrive) {
                "Create new items or upload files to ${driveState.currentFolderName}"
            } else {
                "Create new items or bring files into this directory"
            },
            onDismiss = { showCreateSheet = false },
            onCreateFolder = { showCreateFolderDialog = true },
            onCreateDocument = { showCreateFileDialog = true },
            onImportPhotos = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onImportFiles = {
                documentImportLauncher.launch(arrayOf("*/*"))
            },
        )
    }

    if (showCreateFolderDialog) {
        CreateFolderDialog(
            onDismiss = { showCreateFolderDialog = false },
            onConfirm = { name ->
                if (createTargetIsGoogleDrive) {
                    driveViewModel.createFolder(name)
                } else {
                    viewModel.createFolder(name)
                }
            },
        )
    }

    if (showCreateFileDialog) {
        CreateTextFileDialog(
            onDismiss = { showCreateFileDialog = false },
            onConfirm = { fileName, content ->
                if (createTargetIsGoogleDrive) {
                    driveViewModel.createTextFile(fileName, content)
                } else {
                    viewModel.createTextFile(fileName, content)
                }
            },
        )
    }

    optionsSheetItem?.let { item ->
        val canPasteInSheet = state.clipboard != null || driveState.clipboard != null
        FileOptionsSheet(
            item = item,
            canPaste = canPasteInSheet,
            pinnedFoldersEnabled = state.pinnedFoldersEnabled && !item.isRootItem,
            isPinned = item.path in state.pinnedFolderPaths,
            fileInspectorEnabled = state.fileInspectorEnabled,
            showRootPermissions = item.isRootItem || (state.rootModeEnabled && state.rootStatus.isGranted && !item.isSafUri),
            onDismiss = { optionsSheetItem = null },
            onOpen = { viewModel.openItem(item) },
            onTogglePin = { viewModel.togglePinFolder(item) },
            onInspectDetails = { inspectingItem = item },
            onEditPermissions = { permissionsDialogItem = item },
            onMoveTo = { transferRequest = PendingTransferRequest(listOf(item), FileTransferOperation.MOVE) },
            onCopyTo = {
                driveViewModel.clearDriveClipboard()
                viewModel.stageClipboard(listOf(item), ClipboardMode.COPY)
            },
            onCutTo = {
                driveViewModel.clearDriveClipboard()
                viewModel.stageClipboard(listOf(item), ClipboardMode.CUT)
            },
            onPaste = {
                val targetPath = if (item.isDirectory) item.path else activeLocalDestPath
                val targetLabel = if (item.isDirectory) item.name else activeLocalDestLabel
                val targetSafTree = if (targetPath.startsWith("content://")) {
                    state.activeDrive?.safTreeUri
                } else {
                    null
                }
                if (state.clipboard != null) {
                    viewModel.pasteClipboardToFolder(targetPath, targetLabel)
                } else if (driveState.clipboard != null) {
                    driveViewModel.pasteDriveClipboardToLocal(
                        destinationDirPath = targetPath,
                        destinationSafTreeUri = targetSafTree,
                        destinationLabelOverride = targetLabel,
                    )
                }
            },
            onRename = { renameDialogItem = item },
            onInstallApk = { installApk(item) },
            onExtractHere = { viewModel.extractArchive(item, extractToSubfolder = false) },
            onExtractToFolder = { viewModel.extractArchive(item, extractToSubfolder = true) },
            onCompress = { compressDialogItems = listOf(item) },
            onPrint = { viewModel.printFile(context, item) },
            onShare = { shareFile(item) },
            onSendToGoogleDrive = { pendingDriveSendItems = listOf(item) },
            onExport = { exportFile(item) },
            onDelete = { pendingDeleteRequest = PendingDeleteRequest(listOf(item), forcePermanent = item.isRootItem) },
        )
    }

    permissionsDialogItem?.let { item ->
        RootPermissionsDialog(
            item = item,
            loadPermissions = viewModel::loadRootPermissions,
            onDismiss = { permissionsDialogItem = null },
            onApply = { octalMode, owner, group, recursive ->
                viewModel.applyRootPermissions(item, octalMode, owner, group, recursive)
            },
        )
    }

    pendingDriveSendItems?.let { itemsToSend ->
        SendToGoogleDriveDialog(
            itemsToSend = itemsToSend,
            isDriveDiskConnected = driveState.isConnected,
            mountedFolderName = driveState.currentFolderName,
            isBusy = driveState.isBusy,
            busyLabel = driveState.busyLabel,
            onDismiss = { pendingDriveSendItems = null },
            onUploadDirectToDisk = {
                driveViewModel.uploadLocalFileItemsToDisk(
                    items = itemsToSend,
                    deleteLocalAfterUpload = false,
                    onFinished = { pendingDriveSendItems = null },
                )
            },
            onMoveDirectToDisk = {
                driveViewModel.uploadLocalFileItemsToDisk(
                    items = itemsToSend,
                    deleteLocalAfterUpload = true,
                    onFinished = { pendingDriveSendItems = null },
                )
            },
            onSendAsZip = {
                driveViewModel.sendFileItemsAsZip(
                    items = itemsToSend,
                    getShareUri = viewModel.repository::getShareUri,
                    onFinished = { pendingDriveSendItems = null },
                )
            },
            onSendAsFiles = {
                driveViewModel.sendFileItemsAsFiles(
                    items = itemsToSend,
                    getShareUri = viewModel.repository::getShareUri,
                    onFinished = { pendingDriveSendItems = null },
                )
            },
        )
    }

    inspectingItem?.let { item ->
        if (state.fileInspectorEnabled) {
            FileDetailsInspectorSheet(
                item = item,
                onDismiss = { inspectingItem = null },
                onCopiedFeedback = viewModel::notifyFeedback,
            )
        }
    }

    pendingDeleteRequest?.let { req ->
        val hasRootItems = req.items.any { it.isRootItem }
        DeleteConfirmationDialog(
            items = req.items,
            recycleBinEnabled = state.recycleBinEnabled && !hasRootItems,
            initialForcePermanent = req.forcePermanent || hasRootItems,
            onConfirm = { permanent -> viewModel.deleteItems(req.items, forcePermanent = permanent || hasRootItems) },
            onDismiss = { pendingDeleteRequest = null },
        )
    }

    compressDialogItems?.let { items ->
        CompressArchiveDialog(
            itemsToPack = items,
            onDismiss = { compressDialogItems = null },
            onConfirm = { baseName, format, level ->
                viewModel.packItemsToArchive(items, baseName, format, level)
            },
        )
    }

    renameDialogItem?.let { item ->
        RenameItemDialog(
            item = item,
            onDismiss = { renameDialogItem = null },
            onConfirm = { newName -> viewModel.renameItem(item, newName) },
        )
    }

    pendingFolderDrop?.let { drop ->
        DropActionDialog(
            items = drop.items,
            targetFolderName = drop.folderName,
            onMoveHere = { viewModel.moveItemsToFolder(drop.items, drop.folderPath, drop.folderName) },
            onCopyHere = { viewModel.copyItemsToFolder(drop.items, drop.folderPath, drop.folderName) },
            onCutHere = { viewModel.cutItemsToFolder(drop.items, drop.folderPath, drop.folderName) },
            onDismiss = { pendingFolderDrop = null },
        )
    }

    pendingDriveUploadDrop?.let { drop ->
        DropActionDialog(
            items = drop.items,
            targetFolderName = "Google Drive (${drop.driveFolderName})",
            onMoveHere = {
                driveViewModel.uploadLocalFileItemsToDisk(
                    items = drop.items,
                    deleteLocalAfterUpload = true,
                )
            },
            onCopyHere = {
                driveViewModel.uploadLocalFileItemsToDisk(
                    items = drop.items,
                    deleteLocalAfterUpload = false,
                )
            },
            onCutHere = {
                driveViewModel.clearDriveClipboard()
                viewModel.stageClipboard(drop.items, ClipboardMode.CUT)
                isViewingGoogleDrive = true
            },
            onDismiss = { pendingDriveUploadDrop = null },
        )
    }

    pendingDriveFolderDrop?.let { drop ->
        DropActionDialog(
            items = drop.entries.map { it.toSummaryFileItem() },
            targetFolderName = drop.targetFolderName,
            onMoveHere = {
                driveViewModel.moveOrCopyDriveEntriesToFolder(
                    entries = drop.entries,
                    targetFolderId = drop.targetFolderId,
                    targetFolderName = drop.targetFolderName,
                    isMove = true,
                )
            },
            onCopyHere = {
                driveViewModel.moveOrCopyDriveEntriesToFolder(
                    entries = drop.entries,
                    targetFolderId = drop.targetFolderId,
                    targetFolderName = drop.targetFolderName,
                    isMove = false,
                )
            },
            onCutHere = {
                viewModel.clearClipboard()
                driveViewModel.stageDriveClipboard(drop.entries, ClipboardMode.CUT)
            },
            onDismiss = { pendingDriveFolderDrop = null },
        )
    }

    pendingDriveDownloadDrop?.let { drop ->
        DropActionDialog(
            items = drop.entries.map { it.toSummaryFileItem() },
            targetFolderName = drop.destLabel,
            onMoveHere = {
                driveViewModel.downloadEntriesToLocal(
                    entries = drop.entries,
                    destinationDirPath = drop.destPath,
                    moveFromDrive = true,
                    destinationSafTreeUri = drop.destSafTreeUri,
                    destinationLabelOverride = drop.destLabel,
                )
            },
            onCopyHere = {
                driveViewModel.downloadEntriesToLocal(
                    entries = drop.entries,
                    destinationDirPath = drop.destPath,
                    moveFromDrive = false,
                    destinationSafTreeUri = drop.destSafTreeUri,
                    destinationLabelOverride = drop.destLabel,
                )
            },
            onCutHere = {
                viewModel.clearClipboard()
                driveViewModel.stageDriveClipboard(drop.entries, ClipboardMode.CUT)
                state.drives.firstOrNull { it.id == drop.driveId }?.let { targetDrive ->
                    isViewingGoogleDrive = false
                    viewModel.selectDrive(targetDrive)
                }
            },
            onDismiss = { pendingDriveDownloadDrop = null },
        )
    }

    transferRequest?.let { req ->
        TransferToFolderDialog(
            itemsToTransfer = req.items,
            operation = req.operation,
            activeRootPath = viewModel.activeRootPath(),
            rootLabel = state.activeRootLabel,
            drives = state.drives,
            allFolders = state.allFolders,
            onDismiss = { transferRequest = null },
            onStageToClipboard = {
                val clipMode = if (req.operation == FileTransferOperation.CUT) ClipboardMode.CUT else ClipboardMode.COPY
                viewModel.stageClipboard(req.items, clipMode)
            },
            onSelectDestination = { path, name ->
                when (req.operation) {
                    FileTransferOperation.MOVE -> viewModel.moveItemsToFolder(req.items, path, name)
                    FileTransferOperation.COPY -> viewModel.copyItemsToFolder(req.items, path, name)
                    FileTransferOperation.CUT -> viewModel.cutItemsToFolder(req.items, path, name)
                }
            },
        )
    }

    state.pendingSafGrantDrive?.let { usbDrive ->
        FolioOperationDialog(
            onDismissRequest = viewModel::dismissSafGrantPrompt,
            title = "Unlock \"${usbDrive.label}\" in Folio",
            categoryLabel = "USB Access",
            subtitle = "Grant one-time Storage Access Framework permission",
            icon = Icons.Rounded.Usb,
            accent = MaterialTheme.colorScheme.tertiary,
            footer = {
                TextButton(onClick = viewModel::dismissSafGrantPrompt) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        launchingSafDrive = usbDrive
                        viewModel.dismissSafGrantPrompt()
                        val intent = viewModel.repository.usbStorageManager.buildOpenVolumeTreeIntent(usbDrive.volumeUuid)
                        runCatching { safUsbTreeLauncher.launch(intent) }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("confirm_unlock_usb_saf"),
                ) {
                    Text("Continue")
                }
            },
        ) {
            FolioDialogSectionCard {
                Text(
                    text = "Android restricts direct access to this USB drive's exFAT mount point.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Tap Continue, then tap \"Use this folder\" → \"Allow\" at the bottom of the permission screen to unlock full read, write, cut, copy, and paste access.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    formatDriveDialogTarget?.let { drive ->
        FormatUsbDriveDialog(
            drive = drive,
            onQuickFormat = { viewModel.quickFormatUsbDrive(drive) },
            onOpenSystemFormat = ::openSystemStorageSettings,
            onDismiss = { formatDriveDialogTarget = null },
        )
    }

    // Live Transfer Progress (size + speed + background option) & Duplicate Filename Conflict Resolution
    state.activeConflict?.let { conflict ->
        FileConflictDialog(
            conflict = conflict,
            onResolve = viewModel::resolveConflict,
            onCancelTransfer = viewModel::cancelTransfer,
        )
    } ?: driveState.activeConflict?.let { conflict ->
        FileConflictDialog(
            conflict = conflict,
            onResolve = driveViewModel::resolveConflict,
            onCancelTransfer = driveViewModel::cancelActiveTransfer,
        )
    } ?: networkState.activeConflict?.let { conflict ->
        FileConflictDialog(
            conflict = conflict,
            onResolve = networkViewModel::resolveConflict,
            onCancelTransfer = networkViewModel::cancelConflictTransfer,
        )
    } ?: state.transferProgress?.takeUnless { state.isTransferBackgrounded }?.let { progress ->
        TransferProgressDialog(
            progress = progress,
            onCancel = viewModel::cancelTransfer,
            canRunInBackground = state.backgroundFileOpsEnabled,
            onRunInBackground = {
                requestNotificationPermissionIfNeeded()
                viewModel.moveTransferToBackground()
            },
        )
    } ?: driveState.activeTransfer?.takeUnless { driveState.isTransferBackgrounded }?.let { driveProgress ->
        TransferProgressDialog(
            progress = driveProgress,
            onCancel = driveViewModel::cancelActiveTransfer,
            canRunInBackground = state.backgroundFileOpsEnabled,
            onRunInBackground = {
                requestNotificationPermissionIfNeeded()
                driveViewModel.moveTransferToBackground()
            },
        )
    } ?: networkState.activeTransfer?.takeUnless { networkState.isTransferBackgrounded }?.let { netProgress ->
        TransferProgressDialog(
            progress = netProgress,
            onCancel = networkViewModel::cancelConflictTransfer,
            canRunInBackground = state.backgroundFileOpsEnabled,
            onRunInBackground = {
                requestNotificationPermissionIfNeeded()
                networkViewModel.moveTransferToBackground()
            },
        )
    }
}
