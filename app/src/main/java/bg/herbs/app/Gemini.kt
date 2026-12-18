package bg.herbs.app

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Резултат от ИИ анализа на снимката. */
data class AiResult(
    val nameBg: String,
    val latin: String,
    val confidence: Int,          // 0–100
    val toxicity: String,         // "няма", "ниска", "отровно", "смъртно отровно"
    val features: String,         // видими белези на снимката
    val lookalikes: String,       // опасни двойници
    val advice: String,           // съвет за безопасност и беритба
    val alternatives: List<Pair<String, String>>, // други възможни видове (bg, latin)
    val notPlant: Boolean,
    val model: String,
) {
    val local: Plant? by lazy { if (latin.isBlank()) null else PlantNet.matchLocal(latin, emptyList(), "", 1.0).match }
    val genusLocal: List<Plant> by lazy { if (latin.isBlank()) emptyList() else PlantNet.matchLocal(latin, emptyList(), "", 1.0).genusMatches }
}

/**
 * Разпознаване и анализ със свободния (безплатен) план на Google Gemini API.
 * Ключът се взима безплатно от https://aistudio.google.com/apikey
 */
object Gemini {
    const val DEFAULT_MODEL = "gemini-flash-latest"
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta"

    private val PROMPT = """
Ти си опитен ботаник и фармакогнозист, специалист по флората на България.
Разгледай снимката и определи растението. Обърни специално внимание дали може да е отровно
или да е опасен двойник на билка (напр. мразовец/момина сълза ↔ мечи лук, бучиниш ↔ магданоз/копър,
лудо биле ↔ боровинка, чемерика ↔ жълта тинтява, бъзак ↔ черен бъз, напръстник ↔ зарасличе).
Ако не си сигурен, кажи го честно и намали увереността. Ако на снимката няма растение, отбележи not_plant=true.
Отговори САМО с JSON на български език (латинските имена – на латиница) със следните полета:
{
 "not_plant": false,
 "name_bg": "българско име",
 "latin": "Род вид (без автор)",
 "confidence": 0-100,
 "toxicity": "няма" | "ниска" | "отровно" | "смъртно отровно",
 "features": "кои видими белези на снимката сочат този вид (2-4 изречения)",
 "lookalikes": "с какви растения (особено отровни) може да се обърка и как да се различат",
 "advice": "кратък съвет за безопасност; ако е билка – коя част, кога и как се бере в България",
 "alternatives": [{"name_bg": "...", "latin": "..."}]
}
""".trimIndent()

    fun identify(jpeg: ByteArray, apiKey: String, model: String): AiResult {
        val m = model.ifBlank { DEFAULT_MODEL }
        return try {
            call(jpeg, apiKey, m)
        } catch (e: ModelNotFound) {
            // Моделът е спрян/преименуван – избираме автоматично наличен Flash модел.
            val alt = pickModel(apiKey) ?: throw IdentifyException("Моделът „$m“ не е наличен. Въведете друг модел в настройките.")
            call(jpeg, apiKey, alt)
        }
    }

    private class ModelNotFound : Exception()

    private fun call(jpeg: ByteArray, apiKey: String, model: String): AiResult {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray()
                .put(JSONObject().put("inline_data", JSONObject()
                    .put("mime_type", "image/jpeg")
                    .put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP))))
                .put(JSONObject().put("text", PROMPT)))))
            .put("generationConfig", JSONObject()
                .put("temperature", 0.2)
                .put("responseMimeType", "application/json"))
        val (code, text) = http("$BASE/models/$model:generateContent", apiKey, body.toString())
        when (code) {
            in 200..299 -> {}
            404 -> throw ModelNotFound()
            400 -> if (text.contains("API_KEY_INVALID") || text.contains("API key not valid"))
                throw IdentifyException("Невалиден Gemini API ключ. Вземете безплатен ключ от aistudio.google.com/apikey.")
                else throw IdentifyException("Gemini отказа заявката: " + errMsg(text))
            401, 403 -> throw IdentifyException("Gemini ключът няма достъп: " + errMsg(text))
            429 -> throw IdentifyException("Достигнат е безплатният лимит на Gemini. Изчакайте минута или опитайте с Pl@ntNet.")
            else -> throw IdentifyException("Грешка от Gemini ($code): " + errMsg(text))
        }
        val parts = JSONObject(text).optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw IdentifyException("Gemini не върна отговор (възможно е снимката да е блокирана от филтрите).")
        val out = (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
        return parse(out, model)
    }

    fun parse(raw: String, model: String): AiResult {
        val s = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val start = s.indexOf('{'); val end = s.lastIndexOf('}')
        if (start < 0 || end <= start) throw IdentifyException("Неразбираем отговор от ИИ.")
        val o = JSONObject(s.substring(start, end + 1))
        val alts = o.optJSONArray("alternatives")?.let { a ->
            (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { it.optString("name_bg") to it.optString("latin") } }
        } ?: emptyList()
        return AiResult(
            nameBg = o.optString("name_bg"), latin = o.optString("latin").trim(),
            confidence = o.optInt("confidence", 0).coerceIn(0, 100),
            toxicity = o.optString("toxicity"), features = o.optString("features"),
            lookalikes = o.optString("lookalikes"), advice = o.optString("advice"),
            alternatives = alts, notPlant = o.optBoolean("not_plant", false), model = model,
        )
    }

    /** Намира наличен модел от семейството Flash, който приема снимки. */
    private fun pickModel(apiKey: String): String? {
        val (code, text) = http("$BASE/models?pageSize=200", apiKey, null)
        if (code !in 200..299) return null
        val models = JSONObject(text).optJSONArray("models") ?: return null
        val names = (0 until models.length()).map { models.getJSONObject(it) }
            .filter { m -> m.optJSONArray("supportedGenerationMethods")?.toString()?.contains("generateContent") == true }
            .map { it.optString("name").removePrefix("models/") }
            .filter { it.contains("flash") && listOf("tts", "image", "live", "audio", "embedding", "thinking").none { x -> it.contains(x) } }
        return names.firstOrNull { it.contains("latest") } ?: names.sortedDescending().firstOrNull { !it.contains("lite") } ?: names.firstOrNull()
    }

    private fun http(url: String, apiKey: String, body: String?): Pair<Int, String> {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000; readTimeout = 90000
            setRequestProperty("x-goog-api-key", apiKey)
            if (body != null) {
                requestMethod = "POST"; doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            return code to text
        } finally { c.disconnect() }
    }

    private fun errMsg(text: String) = try {
        JSONObject(text).optJSONObject("error")?.optString("message")?.take(200) ?: text.take(200)
    } catch (_: Exception) { text.take(200) }
}
