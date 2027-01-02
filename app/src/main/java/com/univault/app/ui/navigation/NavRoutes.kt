package com.univault.app.ui.navigation

import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.ui.graphics.vector.ImageVector

enum class BottomNavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    FILES("files", "Files", Icons.Rounded.Folder, Icons.Outlined.Folder),
    MUSIC("music", "Music", Icons.Rounded.MusicNote, Icons.Outlined.MusicNote),
    PHOTOS("photos", "Photos", Icons.Rounded.PhotoLibrary, Icons.Outlined.PhotoLibrary),
    VIDEOS("videos", "Videos", Icons.Rounded.VideoLibrary, Icons.Outlined.VideoLibrary)
}

object NavRoutes {
    const val HOME = "home"
    const val FILES = "files"
    const val FILES_WITH_FOLDER = "files?folderId={folderId}"
    const val MUSIC = "music"
    const val MUSIC_PLAYER = "music_player"
    const val PHOTOS = "photos"
    const val VIDEOS = "videos"
    const val MORE = "more"
    const val CATEGORIES = "categories"
    const val CATEGORY_DETAIL = "category/{category}"
    const val FAVORITES = "favorites"
    const val TRASH = "trash"
    const val SETTINGS = "settings"
    const val SEARCH = "search"
    const val IMPORT = "import"
    const val VIEWER = "viewer/{fileId}"
    const val PHOTO_VIEWER = "photo_viewer"
    const val VIDEO_PLAYER = "video_player"
    const val URI_VIEWER = "uri_viewer?uri={uri}"
    const val DEVICE_STORAGE = "device_storage?path={path}"
    const val ARCHIVE_IMAGE_VIEWER = "archive_image_viewer"
    const val PRIVATE_VAULT = "private_vault"
    const val PRIVATE_VAULT_PHOTO = "private_vault_photo/{itemId}"
    const val PRIVATE_VAULT_VIDEO = "private_vault_video/{itemId}"

    fun filesInFolder(folderId: Long?): String =
        if (folderId == null) FILES else "files?folderId=$folderId"

    fun categoryDetail(categoryName: String): String = "category/$categoryName"

    fun viewer(fileId: Long): String = "viewer/$fileId"

    fun uriViewer(uriString: String): String = "uri_viewer?uri=${Uri.encode(uriString)}"

    fun deviceStorage(subPath: String? = null): String =
        if (subPath.isNullOrBlank()) "device_storage" else "device_storage?path=${Uri.encode(subPath)}"

    fun privateVaultPhoto(itemId: String): String = "private_vault_photo/${Uri.encode(itemId)}"

    fun privateVaultVideo(itemId: String): String = "private_vault_video/${Uri.encode(itemId)}"
}
