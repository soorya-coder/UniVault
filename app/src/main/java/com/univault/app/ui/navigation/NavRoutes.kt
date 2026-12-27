package com.univault.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.graphics.vector.ImageVector

enum class BottomNavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    FILES("files", "Files", Icons.Rounded.Folder, Icons.Outlined.Folder),
    CATEGORIES("categories", "Categories", Icons.Rounded.Category, Icons.Outlined.Category),
    FAVORITES("favorites", "Favorites", Icons.Rounded.Favorite, Icons.Outlined.FavoriteBorder),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

object NavRoutes {
    const val HOME = "home"
    const val FILES = "files"
    const val FILES_WITH_FOLDER = "files?folderId={folderId}"
    const val CATEGORIES = "categories"
    const val CATEGORY_DETAIL = "category/{category}"
    const val FAVORITES = "favorites"
    const val SETTINGS = "settings"
    const val SEARCH = "search"
    const val IMPORT = "import"
    const val VIEWER = "viewer/{fileId}"

    fun filesInFolder(folderId: Long?): String =
        if (folderId == null) FILES else "files?folderId=$folderId"

    fun categoryDetail(categoryName: String): String = "category/$categoryName"

    fun viewer(fileId: Long): String = "viewer/$fileId"
}
