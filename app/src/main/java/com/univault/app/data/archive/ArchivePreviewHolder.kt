package com.univault.app.data.archive

import android.net.Uri
import com.univault.app.domain.model.ArchiveEntryItem
import java.io.File

/**
 * In-memory holder for swipeable sibling file previews inside an archive (ZIP/RAR/7Z/TAR)
 * or inside a device storage folder. Avoids importing previewed files into the Vault.
 */
data class ArchiveImageQueue(
    val archiveFile: File,
    val archiveName: String,
    val password: String?,
    val entries: List<ArchiveEntryItem>,
    val initialIndex: Int
)

data class SiblingFileRef(
    val displayName: String,
    val mimeType: String,
    val uriProvider: suspend () -> Uri?
)

data class SiblingFileQueue(
    val items: List<SiblingFileRef>,
    val currentIndex: Int
)

object ArchivePreviewHolder {
    @Volatile
    var imageQueue: ArchiveImageQueue? = null

    @Volatile
    var siblingQueue: SiblingFileQueue? = null

    fun clearImageQueue() {
        imageQueue = null
    }

    fun clearSiblingQueue() {
        siblingQueue = null
    }
}
