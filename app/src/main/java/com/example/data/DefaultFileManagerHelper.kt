package com.example.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings

data class DefaultFileManagerStatus(
    val isFolioDefault: Boolean = false,
    val isPartiallyDefault: Boolean = false,
    val currentDefaultPackage: String? = null,
    val currentDefaultLabel: String? = null,
    val eligibleAppCount: Int = 1,
    val hasUnresolvedChooserPrompt: Boolean = false,
) {
    val hasOtherDefault: Boolean
        get() = currentDefaultPackage != null && !isFolioDefault
}

object DefaultFileManagerHelper {

    const val EXTRA_DEFAULT_CHOOSER_PROBE = "com.example.folio.EXTRA_DEFAULT_CHOOSER_PROBE"

    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    private const val MIME_DOCUMENT_ROOT = "vnd.android.document/root"
    private const val MIME_DOCUMENT_DIRECTORY = "vnd.android.document/directory"
    private const val MIME_RESOURCE_FOLDER = "resource/folder"
    private const val MIME_INODE_DIRECTORY = "inode/directory"

    private fun buildProbeIntents(): List<Intent> {
        val primaryRootUri = DocumentsContract.buildRootUri(EXTERNAL_STORAGE_AUTHORITY, "primary")
        val primaryDocUri = DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, "primary:")
        return listOf(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(primaryRootUri, MIME_DOCUMENT_ROOT)
            },
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(primaryDocUri, MIME_DOCUMENT_DIRECTORY)
            },
            Intent(Intent.ACTION_VIEW).apply {
                type = MIME_RESOURCE_FOLDER
            },
            Intent(Intent.ACTION_VIEW).apply {
                type = MIME_INODE_DIRECTORY
            },
        )
    }

    fun inspectStatus(context: Context): DefaultFileManagerStatus {
        val pm = context.packageManager
        val selfPackage = context.packageName
        val probes = buildProbeIntents()

        val allEligiblePackages = linkedSetOf<String>()
        var explicitFolioDefaultCount = 0
        var hasUnresolvedChooser = false
        var otherDefaultPackage: String? = null

        for (probe in probes) {
            val matches = queryDefaultHandlers(pm, probe)
            val candidatePackages = matches
                .mapNotNull { it.activityInfo?.packageName }
                .filterNot(::isSystemResolverPackage)
                .distinct()
            allEligiblePackages.addAll(candidatePackages)

            val resolved = resolveDefaultHandler(pm, probe)
            val resolvedPackage = resolved?.activityInfo?.packageName
            val isResolver = resolved == null || isSystemResolver(resolved)

            if (isResolver) {
                if (candidatePackages.size > 1) {
                    hasUnresolvedChooser = true
                }
            } else if (resolvedPackage == selfPackage) {
                if (candidatePackages.size > 1) {
                    explicitFolioDefaultCount++
                }
            } else if (resolvedPackage != null && otherDefaultPackage == null) {
                otherDefaultPackage = resolvedPackage
            }
        }

        val otherLabel = otherDefaultPackage?.let { resolveAppLabel(pm, it) }
        val isSoleHandlerOnDevice = allEligiblePackages.size == 1 && allEligiblePackages.contains(selfPackage)
        val isFullyFolioDefault = (explicitFolioDefaultCount > 0 && otherDefaultPackage == null && !hasUnresolvedChooser) ||
            (explicitFolioDefaultCount > 0 && otherDefaultPackage == null) ||
            isSoleHandlerOnDevice
        val isPartiallyDefault = explicitFolioDefaultCount > 0 && otherDefaultPackage != null

        return DefaultFileManagerStatus(
            isFolioDefault = isFullyFolioDefault,
            isPartiallyDefault = isPartiallyDefault,
            currentDefaultPackage = if (isFullyFolioDefault) selfPackage else otherDefaultPackage,
            currentDefaultLabel = if (isFullyFolioDefault) {
                resolveAppLabel(pm, selfPackage)
            } else {
                otherLabel
            },
            eligibleAppCount = maxOf(1, allEligiblePackages.size),
            hasUnresolvedChooserPrompt = hasUnresolvedChooser,
        )
    }

    /**
     * Guides the user to make Folio the default file manager:
     * - If another file manager is currently locked as default, opens that app's App Info
     *   so the user can clear its defaults cleanly.
     * - If no default is locked and multiple folder apps exist, launches a direct folder
     *   intent (without Intent.createChooser) so Android displays the native "Always" dialog.
     * - Otherwise opens Android's System Default Apps settings (with safe fallbacks).
     */
    fun triggerSetAsDefault(context: Context, status: DefaultFileManagerStatus): Result<String> {
        if (status.isFolioDefault) {
            return openFolioDefaultsSettings(context).map {
                "Folio is already your default file manager. Opened Folio defaults."
            }
        }

        val blockingPkg = status.currentDefaultPackage
        if (blockingPkg != null && blockingPkg != context.packageName) {
            val label = status.currentDefaultLabel ?: "the current file manager"
            return openAppDetailsSettings(context, blockingPkg).map {
                "Tap 'Open by default' → 'Clear defaults' in $label, then return and tap Set as Default."
            }
        }

        // Find the first multi-app folder intent that currently triggers the system "Always" dialog.
        val pm = context.packageManager
        val chooserIntent = buildProbeIntents().firstOrNull { probe ->
            val candidates = queryDefaultHandlers(pm, probe)
                .mapNotNull { it.activityInfo?.packageName }
                .filterNot(::isSystemResolverPackage)
                .distinct()
            val resolved = resolveDefaultHandler(pm, probe)
            candidates.size > 1 && (resolved == null || isSystemResolver(resolved))
        }

        if (chooserIntent != null) {
            val launchIntent = Intent(chooserIntent).apply {
                putExtra(EXTRA_DEFAULT_CHOOSER_PROBE, true)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            val started = runCatching {
                context.startActivity(launchIntent)
            }
            if (started.isSuccess) {
                return Result.success("Select Folio and tap 'Always' to make it your default file manager.")
            }
        }

        return openSystemDefaultAppsSettings(context)
    }

    fun openSystemDefaultAppsSettings(context: Context): Result<String> {
        val candidates = listOf(
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in candidates) {
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launched = runCatching { context.startActivity(intent) }
            if (launched.isSuccess) {
                return Result.success("Opened Android Default Apps settings.")
            }
        }
        return Result.failure(IllegalStateException("Unable to open Android Default Apps settings."))
    }

    fun openFolioDefaultsSettings(context: Context): Result<String> {
        val packageUri = Uri.fromParts("package", context.packageName, null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val openByDefaultIntent = Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, packageUri).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            if (runCatching { context.startActivity(openByDefaultIntent) }.isSuccess) {
                return Result.success("Opened Folio 'Open by default' settings.")
            }
        }
        return openAppDetailsSettings(context, context.packageName)
    }

    fun openAppDetailsSettings(context: Context, targetPackage: String): Result<String> {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", targetPackage, null),
        ).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return runCatching {
            context.startActivity(intent)
            "Opened App Info settings."
        }.recoverCatching {
            openSystemDefaultAppsSettings(context).getOrThrow()
        }
    }

    private fun resolveDefaultHandler(pm: PackageManager, intent: Intent): ResolveInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrNull()
    }

    private fun queryDefaultHandlers(pm: PackageManager, intent: Intent): List<ResolveInfo> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrDefault(emptyList())
    }

    private fun isSystemResolver(info: ResolveInfo): Boolean {
        val pkg = info.activityInfo?.packageName ?: return true
        val cls = info.activityInfo?.name.orEmpty()
        return isSystemResolverPackage(pkg) ||
            cls.contains("ResolverActivity", ignoreCase = true) ||
            cls.contains("ChooserActivity", ignoreCase = true)
    }

    private fun isSystemResolverPackage(packageName: String): Boolean {
        return packageName == "android" ||
            packageName == "com.android.intentresolver" ||
            packageName == "com.oplus.intentresolver" ||
            packageName == "com.coloros.intentresolver" ||
            packageName == "com.huawei.android.internal.app"
    }

    private fun resolveAppLabel(pm: PackageManager, packageName: String): String {
        return runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(appInfo).toString()
        }.getOrDefault(packageName)
    }
}
