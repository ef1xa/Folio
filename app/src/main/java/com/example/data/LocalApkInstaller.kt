package com.example.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import com.example.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

sealed interface ApkInstallEvent {
    data class RequireUserAction(
        val confirmIntent: Intent,
        val apkPath: String,
        val appLabel: String,
        val isSelfUpdate: Boolean,
    ) : ApkInstallEvent

    data class Completed(
        val success: Boolean,
        val apkPath: String,
        val appLabel: String,
        val message: String,
    ) : ApkInstallEvent
}

sealed class ApkStageResult {
    data class Staged(
        val sessionId: Int,
        val appLabel: String,
        val isSelfUpdate: Boolean,
    ) : ApkStageResult()

    data class Blocked(val reason: String) : ApkStageResult()

    data class FallbackRequired(val reason: String) : ApkStageResult()
}

/**
 * Installs user-selected local `.apk` files via Android's [PackageInstaller.Session] API.
 *
 * Staging the full APK bytes into Android's PackageInstaller session before requesting user
 * confirmation keeps the APK independent of Folio's process and FileProvider, which is essential
 * for self-updating Folio on Android 12–17 (otherwise stopping Folio mid-update tears down its
 * FileProvider and task stack, causing the installer to immediately close without updating).
 */
object LocalApkInstaller {

    private val _events = MutableSharedFlow<ApkInstallEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ApkInstallEvent> = _events.asSharedFlow()

    @Volatile
    var isForegroundCollectorActive: Boolean = false

    internal fun dispatchEvent(event: ApkInstallEvent) {
        _events.tryEmit(event)
    }

