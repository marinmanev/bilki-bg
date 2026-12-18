package bg.herbs.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

const val USER_AGENT = "BilkiBG/1.0 (educational Android app about Bulgarian herbs)"

data class WikiImage(
    val thumb: String,      // смалено изображение за показване
    val full: String,       // по-голямо изображение
    val page: String,       // страница на файла в Wikimedia Commons (автор и лиценз)
    val author: String,
    val license: String,
)

/** Снимки и ботанически илюстрации от Wikimedia Commons / Уикипедия (свободни лицензи). */
object WikiImages {
    private val leadCache = ConcurrentHashMap<String, String>()   // latin -> url ("" = няма)
    private val photoCache = ConcurrentHashMap<String, List<WikiImage>>()
    private val illCache = ConcurrentHashMap<String, List<WikiImage>>()

    private val ILLUSTRATION_WORDS = listOf(
        "köhler", "kohler", "koehler", "thomé", "thome", "sturm", "lindman", "illustration", "drawing",
        "plate", "tafel", "flora von deutschland", "medizinal-pflanzen", "botanical", "curtis", "jacquin",
        "fuchs", "bhl", "eystettensis", "materia medica", "botanic garden", "svensk botanik", "bilder ur nordens flora", "masclef", "atlas des plantes",
    )

    private fun get(url: String): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 20000
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (c.responseCode !in 200..299) return ""
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Основна снимка от статията в Уикипедия (първо българската, после английската). */
    fun lead(latin: String): String? {
        leadCache[latin]?.let { return it.ifBlank { null } }
        val title = latin.trim().replace(' ', '_')
        var url = ""
        var answered = false
        for (lang in listOf("en", "bg")) {
            try {
                val body = get("https://$lang.wikipedia.org/api/rest_v1/page/summary/${enc(title)}")
                if (body.isNotBlank()) {
                    answered = true
                    val o = JSONObject(body)
                    url = o.optJSONObject("thumbnail")?.optString("source") ?: ""
                    if (url.isNotBlank()) break
                }
            } catch (_: Exception) { }
        }
        if (answered || url.isNotBlank()) leadCache[latin] = url
        return url.ifBlank { null }
    }

    fun photos(latin: String): List<WikiImage> = photoCache[latin] ?: run {
        search("\"$latin\" filetype:bitmap", 14)
            .filterNot { img -> ILLUSTRATION_WORDS.any { img.page.lowercase().contains(it) } }
            .filterNot { it.page.lowercase().let { p -> p.contains("map") || p.contains("distribution") || p.contains("herbarium") } }
            .take(8)
    }.also { if (it.isNotEmpty()) photoCache[latin] = it }

    fun illustrations(latin: String): List<WikiImage> = illCache[latin] ?: run {
        val q = "\"$latin\" (Köhler OR Thomé OR Sturm OR Lindman OR illustration OR drawing) filetype:bitmap"
        search(q, 10).take(5)
    }.also { if (it.isNotEmpty()) illCache[latin] = it }

    private fun search(query: String, limit: Int): List<WikiImage> = try {
        val url = "https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2" +
            "&generator=search&gsrnamespace=6&gsrlimit=$limit&gsrsearch=${enc(query)}" +
            "&prop=imageinfo&iiprop=url%7Cextmetadata&iiurlwidth=1280&iiextmetadatafilter=Artist%7CLicenseShortName"
        val pages = JSONObject(get(url)).optJSONObject("query")?.optJSONArray("pages")
        if (pages == null) emptyList() else (0 until pages.length()).mapNotNull { i ->
            val p = pages.getJSONObject(i)
            val info = p.optJSONArray("imageinfo")?.optJSONObject(0) ?: return@mapNotNull null
            val meta = info.optJSONObject("extmetadata")
            WikiImage(
                thumb = info.optString("thumburl").ifBlank { info.optString("url") },
                full = info.optString("thumburl").ifBlank { info.optString("url") },
                page = info.optString("descriptionurl").ifBlank { "https://commons.wikimedia.org/wiki/" + p.optString("title") },
                author = stripHtml(meta?.optJSONObject("Artist")?.optString("value") ?: ""),
                license = meta?.optJSONObject("LicenseShortName")?.optString("value") ?: "",
            ) to p.optInt("index", i)
        }.sortedBy { it.second }.map { it.first }
            .filter { it.thumb.isNotBlank() }
    } catch (_: Exception) { emptyList() }

    private fun stripHtml(s: String) = s.replace(Regex("<[^>]*>"), "").replace("&amp;", "&").trim().take(80)
}
