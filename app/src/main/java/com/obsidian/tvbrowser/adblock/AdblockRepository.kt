package com.obsidian.tvbrowser.adblock

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.zip.GZIPInputStream

class AdblockRepository(context: Context) {

    private val listsFile = File(context.filesDir, "adblock_lists.json")
    private val migratedMarker = File(context.filesDir, ".adblock_v3_migrated")
    private val customRulesFile = File(context.filesDir, "custom_rules.txt")
    private val cacheDir = File(context.filesDir, "adblock_cache").apply { mkdirs() }
    private val presetCacheDir = File(context.filesDir, "adblock_preset_cache").apply { mkdirs() }
    private val lock = Any()

    private val _lists = MutableStateFlow(loadLists())
    val lists: StateFlow<List<FilterListEntry>> = _lists.asStateFlow()

    private val _customRules = MutableStateFlow(loadCustomRules())
    val customRules: StateFlow<String> = _customRules.asStateFlow()

    private fun loadLists(): List<FilterListEntry> {
        synchronized(lock) {
            if (!listsFile.exists()) {
                migratedMarker.writeText("1")
                saveListsLocked(emptyList())
                return emptyList()
            }
            val parsed = runCatching {
                val arr = JSONArray(listsFile.readText())
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val url = o.optString("url").trim()
                        if (url.isEmpty()) continue
                        add(
                            FilterListEntry(
                                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                                name = o.optString("name").ifBlank { deriveListName(url) },
                                url = url,
                                enabled = o.optBoolean("enabled", true),
                                ruleCount = o.optInt("ruleCount", 0),
                                lastUpdatedMs = o.optLong("lastUpdatedMs", 0L),
                                lastError = o.optString("lastError").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
            }.getOrElse { emptyList() }

            if (!migratedMarker.exists()) {
                val builtInLower = DefaultRules.BUILT_IN_PRESET_URLS.map { it.lowercase(Locale.US) }.toSet()
                val customOnly = parsed.filterNot { it.url.trim().lowercase(Locale.US) in builtInLower }
                migratedMarker.writeText("1")
                saveListsLocked(customOnly)
                return customOnly
            }
            return parsed
        }
    }

    private fun saveListsLocked(items: List<FilterListEntry>) {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("url", item.url)
                    put("enabled", item.enabled)
                    put("ruleCount", item.ruleCount)
                    put("lastUpdatedMs", item.lastUpdatedMs)
                    put("lastError", item.lastError ?: "")
                }
            )
        }
        listsFile.writeText(arr.toString(2))
    }

    private fun loadCustomRules(): String {
        synchronized(lock) {
            return if (customRulesFile.exists()) customRulesFile.readText() else ""
        }
    }

    fun saveCustomRules(rulesText: String) {
        synchronized(lock) {
            customRulesFile.writeText(rulesText)
            _customRules.value = rulesText
        }
    }

    fun appendPastedInput(rawInput: String): Pair<Int, Int> {
        val (urls, rawRules) = AdblockRuleBuilder.splitPastedInput(rawInput)
        var addedLists = 0
        synchronized(lock) {
            if (urls.isNotEmpty()) {
                val current = _lists.value.toMutableList()
                for (url in urls) {
                    if (current.none { it.url.equals(url, ignoreCase = true) }) {
                        current.add(
                            FilterListEntry(
                                id = UUID.randomUUID().toString(),
                                name = deriveListName(url),
                                url = url,
                                enabled = true
                            )
                        )
                        addedLists++
                    }
                }
                saveListsLocked(current)
                _lists.value = current
            }
            if (rawRules.isNotEmpty()) {
                val existing = _customRules.value.trim()
                val appended = if (existing.isEmpty()) {
                    rawRules.joinToString("\n")
                } else {
                    existing + "\n" + rawRules.joinToString("\n")
                }
                customRulesFile.writeText(appended)
                _customRules.value = appended
            }
        }
        return addedLists to rawRules.size
    }

    fun toggleList(id: String) {
        synchronized(lock) {
            val updated = _lists.value.map {
                if (it.id == id) it.copy(enabled = !it.enabled) else it
            }
            saveListsLocked(updated)
            _lists.value = updated
        }
    }

    fun removeList(id: String) {
        synchronized(lock) {
            val updated = _lists.value.filterNot { it.id == id }
            saveListsLocked(updated)
            _lists.value = updated
            cacheFileFor(id).delete()
        }
    }

    fun replaceListsAndCustomRules(newLists: List<FilterListEntry>, customRulesText: String) {
        synchronized(lock) {
            val existingByUrl = _lists.value.associateBy { it.url.lowercase(Locale.US) }
            val merged = newLists.mapNotNull { entry ->
                val url = entry.url.trim()
                if (!url.startsWith("http://", ignoreCase = true) &&
                    !url.startsWith("https://", ignoreCase = true)
                ) {
                    null
                } else {
                    val prev = existingByUrl[url.lowercase(Locale.US)]
                    FilterListEntry(
                        id = entry.id.ifBlank { prev?.id ?: UUID.randomUUID().toString() },
                        name = entry.name.trim().ifBlank { deriveListName(url) },
                        url = url,
                        enabled = entry.enabled,
                        ruleCount = prev?.ruleCount ?: entry.ruleCount,
                        lastUpdatedMs = prev?.lastUpdatedMs ?: entry.lastUpdatedMs,
                        lastError = prev?.lastError
                    )
                }
            }
            saveListsLocked(merged)
            _lists.value = merged
            customRulesFile.writeText(customRulesText)
            _customRules.value = customRulesText
        }
    }

    fun forEachCachedLine(id: String, consumer: (String) -> Unit) {
        val file = cacheFileFor(id)
        if (!file.exists()) return
        file.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach(consumer)
        }
    }

    fun forEachPresetCachedLine(id: String, consumer: (String) -> Unit) {
        val file = presetCacheFileFor(id)
        if (!file.exists()) return
        file.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach(consumer)
        }
    }

    fun updateAllLists(
        braveEnabled: Boolean = true,
        ublockEnabled: Boolean = true,
        onProgress: ((String) -> Unit)? = null
    ): UpdateSummary {
        var successCount = 0
        var failCount = 0

        val presetsToSync = buildList {
            if (braveEnabled) addAll(DefaultRules.bravePresetLists())
            if (ublockEnabled) addAll(DefaultRules.ublockPresetLists())
        }
        for (preset in presetsToSync) {
            onProgress?.invoke("Updating ${preset.name}...")
            val result = downloadListToFile(preset.url, presetCacheFileFor(preset.id))
            if (result.isSuccess) {
                successCount++
            } else {
                failCount++
            }
        }

        val currentLists = _lists.value
        val updated = currentLists.map { entry ->
            if (!entry.enabled) return@map entry
            onProgress?.invoke("Updating ${entry.name}...")
            val result = downloadListToFile(entry.url, cacheFileFor(entry.id))
            if (result.isSuccess) {
                val lineCount = result.getOrThrow()
                successCount++
                entry.copy(
                    ruleCount = lineCount,
                    lastUpdatedMs = System.currentTimeMillis(),
                    lastError = null
                )
            } else {
                failCount++
                entry.copy(lastError = result.exceptionOrNull()?.message ?: "Download failed")
            }
        }
        synchronized(lock) {
            saveListsLocked(updated)
            _lists.value = updated
        }
        return UpdateSummary(successCount = successCount, failCount = failCount)
    }

    private fun downloadListToFile(urlString: String, destFile: File): Result<Int> = runCatching {
        var currentUrl = urlString
        var redirects = 0
        var conn: HttpURLConnection
        while (true) {
            conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "RomelsBrowser/3.0")
                setRequestProperty("Accept-Encoding", "gzip")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location") ?: error("Redirect missing Location")
                conn.disconnect()
                redirects++
                if (redirects > 5) error("Too many redirects")
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                break
            }
        }
        val tempFile = File(destFile.parentFile, "${destFile.name}.tmp")
        try {
            if (conn.responseCode !in 200..299) {
                error("HTTP ${conn.responseCode}")
            }
            val rawStream = if ("gzip".equals(conn.contentEncoding, ignoreCase = true)) {
                GZIPInputStream(conn.inputStream)
            } else {
                conn.inputStream
            }
            var nonCommentLines = 0
            var totalChars = 0L
            BufferedReader(InputStreamReader(rawStream, Charsets.UTF_8)).use { reader ->
                BufferedWriter(OutputStreamWriter(FileOutputStream(tempFile), Charsets.UTF_8)).use { writer ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        totalChars += line.length + 1
                        if (totalChars > MAX_LIST_CHARS) {
                            error("Filter list exceeds 60 MB safety limit")
                        }
                        val t = line.trim()
                        if (t.isNotEmpty() && !t.startsWith("!") && !t.startsWith("#") && !t.startsWith("[")) {
                            nonCommentLines++
                        }
                        writer.write(line)
                        writer.newLine()
                    }
                }
            }
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }
            nonCommentLines
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        } finally {
            conn.disconnect()
        }
    }

    private fun cacheFileFor(id: String): File {
        val safe = id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(cacheDir, "$safe.txt")
    }

    private fun presetCacheFileFor(id: String): File {
        val safe = id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(presetCacheDir, "$safe.txt")
    }

    data class UpdateSummary(val successCount: Int, val failCount: Int)

    companion object {
        private const val MAX_LIST_CHARS = 60_000_000L

        fun deriveListName(url: String): String = runCatching {
            val parsed = URL(url)
            val segment = parsed.path.trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }
            if (segment != null && segment.length <= 32) {
                "${parsed.host} ($segment)"
            } else {
                parsed.host.ifBlank { url.take(36) }
            }
        }.getOrElse { url.take(36) }
    }
}
