package io.github.newtonh725.irismobile.storage

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.irisConfigDataStore by preferencesDataStore(name = "iris_preferences")

data class IrisConfig(
    val exifPanelOpen: Boolean = false,
    val filmstripOpen: Boolean = false,
    val gridThumbSizeDp: Int = DEFAULT_GRID_THUMB_DP,
    val phoneGridColumns: Int = DEFAULT_PHONE_GRID_COLUMNS,
    val checkUpdatesOnStartup: Boolean = true,
    val selectedTargetUri: String? = null,
    val autoHideTopBarFullscreen: Boolean = false,
    val showThumbCullingRail: Boolean = true,
    val lastOpenedFolderUri: String? = null,
    val copyIncludeJpg: Boolean = true,
    val autoAdvanceOnPick: Boolean = false,
    val quickCullMode: Boolean = false,
) {
    companion object {
        const val MIN_GRID_THUMB_DP = 140
        const val MAX_GRID_THUMB_DP = 320
        const val DEFAULT_GRID_THUMB_DP = 210
        const val MIN_PHONE_GRID_COLUMNS = 2
        const val MAX_PHONE_GRID_COLUMNS = 5
        const val DEFAULT_PHONE_GRID_COLUMNS = 3
        const val LOCAL_SELEZIONATE_SENTINEL = "__LOCAL_SELEZIONATE__"
    }
}

/**
 * Single DataStore<Preferences> repository persisting all desktop-equivalent Iris settings
 * plus mobile touch-rail, target sync options, quick cull, and last-opened folder state.
 */
class ConfigRepository(private val context: Context) {
    val configFlow: Flow<IrisConfig> = context.irisConfigDataStore.data.map { prefs ->
        IrisConfig(
            exifPanelOpen = prefs[KEY_EXIF_PANEL_OPEN] ?: false,
            filmstripOpen = prefs[KEY_FILMSTRIP_OPEN] ?: false,
            gridThumbSizeDp = (prefs[KEY_GRID_THUMB_SIZE_DP] ?: IrisConfig.DEFAULT_GRID_THUMB_DP)
                .coerceIn(IrisConfig.MIN_GRID_THUMB_DP, IrisConfig.MAX_GRID_THUMB_DP),
            phoneGridColumns = (prefs[KEY_PHONE_GRID_COLUMNS] ?: IrisConfig.DEFAULT_PHONE_GRID_COLUMNS)
                .coerceIn(IrisConfig.MIN_PHONE_GRID_COLUMNS, IrisConfig.MAX_PHONE_GRID_COLUMNS),
            checkUpdatesOnStartup = prefs[KEY_CHECK_UPDATES_ON_STARTUP] ?: true,
            selectedTargetUri = prefs[KEY_SELECTED_TARGET_URI]?.takeIf { it.isNotBlank() },
            autoHideTopBarFullscreen = prefs[KEY_AUTO_HIDE_FULLSCREEN_TOPBAR] ?: false,
            showThumbCullingRail = prefs[KEY_SHOW_THUMB_CULLING_RAIL] ?: true,
            lastOpenedFolderUri = prefs[KEY_LAST_TREE_URI]?.takeIf { it.isNotBlank() },
            copyIncludeJpg = prefs[KEY_COPY_INCLUDE_JPG] ?: true,
            autoAdvanceOnPick = prefs[KEY_AUTO_ADVANCE_ON_PICK] ?: false,
            quickCullMode = prefs[KEY_QUICK_CULL_MODE] ?: false,
        )
    }

    suspend fun setExifPanelOpen(open: Boolean) {
        context.irisConfigDataStore.edit { it[KEY_EXIF_PANEL_OPEN] = open }
    }

    suspend fun setFilmstripOpen(open: Boolean) {
        context.irisConfigDataStore.edit { it[KEY_FILMSTRIP_OPEN] = open }
    }

