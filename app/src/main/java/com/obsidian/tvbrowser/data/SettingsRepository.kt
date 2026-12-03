package com.obsidian.tvbrowser.data

import android.content.Context
import android.content.SharedPreferences
import com.obsidian.tvbrowser.model.BrowserSettings
import com.obsidian.tvbrowser.model.BrowserViewMode
import com.obsidian.tvbrowser.model.SearchEngine
import com.obsidian.tvbrowser.model.SpeedMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<BrowserSettings> = _settings.asStateFlow()

    private fun load(): BrowserSettings {
        val speed = SpeedMode.fromKey(prefs.getString(KEY_SPEED_MODE, SpeedMode.INSTANT.key))
        val boostDefault = speed == SpeedMode.INSTANT
        val webpageBoost = prefs.getBoolean(KEY_WEBPAGE_BOOST, boostDefault)
        val searchEngine = SearchEngine.fromKey(prefs.getString(KEY_SEARCH_ENGINE, SearchEngine.DUCKDUCKGO.key))
        val viewMode = BrowserViewMode.fromKey(prefs.getString(KEY_VIEW_MODE, BrowserViewMode.DESKTOP.key))
        val adblockEnabled = prefs.getBoolean(KEY_ADBLOCK_ENABLED, true)
        val braveAdblockEnabled = prefs.getBoolean(KEY_BRAVE_ADBLOCK, true)
        val ublockAdblockEnabled = prefs.getBoolean(KEY_UBLOCK_ADBLOCK, true)
        val nativePlayerEnabled = prefs.getBoolean(KEY_NATIVE_PLAYER_ENABLED, true)
        return BrowserSettings(
            speedMode = speed,
            webpageBoostEnabled = webpageBoost,
            searchEngine = searchEngine,
            viewMode = viewMode,
            adblockEnabled = adblockEnabled,
            braveAdblockEnabled = braveAdblockEnabled,
            ublockAdblockEnabled = ublockAdblockEnabled,
            nativePlayerEnabled = nativePlayerEnabled
        )
    }

    fun setSpeedMode(mode: SpeedMode) {
        val boost = if (mode == SpeedMode.INSTANT) true else _settings.value.webpageBoostEnabled
        prefs.edit()
            .putString(KEY_SPEED_MODE, mode.key)
            .putBoolean(KEY_WEBPAGE_BOOST, boost)
            .apply()
        _settings.value = _settings.value.copy(speedMode = mode, webpageBoostEnabled = boost)
    }

    fun setWebpageBoostEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WEBPAGE_BOOST, enabled).apply()
        _settings.value = _settings.value.copy(webpageBoostEnabled = enabled)
    }

    fun setSearchEngine(engine: SearchEngine) {
        prefs.edit().putString(KEY_SEARCH_ENGINE, engine.key).apply()
        _settings.value = _settings.value.copy(searchEngine = engine)
    }

    fun setViewMode(mode: BrowserViewMode) {
        prefs.edit().putString(KEY_VIEW_MODE, mode.key).apply()
        _settings.value = _settings.value.copy(viewMode = mode)
    }

    fun setAdblockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ADBLOCK_ENABLED, enabled).apply()
        _settings.value = _settings.value.copy(adblockEnabled = enabled)
    }

    fun setBraveAdblockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BRAVE_ADBLOCK, enabled).apply()
        _settings.value = _settings.value.copy(braveAdblockEnabled = enabled)
    }

    fun setUblockAdblockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_UBLOCK_ADBLOCK, enabled).apply()
        _settings.value = _settings.value.copy(ublockAdblockEnabled = enabled)
    }

    fun setNativePlayerEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NATIVE_PLAYER_ENABLED, enabled).apply()
        _settings.value = _settings.value.copy(nativePlayerEnabled = enabled)
    }

    companion object {
        private const val PREFS_NAME = "obsidian_settings"
        private const val KEY_SPEED_MODE = "speed_mode"
        private const val KEY_WEBPAGE_BOOST = "webpage_boost"
        private const val KEY_SEARCH_ENGINE = "search_engine"
        private const val KEY_VIEW_MODE = "browser_view_mode"
        private const val KEY_ADBLOCK_ENABLED = "adblock_enabled"
        private const val KEY_BRAVE_ADBLOCK = "brave_adblock_enabled"
        private const val KEY_UBLOCK_ADBLOCK = "ublock_adblock_enabled"
        private const val KEY_NATIVE_PLAYER_ENABLED = "anant_auto_player_v3"
    }
}
