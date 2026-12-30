package io.github.silvara

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model by viewModels<Manager>()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { Silvara(model) }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(4000)
                    model.pollGame()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
        if (model.options.autoCheck && model.lastChecked > 0 && System.currentTimeMillis() - model.lastChecked > 3600000L) {
            model.checkUpdates()
        }
    }
}

fun Context.launchApp(pkg: String, fallback: String) {
    startActivity(packageManager.getLaunchIntentForPackage(pkg)
        ?: Intent(Intent.ACTION_VIEW, fallback.toUri()))
}

fun Context.browse(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }.onFailure {
        android.widget.Toast.makeText(this, "No browser available.", android.widget.Toast.LENGTH_SHORT).show()
    }
}

private val night = darkColorScheme(
    primary = Color(0xFFC6BAFF), onPrimary = Color(0xFF241956),
    primaryContainer = Color(0xFF483A82), onPrimaryContainer = Color(0xFFE8E0FF),
    secondary = Color(0xFFC7C2DC), secondaryContainer = Color(0xFF3A3268),
    onSecondaryContainer = Color(0xFFEBE6FF), tertiary = Color(0xFFFFD69A),
    background = Color(0xFF12131A), onBackground = Color(0xFFF1EFFA),
    surface = Color(0xFF12131A), onSurface = Color(0xFFF1EFFA),
    surfaceVariant = Color(0xFF2F3042), onSurfaceVariant = Color(0xFFB4B1CA),
    surfaceContainer = Color(0xFF1C1D27), surfaceContainerLow = Color(0xFF181922),
    surfaceContainerHigh = Color(0xFF222330), surfaceContainerHighest = Color(0xFF2F3042),
    outline = Color(0xFF9390A8), outlineVariant = Color(0xFF393A4D)
)
private val day = lightColorScheme(
    primary = Color(0xFF6048A5), onPrimary = Color.White,
    primaryContainer = Color(0xFFE8DEFF), onPrimaryContainer = Color(0xFF20104C),
    secondary = Color(0xFF5D5871), secondaryContainer = Color(0xFFE5DEFF),
    onSecondaryContainer = Color(0xFF241956), tertiary = Color(0xFF795520),
    background = Color(0xFFFAF8FF), onBackground = Color(0xFF1C1928),
    surface = Color(0xFFFAF8FF), onSurface = Color(0xFF1C1928),
    surfaceVariant = Color(0xFFE9E5F2), onSurfaceVariant = Color(0xFF494557),
    surfaceContainer = Color(0xFFEEEAF7), surfaceContainerLow = Color(0xFFF5F2FC),
    surfaceContainerHigh = Color(0xFFE9E4F3), surfaceContainerHighest = Color(0xFFE2DEEE),
    outline = Color(0xFF797488), outlineVariant = Color(0xFFC9C4D7)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Silvara(m: Manager) {
    val context = LocalContext.current
    val snack = remember { SnackbarHostState() }
    var setup by rememberSaveable { mutableStateOf(false) }
    val showSetup = m.onboarding || setup
    val mainPage = !showSetup && m.page != Page.Updates
    val keyboardOpen = WindowInsets.isImeVisible
    val pages = listOf(Page.Mods, Page.Browse, Page.Settings)
    val pageStates = rememberSaveableStateHolder()
    val icons = listOf(Icons.Outlined.Widgets, Icons.Outlined.Explore, Icons.Outlined.Settings)
    val density = LocalDensity.current
    val width = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val wide = width >= 680.dp
    val compact = width < 350.dp * density.fontScale.coerceAtLeast(1f)
    BackHandler(enabled = !m.onboarding && (setup || m.page != Page.Mods)) {
        when {
            setup -> setup = false
            m.page == Page.Updates -> m.page = Page.Settings
            else -> m.page = Page.Mods
        }
    }
    LaunchedEffect(m.message) {
        m.message?.let {
            snack.showSnackbar(it, withDismissAction = true, duration = SnackbarDuration.Long)
            m.message = null
        }
    }
    LaunchedEffect(m.apk) {
        m.apk?.let {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", it)
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }.onFailure { m.message = "No package installer is available." }
            m.apk = null
        }
    }
    val connect = { setup = true; m.checkNow() }
    val dismiss = { setup = false; m.welcomeDone() }
    val dark = when (m.options.theme) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
    }
    val colors = if (m.options.dynamic && android.os.Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) night else day
    SideEffect {
        val window = (context as? ComponentActivity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = colors) {
        Scaffold(
            snackbarHost = { SnackbarHost(snack) },
            topBar = {
                if (mainPage) Spacer(Modifier.statusBarsPadding().height(8.dp))
                else Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp)
                    .heightIn(min = 62.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.emblem), null, Modifier.size(36.dp).clip(CircleShape)
                        .background(colors.secondaryContainer).scale(1.25f))
                    Text("Silvara", Modifier.weight(1f).padding(start = 10.dp),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    if (!m.onboarding) IconButton(onClick = {
                        if (showSetup) dismiss() else m.page = Page.Settings
                    }) { Icon(Icons.Outlined.Close, "Close") }
                }
            },
            bottomBar = {
                if (mainPage && !wide && !keyboardOpen) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    pages.forEachIndexed { i, page ->
                        NavigationBarItem(selected = m.page == page, onClick = { m.page = page },
                            icon = { NavIcon(page, icons[i], m.count) }, label = { Text(page.name) })
                    }
                }
            }
        ) { insets ->
            Row(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding()) {
                if (wide && mainPage) NavigationRail(windowInsets = WindowInsets(0)) {
                    pages.forEachIndexed { i, page ->
                        NavigationRailItem(selected = m.page == page, onClick = { m.page = page },
                            icon = { NavIcon(page, icons[i], m.count) }, label = { Text(page.name) })
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    m.busy?.let {
                        val percent = m.progress
                        if (percent == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Text(if (percent == null) it else "$percent% · $it", Modifier.padding(8.dp),
                            style = MaterialTheme.typography.labelLarge)
                    }
                    val pageKey = when {
                        showSetup -> "Setup"
                        else -> m.page.name
                    }
                    pageStates.SaveableStateProvider(pageKey) {
                        when {
                            mainPage && m.page == Page.Mods -> LibraryPage(m, connect, keyboardOpen, compact)
                            mainPage && m.page == Page.Browse -> CatalogPage(m)
                            else -> Column(Modifier.widthIn(max = 740.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                                .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 30.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                when {
                                    showSetup -> Setup(m, dismiss)
                                    m.page == Page.Settings -> SettingsPage(m, connect)
                                    else -> Updates(m)
                                }
                            }
                        }
                    }
                }
            }
        }
        m.selected?.let { DetailSheet(m, it, connect) }
        m.problem?.let { reason ->
            AlertDialog(onDismissRequest = { m.problem = null },
                title = { Text(if (reason == CLOSE_GAME) "Game running" else "Couldn’t finish") },
                text = { Text(reason) },
                confirmButton = { TextButton(onClick = {
                    m.problem = null
                    if (reason == CLOSE_GAME) {
                        setup = false
                        m.showGameControls()
                    }
                }) { Text(if (reason == CLOSE_GAME) "Go to Mods" else "OK") } })
        }
    }
}

@Composable
private fun NavIcon(page: Page, icon: androidx.compose.ui.graphics.vector.ImageVector, count: Int) {
    BadgedBox(badge = { if (page == Page.Settings && count > 0) Badge { Text(count.toString()) } }) {
        Icon(icon, null)
    }
}

fun requestInstall(context: Context, m: Manager, update: Release) {
    if (BuildConfig.DEBUG) {
        context.browse("$GITHUB/releases/latest")
    } else if (!context.packageManager.canRequestPackageInstalls()) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${context.packageName}".toUri()))
        }.onFailure { m.message = "Enable installs for Silvara in Android settings." }
    } else m.upgrade(update)
}
