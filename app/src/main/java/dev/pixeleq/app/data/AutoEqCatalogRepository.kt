package dev.pixeleq.app.data

import android.content.Context
import dev.pixeleq.app.domain.dsp.AutoEqParserAndResampler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID

@Serializable
data class AutoEqEntry(
    val id: String,
    val name: String,
    val source: String,
    val rawSpec: String
)

class AutoEqCatalogRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheFile = File(context.filesDir, "autoeq_cache.json")
    private val _entries = MutableStateFlow<List<AutoEqEntry>>(emptyList())
    val entries: StateFlow<List<AutoEqEntry>> = _entries.asStateFlow()
    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    suspend fun loadStarterCatalog() = withContext(Dispatchers.IO) {
        val starter = runCatching {
            context.assets.open("autoeq_starter_index.json").bufferedReader().use {
                json.decodeFromString<List<AutoEqEntry>>(it.readText())
            }
        }.getOrDefault(emptyList())
        val cached = if (cacheFile.exists()) {
            runCatching { json.decodeFromString<List<AutoEqEntry>>(cacheFile.readText()) }.getOrDefault(emptyList())
        } else emptyList()
        _entries.value = (cached + starter).distinctBy { it.id }.sortedBy { it.name.lowercase() }
    }

    suspend fun syncOnlineCatalog(): Result<Int> = withContext(Dispatchers.IO) {
        _isSyncing.value = true
        try {
            val conn = (URL(AUTOEQ_GITHUB_INDEX_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000; readTimeout = 15_000; requestMethod = "GET"
            }
            if (conn.responseCode !in 200..299) {
                val code = conn.responseCode
                conn.disconnect()
                error("HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val parsed = parseIndexMarkdown(body)
            if (parsed.isEmpty()) error("Empty online catalog")
            val merged = (_entries.value + parsed).distinctBy { it.id }.sortedBy { it.name.lowercase() }
            _entries.value = merged
            cacheFile.writeText(json.encodeToString(merged))
            Result.success(parsed.size)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            _isSyncing.value = false
        }
    }

    suspend fun resolveRawSpec(entry: AutoEqEntry): Result<String> = withContext(Dispatchers.IO) {
        if (entry.rawSpec.isNotBlank()) return@withContext Result.success(entry.rawSpec)
        val url = entry.source.takeIf { it.startsWith("https://") }
            ?: return@withContext Result.failure(IllegalArgumentException("Missing URL"))
        runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000; readTimeout = 15_000
            }
            if (conn.responseCode !in 200..299) {
                val code = conn.responseCode
                conn.disconnect()
                error("HTTP $code")
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val updated = _entries.value.map { if (it.id == entry.id) it.copy(rawSpec = text) else it }
            _entries.value = updated
            cacheFile.writeText(json.encodeToString(updated))
            text
        }
    }

    suspend fun importFromText(displayName: String, rawText: String): Result<AutoEqEntry> = withContext(Dispatchers.IO) {
        val resampled = AutoEqParserAndResampler.parseAndResample(rawText, maxBands = 31)
        val looksValid = rawText.contains("GraphicEQ:", true) || rawText.contains("Filter ", true)
        if (resampled.all { it.gainDb == 0f } && !looksValid) {
            return@withContext Result.failure(IllegalArgumentException("Не распознан формат AutoEq (GraphicEQ / ParametricEQ)"))
        }
        val entry = AutoEqEntry(
            id = "custom_${UUID.randomUUID()}",
            name = displayName.ifBlank { "Imported AutoEq" },
            source = "Imported .txt",
            rawSpec = rawText
        )
        val updated = (listOf(entry) + _entries.value).distinctBy { it.id }
        _entries.value = updated
        runCatching { cacheFile.writeText(json.encodeToString(updated)) }
        Result.success(entry)
    }

    companion object {
        private const val AUTOEQ_GITHUB_INDEX_URL =
            "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/INDEX.md"

        fun parseIndexMarkdown(md: String): List<AutoEqEntry> {
            val linkRegex = Regex("""-\s*\[([^\]]+)]\(([^)]+)\)""")
            return linkRegex.findAll(md).mapNotNull { m ->
                val name = m.groupValues[1].trim()
                val relPath = m.groupValues[2].trim().removePrefix("./")
                if (name.isEmpty() || relPath.isEmpty()) return@mapNotNull null
                val segments = relPath.split('/').filter { it.isNotEmpty() }.map { seg ->
                    val decoded = runCatching { URLDecoder.decode(seg.replace("+", "%2B"), "UTF-8") }.getOrDefault(seg)
                    URLEncoder.encode(decoded, "UTF-8").replace("+", "%20")
                }
                if (segments.isEmpty()) return@mapNotNull null
                val encodedPath = segments.joinToString("/")
                val folderBasenameEncoded = segments.last()
                val rawUrl = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/$encodedPath/${folderBasenameEncoded}%20GraphicEQ.txt"
                AutoEqEntry(id = "autoeq_${relPath.hashCode()}", name = name, source = rawUrl, rawSpec = "")
            }.toList()
        }
    }
}
