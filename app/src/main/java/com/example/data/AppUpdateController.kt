package com.example.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.example.BuildConfig
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallException
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.ActivityResult
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallErrorCode
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AppUpdateStatus {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    DOWNLOADED,
    INSTALLING,
    UNAVAILABLE,
    ERROR,
}

data class AppUpdateUiState(
    val installedVersionName: String = BuildConfig.VERSION_NAME,
    val installedVersionCode: Int = BuildConfig.VERSION_CODE,
    val packageName: String = BuildConfig.APPLICATION_ID,
    val status: AppUpdateStatus = AppUpdateStatus.IDLE,
    val availableVersionCode: Int? = null,
    val bytesDownloaded: Long = 0L,
    val totalBytesToDownload: Long = 0L,
    val supportsFlexible: Boolean = false,
    val supportsImmediate: Boolean = false,
    val isDeveloperTriggeredInProgress: Boolean = false,
    val statusMessage: String? = null,
    val lastCheckedAtMs: Long = 0L,
) {
    val downloadProgress: Float
        get() = if (totalBytesToDownload > 0L) {
            (bytesDownloaded.toFloat() / totalBytesToDownload.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

/**
 * Google Play In-App Updates controller supporting both Flexible (background download +
 * one-tap restart) and Immediate update flows, plus direct Play Store listing navigation.
 */
class AppUpdateController(
    context: Context,
    private val appLogger: AppLogger,
) {
    private val appContext = context.applicationContext
    private val appUpdateManager: AppUpdateManager = AppUpdateManagerFactory.create(appContext)

    private var latestUpdateInfo: AppUpdateInfo? = null

    private val _uiState = MutableStateFlow(AppUpdateUiState())
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private val installStateListener = InstallStateUpdatedListener { state ->
        when (state.installStatus()) {
            InstallStatus.PENDING -> {
                _uiState.update {
                    it.copy(
                        status = AppUpdateStatus.DOWNLOADING,
                        statusMessage = "Waiting for Google Play to start download…",
                    )
                }
            }

            InstallStatus.DOWNLOADING -> {
                _uiState.update {
                    it.copy(
                        status = AppUpdateStatus.DOWNLOADING,
                        bytesDownloaded = state.bytesDownloaded(),
                        totalBytesToDownload = state.totalBytesToDownload(),
                        statusMessage = "Downloading update from Google Play…",
                    )
                }
            }

            InstallStatus.DOWNLOADED -> {
                appLogger.log(AppLogCategory.APP, "Play update downloaded and ready to install")
                _uiState.update {
                    it.copy(
                        status = AppUpdateStatus.DOWNLOADED,
                        statusMessage = "Update downloaded. Restart Folio to finish installing.",
                    )
                }
            }

            InstallStatus.INSTALLING -> {
                _uiState.update {
                    it.copy(
                        status = AppUpdateStatus.INSTALLING,
                        statusMessage = "Installing update…",
                    )
                }
            }

            InstallStatus.INSTALLED -> {
                appLogger.log(AppLogCategory.APP, "Play update installed")
                _uiState.update {
                    it.copy(
                        status = AppUpdateStatus.UP_TO_DATE,
                        statusMessage = "Folio is up to date.",
                    )
                }
            }

            InstallStatus.CANCELED -> {
                _uiState.update {
                    it.copy(
                        status = if (latestUpdateInfo != null) AppUpdateStatus.UPDATE_AVAILABLE else AppUpdateStatus.IDLE,
                        statusMessage = "Update download cancelled.",
                    )
                }
            }

            InstallStatus.FAILED -> {
                val msg = describeInstallError(state.installErrorCode())
                appLogger.log(AppLogCategory.APP, "Play update failed: $msg", AppLogLevel.WARN)
                _uiState.update {
                    it.copy(
                        status = AppUpdateStatus.ERROR,
                        statusMessage = msg,
                    )
                }
            }

            else -> Unit
        }
    }

    init {
        runCatching { appUpdateManager.registerListener(installStateListener) }
    }

    fun checkForUpdate(
        userInitiated: Boolean,
        onResultFeedback: ((String) -> Unit)? = null,
    ) {
        if (userInitiated) {
            _uiState.update {
                it.copy(
                    status = AppUpdateStatus.CHECKING,
                    statusMessage = "Checking Google Play for updates…",
                )
            }
        }

        appUpdateManager.appUpdateInfo
            .addOnSuccessListener { info ->
                latestUpdateInfo = info
                val now = System.currentTimeMillis()
                val supportsFlex = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
                val supportsImm = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)

                when {
                    info.installStatus() == InstallStatus.DOWNLOADED -> {
                        appLogger.log(AppLogCategory.APP, "Update already downloaded (build ${info.availableVersionCode()})")
                        _uiState.update {
                            it.copy(
                                status = AppUpdateStatus.DOWNLOADED,
                                availableVersionCode = info.availableVersionCode(),
                                supportsFlexible = supportsFlex,
                                supportsImmediate = supportsImm,
                                isDeveloperTriggeredInProgress = false,
                                statusMessage = "Update ready. Tap Restart & Install to apply.",
                                lastCheckedAtMs = now,
                            )
                        }
                        if (userInitiated) onResultFeedback?.invoke("Update downloaded — tap Restart & Install")
                    }

                    info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS -> {
                        appLogger.log(AppLogCategory.APP, "Resuming stalled Google Play update")
                        _uiState.update {
                            it.copy(
                                status = AppUpdateStatus.UPDATE_AVAILABLE,
                                availableVersionCode = info.availableVersionCode(),
                                supportsFlexible = supportsFlex,
                                supportsImmediate = supportsImm,
                                isDeveloperTriggeredInProgress = true,
                                statusMessage = "An update is in progress — tap to resume.",
                                lastCheckedAtMs = now,
                            )
                        }
                    }

                    info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && (supportsFlex || supportsImm) -> {
                        val availCode = info.availableVersionCode()
                        appLogger.log(AppLogCategory.APP, "Google Play update available: build $availCode (installed ${BuildConfig.VERSION_CODE})")
                        _uiState.update {
                            it.copy(
                                status = AppUpdateStatus.UPDATE_AVAILABLE,
                                availableVersionCode = availCode,
                                totalBytesToDownload = info.totalBytesToDownload(),
                                supportsFlexible = supportsFlex,
                                supportsImmediate = supportsImm,
                                isDeveloperTriggeredInProgress = false,
                                statusMessage = "Update available on Google Play (Build $availCode).",
                                lastCheckedAtMs = now,
                            )
                        }
                        if (userInitiated) onResultFeedback?.invoke("Update available (Build $availCode)")
                    }

                    else -> {
                        _uiState.update {
                            it.copy(
                                status = AppUpdateStatus.UP_TO_DATE,
                                availableVersionCode = null,
                                supportsFlexible = false,
                                supportsImmediate = false,
                                isDeveloperTriggeredInProgress = false,
                                statusMessage = "You're running the latest version (v${BuildConfig.VERSION_NAME}, Build ${BuildConfig.VERSION_CODE}).",
                                lastCheckedAtMs = now,
                            )
                        }
                        if (userInitiated) onResultFeedback?.invoke("Folio is up to date (v${BuildConfig.VERSION_NAME})")
                    }
                }
            }
            .addOnFailureListener { err ->
                val now = System.currentTimeMillis()
                val installCode = (err as? InstallException)?.errorCode
                val isUnavailable = installCode == InstallErrorCode.ERROR_APP_NOT_OWNED ||
                    installCode == InstallErrorCode.ERROR_PLAY_STORE_NOT_FOUND ||
                    installCode == InstallErrorCode.ERROR_API_NOT_AVAILABLE
                val msg = if (installCode != null) {
                    describeInstallError(installCode)
                } else {
                    err.message ?: "Unable to reach Google Play update service."
                }
                if (userInitiated) {
                    appLogger.log(AppLogCategory.APP, "Play update check: $msg", AppLogLevel.WARN)
                    onResultFeedback?.invoke(msg)
                }
                _uiState.update {
                    it.copy(
                        status = if (isUnavailable) AppUpdateStatus.UNAVAILABLE else AppUpdateStatus.ERROR,
                        isDeveloperTriggeredInProgress = false,
                        statusMessage = msg,
                        lastCheckedAtMs = now,
                    )
                }
            }
    }

    fun startUpdateFlow(
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        preferImmediate: Boolean = false,
        onFeedback: (String) -> Unit,
    ) {
        val info = latestUpdateInfo
        if (info == null) {
            checkForUpdate(userInitiated = true, onResultFeedback = onFeedback)
            return
        }
        val updateType = when {
            info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS -> AppUpdateType.IMMEDIATE
            preferImmediate && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> AppUpdateType.IMMEDIATE
            info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> AppUpdateType.FLEXIBLE
            info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> AppUpdateType.IMMEDIATE
            else -> {
                onFeedback("Update flow not allowed for this release yet")
                return
            }
        }
        val started = runCatching {
            appUpdateManager.startUpdateFlowForResult(
                info,
                launcher,
                AppUpdateOptions.newBuilder(updateType).build(),
            )
        }.getOrElse { err ->
            appLogger.logError(AppLogCategory.APP, "Failed to launch Play update flow", err)
            onFeedback(err.message ?: "Could not start Google Play update")
            false
        }
        if (started) {
            appLogger.log(
                AppLogCategory.APP,
                "Started Google Play ${if (updateType == AppUpdateType.IMMEDIATE) "immediate" else "flexible"} update flow",
            )
            _uiState.update { it.copy(isDeveloperTriggeredInProgress = false) }
        }
    }

    fun onUpdateFlowActivityResult(resultCode: Int, onFeedback: (String) -> Unit) {
        when (resultCode) {
            Activity.RESULT_OK -> {
                appLogger.log(AppLogCategory.APP, "User accepted Google Play update")
            }
            Activity.RESULT_CANCELED -> {
                onFeedback("Update postponed — you can update anytime in Settings")
            }
            ActivityResult.RESULT_IN_APP_UPDATE_FAILED -> {
                appLogger.log(AppLogCategory.APP, "Google Play update flow failed", AppLogLevel.WARN)
                onFeedback("Google Play update failed — try again or update via Play Store")
            }
        }
    }

    fun completeFlexibleUpdate(onFeedback: (String) -> Unit) {
        appLogger.log(AppLogCategory.APP, "Completing downloaded flexible update")
        appUpdateManager.completeUpdate()
            .addOnFailureListener { err ->
                appLogger.logError(AppLogCategory.APP, "completeUpdate() failed", err)
                onFeedback(err.message ?: "Could not apply update")
            }
    }

    fun openPlayStoreListing(context: Context, onFeedback: (String) -> Unit) {
        val pkg = BuildConfig.APPLICATION_ID
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(marketIntent)
        }.onFailure {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=$pkg"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(webIntent)
            }.onFailure {
                onFeedback("Could not open Google Play Store")
            }
        }
    }

    fun dispose() {
        runCatching { appUpdateManager.unregisterListener(installStateListener) }
    }

    private fun describeInstallError(errorCode: Int): String = when (errorCode) {
        InstallErrorCode.ERROR_APP_NOT_OWNED ->
            "Installed outside Google Play. Publish to Google Play (or Internal Testing) and install from Play to receive automatic in-app updates."
        InstallErrorCode.ERROR_PLAY_STORE_NOT_FOUND ->
            "Google Play Store is not available on this device."
        InstallErrorCode.ERROR_API_NOT_AVAILABLE ->
            "In-app updates are not supported on this Android version."
        InstallErrorCode.ERROR_DOWNLOAD_NOT_PRESENT ->
            "Update download has not completed yet."
        InstallErrorCode.ERROR_INSTALL_NOT_ALLOWED ->
            "Update blocked by device state (check battery level or free storage)."
        InstallErrorCode.ERROR_INTERNAL_ERROR ->
            "Google Play returned an internal error. Try again later."
        else -> "Google Play update unavailable (code $errorCode)."
    }
}