    suspend fun stageAndCommitApkItem(
        context: Context,
        item: FileItem,
        rootShell: RootShellManager? = null,
    ): ApkStageResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        var tempStagedFile: File? = null
        try {
            val resolvedFile: File = when {
                item.isSafUri -> {
                    val stageDir = File(appContext.cacheDir, "apk_install_stage").apply { mkdirs() }
                    val dest = File(stageDir, "saf_${System.currentTimeMillis()}.apk")
                    val copied = runCatching {
                        appContext.contentResolver.openInputStream(Uri.parse(item.path))?.use { input ->
                            dest.outputStream().use { output -> input.copyTo(output, 256 * 1024) }
                            true
                        } ?: false
                    }.getOrDefault(false)
                    if (!copied || !dest.exists() || dest.length() <= 0L) {
                        dest.delete()
                        return@withContext ApkStageResult.Blocked("Unable to read APK from external storage.")
                    }
                    tempStagedFile = dest
                    dest
                }
                item.isRootItem -> {
                    val shell = rootShell ?: RootShellManager(appContext)
                    val cached = shell.materializeToCache(item).getOrElse { err ->
                        return@withContext ApkStageResult.Blocked(
                            err.message ?: "Unable to read APK from root storage."
                        )
                    }
                    tempStagedFile = cached
                    cached
                }
                else -> item.file
            }
            stageAndCommitApk(appContext, resolvedFile, originalPath = item.path)
        } finally {
            tempStagedFile?.let { runCatching { it.delete() } }
        }
    }

    suspend fun stageAndCommitApk(
        context: Context,
        apkFile: File,
        originalPath: String = apkFile.absolutePath,
    ): ApkStageResult = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val logger = AppLogger.getInstance(appContext)

        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() <= 0L) {
            return@withContext ApkStageResult.Blocked("APK file is missing or empty.")
        }

        val pm = appContext.packageManager
        val archiveInfo = getArchivePackageInfo(pm, apkFile)
        if (archiveInfo == null) {
            logger.logError(AppLogCategory.APP, "Unable to parse APK archive: ${apkFile.name}")
            return@withContext ApkStageResult.Blocked(
                "APK file appears corrupted or incomplete. Re-download and try again."
            )
        }

        val archivePackageName = archiveInfo.packageName.orEmpty()
        val archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        val archiveVersionName = archiveInfo.versionName?.takeIf { it.isNotBlank() } ?: "?"
        val appLabel = resolveArchiveLabel(pm, archiveInfo, apkFile)
        val isSelfUpdate = archivePackageName == appContext.packageName

        if (archivePackageName.isNotBlank()) {
            val installedInfo = getInstalledPackageInfo(pm, archivePackageName)
            if (installedInfo != null) {
                val installedVersionCode = PackageInfoCompat.getLongVersionCode(installedInfo)
                if (archiveVersionCode < installedVersionCode) {
                    val msg = "Cannot downgrade $appLabel (APK build $archiveVersionCode is older " +
                        "than installed build $installedVersionCode). Uninstall the newer build first."
                    logger.log(AppLogCategory.APP, msg, AppLogLevel.WARN)
                    return@withContext ApkStageResult.Blocked(msg)
                }

                val installedSigners = extractSignerDigests(installedInfo)
                val archiveSigners = extractSignerDigests(archiveInfo)
                if (installedSigners.isNotEmpty() &&
                    archiveSigners.isNotEmpty() &&
                    installedSigners.intersect(archiveSigners).isEmpty()
                ) {
                    val msg = "Signing key mismatch for $appLabel: this APK uses a different " +
                        "signature than the installed build (e.g. Debug vs Release/Play Store). " +
                        "Uninstall the current build once, then install this APK."
                    logger.log(AppLogCategory.APP, msg, AppLogLevel.WARN)
                    return@withContext ApkStageResult.Blocked(msg)
                }
            }
        }

        val packageInstaller = pm.packageInstaller
        abandonStaleSessions(packageInstaller, archivePackageName)

        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(apkFile.length())
            if (archivePackageName.isNotBlank()) {
                setAppPackageName(archivePackageName)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                setPackageSource(PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE)
            }
        }

        var sessionId = -1
        try {
            sessionId = packageInstaller.createSession(params)
            packageInstaller.openSession(sessionId).use { session ->
                apkFile.inputStream().use { input ->
                    session.openWrite("base.apk", 0L, apkFile.length()).use { output ->
                        input.copyTo(output, bufferSize = 256 * 1024)
                        session.fsync(output)
                    }
                }

                val callbackIntent = Intent(appContext, ApkInstallResultReceiver::class.java).apply {
                    action = ApkInstallResultReceiver.ACTION_INSTALL_STATUS
                    setPackage(appContext.packageName)
                    putExtra(ApkInstallResultReceiver.EXTRA_APK_PATH, originalPath)
                    putExtra(ApkInstallResultReceiver.EXTRA_APP_LABEL, appLabel)
                    putExtra(ApkInstallResultReceiver.EXTRA_IS_SELF_UPDATE, isSelfUpdate)
                }

                // Explicit receiver component + package satisfies Android 14+ FLAG_MUTABLE security rules.
                val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val statusPendingIntent = PendingIntent.getBroadcast(
                    appContext,
                    sessionId,
                    callbackIntent,
                    pendingFlags,
                )

                session.commit(statusPendingIntent.intentSender)
            }

            logger.log(
                AppLogCategory.APP,
                "Staged APK session #$sessionId for $appLabel ($archivePackageName v$archiveVersionName / build $archiveVersionCode, selfUpdate=$isSelfUpdate)",
            )
            ApkStageResult.Staged(
                sessionId = sessionId,
                appLabel = appLabel,
                isSelfUpdate = isSelfUpdate,
            )
        } catch (t: Throwable) {
            if (sessionId != -1) {
                runCatching { packageInstaller.abandonSession(sessionId) }
            }
            logger.logError(AppLogCategory.APP, "PackageInstaller session failed for ${apkFile.name}", t)
            if (isSelfUpdate) {
                ApkStageResult.Blocked(
                    "Unable to stage update for $appLabel (${t.message ?: "PackageInstaller unavailable"})."
                )
            } else {
                ApkStageResult.FallbackRequired(t.message ?: "PackageInstaller unavailable")
            }
        }
    }

    private fun abandonStaleSessions(
        packageInstaller: PackageInstaller,
        targetPackageName: String,
    ) {
        runCatching {
            val sessions = packageInstaller.mySessions
            sessions
                .filter { info ->
                    !info.isActive ||
                        (targetPackageName.isNotBlank() && info.appPackageName == targetPackageName)
                }
                .forEach { info ->
                    runCatching { packageInstaller.abandonSession(info.sessionId) }
                }
        }
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfo(pm: PackageManager, apkFile: File): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                ) ?: pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0L),
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
                    ?: pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            } else {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
                    ?: pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull()
    }

    private fun resolveArchiveLabel(
        pm: PackageManager,
        archiveInfo: PackageInfo,
        apkFile: File,
    ): String {
        val appInfo = archiveInfo.applicationInfo
        if (appInfo != null) {
            appInfo.sourceDir = apkFile.absolutePath
            appInfo.publicSourceDir = apkFile.absolutePath
            val label = runCatching { appInfo.loadLabel(pm).toString() }.getOrNull()
            if (!label.isNullOrBlank()) return label
        }
        return apkFile.nameWithoutExtension
    }

    @Suppress("DEPRECATION")
    private fun extractSignerDigests(packageInfo: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = packageInfo.signingInfo
            when {
                signingInfo == null -> emptyArray()
                signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners ?: emptyArray()
                else -> signingInfo.signingCertificateHistory ?: signingInfo.apkContentsSigners ?: emptyArray()
            }
        } else {
            packageInfo.signatures ?: emptyArray()
        }

        if (signatures.isEmpty()) return emptySet()
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            signatures.map { sig ->
                digest.reset()
                digest.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
            }.toSet()
        }.getOrDefault(emptySet())
    }
}

class ApkInstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_STATUS) return

        val logger = AppLogger.getInstance(context.applicationContext)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val rawMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val apkPath = intent.getStringExtra(EXTRA_APK_PATH).orEmpty()
        val appLabel = intent.getStringExtra(EXTRA_APP_LABEL).orEmpty().ifBlank { "App" }
        val isSelfUpdate = intent.getBooleanExtra(EXTRA_IS_SELF_UPDATE, false)

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = IntentCompat.getParcelableExtra(
                    intent,
                    Intent.EXTRA_INTENT,
                    Intent::class.java,
                )
                if (confirmIntent == null) {
                    val msg = "Android Package Installer did not provide a confirmation prompt."
                    logger.logError(AppLogCategory.APP, msg)
                    LocalApkInstaller.dispatchEvent(
                        ApkInstallEvent.Completed(
                            success = false,
                            apkPath = apkPath,
                            appLabel = appLabel,
                            message = msg,
                        )
                    )
                    return
                }

                logger.log(
                    AppLogCategory.APP,
                    "PackageInstaller requesting confirmation for $appLabel (selfUpdate=$isSelfUpdate)",
                )

                if (LocalApkInstaller.isForegroundCollectorActive) {
                    // Preserve foreground Activity launch semantics (no FLAG_ACTIVITY_NEW_TASK)
                    // so Android 14–17 / ColorOS PackageInstaller keeps the caller token valid.
                    LocalApkInstaller.dispatchEvent(
                        ApkInstallEvent.RequireUserAction(
                            confirmIntent = Intent(confirmIntent),
                            apkPath = apkPath,
                            appLabel = appLabel,
                            isSelfUpdate = isSelfUpdate,
                        )
                    )
                } else {
                    val backgroundIntent = Intent(confirmIntent).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(backgroundIntent) }
                        .onFailure { err ->
                            logger.logError(AppLogCategory.APP, "Failed to open confirmation prompt", err)
                        }
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                logger.log(AppLogCategory.APP, "Installed $appLabel successfully")
                LocalApkInstaller.dispatchEvent(
                    ApkInstallEvent.Completed(
                        success = true,
                        apkPath = apkPath,
                        appLabel = appLabel,
                        message = "Installed $appLabel",
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                logger.log(AppLogCategory.APP, "Installation cancelled for $appLabel")
                LocalApkInstaller.dispatchEvent(
                    ApkInstallEvent.Completed(
                        success = false,
                        apkPath = apkPath,
                        appLabel = appLabel,
                        message = "Installation cancelled",
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                val msg = "Update blocked by signing key conflict. Uninstall the existing $appLabel build once, then install this APK."
                logger.logError(AppLogCategory.APP, "STATUS_FAILURE_CONFLICT ($appLabel): $rawMessage")
                LocalApkInstaller.dispatchEvent(
                    ApkInstallEvent.Completed(
                        success = false,
                        apkPath = apkPath,
                        appLabel = appLabel,
                        message = msg,
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                val msg = "This APK is incompatible or older than the installed version of $appLabel."
                logger.logError(AppLogCategory.APP, "STATUS_FAILURE_INCOMPATIBLE ($appLabel): $rawMessage")
                LocalApkInstaller.dispatchEvent(
                    ApkInstallEvent.Completed(
                        success = false,
                        apkPath = apkPath,
                        appLabel = appLabel,
                        message = msg,
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                val msg = "Not enough free storage space to install $appLabel."
                logger.logError(AppLogCategory.APP, "STATUS_FAILURE_STORAGE ($appLabel): $rawMessage")
                LocalApkInstaller.dispatchEvent(
                    ApkInstallEvent.Completed(
                        success = false,
                        apkPath = apkPath,
                        appLabel = appLabel,
                        message = msg,
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_INVALID -> {
                val msg = "APK package is invalid or incomplete."
                logger.logError(AppLogCategory.APP, "STATUS_FAILURE_INVALID ($appLabel): $rawMessage")
                LocalApkInstaller.dispatchEvent(
                    ApkInstallEvent.Completed(
                        success = false,
                        apkPath = apkPath,
                        appLabel = appLabel,
                        message = msg,
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_BLOCKED -> {
                val msg = "Installation was blocked by Android security or device policy."
                logger.logError(AppLogCategory.APP, "STATUS_FAILURE_BLOCKED ($appLabel): $rawMessage")
                LocalApkInstaller.dispatchEvent(
                    ApkInstallEvent.Completed(
                        success = false,
                        apkPath = apkPath,
                        appLabel = appLabel,
                        message = msg,
                    )
                )
            }

            else -> {
                val detail = rawMessage?.takeIf { it.isNotBlank() } ?: "error code $status"
                val msg = "Failed to install $appLabel ($detail)"
                logger.logError(AppLogCategory.APP, msg)
                LocalApkInstaller.dispatchEvent(
                    ApkInstallEvent.Completed(
                        success = false,
                        apkPath = apkPath,
                        appLabel = appLabel,
                        message = msg,
                    )
                )
            }
        }
    }

    companion object {
        const val ACTION_INSTALL_STATUS = "com.example.action.APK_INSTALL_STATUS"
        const val EXTRA_APK_PATH = "extra_apk_path"
        const val EXTRA_APP_LABEL = "extra_app_label"
        const val EXTRA_IS_SELF_UPDATE = "extra_is_self_update"
    }
}
