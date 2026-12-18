package bg.herbs.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Candidate(
    val latin: String,
    val commonNames: List<String>,
    val family: String,
    val score: Double,
    val match: Plant?,          // точно съвпадение на вида в базата
    val genusMatches: List<Plant>, // растения от същия род в базата
)

class IdentifyException(msg: String) : Exception(msg)

object PlantNet {
    private const val ENDPOINT = "https://my-api.plantnet.org/v2/identify/all"

    /** Зарежда снимката, завърта я според EXIF и я смалява до ~1600 px JPEG. */
    fun prepareImage(ctx: Context, uri: Uri, maxPx: Int = 1600): ByteArray {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        val maxSide = maxOf(opts.outWidth, opts.outHeight)
        if (maxSide <= 0) throw IdentifyException("Снимката не може да бъде прочетена.")
        var sample = 1
        while (maxSide / (sample * 2) >= maxPx) sample *= 2
        var bmp = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IdentifyException("Снимката не може да бъде прочетена.")
        val rotation = try {
            ctx.contentResolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (_: Exception) { 0f }
        if (rotation != 0f) {
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation) }, true)
        }
        return ByteArrayOutputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, out); out.toByteArray()
        }
    }

    /** Изпраща снимката към Pl@ntNet и сверява резултатите с локалната база. */
    fun identify(jpeg: ByteArray, organ: String, apiKey: String): List<Candidate> {
        val url = URL("$ENDPOINT?api-key=${URLEncoder.encode(apiKey, "UTF-8")}&lang=en&nb-results=8")
        val boundary = "----BilkiBG" + System.currentTimeMillis()
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20000
            readTimeout = 60000
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
        try {
            conn.outputStream.use { os ->
                fun w(s: String) = os.write(s.toByteArray(Charsets.UTF_8))
                w("--$boundary\r\nContent-Disposition: form-data; name=\"organs\"\r\n\r\n$organ\r\n")
                w("--$boundary\r\nContent-Disposition: form-data; name=\"images\"; filename=\"plant.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n")
                os.write(jpeg)
                w("\r\n--$boundary--\r\n")
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            when (code) {
                in 200..299 -> {}
                404 -> return emptyList() // няма разпознат вид
                401, 403 -> throw IdentifyException("Невалиден или блокиран API ключ. Проверете ключа от my.plantnet.org.")
                429 -> throw IdentifyException("Изчерпан е дневният лимит на разпознаванията. Опитайте утре.")
                413 -> throw IdentifyException("Снимката е твърде голяма.")
                else -> throw IdentifyException("Грешка от сървъра ($code).")
            }
            val results = JSONObject(body).optJSONArray("results") ?: return emptyList()
            return (0 until results.length()).map { i ->
                val r = results.getJSONObject(i)
                val sp = r.getJSONObject("species")
                val latin = sp.optString("scientificNameWithoutAuthor")
                val common = sp.optJSONArray("commonNames")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
                val family = sp.optJSONObject("family")?.optString("scientificNameWithoutAuthor")
                    ?.takeIf { it.isNotBlank() } ?: sp.optJSONObject("family")?.optString("scientificName") ?: ""
                matchLocal(latin, common, family, r.optDouble("score", 0.0))
            }
        } finally {
            conn.disconnect()
        }
    }

    fun matchLocal(latin: String, common: List<String>, family: String, score: Double): Candidate {
        val norm = latin.lowercase().split(" ").filter { it.isNotBlank() }
        val species = norm.take(2).joinToString(" ")
        val genus = norm.firstOrNull() ?: ""
        val exact = Repo.all.firstOrNull { !it.isGenusOnly && it.latin.lowercase() == species }
            ?: Repo.all.firstOrNull { it.isGenusOnly && it.genus == genus }
        val sameGenus = Repo.all.filter { it.genus == genus && it != exact }
        return Candidate(latin, common, family, score, exact, sameGenus)
    }
}
