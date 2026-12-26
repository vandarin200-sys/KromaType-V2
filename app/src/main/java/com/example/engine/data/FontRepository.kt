package com.example.engine.data

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import com.example.engine.shader.TextRenderer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class CustomFontRecord(
    val id: String,
    val name: String,
    val filePath: String,
    val source: String = "Perangkat"
)

data class GoogleFontResult(
    val family: String,
    val category: String = "Google Fonts",
    val variants: List<String> = emptyList()
)

/**
 * Persists user-installed .ttf / .otf fonts inside app-internal storage via SAF
 * (zero broad storage permissions) and supports live Google Fonts catalog search
 * plus direct static TTF download & auto-registration with TextRenderer.
 */
object FontRepository {

    private const val DIR_NAME = "kroma_fonts"
    private const val INDEX_FILE = "fonts.json"
    private const val GOOGLE_METADATA_URL = "https://fonts.google.com/metadata/fonts"
    private const val GOOGLE_CSS2_URL = "https://fonts.googleapis.com/css2"
    // Older UA instructs Google Fonts CSS2 to serve direct static .ttf files compatible with Typeface.createFromFile
    private const val TTF_USER_AGENT = "Mozilla/5.0 (Linux; U; Android 2.2) AppleWebKit/533.1"

    @Volatile
    private var cachedCatalog: List<GoogleFontResult>? = null

    private fun fontDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    private fun indexFile(context: Context): File =
        File(fontDir(context), INDEX_FILE)

