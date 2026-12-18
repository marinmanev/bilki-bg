package bg.herbs.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Миниатюра: основната снимка от Уикипедия, а без интернет – емоджи. */
@Composable
fun PlantThumb(p: Plant, size: Dp, emojiSize: Int = 24) {
    val local = Repo.credits[p.id]?.asset
    val url by produceState(local, p.latin) {
        if (local == null) value = withContext(Dispatchers.IO) { WikiImages.lead(p.latin) }
    }
    val bg = if (p.kind == Kind.POISON) Color(0x22C62828) else MaterialTheme.colorScheme.primaryContainer
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(bg), contentAlignment = Alignment.Center) {
        if (url == null) Text(p.emoji, fontSize = emojiSize.sp)
        else SubcomposeAsyncImage(
            model = url, contentDescription = p.name, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            loading = { Text(p.emoji, fontSize = emojiSize.sp) },
            error = { Text(p.emoji, fontSize = emojiSize.sp) },
        )
    }
}

/** Голяма снимка в горната част на страницата на растението. */
@Composable
fun PlantHero(p: Plant) {
    val credit = Repo.credits[p.id]
    val ctx = LocalContext.current
    val url by produceState(credit?.asset, p.latin) {
        if (credit == null) value = withContext(Dispatchers.IO) { WikiImages.lead(p.latin) }
    }
    if (url == null) { Text(p.emoji, fontSize = 56.sp); return }
    if (credit != null) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            SubcomposeAsyncImage(
                model = url, contentDescription = p.name, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(16.dp)),
                error = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(p.emoji, fontSize = 56.sp) } },
            )
            Text(
                "📷 " + (credit.author.ifBlank { "Неизвестен автор" }) + " · " + credit.license + " · Wikimedia Commons",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp).clickable { openUrl(ctx, credit.source.ifBlank { credit.licenseUrl }) },
            )
        }
        return
    }
    SubcomposeAsyncImage(
        model = url, contentDescription = p.name, contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(16.dp)),
        loading = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() } },
        error = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(p.emoji, fontSize = 56.sp) } },
    )
}

/** Галерия: реални снимки + ботанически илюстрации от Wikimedia Commons. */
@Composable
fun PlantGallery(p: Plant) {
    var loading by remember(p.id) { mutableStateOf(true) }
    var photos by remember(p.id) { mutableStateOf<List<WikiImage>>(emptyList()) }
    var ills by remember(p.id) { mutableStateOf<List<WikiImage>>(emptyList()) }
    var open by remember { mutableStateOf<WikiImage?>(null) }
    LaunchedEffect(p.id) {
        withContext(Dispatchers.IO) {
            photos = WikiImages.photos(p.latin)
            ills = WikiImages.illustrations(p.latin)
        }
        loading = false
    }
    if (loading) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Зареждане на снимки…")
        }
        return
    }
    if (photos.isEmpty() && ills.isEmpty()) {
        Text("Снимките се зареждат от интернет (Wikimedia Commons). Свържете се с мрежа, за да ги видите.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    if (photos.isNotEmpty()) {
        SectionHeader("📷 Снимки (${photos.size})")
        ImageRow(photos, 150.dp) { open = it }
    }
    if (ills.isNotEmpty()) {
        SectionHeader("🎨 Ботанически илюстрации")
        ImageRow(ills, 190.dp) { open = it }
    }
    Text("Източник: Wikimedia Commons (свободни лицензи). Натиснете снимка за автор и лиценз.",
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
    open?.let { img -> ImageDialog(img) { open = null } }
}

@Composable
private fun ImageRow(list: List<WikiImage>, h: Dp, onClick: (WikiImage) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list) { img ->
            SubcomposeAsyncImage(
                model = img.thumb, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.height(h).width(h * 0.8f).clip(RoundedCornerShape(12.dp)).clickable { onClick(img) },
                loading = { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) },
                error = { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) },
            )
        }
    }
}

@Composable
private fun ImageDialog(img: WikiImage, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxWidth().background(Color.Black).clickable(onClick = onDismiss).padding(8.dp)) {
            SubcomposeAsyncImage(
                model = img.full, contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 560.dp),
                loading = { Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } },
            )
            if (img.author.isNotBlank()) Text("Автор: ${img.author}", color = Color.White, fontSize = 12.sp)
            if (img.license.isNotBlank()) Text("Лиценз: ${img.license}", color = Color.White, fontSize = 12.sp)
            TextButton(onClick = { openUrl(ctx, img.page) }) { Text("Отвори в Wikimedia Commons", fontWeight = FontWeight.Bold) }
        }
    }
}
