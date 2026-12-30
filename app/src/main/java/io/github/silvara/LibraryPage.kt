package io.github.silvara

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

@Composable
fun Cover(mod: Mod, modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        Icon(if (mod.id == MAP_ID) Icons.Outlined.Map else Icons.Outlined.Extension,
            null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        if (mod.image.isNotBlank()) AsyncImage(model = mod.image, contentDescription = null,
            contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.matchParentSize())
    }
}

@Composable
private fun LaunchControls(m: Manager, connect: () -> Unit) {
    val context = LocalContext.current
    val running = m.ready && m.gameRunning
    var stopPrompt by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (running) SmallFloatingActionButton(onClick = { stopPrompt = true },
            containerColor = MaterialTheme.colorScheme.errorContainer) {
            Icon(Icons.Outlined.StopCircle, "Stop game")
        }
        ExtendedFloatingActionButton(onClick = {
            if (!m.ready) connect() else if (m.busy == null) {
                context.launchApp(GAME, "https://play.google.com/store/apps/details?id=$GAME")
            }
        }, containerColor = MaterialTheme.colorScheme.primary,
            icon = { Icon(if (m.ready) Icons.Outlined.PlayArrow else Icons.Outlined.Link, null) },
            text = { Text(when { !m.ready -> "Connect"; running -> "Return"; else -> "Launch" }) })
    }
    if (stopPrompt) AlertDialog(onDismissRequest = { stopPrompt = false },
        title = { Text("Stop Silver Palace?") },
        text = { Text("The game will close immediately. Unsaved progress may be lost. Your mod selections will stay the same.") },
        confirmButton = {
            TextButton(enabled = running && m.busy == null, onClick = { stopPrompt = false; m.stopGame() }) {
                Text("Stop game", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { stopPrompt = false }) { Text("Cancel") } })
}

@Composable
fun Featured(m: Manager) {
    LaunchedEffect(Unit) { if (m.featured == null) m.loadFeatured() }
    val featured = m.featured
    val mod = featured?.mod ?: Mod(MAP_ID, "SP Interactive Map", "Ovolya", "")
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        onClick = { m.open(mod) }) {
        Column {
            Cover(mod, Modifier.fillMaxWidth().heightIn(max = 235.dp).aspectRatio(2.15f))
            Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Android, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                    Text(if (featured?.download == null) "Featured" else "Android download",
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Text(mod.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Hint("By ${mod.author}" + (featured?.download?.let { "  ·  ${it.label}" } ?: ""))
                Text("Track chests, puzzles and collectibles on the map and minimap.",
                    style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(1.dp))
                Button(onClick = { m.open(mod) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("View mod")
                }
            }
        }
    }
}

@Composable
fun LibraryPage(m: Manager, connect: () -> Unit, keyboardOpen: Boolean, compact: Boolean) {
    val grid = m.options.libraryGrid
    val query = m.libraryQuery
    val state = rememberLazyGridState()
    val focus = LocalFocusManager.current
    val results = remember(m.mods, query, m.favorites, m.updates) {
        query.select(m.mods, m.favorites, m.updates.keys)
    }
    var highlighted by remember { mutableStateOf<Int?>(null) }
    val target = m.focusMod
    LaunchedEffect(target) {
        if (target == null) return@LaunchedEffect
        focus.clearFocus()
        val index = results.indexOfFirst { it.mod.id == target }
        if (index < 0) state.scrollToItem(0)
        else {
            // The controls occupy one full row. Keep them visible if the mod already fits.
            val layout = state.layoutInfo
            if (layout.visibleItemsInfo.none {
                it.key == target && it.offset.y >= 0 && it.offset.y + it.size.height <= layout.viewportEndOffset
            }) state.scrollToItem(index + 1)
            highlighted = target
        }
        m.focusMod = null
    }
    LaunchedEffect(highlighted) {
        if (highlighted != null) {
            delay(2000)
            highlighted = null
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) m.importMod(uri)
    }
    Box(Modifier.widthIn(max = 920.dp).fillMaxSize()) {
        BrowseGrid(grid, state, launch = true) {
            fullRow("library-controls") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SearchBarRow(m, library = true) {
                        FilledTonalIconButton(onClick = {
                            focus.clearFocus()
                            if (m.ready) picker.launch(arrayOf("*/*")) else connect()
                        }, enabled = m.busy == null) { Icon(Icons.Outlined.Add, "Import ZIP or PAK") }
                    }
                    ProfileTabs(m, connect)
                }
            }
            if (m.mods.isEmpty()) {
                fullRow("get-started") {
                    Panel {
                        Text("No mods yet", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Hint("Browse GameBanana or import a ZIP or PAK with +. Downloads use the active profile.")
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { m.page = Page.Browse }) {
                                Text(if (compact) "Browse" else "Browse GameBanana")
                            }
                            if (!m.ready) TextButton(onClick = connect) { Text("Connect") }
                        }
                    }
                }
                fullRow("featured") { Featured(m) }
            } else if (results.isEmpty()) {
                fullRow("empty") {
                    when {
                        query.filter == LibraryFilter.Updates && m.updates.isEmpty() -> {
                            EmptyResults(Icons.Outlined.SystemUpdateAlt, "No updates listed",
                                "Check your installed mods for new downloads.", "Go to updates") { m.page = Page.Updates }
                        }
                        else -> EmptyResults(Icons.Outlined.SearchOff, "No matching mods",
                            "Try another search or show all mods.", "Clear filters") {
                            focus.clearFocus()
                            m.libraryQuery = LibraryQuery(sort = query.sort)
                        }
                    }
                }
            } else {
                items(results, key = { it.mod.id }) { item ->
                    LibraryCard(m, item, grid, compact, highlighted == item.mod.id, connect)
                }
                fullRow("library-note") {
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Hint(when {
                            !m.ready -> "Showing saved status. Reconnect to check installed files."
                            m.gameRunning -> "New downloads stay off while Silver Palace is running."
                            else -> "Switch a mod off to keep it in your library without loading it in game."
                        })
                    }
                }
            }
        }
        if (!keyboardOpen && m.busy == null && (m.ready || m.mods.isNotEmpty())) Box(Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            LaunchControls(m, connect)
        }
    }
}

