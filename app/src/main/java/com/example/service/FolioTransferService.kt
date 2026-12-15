package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.TransferProgressState
import com.example.model.formatFileSize
import com.example.model.formatTransferSpeed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Policy-compliant Android Foreground Service (`foregroundServiceType="dataSync"`) that keeps
 * large file transfers (Internal Storage, USB OTG, and Google Drive) alive in the background
 * with a live system notification displaying progress, transferred size, and throughput speed.
 */
class FolioTransferService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CANCEL_TRANSFER -> {
                cancelHandler?.invoke()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val progress = currentProgress.value
                val notification = buildNotification(this, progress)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                        )
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } catch (_: Throwable) {
                    // Gracefully degrade if OEM restricts foreground start from background state
                    stopSelf()
                }
                return START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
        stopForegroundCompat()
        super.onDestroy()
    }

    private fun stopForegroundCompat() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "folio_background_transfers"
        private const val NOTIFICATION_ID = 4107
        private const val ACTION_UPDATE = "com.example.service.ACTION_UPDATE_TRANSFER"
        private const val ACTION_STOP = "com.example.service.ACTION_STOP_TRANSFER"
        private const val ACTION_CANCEL_TRANSFER = "com.example.service.ACTION_CANCEL_TRANSFER"

        private val _currentProgress = MutableStateFlow<TransferProgressState?>(null)
        val currentProgress: StateFlow<TransferProgressState?> = _currentProgress.asStateFlow()

        @Volatile
        private var isRunning = false

        @Volatile
        private var lastNotifyUpdateMs = 0L

        @Volatile
        private var cancelHandler: (() -> Unit)? = null

        fun startOrUpdate(
            context: Context,
            progress: TransferProgressState,
            onCancelRequested: () -> Unit,
        ) {
            val appCtx = context.applicationContext
            cancelHandler = onCancelRequested
            _currentProgress.value = progress
            ensureChannel(appCtx)

            val now = System.currentTimeMillis()
            if (!isRunning) {
                isRunning = true
                lastNotifyUpdateMs = now
                val intent = Intent(appCtx, FolioTransferService::class.java).apply {
                    action = ACTION_UPDATE
                }
                runCatching {
                    ContextCompat.startForegroundService(appCtx, intent)
                }.onFailure {
                    isRunning = false
                }
            } else if (now - lastNotifyUpdateMs >= 350L || progress.progressFraction >= 0.999f) {
                lastNotifyUpdateMs = now
                runCatching {
                    val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(NOTIFICATION_ID, buildNotification(appCtx, progress))
                }
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            _currentProgress.value = null
            cancelHandler = null
            if (!isRunning) {
                runCatching {
                    val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.cancel(NOTIFICATION_ID)
                }
                return
            }
            isRunning = false
            runCatching {
                val intent = Intent(appCtx, FolioTransferService::class.java).apply {
                    action = ACTION_STOP
                }
                appCtx.startService(intent)
            }.onFailure {
                runCatching {
                    appCtx.stopService(Intent(appCtx, FolioTransferService::class.java))
                }
            }
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Background File Transfers",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Shows live progress, transfer speed, and cancel controls for file transfers."
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }

        private fun formatEta(remainingBytes: Long, speedBytesPerSec: Long): String? {
            if (remainingBytes <= 0L || speedBytesPerSec <= 0L) return null
            val secs = (remainingBytes / speedBytesPerSec).coerceAtLeast(1L)
            return when {
                secs < 60L -> "${secs}s left"
                secs < 3600L -> "${secs / 60L}m ${secs % 60L}s left"
                else -> "${secs / 3600L}h ${(secs % 3600L) / 60L}m left"
            }
        }

        private fun buildNotification(context: Context, progress: TransferProgressState?): Notification {
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val contentPi = PendingIntent.getActivity(context, 1001, openAppIntent, pendingFlags)

            val cancelIntent = Intent(context, FolioTransferService::class.java).apply {
                action = ACTION_CANCEL_TRANSFER
            }
            val cancelPi = PendingIntent.getService(context, 1002, cancelIntent, pendingFlags)

            val title = if (progress != null) {
                "${progress.operationLabel} to ${progress.destinationName}"
            } else {
                "Folio File Transfer"
            }

            val percent = ((progress?.progressFraction ?: 0f) * 100f).toInt().coerceIn(0, 100)
            val speedText = if (progress != null && !progress.isPreparing && progress.speedBytesPerSec > 0L) {
                formatTransferSpeed(progress.speedBytesPerSec)
            } else {
                null
            }
            val remainingBytes = if (progress != null && progress.totalBytes > progress.bytesTransferred) {
                progress.totalBytes - progress.bytesTransferred
            } else {
                0L
            }
            val etaText = if (progress != null && !progress.isPreparing) {
                formatEta(remainingBytes, progress.speedBytesPerSec)
            } else {
                null
            }

            // Always show dynamic transfer speed right in the notification header subText
            val subText = when {
                progress == null || progress.isPreparing -> "Preparing…"
                speedText != null && etaText != null -> "$percent% · $speedText · $etaText"
                speedText != null -> "$percent% · $speedText"
                else -> "$percent%"
            }

            val sizePart = when {
                progress == null || progress.isPreparing -> ""
                progress.totalBytes > 0L -> "${formatFileSize(progress.bytesTransferred)} / ${formatFileSize(progress.totalBytes)}"
                else -> "${progress.completedFiles.coerceAtMost(progress.totalFiles)}/${progress.totalFiles} items"
            }

            val collapsedText = if (progress == null || progress.isPreparing) {
                progress?.currentFileName ?: "Preparing file transfer…"
            } else {
                buildString {
                    append(sizePart)
                    if (speedText != null) {
                        append(" · ")
                        append(speedText)
                    }
                    if (progress.currentFileName.isNotBlank()) {
                        append(" · ")
                        append(progress.currentFileName)
                    }
                }
            }

            val expandedText = if (progress == null || progress.isPreparing) {
                collapsedText
            } else {
                buildString {
                    if (progress.currentFileName.isNotBlank()) {
                        append(progress.currentFileName)
                        append('\n')
                    }
                    append(sizePart)
                    if (progress.totalFiles > 0) {
                        append("  •  Item ")
                        append(progress.completedFiles.coerceAtMost(progress.totalFiles))
                        append(" of ")
                        append(progress.totalFiles)
                    }
                    if (speedText != null) {
                        append("\nSpeed: ")
                        append(speedText)
                        if (etaText != null) {
                            append("  •  ")
                            append(etaText)
                        }
                    }
                }
            }

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(collapsedText)
                .setSubText(subText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(contentPi)
                .setProgress(100, percent, progress == null || progress.isPreparing)
                .addAction(0, "Cancel", cancelPi)
                .build()
        }
    }
}
