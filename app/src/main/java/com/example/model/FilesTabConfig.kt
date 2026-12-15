package com.example.model

enum class GridColumnOption(val label: String, val fixedCount: Int?) {
    AUTO("Auto", null),
    TWO("2 Cols", 2),
    THREE("3 Cols", 3),
    FOUR("4 Cols", 4),
}

enum class FileListDensity(val label: String) {
    COMPACT("Compact"),
    COMFORTABLE("Comfortable"),
    SPACIOUS("Spacious"),
}

enum class FileIconSize(val label: String, val sizeDp: Int) {
    SMALL("Small", 34),
    MEDIUM("Medium", 42),
    LARGE("Large", 52),
}

enum class FilesQuickFilter(val label: String) {
    ALL("All"),
    FOLDERS("Folders"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Docs"),
    ARCHIVES("Archives"),
}

/**
 * Full user-adjustable layout, chrome, and item display configuration for the Files tab.
 */
data class FilesTabConfig(
    // Layout & Sizing
    val gridColumns: GridColumnOption = GridColumnOption.AUTO,
    val listDensity: FileListDensity = FileListDensity.COMFORTABLE,
    val iconSize: FileIconSize = FileIconSize.MEDIUM,
    val maxNameLines: Int = 1,

    // Visible Bars & Controls
    val showDriveBar: Boolean = true,
    val showBreadcrumbs: Boolean = true,
    val showFolderSummaryBar: Boolean = false,
    val showCategoryFilterBar: Boolean = false,
    val showAddFab: Boolean = true,
    val showToolbarSearch: Boolean = true,
    val showToolbarViewToggle: Boolean = true,
    val showToolbarSort: Boolean = true,

    // Item Row & Card Details
    val showSelectionCheckboxes: Boolean = false,
    val showFileExtensions: Boolean = true,
    val showFileTypeBadge: Boolean = true,
    val showFileSizes: Boolean = true,
    val showImageThumbnails: Boolean = true,
    val showItemBorders: Boolean = true,

    // Sorting & Ordering
    val foldersFirst: Boolean = true,
) {
    fun displayNameFor(item: FileItem): String {
        if (item.isDirectory || showFileExtensions) return item.name
        val dot = item.name.lastIndexOf('.')
        return if (dot > 0) item.name.substring(0, dot) else item.name
    }
}

fun FileItem.matchesQuickFilter(filter: FilesQuickFilter): Boolean = when (filter) {
    FilesQuickFilter.ALL -> true
    FilesQuickFilter.FOLDERS -> isDirectory
    FilesQuickFilter.IMAGES -> !isDirectory && type == FileType.IMAGE
    FilesQuickFilter.VIDEOS -> !isDirectory && type == FileType.VIDEO
    FilesQuickFilter.AUDIO -> !isDirectory && type == FileType.AUDIO
    FilesQuickFilter.DOCUMENTS -> !isDirectory && type in setOf(
        FileType.PDF,
        FileType.WORD,
        FileType.EXCEL,
        FileType.POWERPOINT,
        FileType.MARKDOWN,
        FileType.TEXT,
        FileType.CSV,
        FileType.CODE,
    )
    FilesQuickFilter.ARCHIVES -> !isDirectory && (type == FileType.ARCHIVE || type == FileType.APK)
}
