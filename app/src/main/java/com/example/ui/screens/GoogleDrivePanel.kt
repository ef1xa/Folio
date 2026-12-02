package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AddToDrive
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AppLogCategory
import com.example.data.AppLogLevel
import com.example.data.AppLogger
import com.example.model.FileItem
import com.example.model.formatFileSize
import com.example.network.GoogleDriveClient
import com.example.network.GoogleDriveFolderCrumb
import com.example.network.GoogleDriveItem
import com.example.network.GoogleDriveShareHelper
import com.example.network.GoogleDriveUploadProgress
import com.example.ui.components.fileTypeAccent
import com.example.ui.components.fileTypeIcon
import com.example.ui.theme.FolderAmber
import com.example.viewmodel.GoogleDriveUiState
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.launch
import java.io.File

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Reusable Google Play Services Identity AuthorizationClient launcher for Google Drive OAuth2 scopes.
 * Access tokens are delivered directly to [onAccessToken] and held strictly in memory.
 */
@Composable
fun rememberGoogleDriveAuthorizeAction(
    onBusyChanged: (Boolean) -> Unit,
    onAccessToken: (String) -> Unit,
    onError: (String) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val appLogger = remember(context) { AppLogger.getInstance(context) }

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        appLogger.log(
            AppLogCategory.DRIVE,
            "OAuth consent result: resultCode=${result.resultCode}, hasData=${result.data != null}",
        )
        val client = if (activity != null) {
            Identity.getAuthorizationClient(activity)
        } else {
            Identity.getAuthorizationClient(context)
        }

        if (result.data != null) {
            runCatching {
                val authResult = client.getAuthorizationResultFromIntent(result.data)
                val token = authResult.accessToken
                if (result.resultCode == Activity.RESULT_OK && !token.isNullOrBlank()) {
                    appLogger.log(AppLogCategory.DRIVE, "OAuth interactive consent succeeded")
                    onAccessToken(token)
                } else if (result.resultCode != Activity.RESULT_OK) {
                    val sha1 = GoogleDriveShareHelper.getAppSigningSha1(context)
                    appLogger.log(
                        AppLogCategory.DRIVE,
                        "OAuth returned resultCode=${result.resultCode} with intent data (pkg=${context.packageName}, sha1=$sha1)",
                        level = AppLogLevel.ERROR,
                    )
                    onBusyChanged(false)
                    onError(
                        "Direct Drive API sign-in was rejected by Google Play Services (resultCode=${result.resultCode}). " +
                            "Register an Android OAuth client for this app's package name & SHA-1 below, or use Instant Send via the Google Drive app."
                    )
                } else {
                    onBusyChanged(false)
                    onError("Google Drive authorization did not return an access token.")
                }
            }.onFailure { err ->
                onBusyChanged(false)
                val apiErr = err as? ApiException
                val statusCode = apiErr?.statusCode
                val statusName = statusCode?.let { CommonStatusCodes.getStatusCodeString(it) }
                val sha1 = GoogleDriveShareHelper.getAppSigningSha1(context)
                appLogger.log(
                    AppLogCategory.DRIVE,
                    "OAuth intent ApiException: code=$statusCode ($statusName), pkg=${context.packageName}, sha1=$sha1, msg=${err.localizedMessage}",
                    level = AppLogLevel.ERROR,
                )
                val rawMsg = err.localizedMessage.orEmpty()
                val isUnregistered = statusCode == CommonStatusCodes.DEVELOPER_ERROR ||
                    statusCode == 28444 ||
                    rawMsg.contains("UNREGISTERED_ON_API_CONSOLE", ignoreCase = true)
                val message = when {
                    isUnregistered ->
                        "This APK's signing certificate isn't registered in Google Cloud Console yet (UNREGISTERED_ON_API_CONSOLE). " +
                            "Add an Android OAuth 2.0 Client ID using the Package Name & SHA-1 below, or use Instant Send via the Google Drive app above."
                    statusCode == CommonStatusCodes.CANCELED ->
                        "Google Drive sign-in was cancelled."
                    else -> {
                        val codeTag = statusCode?.let { " [code=$it $statusName]" }.orEmpty()
                        rawMsg.ifBlank { "Google Drive authorization failed." } + codeTag
                    }
                }
                onError(message)
            }
        } else {
            onBusyChanged(false)
            onError("Google Drive sign-in was cancelled.")
        }
    }

    return remember(context, activity) {
        {
            onBusyChanged(true)
            appLogger.log(
                AppLogCategory.DRIVE,
                "Starting Google Drive OAuth request (pkg=${context.packageName}, hasActivity=${activity != null})",
            )
            val request = AuthorizationRequest.Builder()
                .setRequestedScopes(
                    listOf(
                        Scope(GoogleDriveClient.SCOPE_DRIVE),
                        Scope(GoogleDriveClient.SCOPE_EMAIL),
                    )
                )
                .build()

            val authClient = if (activity != null) {
                Identity.getAuthorizationClient(activity)
            } else {
                Identity.getAuthorizationClient(context)
            }

            authClient
                .authorize(request)
                .addOnSuccessListener { authResult ->
                    appLogger.log(
                        AppLogCategory.DRIVE,
                        "OAuth authorize response: hasResolution=${authResult.hasResolution()}, hasToken=${!authResult.accessToken.isNullOrBlank()}",
                    )
                    if (authResult.hasResolution()) {
                        val pendingIntent = authResult.pendingIntent
                        if (pendingIntent != null) {
                            runCatching {
                                val senderReq = IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                                consentLauncher.launch(senderReq)
                            }.onFailure { err ->
                                onBusyChanged(false)
                                onError(err.localizedMessage ?: "Unable to launch Google Drive sign-in screen.")
                            }
                        } else {
                            onBusyChanged(false)
                            onError("Google Drive consent screen was unavailable.")
                        }
                    } else {
                        val token = authResult.accessToken
                        if (!token.isNullOrBlank()) {
                            onAccessToken(token)
                        } else {
                            onBusyChanged(false)
                            onError("Could not obtain Google Drive access token.")
                        }
                    }
                }
                .addOnFailureListener { err ->
                    onBusyChanged(false)
                    val codeInfo = (err as? ApiException)?.let {
                        " [code=${it.statusCode} ${CommonStatusCodes.getStatusCodeString(it.statusCode)}]"
                    }.orEmpty()
                    onError((err.localizedMessage ?: "Google Drive authorization failed.") + codeInfo)
                }
        }
    }
}