    fun loadAndRegister(context: Context): List<CustomFontRecord> {
        val file = indexFile(context)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val path = o.optString("path", "")
                    val fontFile = File(path)
                    if (path.isNotBlank() && fontFile.exists()) {
                        val rec = CustomFontRecord(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            filePath = path,
                            source = o.optString("source", "Perangkat")
                        )
                        runCatching { Typeface.createFromFile(fontFile) }.getOrNull()?.let { tf ->
                            TextRenderer.registerCustomTypeface(rec.id, tf)
                            add(rec)
                        }
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeIndex(context: Context, list: List<CustomFontRecord>) {
        val arr = JSONArray()
        list.forEach { rec ->
            arr.put(
                JSONObject().apply {
                    put("id", rec.id)
                    put("name", rec.name)
                    put("path", rec.filePath)
                    put("source", rec.source)
                }
            )
        }
        indexFile(context).writeText(arr.toString())
    }

    fun importFontFromUri(context: Context, uri: Uri): Result<CustomFontRecord> = runCatching {
        val displayName = queryDisplayName(context, uri) ?: "Font_${System.currentTimeMillis()}.ttf"
        val ext = displayName.substringAfterLast('.', "").lowercase()
        require(ext == "ttf" || ext == "otf" || ext == "ttc") {
            "Pilih file fon .ttf atau .otf"
        }
        val cleanLabel = displayName.substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .ifBlank { "Fon Kustom" }
        val id = "font_${UUID.randomUUID().toString().take(8)}"
        val safeFile = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dest = File(fontDir(context), "${id}_$safeFile")

        val copied = context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { out -> input.copyTo(out) }
            true
        } ?: false
        check(copied && dest.length() > 128L) {
            dest.delete()
            "File fon tidak bisa dibaca"
        }

        val typeface = runCatching { Typeface.createFromFile(dest) }.getOrNull()
        if (typeface == null) {
            dest.delete()
            error("File bukan fon yang valid")
        }

        TextRenderer.registerCustomTypeface(id, typeface)
        val record = CustomFontRecord(id = id, name = cleanLabel, filePath = dest.absolutePath, source = "Perangkat")
        val updated = listOf(record) + loadAndRegister(context).filterNot { it.id == id }
        writeIndex(context, updated)
        record
    }

    /**
     * Searches the real public Google Fonts catalog (with in-memory caching).
     * Falls back cleanly to a direct exact-family lookup candidate if the catalog request fails.
     */
    fun searchGoogleFonts(query: String, limit: Int = 28): Result<List<GoogleFontResult>> = runCatching {
        val q = query.trim()
        if (q.isEmpty()) return@runCatching emptyList()

        val catalog = cachedCatalog ?: runCatching {
            val raw = httpGetString(GOOGLE_METADATA_URL, timeoutMs = 8000)
            parseGoogleFontsMetadata(raw).also { if (it.isNotEmpty()) cachedCatalog = it }
        }.getOrNull()

        if (!catalog.isNullOrEmpty()) {
            val ql = q.lowercase()
            val starts = catalog.filter { it.family.lowercase().startsWith(ql) }
            val contains = catalog.filter {
                !it.family.lowercase().startsWith(ql) && it.family.lowercase().contains(ql)
            }
            val combined = (starts + contains).take(limit)
            if (combined.isNotEmpty()) return@runCatching combined
        }

        // Allow attempting direct download by exact family name via CSS2 even if catalog was unreachable
        listOf(GoogleFontResult(family = q, category = "Cari langsung", variants = listOf("regular")))
    }

    /**
     * Downloads a Google Font family's static TTF via CSS2, saves it under filesDir/kroma_fonts/,
     * registers its Typeface with TextRenderer, and adds it to fonts.json.
     */
    fun downloadAndInstallGoogleFont(context: Context, family: String): Result<CustomFontRecord> = runCatching {
        val cleanName = family.trim()
        require(cleanName.isNotEmpty()) { "Nama fon kosong" }

        // Reuse existing record if already installed
        val existing = loadAndRegister(context).firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
        if (existing != null) return@runCatching existing

        val encoded = URLEncoder.encode(cleanName, "UTF-8")
        val cssUrl = "$GOOGLE_CSS2_URL?family=$encoded&display=swap"
        val css = runCatching {
            httpGetString(cssUrl, userAgent = TTF_USER_AGENT, timeoutMs = 10000)
        }.getOrElse {
            // Retry with explicit regular weight
            httpGetString("$GOOGLE_CSS2_URL?family=$encoded:wght@400&display=swap", userAgent = TTF_USER_AGENT, timeoutMs = 10000)
        }

        val ttfUrl = extractFontUrlFromCss(css)
            ?: error("File fon \"$cleanName\" tidak ditemukan di Google Fonts")

        val bytes = httpGetBytes(ttfUrl, timeoutMs = 14000)
        check(bytes.size > 512) { "File fon yang diunduh tidak valid" }

        val ext = if (ttfUrl.contains(".otf", ignoreCase = true)) "otf" else "ttf"
        val id = "gfont_${UUID.randomUUID().toString().take(8)}"
        val safeFile = cleanName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dest = File(fontDir(context), "${id}_$safeFile.$ext")
        dest.writeBytes(bytes)

        val typeface = runCatching { Typeface.createFromFile(dest) }.getOrNull()
        if (typeface == null) {
            dest.delete()
            error("Format fon tidak didukung perangkat ini")
        }

        TextRenderer.registerCustomTypeface(id, typeface)
        val record = CustomFontRecord(id = id, name = cleanName, filePath = dest.absolutePath, source = "Google Fonts")
        val updated = listOf(record) + loadAndRegister(context).filterNot { it.id == id }
        writeIndex(context, updated)
        record
    }

    /** Pure-Kotlin parser for Google Fonts metadata JSON (strips optional XSSI prefix). */
    fun parseGoogleFontsMetadata(raw: String): List<GoogleFontResult> {
        val cleaned = raw.trimStart().removePrefix(")]}'").trimStart()
        val root = JSONObject(cleaned)
        val arr = root.optJSONArray("familyMetadataList") ?: return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val family = obj.optString("family", "").trim()
                if (family.isEmpty()) continue
                val category = obj.optString("category", "sans-serif").replaceFirstChar { it.uppercase() }
                val fontsObj = obj.optJSONObject("fonts")
                val variants = if (fontsObj != null) {
                    buildList {
                        val keys = fontsObj.keys()
                        while (keys.hasNext()) add(keys.next())
                    }
                } else emptyList()
                add(GoogleFontResult(family = family, category = category, variants = variants))
            }
        }
    }

    /** Extracts the first downloadable TTF/OTF URL from a Google Fonts CSS2 response. */
    fun extractFontUrlFromCss(css: String): String? {
        val ttfMatch = Regex("""url\((https://[^)\s"']+\.(?:ttf|otf)(?:\?[^)\s"']*)?)\)""", RegexOption.IGNORE_CASE)
            .find(css)
        if (ttfMatch != null) return ttfMatch.groupValues[1]
        val anyGstatic = Regex("""url\((https://fonts\.gstatic\.com/[^)\s"']+)\)""", RegexOption.IGNORE_CASE)
            .find(css)
        return anyGstatic?.groupValues?.get(1)
    }

    fun deleteFont(context: Context, id: String): List<CustomFontRecord> {
        val current = loadAndRegister(context)
        current.firstOrNull { it.id == id }?.let { rec -> File(rec.filePath).delete() }
        TextRenderer.unregisterCustomTypeface(id)
        val updated = current.filterNot { it.id == id }
        writeIndex(context, updated)
        return updated
    }

    private fun httpGetString(urlStr: String, userAgent: String = "KromaType V2/1.0", timeoutMs: Int = 9000): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", userAgent)
            instanceFollowRedirects = true
        }
        return try {
            val code = conn.responseCode
            check(code in 200..299) { "HTTP $code saat mencari fon" }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun httpGetBytes(urlStr: String, timeoutMs: Int = 12000): ByteArray {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", TTF_USER_AGENT)
            instanceFollowRedirects = true
        }
        return try {
            val code = conn.responseCode
            check(code in 200..299) { "HTTP $code saat mengunduh fon" }
            conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
