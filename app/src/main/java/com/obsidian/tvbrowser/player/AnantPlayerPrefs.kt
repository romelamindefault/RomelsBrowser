package com.obsidian.tvbrowser.player

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.net.Uri
import com.obsidian.tvbrowser.BuildConfig

/**
 * SharedPreferences-backed player state matching AnantPlay:
 * per-host `pageOnly` refusals, preferred audio/Sub-Dub languages, subtitle styling, and boost dB.
 */
object AnantPlayerPrefs {

    private const val PREF_NAME = "anant_player_prefs"
    private const val KEY_PAGE_ONLY = "pageOnly"
    private const val KEY_AUDIO_LANG = "audioLang"
    private const val KEY_SITE_AUDIO_PREFIX = "siteAudio:"
    private const val KEY_SUB_SIZE = "subSize"
    private const val KEY_SUB_COLOR = "subColor"
    private const val KEY_SUB_BG = "subBg"
    private const val KEY_SUB_OFFSET = "subOffset"
    private const val KEY_SOUND_BOOST = "soundBoost"

    @Volatile
    var subDelayMs: Long = 0L

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private fun pageKey(url: String): String {
        val host = Uri.parse(url).host.orEmpty()
        return "$host@${BuildConfig.VERSION_NAME}"
    }

    fun pageOnly(context: Context, url: String): Boolean {
        val host = Uri.parse(url).host.orEmpty()
        if (host.isEmpty()) return false
        val set = prefs(context).getStringSet(KEY_PAGE_ONLY, emptySet()) ?: emptySet()
        return set.contains(pageKey(url))
    }

    fun setPageOnly(context: Context, url: String, on: Boolean) {
        val host = Uri.parse(url).host.orEmpty()
        if (host.isEmpty()) return
        val p = prefs(context)
        val hosts = HashSet(p.getStringSet(KEY_PAGE_ONLY, emptySet()) ?: emptySet())
        val suffix = "@${BuildConfig.VERSION_NAME}"
        hosts.removeIf { !it.endsWith(suffix) }
        val key = pageKey(url)
        val changed = if (on) hosts.add(key) else hosts.remove(key)
        if (changed) {
            p.edit().putStringSet(KEY_PAGE_ONLY, hosts).apply()
        }
    }

    fun getAudioLang(context: Context): String =
        prefs(context).getString(KEY_AUDIO_LANG, "").orEmpty()

    fun setAudioLang(context: Context, lang: String) {
        prefs(context).edit().putString(KEY_AUDIO_LANG, lang).apply()
    }

    fun getSiteAudio(context: Context, siteKey: String): String =
        prefs(context).getString("$KEY_SITE_AUDIO_PREFIX$siteKey", "").orEmpty()

    fun setSiteAudio(context: Context, siteKey: String, label: String) {
        if (siteKey.isBlank()) return
        prefs(context).edit().putString("$KEY_SITE_AUDIO_PREFIX$siteKey", label).apply()
    }

    fun getSubSizePct(context: Context): Int = prefs(context).getInt(KEY_SUB_SIZE, 100)
    fun setSubSizePct(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_SUB_SIZE, pct).apply()
    }

    fun getSubColor(context: Context): Int = prefs(context).getInt(KEY_SUB_COLOR, Color.WHITE)
    fun setSubColor(context: Context, color: Int) {
        prefs(context).edit().putInt(KEY_SUB_COLOR, color).apply()
    }

    fun getSubBgPct(context: Context): Int = prefs(context).getInt(KEY_SUB_BG, 60)
    fun setSubBgPct(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_SUB_BG, pct).apply()
    }

    fun getSubOffsetDp(context: Context): Int = prefs(context).getInt(KEY_SUB_OFFSET, 0)
    fun setSubOffsetDp(context: Context, dp: Int) {
        prefs(context).edit().putInt(KEY_SUB_OFFSET, dp).apply()
    }

    fun getSoundBoostDb(context: Context): Int = prefs(context).getInt(KEY_SOUND_BOOST, 0)
    fun setSoundBoostDb(context: Context, db: Int) {
        prefs(context).edit().putInt(KEY_SOUND_BOOST, db).apply()
    }
}
