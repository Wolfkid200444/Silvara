package io.github.silvara

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

@Composable
fun Cover(mod: Mod, modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        Icon(if (mod.id == MAP_ID) Icons.Outlined.Map else Icons.Outlined.Extension,
            null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        if (mod.image.isNotBlank()) AsyncImage(model = mod.image, contentDescription = null,
            contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
    }
}

@Composable
fun LibraryPage(m: Manager, connect: () -> Unit) {
    val context = LocalContext.current
    val active = m.mods.count { it.enabled }
    val count = m.mods.size
    val running = m.ready && m.gameRunning
    var stopPrompt by remember { mutableStateOf(false) }
    val loadout = when {
        !m.ready -> "Folder access needed"
        count == 0 -> "No mods installed"
        count == 1 -> if (active == 1) "1 mod enabled" else "1 mod disabled"
        else -> "$active of $count mods enabled"
    }
    Palace("Silver Palace", if (running) "Game running · $active enabled" else loadout) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (!m.ready) connect()
                else context.launchApp(GAME, "https://play.google.com/store/apps/details?id=$GAME")
            }, enabled = m.busy == null, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                Icon(if (m.ready) Icons.Outlined.PlayArrow else Icons.Outlined.Link, null, Modifier.size(19.dp))
                Spacer(Modifier.width(4.dp))
                Text(when { !m.ready -> "Connect"; running -> "Return to game"; else -> "Launch game" })
            }
            if (running) OutlinedButton(onClick = { stopPrompt = true }, enabled = m.busy == null,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                Icon(Icons.Outlined.StopCircle, null, Modifier.size(18.dp))
                Spacer(Modifier.width(5.dp))
                Text("Stop game")
            }
        }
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
    if (running) Hint("New downloads stay switched off until you close the game and enable them.")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Heading("My mods")
        TextButton(onClick = { m.page = Page.Discover }) {
            Icon(Icons.Outlined.Add, null, Modifier.size(19.dp))
            Spacer(Modifier.width(5.dp))
            Text("Add mods")
        }
    }
    if (count == 0) {
        Hint("Start with a mod that has an Android download.")
        Featured(m)
    } else {
        m.mods.forEach { item -> key(item.mod.id) { ModCard(m, item, connect) } }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Hint(if (m.ready) "Close Silver Palace before changing mods. Disabled mods stay in your library."
                else "Showing saved status. Reconnect to check installed files.")
        }
    }
}

@Composable
private fun ModCard(m: Manager, item: Installed, connect: () -> Unit) {
    var togglePrompt by remember(item.enabled) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val mod = item.mod
    val update = m.updates[mod.id]
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            Box(Modifier.clickable { m.open(mod) }) {
                Cover(mod, Modifier.fillMaxWidth().heightIn(max = 235.dp).aspectRatio(2.3f))
                Surface(Modifier.padding(12.dp), shape = RoundedCornerShape(20.dp), color = Color(0xE5122226)) {
                    Row(Modifier.padding(horizontal = 11.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        val color = if (item.enabled) Color(0xFF8FEDD9) else Color(0xFFD9E4E4)
                        Box(Modifier.size(7.dp).background(color, RoundedCornerShape(10.dp)))
                        Spacer(Modifier.width(6.dp))
                        Text(when { item.conflict -> "Conflict"; item.enabled -> "Enabled"; else -> "Disabled" },
                            color = color, style = MaterialTheme.typography.labelMedium)
                    }
                }
                FilledIconButton(onClick = { menu = true }, modifier = Modifier.align(Alignment.TopEnd).padding(5.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xD9122226), contentColor = Color.White)) {
                    Icon(Icons.Outlined.MoreVert, "Manage ${mod.title}")
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Mod details") }, onClick = { menu = false; m.open(mod) })
                        DropdownMenuItem(text = { Text("Remove mod") }, enabled = !item.conflict && m.busy == null,
                            onClick = { menu = false; if (m.ready) confirm = true else connect() })
                    }
                }
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { m.open(mod) }) {
                    Text(mod.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(3.dp))
                    Hint(when {
                        item.conflict -> "Files changed outside Silvara"
                        item.file.confirmedOnAndroid(mod.id) && item.character.isNotBlank() ->
                            "${item.character}  ·  Confirmed on Android"
                        item.experimental -> "${item.character}  ·  Experimental"
                        else -> "${mod.author}  ·  ${item.file.label}"
                    })
                }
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
            if (item.conflict) Text("A different PAK uses ${item.name}. Move it before making changes.",
                Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            if (update != null) TextButton(onClick = { m.open(mod) }, modifier = Modifier.padding(start = 8.dp)) {
                Text("Update available · ${update.download?.label}")
            }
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
        text = { Text("This removes its files from Silver Palace and your library. You can download it again from GameBanana.") },
        confirmButton = { TextButton(onClick = { confirm = false; m.change(item, true) }) { Text("Remove") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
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
