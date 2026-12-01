package com.obsidian.tvbrowser.data

import android.content.Context
import com.obsidian.tvbrowser.browser.UrlUtils
import com.obsidian.tvbrowser.model.Favorite
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class FavoritesRepository(context: Context) {

    private val file = File(context.filesDir, "favorites.json")
    private val lock = Any()

    private val _favorites = MutableStateFlow(loadInitial())
    val favorites: StateFlow<List<Favorite>> = _favorites.asStateFlow()

    private fun loadInitial(): List<Favorite> {
        synchronized(lock) {
            if (!file.exists()) {
                val seeded = defaultFavorites()
                saveLocked(seeded)
                return seeded
            }
            return runCatching {
                val array = JSONArray(file.readText())
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val url = UrlUtils.normalizeForFavorite(obj.optString("url"))
                        if (url.isEmpty()) continue
                        val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                        val title = obj.optString("title").ifBlank { UrlUtils.displayHost(url) }
                        add(Favorite(id = id, title = title, url = url))
                    }
                }
            }.getOrElse { emptyList() }
        }
    }

    private fun saveLocked(list: List<Favorite>) {
        val array = JSONArray()
        for (fav in list) {
            array.put(
                JSONObject().apply {
                    put("id", fav.id)
                    put("title", fav.title)
                    put("url", fav.url)
                }
            )
        }
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(array.toString(2))
        if (!temp.renameTo(file)) {
            file.writeText(array.toString(2))
            temp.delete()
        }
    }

    fun isFavorite(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val normalized = UrlUtils.normalizeForFavorite(url)
        if (normalized.isEmpty()) return false
        return _favorites.value.any { UrlUtils.normalizeForFavorite(it.url).equals(normalized, ignoreCase = true) }
    }

    /**
     * Toggles favorite state for [url]. Returns true if now pinned, false if removed.
     */
    fun toggleFavorite(title: String?, url: String): Boolean {
        val normalized = UrlUtils.normalizeForFavorite(url)
        if (normalized.isEmpty() || normalized.startsWith("about:", ignoreCase = true)) return false
        synchronized(lock) {
            val current = _favorites.value.toMutableList()
            val existingIdx = current.indexOfFirst {
                UrlUtils.normalizeForFavorite(it.url).equals(normalized, ignoreCase = true)
            }
            val nowPinned: Boolean
            if (existingIdx >= 0) {
                current.removeAt(existingIdx)
                nowPinned = false
            } else {
                val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() && it != normalized }
                    ?: UrlUtils.displayHost(normalized)
                current.add(
                    Favorite(
                        id = UUID.randomUUID().toString(),
                        title = cleanTitle.take(40),
                        url = normalized
                    )
                )
                nowPinned = true
            }
            saveLocked(current)
            _favorites.value = current
            return nowPinned
        }
    }

    fun addOrUpdate(title: String, url: String) {
        val normalized = UrlUtils.normalizeForFavorite(url)
        if (normalized.isEmpty()) return
        val cleanTitle = title.trim().ifEmpty { UrlUtils.displayHost(normalized) }.take(40)
        synchronized(lock) {
            val current = _favorites.value.toMutableList()
            val idx = current.indexOfFirst {
                UrlUtils.normalizeForFavorite(it.url).equals(normalized, ignoreCase = true)
            }
            if (idx >= 0) {
                current[idx] = current[idx].copy(title = cleanTitle, url = normalized)
            } else {
                current.add(Favorite(UUID.randomUUID().toString(), cleanTitle, normalized))
            }
            saveLocked(current)
            _favorites.value = current
        }
    }

    fun add(title: String, url: String) {
        addOrUpdate(title, url)
    }

    fun update(id: String, newTitle: String, newUrl: String) {
        val normalizedUrl = UrlUtils.normalizeForFavorite(newUrl)
        if (normalizedUrl.isEmpty()) return
        val cleanTitle = newTitle.trim().ifEmpty { UrlUtils.displayHost(normalizedUrl) }.take(40)
        synchronized(lock) {
            val current = _favorites.value.map {
                if (it.id == id) it.copy(title = cleanTitle, url = normalizedUrl) else it
            }
            saveLocked(current)
            _favorites.value = current
        }
    }

    fun rename(id: String, newTitle: String) {
        val clean = newTitle.trim().take(40)
        if (clean.isEmpty()) return
        synchronized(lock) {
            val current = _favorites.value.map {
                if (it.id == id) it.copy(title = clean) else it
            }
            saveLocked(current)
            _favorites.value = current
        }
    }

    fun move(id: String, delta: Int) {
        synchronized(lock) {
            val current = _favorites.value.toMutableList()
            val idx = current.indexOfFirst { it.id == id }
            if (idx < 0) return
            val target = (idx + delta).coerceIn(0, current.lastIndex)
            if (target == idx) return
            val item = current.removeAt(idx)
            current.add(target, item)
            saveLocked(current)
            _favorites.value = current
        }
    }

    fun delete(id: String) {
        synchronized(lock) {
            val current = _favorites.value.filterNot { it.id == id }
            saveLocked(current)
            _favorites.value = current
        }
    }

    fun replaceAll(newList: List<Favorite>) {
        synchronized(lock) {
            val cleaned = newList.mapNotNull { fav ->
                val url = UrlUtils.normalizeForFavorite(fav.url)
                if (url.isEmpty()) null
                else Favorite(
                    id = fav.id.ifBlank { UUID.randomUUID().toString() },
                    title = fav.title.trim().ifEmpty { UrlUtils.displayHost(url) }.take(40),
                    url = url
                )
            }
            saveLocked(cleaned)
            _favorites.value = cleaned
        }
    }

    private fun defaultFavorites(): List<Favorite> = listOf(
        Favorite("fav-ddg", "DuckDuckGo", "https://duckduckgo.com"),
        Favorite("fav-wiki", "Wikipedia", "https://en.wikipedia.org"),
        Favorite("fav-yt", "YouTube", "https://www.youtube.com"),
        Favorite("fav-gh", "GitHub", "https://github.com")
    )
}