    suspend fun setGridThumbSizeDp(sizeDp: Int) {
        val clamped = sizeDp.coerceIn(IrisConfig.MIN_GRID_THUMB_DP, IrisConfig.MAX_GRID_THUMB_DP)
        context.irisConfigDataStore.edit { it[KEY_GRID_THUMB_SIZE_DP] = clamped }
    }

    suspend fun setPhoneGridColumns(columns: Int) {
        val clamped = columns.coerceIn(IrisConfig.MIN_PHONE_GRID_COLUMNS, IrisConfig.MAX_PHONE_GRID_COLUMNS)
        context.irisConfigDataStore.edit { it[KEY_PHONE_GRID_COLUMNS] = clamped }
    }

    suspend fun setCheckUpdatesOnStartup(enabled: Boolean) {
        context.irisConfigDataStore.edit { it[KEY_CHECK_UPDATES_ON_STARTUP] = enabled }
    }

    suspend fun setSelectedTargetUri(uri: String?) {
        context.irisConfigDataStore.edit { prefs ->
            if (uri.isNullOrBlank()) prefs.remove(KEY_SELECTED_TARGET_URI)
            else prefs[KEY_SELECTED_TARGET_URI] = uri
        }
    }

    suspend fun setAutoHideTopBarFullscreen(enabled: Boolean) {
        context.irisConfigDataStore.edit { it[KEY_AUTO_HIDE_FULLSCREEN_TOPBAR] = enabled }
    }

    suspend fun setShowThumbCullingRail(show: Boolean) {
        context.irisConfigDataStore.edit { it[KEY_SHOW_THUMB_CULLING_RAIL] = show }
    }

    suspend fun setLastOpenedFolderUri(uri: String?) {
        context.irisConfigDataStore.edit { prefs ->
            if (uri.isNullOrBlank()) prefs.remove(KEY_LAST_TREE_URI)
            else prefs[KEY_LAST_TREE_URI] = uri
        }
    }

    suspend fun setCopyIncludeJpg(include: Boolean) {
        context.irisConfigDataStore.edit { it[KEY_COPY_INCLUDE_JPG] = include }
    }

    suspend fun setAutoAdvanceOnPick(enabled: Boolean) {
        context.irisConfigDataStore.edit { it[KEY_AUTO_ADVANCE_ON_PICK] = enabled }
    }

    suspend fun setQuickCullMode(enabled: Boolean) {
        context.irisConfigDataStore.edit { it[KEY_QUICK_CULL_MODE] = enabled }
    }

    private companion object {
        private val KEY_EXIF_PANEL_OPEN = booleanPreferencesKey("exif_panel_open")
        private val KEY_FILMSTRIP_OPEN = booleanPreferencesKey("filmstrip_open")
        private val KEY_GRID_THUMB_SIZE_DP = intPreferencesKey("grid_thumb_size_dp")
        private val KEY_PHONE_GRID_COLUMNS = intPreferencesKey("phone_grid_columns")
        private val KEY_CHECK_UPDATES_ON_STARTUP = booleanPreferencesKey("check_updates_on_startup")
        private val KEY_SELECTED_TARGET_URI = stringPreferencesKey("selected_target_uri")
        private val KEY_AUTO_HIDE_FULLSCREEN_TOPBAR = booleanPreferencesKey("auto_hide_fullscreen_topbar")
        private val KEY_SHOW_THUMB_CULLING_RAIL = booleanPreferencesKey("show_thumb_culling_rail")
        private val KEY_LAST_TREE_URI = stringPreferencesKey("last_tree_uri")
        private val KEY_COPY_INCLUDE_JPG = booleanPreferencesKey("copy_include_jpg")
        private val KEY_AUTO_ADVANCE_ON_PICK = booleanPreferencesKey("auto_advance_on_pick")
        private val KEY_QUICK_CULL_MODE = booleanPreferencesKey("quick_cull_mode")
    }
}