@Composable
fun GoogleDrivePanel(
    state: GoogleDriveUiState,
    onSetConnecting: (Boolean) -> Unit,
    onAccessToken: (String) -> Unit,
    onAuthError: (String) -> Unit,
    onDisconnect: () -> Unit,
    onRefresh: () -> Unit,
    onOpenFolder: (GoogleDriveItem) -> Unit,
    onNavigateBreadcrumb: (GoogleDriveFolderCrumb) -> Unit,
    onNavigateUp: () -> Boolean,
    onCreateFolder: (String) -> Unit,
    onUploadUris: (List<Uri>) -> Unit,
    onDownload: (GoogleDriveItem) -> Unit,
    onRename: (GoogleDriveItem, String) -> Unit,
    onTrash: (GoogleDriveItem) -> Unit,
    onCancelUpload: () -> Unit,
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var renamingItem by remember { mutableStateOf<GoogleDriveItem?>(null) }
    var trashingItem by remember { mutableStateOf<GoogleDriveItem?>(null) }

    val launchAuth = rememberGoogleDriveAuthorizeAction(
        onBusyChanged = onSetConnecting,
        onAccessToken = onAccessToken,
        onError = onAuthError,
    )

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) onUploadUris(uris)
        },
    )

    BackHandler(enabled = state.isConnected && state.breadcrumbs.size > 1) {
        onNavigateUp()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 760.dp),
    ) {
        if (state.isLoading || state.isConnecting) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (!state.isConnected) {
            GoogleDriveDisconnectedView(
                isConnecting = state.isConnecting,
                error = state.error,
                onConnect = launchAuth,
                onNotify = onNotify,
            )
        } else {
            GoogleDriveBrowserView(
                state = state,
                onRefresh = onRefresh,
                onUploadClick = { uploadLauncher.launch(arrayOf("*/*")) },
                onCreateFolderClick = { showCreateFolderDialog = true },
                onDisconnect = onDisconnect,
                onOpenFolder = onOpenFolder,
                onNavigateBreadcrumb = onNavigateBreadcrumb,
                onNavigateUp = { onNavigateUp() },
                onDownload = onDownload,
                onRenameClick = { renamingItem = it },
                onTrashClick = { trashingItem = it },
                onCancelUpload = onCancelUpload,
            )
        }
    }

    if (showCreateFolderDialog) {
        RemoteNamePromptDialog(
            title = "New Google Drive Folder",
            label = "Folder name",
            initialValue = "",
            confirmLabel = "Create",
            onDismiss = { showCreateFolderDialog = false },
            onConfirm = { name ->
                showCreateFolderDialog = false
                onCreateFolder(name)
            },
        )
    }

    renamingItem?.let { item ->
        RemoteNamePromptDialog(
            title = "Rename in Google Drive",
            label = "New name",
            initialValue = item.name,
            confirmLabel = "Rename",
            onDismiss = { renamingItem = null },
            onConfirm = { newName ->
                renamingItem = null
                onRename(item, newName)
            },
        )
    }

    trashingItem?.let { item ->
        AlertDialog(
            onDismissRequest = { trashingItem = null },
            title = { Text("Move to Google Drive Trash?") },
            text = { Text("Move \"${item.name}\" to your Google Drive Trash?") },
            confirmButton = {
                Button(
                    onClick = {
                        trashingItem = null
                        onTrash(item)
                    },
                    modifier = Modifier.testTag("drive_confirm_trash_button"),
                ) {
                    Text("Move to Trash")
                }
            },
            dismissButton = {
                TextButton(onClick = { trashingItem = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun GoogleDriveDisconnectedView(
    isConnecting: Boolean,
    error: String?,
    onConnect: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val driveAppInstalled = remember(context) { GoogleDriveShareHelper.isGoogleDriveAppInstalled(context) }
    val appSha1 = remember(context) { GoogleDriveShareHelper.getAppSigningSha1(context) }

    val quickPickLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                GoogleDriveShareHelper.sendUrisViaDriveApp(context, uris)
                    .onSuccess { onNotify(it) }
                    .onFailure { onNotify(it.localizedMessage ?: "Unable to open Google Drive") }
            }
        },
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Card 1: Instant zero-setup Google Drive App sender
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.AddToDrive,
                                contentDescription = "Google Drive",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Send via Google Drive App",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = if (driveAppInstalled) {
                                    "Ready now — uses the Google Drive app signed into your phone with zero setup."
                                } else {
                                    "Pick files or use any file/folder menu to send to Google Drive via Android share."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Button(
                        onClick = { quickPickLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("drive_instant_send_files_button"),
                    ) {
                        Icon(Icons.Rounded.Send, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Pick & Send Files to Drive")
                    }

                    Text(
                        text = "Tip for folders: in the Files tab, tap the menu (⋮) on any folder or multi-select items and choose \"Send to Google Drive\" to pack & send entire folder trees instantly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Card 2: Direct in-app Google Drive API browser
        item {
            OutlinedCard(
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Direct Drive API Browser",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Browse Drive folders inside Folio, upload uncompressed folder trees, and download Drive files directly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (error != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onConnect,
                        enabled = !isConnecting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("drive_connect_button"),
                    ) {
                        if (isConnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Connecting…")
                        } else {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Connect Direct Drive API")
                        }
                    }

                    if (error != null) {
                        HorizontalDivider()
                        AndroidOAuthSetupDetails(
                            packageName = context.packageName,
                            sha1 = appSha1,
                            projectId = GoogleDriveShareHelper.GCP_PROJECT_ID,
                            onCopy = { label, value ->
                                clipboard.setText(AnnotatedString(value))
                                onNotify("Copied $label")
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AndroidOAuthSetupDetails(
    packageName: String,
    sha1: String,
    projectId: String,
    onCopy: (label: String, value: String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Android OAuth Client Setup (Google Cloud Console)",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "In Google Cloud Console → APIs & Services → Credentials → Create Credentials → OAuth client ID (Android), enter these values:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        CopyableMetadataRow(
            label = "Package Name",
            value = packageName,
            testTag = "drive_copy_pkg_button",
            onCopy = { onCopy("Package Name", packageName) },
        )
        CopyableMetadataRow(
            label = "SHA-1 Fingerprint",
            value = sha1,
            testTag = "drive_copy_sha1_button",
            onCopy = { onCopy("SHA-1 Fingerprint", sha1) },
        )
        CopyableMetadataRow(
            label = "Cloud Project ID",
            value = projectId,
            testTag = "drive_copy_project_button",
            onCopy = { onCopy("Cloud Project ID", projectId) },
        )
        val context = LocalContext.current
        OutlinedButton(
            onClick = {
                val url = "https://console.cloud.google.com/apis/credentials?project=$projectId"
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .testTag("drive_open_cloud_console_button"),
        ) {
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Open Google Cloud Credentials")
        }
    }
}

@Composable
private fun CopyableMetadataRow(
    label: String,
    value: String,
    testTag: String,
    onCopy: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier.testTag(testTag),
            ) {
                Icon(
                    Icons.Rounded.ContentCopy,
                    contentDescription = "Copy $label",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun GoogleDriveBrowserView(
    state: GoogleDriveUiState,
    onRefresh: () -> Unit,
    onUploadClick: () -> Unit,
    onCreateFolderClick: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenFolder: (GoogleDriveItem) -> Unit,
    onNavigateBreadcrumb: (GoogleDriveFolderCrumb) -> Unit,
    onNavigateUp: () -> Unit,
    onDownload: (GoogleDriveItem) -> Unit,
    onRenameClick: (GoogleDriveItem) -> Unit,
    onTrashClick: (GoogleDriveItem) -> Unit,
    onCancelUpload: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Account + Actions + Breadcrumbs header
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.CloudDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.account?.displayName ?: "Google Drive",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subtitle = buildString {
                            state.account?.email?.takeIf { it.isNotBlank() }?.let { append(it) }
                            val limit = state.account?.storageLimitBytes ?: 0L
                            val used = state.account?.storageUsedBytes ?: 0L
                            if (limit > 0L) {
                                if (isNotEmpty()) append(" · ")
                                append("${formatFileSize(used)} / ${formatFileSize(limit)}")
                            }
                        }
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = onRefresh, enabled = !state.isLoading, modifier = Modifier.testTag("drive_refresh_button")) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Drive")
                    }
                    IconButton(onClick = onUploadClick, enabled = state.uploadProgress == null, modifier = Modifier.testTag("drive_upload_button")) {
                        Icon(Icons.Rounded.CloudUpload, contentDescription = "Upload files to Drive")
                    }
                    IconButton(onClick = onCreateFolderClick, enabled = !state.isLoading, modifier = Modifier.testTag("drive_mkdir_button")) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = "New Drive folder")
                    }
                    IconButton(onClick = onDisconnect, modifier = Modifier.testTag("drive_disconnect_button")) {
                        Icon(Icons.Rounded.LinkOff, contentDescription = "Disconnect Google Drive")
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(state.breadcrumbs, key = { it.id }) { crumb ->
                        AssistChip(
                            onClick = { onNavigateBreadcrumb(crumb) },
                            label = { Text(crumb.name, maxLines = 1) },
                        )
                    }
                }
            }
        }

        state.uploadProgress?.let { prog ->
            DriveUploadProgressBanner(
                progress = prog,
                onCancel = onCancelUpload,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        if (state.error != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    text = state.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.breadcrumbs.size > 1) {
                item(key = "drive_parent_up") {
                    OutlinedCard(
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !state.isLoading, onClick = onNavigateUp)
                            .testTag("drive_parent_dir_row"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Parent folder")
                            Text(".. (Parent folder)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            if (state.items.isEmpty() && !state.isLoading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "This Google Drive folder is empty",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(state.items, key = { it.id }) { item ->
                    GoogleDriveItemRow(
                        item = item,
                        enabled = !state.isLoading,
                        onOpen = {
                            if (item.isDirectory) onOpenFolder(item) else onDownload(item)
                        },
                        onDownload = { onDownload(item) },
                        onRename = { onRenameClick(item) },
                        onTrash = { onTrashClick(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun GoogleDriveItemRow(
    item: GoogleDriveItem,
    enabled: Boolean,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onRename: () -> Unit,
    onTrash: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    val accent = fileTypeAccent(item.type)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onOpen),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = fileTypeIcon(item.type),
                    contentDescription = item.type.label,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (item.isDirectory) {
                        "Google Drive Folder"
                    } else if (item.sizeBytes > 0L) {
                        formatFileSize(item.sizeBytes)
                    } else {
                        item.type.label
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Drive item options")
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                ) {
                    if (!item.isDirectory) {
                        DropdownMenuItem(
                            text = { Text("Download to Phone") },
                            leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onDownload()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Drive Trash", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        },
                        onClick = {
                            showMenu = false
                            onTrash()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DriveUploadProgressBanner(
    progress: GoogleDriveUploadProgress,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Uploading to ${progress.destinationName}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = progress.currentItemName,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(onClick = onCancel) {
                    Text("Cancel")
                }
            }
            LinearProgressIndicator(
                progress = { progress.fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
            )
            val stats = buildString {
                if (progress.totalFiles > 0) {
                    append("${progress.completedFiles} / ${progress.totalFiles} files")
                }
                if (progress.createdFolders > 0) {
                    if (isNotEmpty()) append(" · ")
                    append("${progress.createdFolders} folders")
                }
                if (progress.totalBytes > 0L) {
                    if (isNotEmpty()) append(" · ")
                    append("${formatFileSize(progress.bytesUploaded)} / ${formatFileSize(progress.totalBytes)}")
                }
            }
            if (stats.isNotBlank()) {
                Text(
                    text = stats,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

/**
 * Modal dialog triggered from any File / Folder options sheet or Multi-Select action bar
 * to pick a destination folder in Google Drive and recursively upload files and nested folders.
 */
@Composable
fun SendToGoogleDriveDialog(
    itemsToSend: List<FileItem>,
    driveState: GoogleDriveUiState,
    onDismiss: () -> Unit,
    onSetConnecting: (Boolean) -> Unit,
    onAccessToken: (String) -> Unit,
    onAuthError: (String) -> Unit,
    onResetPicker: () -> Unit,
    onOpenPickerFolder: (GoogleDriveItem) -> Unit,
    onNavigatePickerBreadcrumb: (GoogleDriveFolderCrumb) -> Unit,
    onCreatePickerFolder: (String) -> Unit,
    onStartSend: (destinationFolderId: String, destinationFolderName: String) -> Unit,
    onCancelUpload: () -> Unit,
    onGetShareUri: (File) -> Uri,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()
    var showNewFolderPrompt by remember { mutableStateOf(false) }
    var isPackingZip by remember { mutableStateOf(false) }
    var quickSendError by remember { mutableStateOf<String?>(null) }

    val launchAuth = rememberGoogleDriveAuthorizeAction(
        onBusyChanged = onSetConnecting,
        onAccessToken = onAccessToken,
        onError = onAuthError,
    )

    LaunchedEffect(driveState.isConnected) {
        if (driveState.isConnected) {
            onResetPicker()
        }
    }

    val folderCount = itemsToSend.count { it.isDirectory }
    val fileCount = itemsToSend.count { !it.isDirectory }
    val hasFolders = folderCount > 0
    val selectionSummary = remember(itemsToSend) {
        when {
            itemsToSend.size == 1 -> {
                val single = itemsToSend.first()
                if (single.isDirectory) "Folder: ${single.name} (includes all subfolders & files)"
                else "File: ${single.name} (${formatFileSize(single.sizeBytes)})"
            }
            folderCount > 0 && fileCount > 0 ->
                "$folderCount folder${if (folderCount == 1) "" else "s"} & $fileCount file${if (fileCount == 1) "" else "s"}"
            folderCount > 0 ->
                "$folderCount folder${if (folderCount == 1) "" else "s"} (includes all contents)"
            else ->
                "$fileCount file${if (fileCount == 1) "" else "s"}"
        }
    }

    val activeProgress = driveState.uploadProgress

    AlertDialog(
        onDismissRequest = {
            if (activeProgress == null && !isPackingZip) onDismiss()
        },
        icon = {
            Icon(
                Icons.Rounded.AddToDrive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text("Send to Google Drive") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = selectionSummary,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }

                when {
                    activeProgress != null -> {
                        DriveUploadProgressBanner(
                            progress = activeProgress,
                            onCancel = onCancelUpload,
                        )
                    }

                    !driveState.isConnected -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                        Text(
                            text = "Instant Send (Google Drive App)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (hasFolders) {
                                "Works immediately with the Google Drive app on your phone. Pack folder trees as a ZIP to preserve subfolders, or send all files inside."
                            } else {
                                "Works immediately using the Google Drive app signed into your phone — pick your Drive folder right inside Google Drive."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        if (quickSendError != null) {
                            Text(
                                text = quickSendError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        if (hasFolders) {
                            Button(
                                onClick = {
                                    quickSendError = null
                                    isPackingZip = true
                                    coroutineScope.launch {
                                        val result = GoogleDriveShareHelper.packAndSendAsZipViaDriveApp(
                                            context = context,
                                            targets = itemsToSend.map { File(it.path) },
                                            getShareUri = onGetShareUri,
                                        )
                                        isPackingZip = false
                                        result.onSuccess { msg ->
                                            onNotify(msg)
                                            onDismiss()
                                        }.onFailure { err ->
                                            quickSendError = err.localizedMessage ?: "Failed to pack folder for Google Drive"
                                        }
                                    }
                                },
                                enabled = !isPackingZip && !driveState.isConnecting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("send_drive_app_zip_button"),
                            ) {
                                if (isPackingZip) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Packing Folder…")
                                } else {
                                    Icon(Icons.Rounded.FolderZip, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Send Folder as ZIP to Drive")
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    quickSendError = null
                                    GoogleDriveShareHelper.sendFilesViaDriveApp(
                                        context = context,
                                        targets = itemsToSend.map { File(it.path) },
                                        getShareUri = onGetShareUri,
                                    ).onSuccess { msg ->
                                        onNotify(msg)
                                        onDismiss()
                                    }.onFailure { err ->
                                        quickSendError = err.localizedMessage ?: "No files found inside folder"
                                    }
                                },
                                enabled = !isPackingZip && !driveState.isConnecting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("send_drive_app_files_button"),
                            ) {
                                Icon(Icons.Rounded.Send, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Send Files Inside Folder")
                            }
                        } else {
                            Button(
                                onClick = {
                                    quickSendError = null
                                    GoogleDriveShareHelper.sendFilesViaDriveApp(
                                        context = context,
                                        targets = itemsToSend.map { File(it.path) },
                                        getShareUri = onGetShareUri,
                                    ).onSuccess { msg ->
                                        onNotify(msg)
                                        onDismiss()
                                    }.onFailure { err ->
                                        quickSendError = err.localizedMessage ?: "Unable to open Google Drive"
                                    }
                                },
                                enabled = !driveState.isConnecting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("send_drive_app_direct_button"),
                            ) {
                                Icon(Icons.Rounded.Send, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Send via Google Drive App")
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                        Text(
                            text = "Direct Drive API (Uncompressed Folder Sync)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (driveState.error != null) {
                            Text(
                                text = driveState.error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            val sha1 = remember(context) { GoogleDriveShareHelper.getAppSigningSha1(context) }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                AssistChip(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(context.packageName))
                                        onNotify("Copied Package Name")
                                    },
                                    label = { Text("Copy Package") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                )
                                AssistChip(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(sha1))
                                        onNotify("Copied SHA-1")
                                    },
                                    label = { Text("Copy SHA-1") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = launchAuth,
                            enabled = !driveState.isConnecting && !isPackingZip,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("send_drive_connect_button"),
                        ) {
                            if (driveState.isConnecting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Connecting…")
                            } else {
                                Icon(Icons.Rounded.AddToDrive, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Connect Direct Drive API")
                            }
                        }
                        }
                    }

                    else -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Destination Folder",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { showNewFolderPrompt = true },
                                modifier = Modifier.testTag("send_drive_new_folder_button"),
                            ) {
                                Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Create Drive folder")
                            }
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(driveState.pickerBreadcrumbs, key = { it.id }) { crumb ->
                                AssistChip(
                                    onClick = { onNavigatePickerBreadcrumb(crumb) },
                                    label = { Text(crumb.name, maxLines = 1) },
                                )
                            }
                        }

                        if (driveState.isPickerLoading) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }

                        if (driveState.pickerError != null) {
                            Text(
                                text = driveState.pickerError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (driveState.pickerFolders.isEmpty() && !driveState.isPickerLoading) {
                                item {
                                    Text(
                                        text = "No subfolders here. Tap \"Send Here\" to upload directly into ${driveState.pickerFolderName}.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 8.dp),
                                    )
                                }
                            } else {
                                items(driveState.pickerFolders, key = { it.id }) { folder ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onOpenPickerFolder(folder) },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Folder,
                                                contentDescription = null,
                                                tint = FolderAmber,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Text(
                                                text = folder.name,
                                                style = MaterialTheme.typography.bodyMedium,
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
            }
        },
        confirmButton = {
            if (driveState.isConnected && activeProgress == null) {
                Button(
                    onClick = {
                        onStartSend(driveState.pickerFolderId, driveState.pickerFolderName)
                    },
                    modifier = Modifier.testTag("send_drive_confirm_button"),
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Send Here")
                }
            }
        },
        dismissButton = {
            if (activeProgress == null) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )

    if (showNewFolderPrompt) {
        RemoteNamePromptDialog(
            title = "New Google Drive Folder",
            label = "Folder name",
            initialValue = "",
            confirmLabel = "Create",
            onDismiss = { showNewFolderPrompt = false },
            onConfirm = { name ->
                showNewFolderPrompt = false
                onCreatePickerFolder(name)
            },
        )
    }
}
