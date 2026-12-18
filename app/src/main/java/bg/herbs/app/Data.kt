package bg.herbs.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

enum class Kind { HERB, POISON }

data class Plant(
    val id: String,
    val kind: Kind,
    val name: String,
    val latin: String,
    val aliases: List<String>,
    val family: String,
    val emoji: String,
    val form: String,
    val colors: List<String>,
    val months: List<Int>,
    val identify: String,
    val habitat: String,
    val regions: List<String>,
    val lookalikes: List<String>,
    val status: String,
    // herbs
    val parts: String = "",
    val harvest: String = "",
    val uses: String = "",
    val cautions: String = "",
    val similarNote: String = "",
    // poisons
    val danger: Int = 0,
    val toxicParts: String = "",
    val symptoms: String = "",
    val confusedWith: String = "",
) {
    val genus: String get() = latin.trim().split(" ").first().lowercase()
    val isGenusOnly: Boolean get() = !latin.trim().contains(" ")
    val searchText: String by lazy {
        (listOf(name, latin, family) + aliases).joinToString(" ").lowercase()
    }
}

data class Region(
    val id: String, val name: String, val emoji: String,
    val altitude: String, val description: String, val tips: String,
)

data class PhotoCredit(
    val id: String, val file: String, val author: String,
    val license: String, val licenseUrl: String, val source: String,
) {
    val asset get() = "file:///android_asset/photos/$file"
}

data class GuideSection(val title: String, val emoji: String, val points: List<String>)

object Repo {
    lateinit var herbs: List<Plant>; private set
    lateinit var poisons: List<Plant>; private set
    lateinit var regions: List<Region>; private set
    lateinit var safety: List<GuideSection>; private set
    lateinit var firstAid: List<GuideSection>; private set
    lateinit var harvest: List<GuideSection>; private set
    var credits: Map<String, PhotoCredit> = emptyMap(); private set
    private var loaded = false

    val all: List<Plant> get() = herbs + poisons

    fun plant(id: String): Plant? = all.firstOrNull { it.id == id }
    fun region(id: String): Region? = regions.firstOrNull { it.id == id }

    @Synchronized
    fun load(ctx: Context) {
        if (loaded) return
        fun read(name: String) = ctx.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }
        herbs = parsePlants(JSONArray(read("herbs.json")), Kind.HERB)
        poisons = parsePlants(JSONArray(read("poisons.json")), Kind.POISON)
        val r = JSONArray(read("regions.json"))
        regions = (0 until r.length()).map { i ->
            val o = r.getJSONObject(i)
            Region(o.getString("id"), o.getString("name"), o.getString("emoji"),
                o.getString("altitude"), o.getString("description"), o.getString("tips"))
        }
        val g = JSONObject(read("guide.json"))
        safety = parseSections(g.getJSONArray("safety"))
        firstAid = parseSections(g.getJSONArray("firstAid"))
        harvest = parseSections(g.getJSONArray("harvest"))
        credits = try {
            val c = JSONArray(read("photos/credits.json"))
            val files = ctx.assets.list("photos")?.toSet() ?: emptySet()
            (0 until c.length()).map { c.getJSONObject(it) }
                .filter { it.optString("file") in files }
                .associate { o ->
                    o.getString("id") to PhotoCredit(o.getString("id"), o.getString("file"), o.optString("author"),
                        o.optString("license"), o.optString("licenseUrl"), o.optString("source"))
                }
        } catch (_: Exception) { emptyMap() }
        loaded = true
    }

    private fun parseSections(a: JSONArray) = (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        GuideSection(o.getString("title"), o.getString("emoji"), o.getJSONArray("points").strings())
    }

    private fun parsePlants(a: JSONArray, kind: Kind) = (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        Plant(
            id = o.getString("id"), kind = kind,
            name = o.getString("name"), latin = o.getString("latin"),
            aliases = o.optJSONArray("aliases")?.strings() ?: emptyList(),
            family = o.optString("family"), emoji = o.optString("emoji", "🌿"),
            form = o.optString("form"),
            colors = o.optJSONArray("colors")?.strings() ?: emptyList(),
            months = o.optJSONArray("months")?.let { m -> (0 until m.length()).map { m.getInt(it) } } ?: emptyList(),
            identify = o.optString("identify"), habitat = o.optString("habitat"),
            regions = o.optJSONArray("regions")?.strings() ?: emptyList(),
            lookalikes = o.optJSONArray("lookalikes")?.strings() ?: emptyList(),
            status = o.optString("status"),
            parts = o.optString("parts"), harvest = o.optString("harvest"),
            uses = o.optString("uses"), cautions = o.optString("cautions"),
            similarNote = o.optString("similarNote"),
            danger = o.optInt("danger", 0), toxicParts = o.optString("toxicParts"),
            symptoms = o.optString("symptoms"), confusedWith = o.optString("confusedWith"),
        )
    }

    private fun JSONArray.strings() = (0 until length()).map { getString(it) }
}

val MONTHS = listOf("Яну", "Фев", "Мар", "Апр", "Май", "Юни", "Юли", "Авг", "Сеп", "Окт", "Ное", "Дек")
val MONTHS_FULL = listOf("Януари", "Февруари", "Март", "Април", "Май", "Юни", "Юли", "Август", "Септември", "Октомври", "Ноември", "Декември")

fun dangerLabel(d: Int) = when (d) {
    3 -> "СМЪРТНО ОТРОВНО"
    2 -> "ОТРОВНО"
    1 -> "ДРАЗНЕЩО / ЛЕКО ОТРОВНО"
    else -> ""
}
