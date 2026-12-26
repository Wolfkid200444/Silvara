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
import androidx.compose.ui.unit.sp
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
    primary = Color(0xFF87E5D6), onPrimary = Color(0xFF003732),
    primaryContainer = Color(0xFF164C48), onPrimaryContainer = Color(0xFFB2F5E9),
    secondary = Color(0xFFB0CECA), secondaryContainer = Color(0xFF254641),
    onSecondaryContainer = Color(0xFFA9EEE3), tertiary = Color(0xFFFFD69A),
    background = Color(0xFF0D1518), onBackground = Color(0xFFE7F0F1),
    surface = Color(0xFF0D1518), onSurface = Color(0xFFE7F0F1),
    surfaceVariant = Color(0xFF29393C), onSurfaceVariant = Color(0xFFAFC2C5),
    surfaceContainer = Color(0xFF172326), surfaceContainerLow = Color(0xFF132023),
    surfaceContainerHigh = Color(0xFF1D2C2F), surfaceContainerHighest = Color(0xFF29393C),
    outline = Color(0xFF849C9C), outlineVariant = Color(0xFF364749)
)
private val day = lightColorScheme(
    primary = Color(0xFF006B60), onPrimary = Color.White,
    primaryContainer = Color(0xFFABF4E6), onPrimaryContainer = Color(0xFF003931),
    secondary = Color(0xFF415F5B), secondaryContainer = Color(0xFFC6EBE5),
    onSecondaryContainer = Color(0xFF00453D), tertiary = Color(0xFF795520),
    background = Color(0xFFF5FAFA), onBackground = Color(0xFF102021),
    surface = Color(0xFFF5FAFA), onSurface = Color(0xFF102021),
    surfaceVariant = Color(0xFFDCEAE8), onSurfaceVariant = Color(0xFF475D5B),
    surfaceContainer = Color(0xFFE7F1EF), surfaceContainerLow = Color(0xFFEDF6F5),
    surfaceContainerHigh = Color(0xFFE2EEED), surfaceContainerHighest = Color(0xFFD7E6E5),
    outline = Color(0xFF6A8280), outlineVariant = Color(0xFFBDD0CD)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Silvara(m: Manager) {
    val context = LocalContext.current
    val snack = remember { SnackbarHostState() }
    var setup by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    val showSetup = m.onboarding || setup
    val mainPage = !showSetup && !settings
    val keyboardOpen = WindowInsets.isImeVisible
    val pages = Page.entries
    val pageStates = rememberSaveableStateHolder()
    val icons = listOf(Icons.Outlined.Widgets, Icons.Outlined.Explore, Icons.Outlined.SystemUpdateAlt)
    val density = LocalDensity.current
    val width = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val wide = width >= 680.dp
    val compact = width < 350.dp * density.fontScale.coerceAtLeast(1f)
    val iconOnly = mainPage && width < 240.dp * density.fontScale
    BackHandler(enabled = !m.onboarding && (setup || settings || m.page != Page.Library)) {
        when {
            setup -> setup = false
            settings -> settings = false
            else -> m.page = Page.Library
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
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = if (compact) 12.dp else 20.dp)
                    .heightIn(min = 72.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        if (!mainPage || !compact || iconOnly) {
                            Image(painterResource(R.drawable.emblem), if (iconOnly) "Silvara" else null,
                                Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF103338)).scale(1.29f))
                            Spacer(Modifier.width(10.dp))
                        }
                        if (!iconOnly) Text("Silvara", fontSize = if (compact) 22.sp else 25.sp,
                            fontWeight = FontWeight.SemiBold, letterSpacing = (-0.7).sp, maxLines = 1)
                    }
                    if (mainPage) {
                        FilledTonalButton(onClick = connect, modifier = Modifier.widthIn(max = (width - 125.dp).coerceAtLeast(100.dp)),
                            contentPadding = PaddingValues(horizontal = if (compact) 10.dp else 14.dp, vertical = 6.dp)) {
                            Icon(when {
                                m.probing -> Icons.Outlined.Refresh
                                m.ready -> Icons.Outlined.CheckCircle
                                else -> Icons.Outlined.ErrorOutline
                            },
                                null, Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (m.probing) "Checking…" else m.access.label)
                        }
                        IconButton(onClick = { settings = true }) {
                            Icon(Icons.Outlined.Settings, "Settings")
                        }
                    } else if (!m.onboarding) IconButton(onClick = {
                        if (showSetup) dismiss() else settings = false
                    }) {
                        Icon(Icons.Outlined.Close, if (showSetup) "Close setup" else "Close settings")
                    }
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
                        settings -> "Settings"
                        else -> m.page.name
                    }
                    pageStates.SaveableStateProvider(pageKey) {
                        when {
                            mainPage && m.page == Page.Library -> LibraryPage(m, connect, keyboardOpen, compact)
                            mainPage && m.page == Page.Catalog -> CatalogPage(m)
                            else -> Column(Modifier.widthIn(max = 740.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                                .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 30.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                when {
                                    showSetup -> Setup(m, dismiss)
                                    settings -> SettingsPage(m, connect)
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
                        settings = false
                        setup = false
                        m.showGameControls()
                    }
                }) { Text(if (reason == CLOSE_GAME) "Go to library" else "OK") } })
        }
    }
}

@Composable
private fun NavIcon(page: Page, icon: androidx.compose.ui.graphics.vector.ImageVector, count: Int) {
    BadgedBox(badge = { if (page == Page.Updates && count > 0) Badge { Text(count.toString()) } }) {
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
