package bg.herbs.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import java.util.Calendar

fun currentMonth() = Calendar.getInstance().get(Calendar.MONTH) + 1

// ---------- Общи елементи ----------

@Composable
fun PlantRow(p: Plant, onClick: () -> Unit) {
    val poison = p.kind == Kind.POISON
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (poison) PoisonRedLight else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            PlantThumb(p, 56.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    color = if (poison) PoisonRed else Color.Unspecified)
                Text(p.latin, style = MaterialTheme.typography.bodySmall, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    color = if (poison) Color(0xFF5D4037) else MaterialTheme.colorScheme.onSurfaceVariant)
                if (poison) Text(dangerLabel(p.danger), color = PoisonRed, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                else if (p.status.isNotBlank()) Text("🛡️ " + p.status.substringBefore(" –").substringBefore("."),
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                else if (p.lookalikes.isNotEmpty()) Text("⚠️ Има отровен двойник", fontSize = 11.sp, color = Color(0xFFE65100))
            }
        }
    }
}


@Composable
fun SearchBox(value: String, onChange: (String) -> Unit, hint: String) {
    OutlinedTextField(
        value = value, onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        placeholder = { Text(hint) },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = { if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Clear, "Изчисти") } },
        singleLine = true, shape = RoundedCornerShape(28.dp),
    )
}

@Composable
fun InfoBlock(title: String, text: String, bg: Color = Color.Unspecified, titleColor: Color = Color.Unspecified) {
    if (text.isBlank()) return
    val mod = if (bg != Color.Unspecified) Modifier.fillMaxWidth().background(bg, RoundedCornerShape(12.dp)).padding(12.dp)
    else Modifier.fillMaxWidth().padding(vertical = 4.dp)
    Column(mod) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            color = if (titleColor != Color.Unspecified) titleColor else MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
    Spacer(Modifier.height(10.dp))
}

