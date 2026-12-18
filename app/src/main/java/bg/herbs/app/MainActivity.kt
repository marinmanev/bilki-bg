package bg.herbs.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repo.load(applicationContext)
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(applicationContext)
                .okHttpClient {
                    okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
                        chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
                    }.build()
                }
                .crossfade(true)
                .build()
        )
        enableEdgeToEdge()
        setContent { BilkiTheme { App() } }
    }
}

val PoisonRed = Color(0xFFC62828)
val PoisonRedLight = Color(0xFFFFEBEE)
val WarnAmber = Color(0xFFFFF3E0)

@Composable
fun BilkiTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) darkColorScheme(
        primary = Color(0xFF8FD18F), onPrimary = Color(0xFF003910),
        primaryContainer = Color(0xFF1F5126), onPrimaryContainer = Color(0xFFAAF0A8),
        secondary = Color(0xFFBACCB4), tertiary = Color(0xFFE6C36B),
    ) else lightColorScheme(
        primary = Color(0xFF2E6B30), onPrimary = Color.White,
        primaryContainer = Color(0xFFB6F2AE), onPrimaryContainer = Color(0xFF002204),
        secondary = Color(0xFF53634F), tertiary = Color(0xFF7A5900),
        background = Color(0xFFF8FBF2), surface = Color(0xFFF8FBF2),
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("herbs", "Билки", Icons.Filled.Eco),
    Tab("poisons", "Отровни", Icons.Filled.Warning),
    Tab("identify", "Камера", Icons.Filled.CameraAlt),
    Tab("harvest", "Бране", Icons.Filled.ContentCut),
    Tab("regions", "Райони", Icons.Filled.Map),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: "herbs"
    val isTab = tabs.any { it.route == route }
    val title = when {
        isTab -> tabs.first { it.route == route }.label.let { if (it == "Билки") "Билките на България" else it }
        route.startsWith("plant") -> Repo.plant(entry?.arguments?.getString("id") ?: "")?.name ?: ""
        route.startsWith("region") -> Repo.region(entry?.arguments?.getString("id") ?: "")?.name ?: ""
        route == "key" -> "Определяне по признаци"
        route == "month" -> "Календар на брането"
        else -> ""
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (!isTab) IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        },
        bottomBar = {
            NavigationBar {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = route == t.route,
                        onClick = {
                            nav.navigate(t.route) {
                                popUpTo("herbs") { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label, maxLines = 1) },
                    )
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = "herbs", modifier = Modifier.padding(pad)) {
            composable("herbs") { HerbsScreen(nav) }
            composable("poisons") { PoisonsScreen(nav) }
            composable("identify") { IdentifyScreen(nav) }
            composable("harvest") { HarvestScreen(nav) }
            composable("regions") { RegionsScreen(nav) }
            composable("plant/{id}") { PlantScreen(nav, it.arguments?.getString("id") ?: "") }
            composable("region/{id}") { RegionScreen(nav, it.arguments?.getString("id") ?: "") }
            composable("key") { KeyScreen(nav) }
            composable("month") { MonthScreen(nav) }
        }
    }
}

fun NavHostController.openPlant(id: String) = navigate("plant/$id")

fun openUrl(ctx: android.content.Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) { }
}
