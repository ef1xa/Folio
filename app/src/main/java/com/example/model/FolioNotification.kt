package com.example.model

enum class FolioNotificationCategory(val label: String) {
    FILES("Files"),
    TRANSFER("Transfer"),
    ARCHIVE("Archive"),
    STORAGE("Storage & USB"),
    NETWORK("Network & Cloud"),
    TRASH("Recycle Bin"),
    SETTINGS("Settings"),
}

enum class FolioNotificationSeverity {
    SUCCESS,
    INFO,
    WARNING,
    ERROR,
}

enum class NotificationGroupMode(val label: String) {
    TIME("By Time"),
    CATEGORY("By Category"),
}

data class FolioNotificationItem(
    val id: Long,
    val title: String,
    val message: String,
    val category: FolioNotificationCategory,
    val severity: FolioNotificationSeverity,
    val timestampMs: Long = System.currentTimeMillis(),
    val isRead: Boolean = false,
    val actionLabel: String? = null,
    val isUndoable: Boolean = false,
)

object FolioNotificationClassifier {

    fun create(
        id: Long,
        rawMessage: String,
        hasUndo: Boolean = false,
    ): FolioNotificationItem {
        val cleanMsg = rawMessage.trim()
        val lower = cleanMsg.lowercase()

        val severity = when {
            lower.contains("failed") ||
                lower.contains("could not") ||
                lower.contains("unable to") ||
                lower.contains("error") ||
                lower.contains("not enough") ||
                lower.contains("invalid") -> FolioNotificationSeverity.ERROR
            lower.contains("cancelled") ||
                lower.contains("not mounted") ||
                lower.contains("already in progress") ||
                lower.contains("already at ") ||
                lower.contains("no writable") ||
                lower.contains("warning") -> FolioNotificationSeverity.WARNING
            lower.contains("created") ||
                lower.contains("renamed") ||
                lower.contains("duplicated") ||
                lower.contains("restored") ||
                lower.contains("imported") ||
                lower.contains("exported") ||
                lower.contains("packed") ||
                lower.contains("extracted") ||
                lower.contains("mounted") ||
                lower.contains("unlocked") ||
                lower.contains("copied") ||
                lower.contains("moved") ||
                lower.contains("pasted") ||
                lower.contains("completed") ||
                lower.contains("saved") ||
                lower.contains("enabled") ||
                lower.contains("write ·") ||
                lower.contains("formatted") ||
                lower.contains("emptied") -> FolioNotificationSeverity.SUCCESS
            else -> FolioNotificationSeverity.INFO
        }

        val category = when {
            lower.contains("trash") ||
                lower.contains("recycle bin") ||
                lower.contains("deleted") ||
                lower.contains("restored") ||
                lower.contains("permanently") -> FolioNotificationCategory.TRASH
            lower.contains("usb") ||
                lower.contains("drive") && !lower.contains("google drive") ||
                lower.contains("mounted") ||
                lower.contains("formatted") ||
                lower.contains("speed test") ||
                lower.contains("write ·") ||
                lower.contains("cleaner") ||
                lower.contains("storage scan") -> FolioNotificationCategory.STORAGE
            lower.contains("google drive") ||
                lower.contains("wifi") ||
                lower.contains("wi-fi") ||
                lower.contains("ftp") ||
                lower.contains("smb") ||
                lower.contains("server") ||
                lower.contains("network") -> FolioNotificationCategory.NETWORK
            lower.contains("packed") ||
                lower.contains("archive") ||
                lower.contains("extract") ||
                lower.contains(".zip") ||
                lower.contains(".7z") -> FolioNotificationCategory.ARCHIVE
            lower.contains("transfer") ||
                lower.contains("copied") ||
                lower.contains("moved") ||
                lower.contains("cut ") ||
                lower.contains("clipboard") ||
                lower.contains("pasted") ||
                lower.contains("move undone") -> FolioNotificationCategory.TRANSFER
            lower.contains("theme") ||
                lower.contains("logging") ||
                lower.contains("enabled") ||
                lower.contains("disabled") ||
                lower.contains("reset") ||
                lower.contains("layout") -> FolioNotificationCategory.SETTINGS
            else -> FolioNotificationCategory.FILES
        }

        val title = inferTitle(lower, category, severity)

        return FolioNotificationItem(
            id = id,
            title = title,
            message = cleanMsg,
            category = category,
            severity = severity,
            timestampMs = System.currentTimeMillis(),
            isRead = false,
            actionLabel = if (hasUndo) "Undo" else null,
            isUndoable = hasUndo,
        )
    }