@Composable
fun GuideCard(s: GuideSection, accent: Color = Color.Unspecified) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text("${s.emoji}  ${s.title}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                color = if (accent != Color.Unspecified) accent else MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            s.points.forEach {
                Row(Modifier.padding(vertical = 3.dp)) {
                    Text("•  ", fontWeight = FontWeight.Bold)
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun MonthStrip(months: List<Int>, poison: Boolean) {
    val now = currentMonth()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        (1..12).forEach { m ->
            val on = m in months
            Box(
                Modifier.weight(1f).height(34.dp)
                    .background(
                        when {
                            on && poison -> Color(0xFFE57373)
                            on -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }, RoundedCornerShape(4.dp))
                    .then(if (m == now) Modifier.border(2.dp, MaterialTheme.colorScheme.tertiary, RoundedCornerShape(4.dp)) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Text(MONTHS[m - 1].take(3), fontSize = 9.sp,
                    color = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun SectionHeader(text: String) {
    Text(text, Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp, end = 16.dp),
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
}

// ---------- Билки ----------

@Composable
fun HerbsScreen(nav: NavHostController) {
    var q by rememberSaveable { mutableStateOf("") }
    var nowOnly by rememberSaveable { mutableStateOf(false) }
    var form by rememberSaveable { mutableStateOf("") }
    val month = currentMonth()
    val forms = listOf("трева", "храст", "дърво", "полухраст")
    val list = Repo.herbs.filter {
        (q.isBlank() || it.searchText.contains(q.trim().lowercase())) &&
            (!nowOnly || month in it.months) &&
            (form.isBlank() || it.form.startsWith(form.take(5)))
    }.sortedBy { it.name }
    LazyColumn(Modifier.fillMaxSize()) {
        item { SearchBox(q, { q = it }, "Търси билка (име, латинско, народно)") }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = nowOnly, onClick = { nowOnly = !nowOnly }, label = { Text("Бере се сега (${MONTHS_FULL[month - 1]})") })
                forms.forEach { f ->
                    FilterChip(selected = form == f, onClick = { form = if (form == f) "" else f }, label = { Text(f.replaceFirstChar { it.uppercase() }) })
                }
            }
        }
        if (q.isBlank() && !nowOnly && form.isBlank()) item {
            Card(
                Modifier.fillMaxWidth().padding(12.dp).clickable { nav.navigate("poisons") },
                colors = CardDefaults.cardColors(containerColor = PoisonRedLight),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text("☠️ Внимание при брането", color = PoisonRed, fontWeight = FontWeight.Bold)
                    Text("Някои билки имат смъртно отровни двойници. Научете ги в раздел „Отровни“.",
                        style = MaterialTheme.typography.bodyMedium, color = Color(0xFF4E342E))
                }
            }
        }
        item { Text("${list.size} билки", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium) }
        items(list, key = { it.id }) { p -> PlantRow(p) { nav.openPlant(p.id) } }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

// ---------- Отровни ----------

@Composable
fun PoisonsScreen(nav: NavHostController) {
    var q by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            Tab(tab == 0, { tab = 0 }, text = { Text("Растения") })
            Tab(tab == 1, { tab = 1 }, text = { Text("Как да ги познаем") })
            Tab(tab == 2, { tab = 2 }, text = { Text("Първа помощ") })
        }
        when (tab) {
            0 -> {
                val list = Repo.poisons.filter { q.isBlank() || it.searchText.contains(q.trim().lowercase()) }
                    .sortedWith(compareByDescending<Plant> { it.danger }.thenBy { it.name })
                LazyColumn(Modifier.fillMaxSize()) {
                    item { SearchBox(q, { q = it }, "Търси отровно растение") }
                    items(list, key = { it.id }) { p -> PlantRow(p) { nav.openPlant(p.id) } }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
            1 -> Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                Repo.safety.forEach { GuideCard(it, if (it.title.startsWith("Златното")) PoisonRed else Color.Unspecified) }
                Spacer(Modifier.height(16.dp))
            }
            else -> Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { openUrl(ctx, "tel:112") }, modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = PoisonRed)) {
                        Icon(Icons.Filled.Call, null); Spacer(Modifier.width(6.dp)); Text("112")
                    }
                    Button(onClick = { openUrl(ctx, "tel:029154233") }, modifier = Modifier.weight(1.6f)) {
                        Icon(Icons.Filled.Call, null); Spacer(Modifier.width(6.dp)); Text("Токсикология")
                    }
                }
                Repo.firstAid.forEach { GuideCard(it, PoisonRed) }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

// ---------- Детайли за растение ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlantScreen(nav: NavHostController, id: String) {
    val p = Repo.plant(id) ?: return
    val ctx = LocalContext.current
    val poison = p.kind == Kind.POISON
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(
            Modifier.fillMaxWidth()
                .background(if (poison) PoisonRedLight else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PlantHero(p)
            Spacer(Modifier.height(8.dp))
            Text(p.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                color = if (poison) PoisonRed else MaterialTheme.colorScheme.onSurface)
            Text(p.latin, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
            Text(p.family, style = MaterialTheme.typography.bodySmall)
            if (p.aliases.isNotEmpty()) Text("Народни имена: " + p.aliases.joinToString(", "),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            if (poison) {
                Spacer(Modifier.height(8.dp))
                Surface(color = PoisonRed, shape = RoundedCornerShape(50)) {
                    Text("☠️ " + dangerLabel(p.danger), color = Color.White, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                }
            }
        }
        PlantGallery(p)
        Column(Modifier.padding(16.dp)) {
            if (p.status.isNotBlank()) InfoBlock("🛡️ Защитен статус", p.status, WarnAmber, Color(0xFFE65100))
            InfoBlock("🔍 Как да го познаем", p.identify)
            if (poison) {
                InfoBlock("☠️ Отровни части", p.toxicParts, PoisonRedLight, PoisonRed)
                InfoBlock("🤒 Симптоми на отравяне", p.symptoms, PoisonRedLight, PoisonRed)
                InfoBlock("🔁 Бърка се с", p.confusedWith)
            } else {
                InfoBlock("🌿 Използвани части", p.parts)
                InfoBlock("✂️ Как и кога се бере", p.harvest)
                InfoBlock("🍵 Приложение", p.uses)
                InfoBlock("⚠️ Внимание", p.cautions, WarnAmber, Color(0xFFE65100))
                InfoBlock("🔁 С какво се бърка", p.similarNote,
                    if (p.lookalikes.isNotEmpty()) PoisonRedLight else Color.Unspecified,
                    if (p.lookalikes.isNotEmpty()) PoisonRed else Color.Unspecified)
            }
            Text(if (poison) "📅 Кога е най-опасно (листа, цвят, плод)" else "📅 Месеци за бране",
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            MonthStrip(p.months, poison)
            Spacer(Modifier.height(14.dp))
            InfoBlock("🏞️ Местообитание", p.habitat)
            if (p.regions.isNotEmpty()) {
                Text("🗺️ Райони в България", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    p.regions.mapNotNull { Repo.region(it) }.forEach { r ->
                        AssistChip(onClick = { nav.navigate("region/${r.id}") }, label = { Text("${r.emoji} ${r.name}") })
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
        val look = p.lookalikes.mapNotNull { Repo.plant(it) }
        if (look.isNotEmpty()) {
            SectionHeader(if (poison) "Билки, с които се бърка" else "☠️ Опасни двойници – сравнете!")
            look.forEach { l -> PlantRow(l) { nav.openPlant(l.id) } }
        }
        TextButton(onClick = {
            openUrl(ctx, "https://www.google.com/search?tbm=isch&q=" + java.net.URLEncoder.encode(p.latin, "UTF-8"))
        }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("🖼️  Още снимки в Google") }
        Text("Информацията е с образователна цел и не замества консултация с лекар.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------- Бране ----------

@Composable
fun HarvestScreen(nav: NavHostController) {
    val month = currentMonth()
    val now = Repo.herbs.filter { month in it.months }.sortedBy { it.name }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Card(Modifier.fillMaxWidth().padding(12.dp).clickable { nav.navigate("month") },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(14.dp)) {
                    Text("📅 Календар на брането", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text("Сега (${MONTHS_FULL[month - 1]}) се берат ${now.size} билки: " +
                        now.take(6).joinToString(", ") { it.name } + if (now.size > 6) "…" else "",
                        style = MaterialTheme.typography.bodyMedium)
                    Text("Виж всички месеци →", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        items(Repo.harvest) { GuideCard(it) }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun MonthScreen(nav: NavHostController) {
    var m by rememberSaveable { mutableIntStateOf(currentMonth()) }
    val herbs = Repo.herbs.filter { m in it.months }.sortedBy { it.name }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..12).forEach { i ->
                    FilterChip(selected = m == i, onClick = { m = i }, label = { Text(MONTHS_FULL[i - 1]) })
                }
            }
        }
        item { SectionHeader("${MONTHS_FULL[m - 1]}: ${herbs.size} билки") }
        items(herbs, key = { it.id }) { p -> PlantRow(p) { nav.openPlant(p.id) } }
        val danger = Repo.poisons.filter { m in it.months && it.danger >= 2 }
        if (danger.isNotEmpty()) {
            item { SectionHeader("☠️ Внимавайте този месец") }
            items(danger, key = { "d" + it.id }) { p -> PlantRow(p) { nav.openPlant(p.id) } }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

// ---------- Райони ----------

@Composable
fun RegionsScreen(nav: NavHostController) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Text("Изберете район, за да видите характерните билки и опасните растения там.",
                Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
        }
        items(Repo.regions, key = { it.id }) { r ->
            val n = Repo.herbs.count { r.id in it.regions }
            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).clickable { nav.navigate("region/${r.id}") }) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(r.emoji, fontSize = 32.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("${r.altitude} · $n билки", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun RegionScreen(nav: NavHostController, id: String) {
    val r = Repo.region(id) ?: return
    val herbs = Repo.herbs.filter { r.id in it.regions }.sortedBy { it.name }
    val poisons = Repo.poisons.filter { r.id in it.regions }.sortedByDescending { it.danger }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(16.dp)) {
                Text("${r.emoji} ${r.name}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Надморска височина: ${r.altitude}", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Text(r.description)
                Spacer(Modifier.height(10.dp))
                InfoBlock("💡 Съвети за беритба", r.tips, WarnAmber, Color(0xFFE65100))
            }
        }
        item { SectionHeader("🌿 Билки (${herbs.size})") }
        items(herbs, key = { it.id }) { p -> PlantRow(p) { nav.openPlant(p.id) } }
        item { SectionHeader("☠️ Опасни растения (${poisons.size})") }
        items(poisons, key = { "p" + it.id }) { p -> PlantRow(p) { nav.openPlant(p.id) } }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

// ---------- Определяне по признаци (без интернет) ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyScreen(nav: NavHostController) {
    var color by rememberSaveable { mutableStateOf("") }
    var form by rememberSaveable { mutableStateOf("") }
    var month by rememberSaveable { mutableIntStateOf(0) }
    var region by rememberSaveable { mutableStateOf("") }
    val colors = listOf("бял", "жълт", "оранжев", "розов", "червен", "лилав", "син", "зелен", "кафяв")
    val forms = listOf("трева", "храст", "дърво", "увивно", "полухраст")
    val res = Repo.all.filter {
        (color.isBlank() || color in it.colors) &&
            (form.isBlank() || it.form.startsWith(form.take(5))) &&
            (month == 0 || month in it.months) &&
            (region.isBlank() || region in it.regions)
    }.sortedWith(compareByDescending<Plant> { it.kind == Kind.POISON }.thenBy { it.name })
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(12.dp)) {
                Text("Изберете какво виждате. Работи без интернет.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Text("Цвят на цвета/плода", fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    colors.forEach { c -> FilterChip(color == c, { color = if (color == c) "" else c }, label = { Text(c) }) }
                }
                Text("Вид растение", fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    forms.forEach { f -> FilterChip(form == f, { form = if (form == f) "" else f }, label = { Text(f) }) }
                }
                Text("Месец", fontWeight = FontWeight.Bold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..12).forEach { i -> FilterChip(month == i, { month = if (month == i) 0 else i }, label = { Text(MONTHS[i - 1]) }) }
                }
                Text("Район", fontWeight = FontWeight.Bold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Repo.regions.forEach { r -> FilterChip(region == r.id, { region = if (region == r.id) "" else r.id }, label = { Text(r.name) }) }
                }
            }
        }
        item { SectionHeader("Възможни растения: ${res.size}") }
        items(res, key = { it.id }) { p -> PlantRow(p) { nav.openPlant(p.id) } }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
