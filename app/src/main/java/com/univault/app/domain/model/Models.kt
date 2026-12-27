package com.univault.app.domain.model

import android.net.Uri

enum class FileCategory(val displayName: String) {
    DOCUMENTS("Documents"),
    PDFS("PDFs"),
    SPREADSHEETS("Spreadsheets"),
    PRESENTATIONS("Presentations"),
    CODE("Code"),
    NOTEBOOKS("Notebooks"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    ARCHIVES("Archives"),
    OTHER("Other")
}

enum class ViewerType {
    CODE_TEXT,
    PDF,
    DOCX,
    XLSX,
    PPTX,
    CSV,
    RTF,
    NOTEBOOK,
    JSON,
    XML,
    LOG,
    ARCHIVE,
    IMAGE,
    MEDIA_INFO,
    UNSUPPORTED
}

enum class SortOption(val label: String) {
    NAME("Name"),
    SIZE("Size"),
    DATE("Date"),
    TYPE("Type")
}

enum class SortDirection {
    ASC,
    DESC
}

enum class ViewLayout {
    LIST,
    GRID
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

data class FolderItem(
    val id: Long,
    val name: String,
    val parentId: Long?,
    val colorHex: String,
    val iconKey: String,
    val isHidden: Boolean,
    val createdAt: Long,
    val lastAccessedAt: Long,
    val itemCount: Int = 0
)

data class FileItem(
    val id: Long,
    val name: String,
    val folderId: Long?,
    val storagePath: String,
    val mimeType: String,
    val extension: String,
    val category: FileCategory,
    val sizeBytes: Long,
    val isFavorite: Boolean,
    val isHidden: Boolean,
    val createdAt: Long,
    val modifiedAt: Long,
    val lastOpenedAt: Long?,
    val importedAt: Long?,
    val sourceApp: String? = null
)

data class ViewerState(
    val fileId: Long,
    val scrollOffset: Int = 0,
    val pageIndex: Int = 0,
    val sheetIndex: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

data class StorageStats(
    val totalUsedBytes: Long,
    val totalAvailableBytes: Long,
    val deviceTotalBytes: Long,
    val totalFiles: Int,
    val totalFolders: Int,
    val categoryBreakdown: Map<FileCategory, Long>,
    val cacheBytes: Long
)

data class IncomingSharedFile(
    val id: String,
    val sourceUri: Uri,
    val originalName: String,
    val editableName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val extension: String,
    val category: FileCategory,
    val hasDuplicate: Boolean = false
)

data class ArchiveEntryItem(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val modifiedAt: Long,
    val isEncrypted: Boolean = false
)

sealed class UndoAction {
    abstract val message: String

    data class DeleteFiles(
        override val message: String,
        val fileIds: List<Long>,
        val folderIds: List<Long>
    ) : UndoAction()

    data class MoveFiles(
        override val message: String,
        val previousFileFolders: Map<Long, Long?>,
        val previousFolderParents: Map<Long, Long?>
    ) : UndoAction()

    data class RenameFile(
        override val message: String,
        val fileId: Long,
        val previousName: String
    ) : UndoAction()

    data class RenameFolder(
        override val message: String,
        val folderId: Long,
        val previousName: String
    ) : UndoAction()
}

val FOLDER_COLORS = listOf(
    "#3B82F6", // Blue
    "#6366F1", // Indigo
    "#8B5CF6", // Violet
    "#EC4899", // Pink
    "#F43F5E", // Rose
    "#F97316", // Orange
    "#F59E0B", // Amber
    "#10B981", // Emerald
    "#14B8A6", // Teal
    "#06B6D4", // Cyan
    "#64748B"  // Slate
)

val FOLDER_ICONS = listOf(
    "folder",
    "code",
    "school",
    "work",
    "book",
    "science",
    "archive",
    "star",
    "photo",
    "music"
)
