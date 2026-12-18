package bg.herbs.app

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.navigation.NavHostController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val PREFS = "bilki"
private const val KEY_API = "plantnet_key"
private const val KEY_GEMINI = "gemini_key"
private const val KEY_MODEL = "gemini_model"
private const val KEY_ENGINE = "engine"

private val DANGER_FAMILIES = mapOf(
    "apiaceae" to "Сенникоцветни – семейство с няколко смъртно отровни вида (бучиниш, воден бучиниш). Не яжте диви сенникоцветни без експерт!",
    "solanaceae" to "Картофови – семейство с много отровни видове (лудо биле, татул, блян).",
    "ranunculaceae" to "Лютикови – повечето видове са отровни (самакитка, кукуряк, лютичета).",
    "colchicaceae" to "Мразовцеви – смъртно отровни (колхицин).",
    "melanthiaceae" to "Мелантиеви – отровни (чемерика).",
    "euphorbiaceae" to "Млечкови – млечният сок дразни кожата и очите.",
    "apocynaceae" to "Олеандрови – много видове съдържат сърдечни отрови.",
    "taxaceae" to "Тисови – смъртно отровни.",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IdentifyScreen(nav: NavHostController) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    var apiKey by remember { mutableStateOf(prefs.getString(KEY_API, "") ?: "") }
    var geminiKey by remember { mutableStateOf(prefs.getString(KEY_GEMINI, "") ?: "") }
    var geminiModel by remember { mutableStateOf(prefs.getString(KEY_MODEL, Gemini.DEFAULT_MODEL) ?: Gemini.DEFAULT_MODEL) }
    var engine by remember { mutableStateOf(prefs.getString(KEY_ENGINE, "gemini") ?: "gemini") }
    var showKey by remember { mutableStateOf(apiKey.isBlank() && geminiKey.isBlank()) }
    var ai by remember { mutableStateOf<AiResult?>(null) }
    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var organ by rememberSaveable { mutableStateOf("auto") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<Candidate>?>(null) }
    val scope = rememberCoroutineScope()

    val preview = remember(imageUri) {
        imageUri?.let { u ->
            try {
                val o = BitmapFactory.Options().apply { inSampleSize = 4 }
                ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }?.asImageBitmap()
            } catch (_: Exception) { null }
        }
    }

    fun run(uri: Uri) {
        imageUri = uri; results = null; ai = null; error = null
        val useGemini = engine == "gemini" || engine == "both"
        val usePlantNet = engine == "plantnet" || engine == "both"
        if (useGemini && geminiKey.isBlank()) { error = "Въведете безплатен Gemini API ключ (виж „Настройка“ по-долу)."; showKey = true; return }
        if (usePlantNet && apiKey.isBlank()) { error = "Въведете безплатен API ключ от Pl@ntNet (виж „Настройка“ по-долу)."; showKey = true; return }
        loading = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (useGemini) {
                        val r = Gemini.identify(PlantNet.prepareImage(ctx, uri, 1024), geminiKey.trim(), geminiModel.trim())
                        withContext(Dispatchers.Main) { ai = r }
                    }
                    if (usePlantNet) {
                        val r = PlantNet.identify(PlantNet.prepareImage(ctx, uri), organ, apiKey.trim())
                        withContext(Dispatchers.Main) { results = r }
                    }
                }
            } catch (e: IdentifyException) {
                error = e.message
            } catch (e: java.io.IOException) {
                error = "Няма връзка с интернет или сървърът не отговаря. Опитайте „Определяне по признаци“ – работи без интернет."
            } catch (e: Exception) {
                error = "Грешка: ${e.message}"
            } finally { loading = false }
        }
    }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = pendingUri
        if (ok && u != null) run(u)
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        if (u != null) run(u)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(14.dp)) {
                Text("📷 Разпознаване с камерата", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Снимайте отблизо едно растение – цвят, лист или плод, на светло и на фокус. Приложението ще покаже най-вероятните видове и ще ви предупреди, ако растението е отровно.",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Как да се разпознае?", fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("gemini" to "🤖 ИИ анализ (Gemini)", "plantnet" to "🌿 Pl@ntNet", "both" to "И двете").forEach { (k, l) ->
                FilterChip(engine == k, { engine = k; prefs.edit().putString(KEY_ENGINE, k).apply() }, label = { Text(l) })
            }
        }
        Text("Какво снимате?", fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("auto" to "Автоматично", "flower" to "Цвят", "leaf" to "Лист", "fruit" to "Плод", "bark" to "Кора").forEach { (k, l) ->
                FilterChip(organ == k, { organ = k }, label = { Text(l) })
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val dir = File(ctx.cacheDir, "photos").apply { mkdirs() }
                val f = File(dir, "plant_${System.currentTimeMillis()}.jpg")
                val u = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                pendingUri = u
                try { takePicture.launch(u) } catch (_: Exception) { error = "Няма налично приложение за камера." }
            }, modifier = Modifier.weight(1f), enabled = !loading) {
                Icon(Icons.Filled.CameraAlt, null); Spacer(Modifier.width(6.dp)); Text("Снимай")
            }
            OutlinedButton(onClick = {
                pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, modifier = Modifier.weight(1f), enabled = !loading) {
                Icon(Icons.Filled.PhotoLibrary, null); Spacer(Modifier.width(6.dp)); Text("Галерия")
            }
        }

        preview?.let {
            Spacer(Modifier.height(10.dp))
            Image(it, null, Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
        }
        if (loading) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp)); Spacer(Modifier.width(10.dp)); Text("Разпознаване…")
            }
        }
        error?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, color = PoisonRed, modifier = Modifier.fillMaxWidth().background(PoisonRedLight, RoundedCornerShape(8.dp)).padding(10.dp))
        }
        ai?.let { AiResultView(it, nav) }
        results?.let { res ->
            if (ai != null) { Spacer(Modifier.height(12.dp)); Text("Pl@ntNet", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium) }
            ResultsView(res, nav)
        }

        Spacer(Modifier.height(16.dp))
        Card(Modifier.fillMaxWidth().clickable { nav.navigate("key") }) {
            Column(Modifier.padding(14.dp)) {
                Text("🔎 Определяне по признаци (без интернет)", fontWeight = FontWeight.Bold)
                Text("Изберете цвят, вид растение, месец и район, за да стесните възможните видове.", style = MaterialTheme.typography.bodyMedium)
            }
        }

        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Настройка на разпознаването", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Скрий" else "Покажи") }
        }
        if (showKey) {
            var gDraft by remember { mutableStateOf(geminiKey) }
            var mDraft by remember { mutableStateOf(geminiModel) }
            var pDraft by remember { mutableStateOf(apiKey) }
            Text("🤖 Gemini (ИИ анализ)", fontWeight = FontWeight.Bold)
            Text("Безплатен ключ от Google AI Studio: влезте с Google акаунт → „Create API key“ → копирайте и поставете тук. ИИ описва белезите, отровността, двойниците и съвети за бране. На безплатния план Google може да използва изпратените снимки за подобряване на услугите си.",
                style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { openUrl(ctx, "https://aistudio.google.com/apikey") }) { Text("Отвори aistudio.google.com/apikey →") }
            OutlinedTextField(gDraft, { gDraft = it }, label = { Text("Gemini API ключ") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(mDraft, { mDraft = it }, label = { Text("Модел (по избор)") }, singleLine = true,
                supportingText = { Text("По подразбиране: ${Gemini.DEFAULT_MODEL}. Ако моделът спре, приложението избира наличен сам.") },
                modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Text("🌿 Pl@ntNet", fontWeight = FontWeight.Bold)
            Text("Специализирана ботаническа услуга (до 500 снимки на ден). Регистрирайте се на my.plantnet.org и копирайте „API key“.",
                style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { openUrl(ctx, "https://my.plantnet.org/") }) { Text("Отвори my.plantnet.org →") }
            OutlinedTextField(pDraft, { pDraft = it }, label = { Text("Pl@ntNet API ключ") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                geminiKey = gDraft.trim(); geminiModel = mDraft.trim().ifBlank { Gemini.DEFAULT_MODEL }; apiKey = pDraft.trim()
                prefs.edit().putString(KEY_GEMINI, geminiKey).putString(KEY_MODEL, geminiModel).putString(KEY_API, apiKey).apply()
                if (engine == "gemini" && geminiKey.isBlank() && apiKey.isNotBlank()) { engine = "plantnet"; prefs.edit().putString(KEY_ENGINE, engine).apply() }
                showKey = false; error = null
            }, modifier = Modifier.padding(top = 6.dp)) { Text("Запази") }
        }
        Spacer(Modifier.height(10.dp))
        Text("⚠️ Автоматичното разпознаване може да греши! Никога не консумирайте растение само въз основа на резултата от приложението.",
            style = MaterialTheme.typography.bodySmall, color = PoisonRed)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun ResultsView(res: List<Candidate>, nav: NavHostController) {
    Spacer(Modifier.height(12.dp))
    if (res.isEmpty()) {
        Text("Растението не беше разпознато. Опитайте с по-ясна снимка отблизо – само на едно растение, на цвета или листа.")
        return
    }
    val top = res.first()
    // Опасност: разпознато отровно растение сред вероятните резултати
    val poisonHits = res.filter { it.score >= 0.05 }.mapNotNull { c ->
        c.match?.takeIf { it.kind == Kind.POISON } ?: c.genusMatches.firstOrNull { it.kind == Kind.POISON && it.isGenusOnly }
    }.distinct()
    if (poisonHits.isNotEmpty()) {
        Card(colors = CardDefaults.cardColors(containerColor = PoisonRed)) {
            Column(Modifier.padding(14.dp)) {
                Text("☠️ ВНИМАНИЕ – ВЪЗМОЖНО ОТРОВНО РАСТЕНИЕ!", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Сред вероятните резултати има: " + poisonHits.joinToString(", ") { it.name } + ". Не берете и не яжте!",
                    color = Color.White)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    val fam = DANGER_FAMILIES[top.family.lowercase()]
    if (fam != null && poisonHits.isEmpty()) {
        Text("⚠️ $fam", modifier = Modifier.fillMaxWidth().background(WarnAmber, RoundedCornerShape(8.dp)).padding(10.dp))
        Spacer(Modifier.height(8.dp))
    }
    if (top.score < 0.3) {
        Text("Разпознаването е несигурно (под 30%). Снимайте отново цвета или листа отблизо.",
            style = MaterialTheme.typography.bodySmall, color = Color(0xFFE65100))
        Spacer(Modifier.height(6.dp))
    }
    Text("Най-вероятни видове", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    res.take(5).forEach { c -> CandidateCard(c, nav) }
}

@Composable
private fun CandidateCard(c: Candidate, nav: NavHostController) {
    val local = c.match
    val poison = local?.kind == Kind.POISON
    Card(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).then(if (local != null) Modifier.clickable { nav.openPlant(local.id) } else Modifier),
        colors = CardDefaults.cardColors(containerColor = if (poison) PoisonRedLight else MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(local?.let { "${it.emoji} ${it.name}" } ?: c.latin, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                    color = if (poison) PoisonRed else Color.Unspecified)
                Text("${(c.score * 100).toInt()}%", fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(progress = { c.score.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                color = if (poison) PoisonRed else MaterialTheme.colorScheme.primary)
            if (local != null) Text(c.latin, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodySmall)
            if (c.commonNames.isNotEmpty()) Text(c.commonNames.take(3).joinToString(", "), style = MaterialTheme.typography.bodySmall)
            if (c.family.isNotBlank()) Text("Семейство: ${c.family}", style = MaterialTheme.typography.bodySmall)
            when {
                poison -> Text("☠️ ${dangerLabel(local!!.danger)} – натиснете за подробности", color = PoisonRed, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodySmall)
                local != null -> {
                    Text("✅ Има го в справочника – натиснете за подробности", color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall)
                    val look = local.lookalikes.mapNotNull { Repo.plant(it) }.filter { it.kind == Kind.POISON }
                    if (look.isNotEmpty()) Text("⚠️ Проверете дали не е: " + look.joinToString(", ") { it.name },
                        color = Color(0xFFE65100), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                }
                c.genusMatches.isNotEmpty() -> {
                    val g = c.genusMatches.first()
                    Text((if (g.kind == Kind.POISON) "☠️ Сроден на отровното растение " else "Сроден вид на ") + g.name,
                        color = if (g.kind == Kind.POISON) PoisonRed else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.clickable { nav.openPlant(g.id) })
                }
                else -> Text("Не е в справочника на приложението.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}


@Composable
private fun AiResultView(r: AiResult, nav: NavHostController) {
    Spacer(Modifier.height(12.dp))
    if (r.notPlant) {
        Text("ИИ не откри растение на снимката. Снимайте отблизо цвят, лист или плод.")
        return
    }
    val local = r.local
    val tox = r.toxicity.lowercase()
    val aiPoison = tox.contains("отров") && !tox.startsWith("няма")
    val isPoison = local?.kind == Kind.POISON || aiPoison || r.genusLocal.any { it.kind == Kind.POISON && it.isGenusOnly }
    if (isPoison) {
        Card(colors = CardDefaults.cardColors(containerColor = PoisonRed)) {
            Column(Modifier.padding(14.dp)) {
                Text("☠️ ВНИМАНИЕ – ВЕРОЯТНО ОТРОВНО РАСТЕНИЕ!", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Не го берете, не го яжте и измийте ръцете си след допир.", color = Color.White)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    Card(
        Modifier.fillMaxWidth().then(if (local != null) Modifier.clickable { nav.openPlant(local.id) } else Modifier),
        colors = CardDefaults.cardColors(containerColor = if (isPoison) PoisonRedLight else MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text("🤖 ИИ анализ", style = MaterialTheme.typography.labelMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.nameBg.ifBlank { r.latin }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                        color = if (isPoison) PoisonRed else Color.Unspecified)
                    if (r.latin.isNotBlank()) Text(r.latin, fontStyle = FontStyle.Italic)
                }
                Text("${r.confidence}%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(progress = { r.confidence / 100f }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                color = if (isPoison) PoisonRed else MaterialTheme.colorScheme.primary)
            if (r.toxicity.isNotBlank()) Text("Отровност: ${r.toxicity}", fontWeight = FontWeight.Bold,
                color = if (isPoison) PoisonRed else MaterialTheme.colorScheme.primary)
            if (r.confidence < 60) Text("Увереността е ниска – снимайте отново отблизо и проверете белезите сами.",
                color = Color(0xFFE65100), style = MaterialTheme.typography.bodySmall)
            if (local != null) Text("✅ Има го в справочника – натиснете за пълна информация и снимки",
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
    }
    Spacer(Modifier.height(8.dp))
    InfoBlock("🔍 Белези на снимката", r.features)
    InfoBlock("🔁 Възможни двойници", r.lookalikes,
        if (isPoison || (local?.lookalikes?.isNotEmpty() == true)) PoisonRedLight else Color.Unspecified,
        if (isPoison || (local?.lookalikes?.isNotEmpty() == true)) PoisonRed else Color.Unspecified)
    InfoBlock("💡 Съвет", r.advice, WarnAmber, Color(0xFFE65100))
    local?.lookalikes?.mapNotNull { Repo.plant(it) }?.filter { it.kind == Kind.POISON }?.takeIf { it.isNotEmpty() }?.let { look ->
        Text("☠️ Сравнете с опасните двойници от справочника:", color = PoisonRed, fontWeight = FontWeight.Bold)
        look.forEach { l -> PlantRow(l) { nav.openPlant(l.id) } }
    }
    if (r.alternatives.isNotEmpty()) {
        Text("Други възможни видове", fontWeight = FontWeight.Bold)
        r.alternatives.take(4).forEach { (bg, lat) ->
            val m = if (lat.isBlank()) null else PlantNet.matchLocal(lat, emptyList(), "", 0.0).match
            Text("• ${bg.ifBlank { lat }}" + (if (lat.isNotBlank() && bg.isNotBlank()) " ($lat)" else "") +
                (if (m?.kind == Kind.POISON) " ☠️" else ""),
                color = if (m?.kind == Kind.POISON) PoisonRed else Color.Unspecified,
                modifier = Modifier.padding(vertical = 2.dp).then(if (m != null) Modifier.clickable { nav.openPlant(m.id) } else Modifier))
        }
    }
    Text("Модел: ${r.model}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
