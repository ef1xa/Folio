package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddToDrive
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.network.NetworkToolTab
import com.example.viewmodel.GoogleDriveUiState
import com.example.viewmodel.GoogleDriveViewModel
import com.example.viewmodel.NetworkUiState
import com.example.viewmodel.NetworkViewModel
import java.io.File

@Composable
fun NetworkingTab(
    state: NetworkUiState,
    networkViewModel: NetworkViewModel,
    driveState: GoogleDriveUiState,
    driveViewModel: GoogleDriveViewModel,
    currentBrowsedPath: String,
    onGetShareUri: (File) -> Uri,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(networkViewModel) {
        networkViewModel.onNetworkingTabVisibilityChanged(true)
        onDispose {
            networkViewModel.onNetworkingTabVisibilityChanged(false)
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Tool segmented switcher header
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                NetworkToolTab.entries.forEach { tool ->
                    val selected = state.activeToolTab == tool
                    val showLiveDot = (tool == NetworkToolTab.WIFI_TRANSFER && state.wifiTransfer.isRunning) ||
                        (tool == NetworkToolTab.GOOGLE_DRIVE && driveState.isConnected)
                    NetworkToolPill(
                        label = tool.label,
                        icon = toolIcon(tool),
                        selected = selected,
                        showLiveDot = showLiveDot,
                        onClick = { networkViewModel.selectToolTab(tool) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("network_subtab_${tool.name.lowercase()}"),
                    )
                }
            }
        }

        // Active tool panel
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.TopCenter,
        ) {
            when (state.activeToolTab) {
                NetworkToolTab.WIFI_TRANSFER -> LocalWifiTransferPanel(
                    transferState = state.wifiTransfer,
                    config = state.wifiConfig,
                    detectedLocalIp = state.detectedLocalIp,
                    currentBrowsedPath = currentBrowsedPath,
                    onUpdateConfig = networkViewModel::updateWifiConfig,
                    onStartServer = { networkViewModel.startWifiServer(currentBrowsedPath) },
                    onStopServer = networkViewModel::stopWifiServer,
                    onRefreshIp = networkViewModel::refreshLocalIp,
                    onClearEvents = networkViewModel::clearWifiEvents,
                    onNotify = onNotify,
                )

                NetworkToolTab.FTP -> FtpManagerPanel(
                    profiles = state.ftpProfiles,
                    connectedProfile = state.connectedFtpProfile,
                    currentPath = state.ftpCurrentPath,
                    entries = state.ftpEntries,
                    isBusy = state.isFtpBusy,
                    error = state.ftpError,
                    prefillHost = state.prefillFtpHost,
                    onConsumePrefill = networkViewModel::consumeFtpPrefill,
                    onSaveProfile = networkViewModel::saveFtpProfile,
                    onDeleteProfile = networkViewModel::deleteFtpProfile,
                    onConnect = networkViewModel::connectFtp,
                    onDisconnect = networkViewModel::disconnectFtp,
                    onNavigate = networkViewModel::navigateFtp,
                    onNavigateUp = networkViewModel::navigateFtpUp,
                    onRefresh = networkViewModel::refreshFtp,
                    onDownload = networkViewModel::downloadFtpFile,
                    onUploadUris = networkViewModel::uploadFtpUris,
                    onCreateFolder = networkViewModel::createFtpFolder,
                    onRename = networkViewModel::renameFtpEntry,
                    onDeleteEntry = networkViewModel::deleteFtpEntry,
                )

                NetworkToolTab.SMB -> SmbManagerPanel(
                    profiles = state.smbProfiles,
                    connectedProfile = state.connectedSmbProfile,
                    currentPath = state.smbCurrentPath,
                    entries = state.smbEntries,
                    isBusy = state.isSmbBusy,
                    error = state.smbError,
                    isScanningLan = state.isScanningLan,
                    discoveredHosts = state.discoveredHosts,
                    prefillHost = state.prefillSmbHost,
                    onConsumePrefill = networkViewModel::consumeSmbPrefill,
                    onScanLan = networkViewModel::scanLanHosts,
                    onConfigureFtpForHost = networkViewModel::openFtpPrefill,
                    onSaveProfile = networkViewModel::saveSmbProfile,
                    onDeleteProfile = networkViewModel::deleteSmbProfile,
                    onConnect = networkViewModel::connectSmb,
                    onDisconnect = networkViewModel::disconnectSmb,
                    onNavigate = networkViewModel::navigateSmb,
                    onNavigateUp = networkViewModel::navigateSmbUp,
                    onRefresh = networkViewModel::refreshSmb,
                    onDownload = networkViewModel::downloadSmbFile,
                    onUploadUris = networkViewModel::uploadSmbUris,
                    onCreateFolder = networkViewModel::createSmbFolder,
                    onRename = networkViewModel::renameSmbEntry,
                    onDeleteEntry = networkViewModel::deleteSmbEntry,
                )

                NetworkToolTab.GOOGLE_DRIVE -> GoogleDrivePanel(
                    state = driveState,
                    currentBrowsedPath = currentBrowsedPath,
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
                    onDownloadEntry = { entry ->
                        driveViewModel.downloadEntryToLocal(entry, currentBrowsedPath)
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
                        driveViewModel.sendLocalTargetsAsZip(listOf(folder), onGetShareUri)
                    },
                    onSendCurrentFolderFiles = { folder ->
                        driveViewModel.sendLocalTargetsAsFiles(listOf(folder), onGetShareUri)
                    },
                    onImportFromDrive = { uris ->
                        driveViewModel.importFromGoogleDrive(uris, currentBrowsedPath)
                    },
                    onClearRecent = driveViewModel::clearRecentTransfers,
                )

                NetworkToolTab.WIFI_ANALYZER -> WifiAnalyzerPanel(
                    hasLocationPermission = state.hasLocationPermission,
                    snapshot = state.wifiSnapshot,
                    rssiHistory = state.rssiHistory,
                    accessPoints = state.accessPoints,
                    selectedBand = state.selectedBand,
                    apSortMode = state.apSortMode,
                    channelScores = state.channelScores,
                    isScanningWifi = state.isScanningWifi,
                    isLiveMonitoring = state.isLiveMonitoring,
                    pingResult = state.pingResult,
                    isPinging = state.isPinging,
                    onPermissionResult = networkViewModel::refreshLocationPermission,
                    onRefreshScan = { networkViewModel.refreshWifiTelemetry(triggerActiveScan = true) },
                    onToggleLiveMonitoring = networkViewModel::setLiveMonitoring,
                    onSelectBand = networkViewModel::selectWifiBand,
                    onSelectSortMode = networkViewModel::setWifiApSortMode,
                    onRunPing = networkViewModel::runPing,
                )
            }
        }
    }
}

@Composable
private fun NetworkToolPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    showLiveDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.height(50.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    modifier = Modifier.size(19.dp),
                )
                if (showLiveDot) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .background(Color(0xFF22C55E)),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun toolIcon(tool: NetworkToolTab): ImageVector = when (tool) {
    NetworkToolTab.WIFI_TRANSFER -> Icons.Rounded.WifiTethering
    NetworkToolTab.FTP -> Icons.Rounded.Dns
    NetworkToolTab.SMB -> Icons.Rounded.Lan
    NetworkToolTab.GOOGLE_DRIVE -> Icons.Rounded.AddToDrive
    NetworkToolTab.WIFI_ANALYZER -> Icons.Rounded.Analytics
}
