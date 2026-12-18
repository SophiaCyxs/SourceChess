package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ChessSites
import com.example.model.EngineSettings
import com.example.model.SideFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sf19_settings")

class SettingsRepository(private val context: Context) {

  private object Keys {
    val ENABLED = booleanPreferencesKey("enabled")
    val DEPTH = intPreferencesKey("depth")
    val MOVETIME_SEC = intPreferencesKey("movetime_sec")
    val FINAL_MOVE_ONLY = booleanPreferencesKey("final_move_only")
    val AUTO_MOVE = booleanPreferencesKey("auto_move")
    val PREMOVE_MODE = booleanPreferencesKey("premove_mode")
    val PREMOVE_LIMIT = intPreferencesKey("premove_limit")
    val MULTI_PV = intPreferencesKey("multi_pv")
    val SIDE_FILTER = stringPreferencesKey("side_filter")
    val ARROW_OPACITY = floatPreferencesKey("arrow_opacity")
    val SHOW_EVAL_BADGE = booleanPreferencesKey("show_eval_badge")
    val LAST_URL = stringPreferencesKey("last_url")
  }

  val settingsFlow: Flow<EngineSettings> =
    context.dataStore.data.map { prefs ->
      EngineSettings(
        enabled = prefs[Keys.ENABLED] ?: true,
        depth = prefs[Keys.DEPTH] ?: 18,
        movetimeSec = prefs[Keys.MOVETIME_SEC] ?: 3,
        finalMoveOnly = prefs[Keys.FINAL_MOVE_ONLY] ?: true,
        autoMove = prefs[Keys.AUTO_MOVE] ?: false,
        premoveMode = prefs[Keys.PREMOVE_MODE] ?: false,
        premoveLimit = prefs[Keys.PREMOVE_LIMIT] ?: 2,
        multiPv = prefs[Keys.MULTI_PV] ?: 2,
        sideFilter = SideFilter.fromKey(prefs[Keys.SIDE_FILTER]),
        arrowOpacity = prefs[Keys.ARROW_OPACITY] ?: 0.88f,
        showEvalBadge = prefs[Keys.SHOW_EVAL_BADGE] ?: true,
      ).clamped()
    }

  val lastUrlFlow: Flow<String> =
    context.dataStore.data.map { prefs ->
      prefs[Keys.LAST_URL] ?: ChessSites.LOCAL_BOARD_URL
    }

  suspend fun saveSettings(settings: EngineSettings) {
    val safe = settings.clamped()
    context.dataStore.edit { prefs ->
      prefs[Keys.ENABLED] = safe.enabled
      prefs[Keys.DEPTH] = safe.depth
      prefs[Keys.MOVETIME_SEC] = safe.movetimeSec
      prefs[Keys.FINAL_MOVE_ONLY] = safe.finalMoveOnly
      prefs[Keys.AUTO_MOVE] = safe.autoMove
      prefs[Keys.PREMOVE_MODE] = safe.premoveMode
      prefs[Keys.PREMOVE_LIMIT] = safe.premoveLimit
      prefs[Keys.MULTI_PV] = safe.multiPv
      prefs[Keys.SIDE_FILTER] = safe.sideFilter.key
      prefs[Keys.ARROW_OPACITY] = safe.arrowOpacity
      prefs[Keys.SHOW_EVAL_BADGE] = safe.showEvalBadge
    }
  }

  suspend fun saveLastUrl(url: String) {
    context.dataStore.edit { prefs ->
      prefs[Keys.LAST_URL] = url
    }
  }
}