@Composable
private fun LibraryCard(m: Manager, item: Installed, grid: Boolean, compact: Boolean,
                        highlighted: Boolean, connect: () -> Unit) {
    val mod = item.mod
    var togglePrompt by remember(item) { mutableStateOf(false) }
    var confirm by remember(item) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(
        if (highlighted) colors.primaryContainer else colors.surfaceContainer, label = "Selected mod")
    val focus = LocalFocusManager.current
    fun open() { focus.clearFocus(); m.open(mod) }
    val toggle: @Composable () -> Unit = {
        Switch(checked = item.enabled, enabled = !item.conflict && m.busy == null,
            onCheckedChange = {
                when {
                    !m.ready -> connect()
                    m.gameRunning -> { m.problem = CLOSE_GAME; m.checkNow() }
                    m.options.confirmToggle -> togglePrompt = true
                    else -> m.change(item)
                }
            },
            modifier = Modifier.semantics { contentDescription = "Enable ${mod.title}" })
    }
    val menu: @Composable () -> Unit = {
        LibraryMenu(m, item, ::open) { if (m.ready) confirm = true else connect() }
    }
    Surface(onClick = ::open, shape = RoundedCornerShape(20.dp), color = background) {
        Column {
            if (grid) {
                val date = when {
                    item.installedAt == 0L -> ""
                    android.text.format.DateUtils.isToday(item.installedAt) -> "Today"
                    else -> android.text.format.DateUtils.formatDateTime(LocalContext.current, item.installedAt,
                        android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_ABBREV_MONTH or
                            android.text.format.DateUtils.FORMAT_NO_YEAR)
                }
                val size = android.text.format.Formatter.formatShortFileSize(LocalContext.current, item.file.size)
                Box(Modifier.fillMaxWidth().aspectRatio(0.72f)) {
                    Cover(mod, Modifier.matchParentSize())
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                        Color(0x800D0B19), Color.Transparent, Color(0xE6090812), Color(0xFA090812)))))
                    Row(Modifier.fillMaxWidth().padding(start = 9.dp, end = 7.dp, top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            Surface(shape = RoundedCornerShape(12.dp), color = Color(0xCC181623)) {
                                Text(item.category, Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelSmall, color = Color.White,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        toggle()
                    }
                    CompositionLocalProvider(LocalContentColor provides Color.White) {
                        Column(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 10.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) {
                                    when {
                                        item.conflict -> Caption("Conflict", Icons.Outlined.Warning, Color(0xFFFFB4AB))
                                        mod.id in m.updates -> Caption("Update", Icons.Outlined.SystemUpdateAlt, Color(0xFFFFD69A))
                                        highlighted -> Caption("Selected", Icons.Outlined.Check, Color.White)
                                        mod.id in m.favorites -> Icon(Icons.Outlined.Favorite, "Favorite", tint = Color(0xFFFFB3C4))
                                    }
                                }
                                menu()
                            }
                            Text(mod.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(listOf(item.character, size, date).filter { it.isNotBlank() }.joinToString(" · "),
                                color = Color(0xFFDBD7EE), style = MaterialTheme.typography.labelSmall,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else Row(Modifier.fillMaxWidth().padding(start = 10.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Cover(mod, Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)))
                Column(Modifier.weight(1f).padding(start = 11.dp, end = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    LibraryInfo(m, item, grid)
                }
                if (compact) Column(Modifier.padding(end = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    toggle()
                    menu()
                } else {
                    toggle()
                    menu()
                }
            }
            if (item.conflict) Text("Check ${item.name} and its companion files. The game folder differs from your saved copy.",
                Modifier.padding(12.dp), color = colors.error, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (togglePrompt) {
        val action = if (item.enabled) "Disable" else "Enable"
        AlertDialog(onDismissRequest = { togglePrompt = false },
            title = { Text("$action ${mod.title}?") },
            text = { Text("This changes the game files. The mod will stay in your library.") },
            confirmButton = { TextButton(onClick = { togglePrompt = false; m.change(item) }) { Text(action) } },
            dismissButton = { TextButton(onClick = { togglePrompt = false }) { Text("Cancel") } })
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Remove ${mod.title}?") },
        text = { Text("This removes the files from Silver Palace and every profile. Keep your own copy of local imports.") },
        confirmButton = { TextButton(onClick = { confirm = false; m.change(item, true) }) { Text("Remove") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
}

@Composable
private fun LibraryInfo(m: Manager, item: Installed, grid: Boolean) {
    val mod = item.mod
    val colors = MaterialTheme.colorScheme
    val group = item.character.ifBlank { mod.author }
    val size = android.text.format.Formatter.formatShortFileSize(LocalContext.current, item.file.size)
    ModTitle(mod.title, grid)
    Caption("$group  ·  $size", if (!grid && mod.id in m.favorites) Icons.Outlined.Favorite else null)
    when {
        item.conflict -> Caption("File conflict", Icons.Outlined.Warning, colors.error)
        mod.id in m.updates -> Caption("Update available", Icons.Outlined.SystemUpdateAlt, colors.primary)
        item.file.confirmedOnAndroid(mod.id) -> Caption("Tested", Icons.Outlined.Verified, colors.primary)
        item.experimental -> Caption("Experimental", Icons.Outlined.Science, colors.tertiary)
        else -> Caption(item.file.label, Icons.Outlined.Android)
    }
}

@Composable
private fun LibraryMenu(m: Manager, item: Installed, open: () -> Unit, remove: () -> Unit) {
    val mod = item.mod
    val favorite = mod.id in m.favorites
    var show by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { show = true }) { Icon(Icons.Outlined.MoreVert, "Manage ${mod.title}") }
        DropdownMenu(expanded = show, onDismissRequest = { show = false }) {
            DropdownMenuItem(text = { Text("Mod details") }, leadingIcon = { Icon(Icons.Outlined.Info, null) },
                onClick = { show = false; open() })
            DropdownMenuItem(text = { Text(if (favorite) "Remove from favorites" else "Add to favorites") },
                leadingIcon = { Icon(if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, null) },
                onClick = { show = false; m.favorite(mod.id) })
            DropdownMenuItem(text = { Text("Remove mod") }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) },
                enabled = !item.conflict && m.busy == null, onClick = { show = false; remove() })
        }
    }
}