    private fun inferTitle(
        lower: String,
        category: FolioNotificationCategory,
        severity: FolioNotificationSeverity,
    ): String {
        if (severity == FolioNotificationSeverity.ERROR) {
            return when (category) {
                FolioNotificationCategory.TRANSFER -> "Transfer Failed"
                FolioNotificationCategory.ARCHIVE -> "Archive Error"
                FolioNotificationCategory.STORAGE -> "Storage Error"
                FolioNotificationCategory.NETWORK -> "Network Error"
                FolioNotificationCategory.TRASH -> "Recycle Bin Error"
                else -> "Action Failed"
            }
        }
        if (lower.contains("cancelled")) {
            return when (category) {
                FolioNotificationCategory.TRANSFER -> "Transfer Cancelled"
                FolioNotificationCategory.ARCHIVE -> "Extraction Cancelled"
                FolioNotificationCategory.STORAGE -> "Operation Cancelled"
                else -> "Cancelled"
            }
        }
        return when (category) {
            FolioNotificationCategory.TRASH -> when {
                lower.contains("restored") -> "Item Restored"
                lower.contains("emptied") -> "Recycle Bin Emptied"
                lower.contains("permanently") -> "Permanently Deleted"
                else -> "Moved to Recycle Bin"
            }
            FolioNotificationCategory.STORAGE -> when {
                lower.contains("write ·") || lower.contains("speed test") -> "Speed Test Complete"
                lower.contains("formatted") -> "Drive Formatted"
                lower.contains("unlocked") -> "Drive Unlocked"
                lower.contains("mounting") -> "Mounting Drive"
                lower.contains("mounted") || lower.contains("opened") -> "USB Drive Ready"
                lower.contains("connected") -> "USB Connected"
                else -> "Storage Update"
            }
            FolioNotificationCategory.NETWORK -> when {
                lower.contains("google drive") -> "Google Drive"
                lower.contains("ftp") -> "FTP Manager"
                lower.contains("smb") -> "SMB Network"
                lower.contains("wi-fi") || lower.contains("wifi") -> "Wi-Fi Transfer"
                else -> "Network Activity"
            }
            FolioNotificationCategory.ARCHIVE -> when {
                lower.contains("packed") -> "Archive Created"
                lower.contains("extract") -> "Archive Extracted"
                else -> "Archive Update"
            }
            FolioNotificationCategory.TRANSFER -> when {
                lower.contains("move undone") -> "Move Undone"
                lower.contains("copied") -> "Copied"
                lower.contains("moved") -> "Moved"
                lower.contains("clipboard") -> "Clipboard Ready"
                else -> "File Transfer"
            }
            FolioNotificationCategory.SETTINGS -> when {
                lower.contains("reset") -> "Defaults Restored"
                lower.contains("theme") -> "Appearance Updated"
                else -> "Preference Saved"
            }
            FolioNotificationCategory.FILES -> when {
                lower.contains("created folder") -> "Folder Created"
                lower.contains("created") -> "File Created"
                lower.contains("renamed") -> "Renamed"
                lower.contains("duplicated") -> "Duplicated"
                lower.contains("imported") -> "Import Complete"
                lower.contains("exported") -> "Export Complete"
                lower.contains("pinned") -> "Pinned Folders"
                else -> "Files Update"
            }
        }
    }
}
