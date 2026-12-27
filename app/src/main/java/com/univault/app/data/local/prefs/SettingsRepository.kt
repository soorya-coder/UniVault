package com.univault.app.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.univault.app.domain.model.SortDirection
import com.univault.app.domain.model.SortOption
import com.univault.app.domain.model.ThemeMode
import com.univault.app.domain.model.ViewLayout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "univault_settings")

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val showHiddenFiles: Boolean = false,
    val defaultViewLayout: ViewLayout = ViewLayout.LIST,
    val defaultSortOption: SortOption = SortOption.DATE,
    val defaultSortDirection: SortDirection = SortDirection.DESC,
    val defaultImportFolderId: Long? = null,
    val wordWrapInCode: Boolean = false,
    val showLineNumbers: Boolean = true,
    val codeFontSizeSp: Int = 13,
    val autoRememberReadingPosition: Boolean = true,
    val defaultViewerAssociations: Map<String, String> = defaultAssociations,
    // Video player preferences
    val playerGesturesEnabled: Boolean = true,
    val playerBackgroundPlayEnabled: Boolean = false,
    val playerAutoplayNext: Boolean = true,
    val playerSubtitleSizeSp: Float = 18f,
    val playerSubtitleColorHex: String = "#FFFFFF",
    val playerSubtitleBgOpacity: Float = 0.55f,
    val playerDefaultSpeed: Float = 1.0f,
    val playerDefaultAspectRatio: String = "FIT"
) {
    companion object {
        val defaultAssociations = mapOf(
            "pdf" to "Built-in PDF Viewer",
            "ipynb" to "Jupyter Notebook Viewer",
            "docx" to "Document Preview",
            "xlsx" to "Spreadsheet Grid",
            "pptx" to "Presentation Slides",
            "csv" to "Sortable CSV Table",
            "json" to "Structured JSON Viewer",
            "xml" to "Structured XML Viewer",
            "log" to "Log File Viewer",
            "zip" to "Archive Browser",
            "mp4" to "UniVault Media3 Player",
            "mkv" to "UniVault Media3 Player",
            "jpg" to "UniVault Photo Viewer"
        )
    }
}

class SettingsRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
        val DEFAULT_LAYOUT = stringPreferencesKey("default_layout")
        val DEFAULT_SORT = stringPreferencesKey("default_sort")
        val DEFAULT_SORT_DIR = stringPreferencesKey("default_sort_dir")
        val DEFAULT_IMPORT_FOLDER = longPreferencesKey("default_import_folder")
        val WORD_WRAP = booleanPreferencesKey("word_wrap")
        val LINE_NUMBERS = booleanPreferencesKey("line_numbers")
        val CODE_FONT_SIZE = stringPreferencesKey("code_font_size")
        val REMEMBER_POS = booleanPreferencesKey("remember_pos")
        val CUSTOM_ASSOCIATIONS = stringPreferencesKey("custom_associations")
        val PLAYER_GESTURES = booleanPreferencesKey("player_gestures")
        val PLAYER_BG_PLAY = booleanPreferencesKey("player_bg_play")
        val PLAYER_AUTOPLAY = booleanPreferencesKey("player_autoplay")
        val PLAYER_SUB_SIZE = floatPreferencesKey("player_sub_size")
        val PLAYER_SUB_COLOR = stringPreferencesKey("player_sub_color")
        val PLAYER_SUB_BG_OPACITY = floatPreferencesKey("player_sub_bg_opacity")
        val PLAYER_DEFAULT_SPEED = floatPreferencesKey("player_default_speed")
        val PLAYER_DEFAULT_ASPECT = stringPreferencesKey("player_default_aspect")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val assocRaw = prefs[Keys.CUSTOM_ASSOCIATIONS]
        val assocMap = if (assocRaw.isNullOrBlank()) {
            UserSettings.defaultAssociations
        } else {
            UserSettings.defaultAssociations + assocRaw.split(";")
                .mapNotNull {
                    val parts = it.split("=", limit = 2)
                    if (parts.size == 2) parts[0] to parts[1] else null
                }
        }
        UserSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            showHiddenFiles = prefs[Keys.SHOW_HIDDEN] ?: false,
            defaultViewLayout = prefs[Keys.DEFAULT_LAYOUT]?.let { runCatching { ViewLayout.valueOf(it) }.getOrNull() } ?: ViewLayout.LIST,
            defaultSortOption = prefs[Keys.DEFAULT_SORT]?.let { runCatching { SortOption.valueOf(it) }.getOrNull() } ?: SortOption.DATE,
            defaultSortDirection = prefs[Keys.DEFAULT_SORT_DIR]?.let { runCatching { SortDirection.valueOf(it) }.getOrNull() } ?: SortDirection.DESC,
            defaultImportFolderId = prefs[Keys.DEFAULT_IMPORT_FOLDER]?.takeIf { it > 0L },
            wordWrapInCode = prefs[Keys.WORD_WRAP] ?: false,
            showLineNumbers = prefs[Keys.LINE_NUMBERS] ?: true,
            codeFontSizeSp = prefs[Keys.CODE_FONT_SIZE]?.toIntOrNull() ?: 13,
            autoRememberReadingPosition = prefs[Keys.REMEMBER_POS] ?: true,
            defaultViewerAssociations = assocMap,
            playerGesturesEnabled = prefs[Keys.PLAYER_GESTURES] ?: true,
            playerBackgroundPlayEnabled = prefs[Keys.PLAYER_BG_PLAY] ?: false,
            playerAutoplayNext = prefs[Keys.PLAYER_AUTOPLAY] ?: true,
            playerSubtitleSizeSp = prefs[Keys.PLAYER_SUB_SIZE] ?: 18f,
            playerSubtitleColorHex = prefs[Keys.PLAYER_SUB_COLOR] ?: "#FFFFFF",
            playerSubtitleBgOpacity = prefs[Keys.PLAYER_SUB_BG_OPACITY] ?: 0.55f,
            playerDefaultSpeed = prefs[Keys.PLAYER_DEFAULT_SPEED] ?: 1.0f,
            playerDefaultAspectRatio = prefs[Keys.PLAYER_DEFAULT_ASPECT] ?: "FIT"
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setShowHiddenFiles(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_HIDDEN] = show }
    }

    suspend fun setDefaultViewLayout(layout: ViewLayout) {
        context.dataStore.edit { it[Keys.DEFAULT_LAYOUT] = layout.name }
    }

    suspend fun setDefaultSort(option: SortOption, direction: SortDirection) {
        context.dataStore.edit {
            it[Keys.DEFAULT_SORT] = option.name
            it[Keys.DEFAULT_SORT_DIR] = direction.name
        }
    }

    suspend fun setDefaultImportFolder(folderId: Long?) {
        context.dataStore.edit {
            if (folderId == null) it.remove(Keys.DEFAULT_IMPORT_FOLDER)
            else it[Keys.DEFAULT_IMPORT_FOLDER] = folderId
        }
    }

    suspend fun setWordWrap(wrap: Boolean) {
        context.dataStore.edit { it[Keys.WORD_WRAP] = wrap }
    }

    suspend fun setShowLineNumbers(show: Boolean) {
        context.dataStore.edit { it[Keys.LINE_NUMBERS] = show }
    }

    suspend fun setCodeFontSize(sizeSp: Int) {
        context.dataStore.edit { it[Keys.CODE_FONT_SIZE] = sizeSp.coerceIn(10, 22).toString() }
    }

    suspend fun setRememberReadingPosition(remember: Boolean) {
        context.dataStore.edit { it[Keys.REMEMBER_POS] = remember }
    }

    suspend fun setPlayerGesturesEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PLAYER_GESTURES] = enabled }
    }

    suspend fun setPlayerBackgroundPlayEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PLAYER_BG_PLAY] = enabled }
    }

    suspend fun setPlayerAutoplayNext(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PLAYER_AUTOPLAY] = enabled }
    }

    suspend fun setPlayerSubtitleStyle(sizeSp: Float, colorHex: String, bgOpacity: Float) {
        context.dataStore.edit {
            it[Keys.PLAYER_SUB_SIZE] = sizeSp
            it[Keys.PLAYER_SUB_COLOR] = colorHex
            it[Keys.PLAYER_SUB_BG_OPACITY] = bgOpacity
        }
    }

    suspend fun setPlayerDefaultSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.PLAYER_DEFAULT_SPEED] = speed }
    }

    suspend fun setPlayerDefaultAspectRatio(ratio: String) {
        context.dataStore.edit { it[Keys.PLAYER_DEFAULT_ASPECT] = ratio }
    }

    suspend fun setExtensionAssociation(ext: String, handler: String) {
        context.dataStore.edit { prefs ->
            val current = (prefs[Keys.CUSTOM_ASSOCIATIONS] ?: "")
                .split(";")
                .mapNotNull {
                    val parts = it.split("=", limit = 2)
                    if (parts.size == 2) parts[0] to parts[1] else null
                }.toMap().toMutableMap()
            current[ext.lowercase()] = handler
            prefs[Keys.CUSTOM_ASSOCIATIONS] = current.entries.joinToString(";") { "${it.key}=${it.value}" }
        }
    }
}
