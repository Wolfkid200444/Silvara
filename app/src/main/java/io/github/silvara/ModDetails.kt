package io.github.silvara

import android.text.Html
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage

@Composable
fun SearchRow(mod: Mod, info: String, click: () -> Unit) {
    Surface(onClick = click, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Cover(mod, Modifier.size(width = 80.dp, height = 67.dp).clip(RoundedCornerShape(13.dp)))
            Column(Modifier.weight(1f)) {
                Text(mod.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Hint(info)
            }
            Icon(Icons.Outlined.ChevronRight, null)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailSheet(m: Manager, mod: Mod, connect: () -> Unit) {
    val context = LocalContext.current
    val item = m.mods.find { it.mod.id == mod.id }
    val profile = m.detail
    val dismiss = { m.selected = null }
    var confirm by remember(mod.id) { mutableStateOf(false) }
    if (confirm && profile != null) AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("Try ${mod.title}?") },
        text = { Text("Android compatibility is unknown. Close Silver Palace before enabling this mod. If the game crashes, return to Silvara and switch this skin off before relaunching. Mods can affect your account or violate game rules.") },
        confirmButton = { TextButton(onClick = { confirm = false; m.install(profile) }) { Text("Try skin") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
    if (confirm) return
    ModalBottomSheet(onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val images = profile?.previews.orEmpty().ifEmpty { listOfNotNull(mod.image.takeIf { it.isNotBlank() }) }
            val pager = rememberPagerState { images.size }
            if (images.isNotEmpty()) Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)) {
                HorizontalPager(pager, Modifier.fillMaxWidth().height(245.dp)) { index ->
                    SubcomposeAsyncImage(model = images[index], contentDescription = "${mod.title}, preview ${index+1}",
                        contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
                        error = { Box(contentAlignment = Alignment.Center) { Hint("Preview unavailable") } })
                }
                if (images.size > 1) Surface(Modifier.align(Alignment.BottomEnd).padding(9.dp),
                    shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)) {
                    Text("${pager.currentPage + 1} / ${images.size}", Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Heading(mod.title)
                    Hint("By ${mod.author}  ·  GameBanana")
                }
                if (profile != null || item != null || m.listings.any { it.mod.id == mod.id }) FavoriteButton(m, mod)
            }
            if (item != null) InstalledFiles(item)
            if (profile == null) {
                if (m.detailError.isBlank()) LinearProgressIndicator(Modifier.fillMaxWidth())
                else {
                    Hint(m.detailError)
                    OutlinedButton(onClick = { m.open(mod) }) { Text("Try again") }
                }
            } else {
                val file = profile.download
                val summary = remember(profile) {
                    Html.fromHtml(profile.summary, Html.FROM_HTML_MODE_COMPACT).toString().trim()
                }
                if (summary.isNotEmpty()) {
                    var expanded by remember(profile) { mutableStateOf(false) }
                    var long by remember(profile) { mutableStateOf(false) }
                    Column {
                        Text(summary, style = MaterialTheme.typography.bodyMedium,
                            maxLines = if (expanded) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis,
                            onTextLayout = { if (!expanded) long = it.hasVisualOverflow })
                        if (long) TextButton(onClick = { expanded = !expanded }) {
                            Text(if (expanded) "Show less" else "Read more")
                        }
                    }
                }
                if (file == null) {
                    Panel {
                        Status(Icons.Outlined.Info, "No eligible download", profile.reason, false)
                    }
                } else {
                    val current = item != null && !file.newerThan(item.file)
                    Panel {
                        Status(if (profile.experimental) Icons.Outlined.Science else Icons.Outlined.Android,
                            if (profile.experimental) "Experimental · ${profile.character}" else "Android · ${file.label}",
                            Formatter.formatFileSize(context, file.size), !profile.experimental)
                        if (file.confirmedOnAndroid(mod.id)) {
                            Hint(if (mod.id == ASHLEY_ID) "Confirmed on Galaxy Z Fold6. Ashley wears the Assistant outfit in combat."
                                else "Confirmed in game on Galaxy Z Fold6.")
                        }
                        Hint(file.name)
                    }
                    val saveOnly = item == null && (m.gameRunning || !m.options.autoEnable ||
                        profile.character.isNotBlank() && m.mods.any { it.character == profile.character && it.enabled })
                    if (!current) Hint(when {
                        saveOnly -> "This download will stay off in your library until you enable it. Only download mods you trust."
                        else -> "Close the game first. Third-party mods can break after a game update. Only install mods you trust."
                    })
                    if (m.busy != null) Hint("Another operation is in progress. Wait for it to finish.")
                    Button(onClick = {
                        when {
                            current -> { dismiss(); m.showInLibrary(mod.id) }
                            !m.ready -> { dismiss(); connect() }
                            profile.experimental -> confirm = true
                            else -> m.install(profile)
                        }
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = m.busy == null) {
                        Icon(if (current) Icons.Outlined.Widgets else Icons.Outlined.Download, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(when {
                            current -> "View in library"
                            !m.ready -> "Connect to install"
                            item != null -> "Update to ${file.label}"
                            saveOnly -> "Download to library"
                            profile.experimental -> "Try experimental skin"
                            else -> "Install mod"
                        })
                    }
                }
            }
            if (item != null && profile?.download == null && m.page != Page.Library) {
                FilledTonalButton(onClick = { dismiss(); m.showInLibrary(mod.id) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("View in library")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { context.browse(mod.url) }) {
                    Text("GameBanana")
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp))
                }
                TextButton(onClick = dismiss) { Text("Close") }
            }
        }
    }
}

@Composable
private fun InstalledFiles(item: Installed) {
    val context = LocalContext.current
    var expanded by remember(item) { mutableStateOf(false) }
    val state = when {
        item.conflict -> "File conflict"
        item.enabled -> "Enabled"
        else -> "Disabled"
    }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.FolderOpen, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    Text("In library  ·  $state", style = MaterialTheme.typography.titleSmall)
                    Caption("${item.file.label}  ·  ${if (item.hashes.size == 1) "1 file" else "${item.hashes.size} files"}")
                }
                if (expanded) Icon(Icons.Outlined.ExpandLess, "Hide installed files")
                else Icon(Icons.Outlined.ExpandMore, "Show installed files")
            }
            if (expanded) Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalDivider()
                Hint("Download  ·  ${Formatter.formatFileSize(context, item.file.size)}")
                SelectionContainer {
                    Text(item.file.name, style = MaterialTheme.typography.bodyMedium)
                }
                Hint(if (item.enabled) "Game files" else "Library files")
                SelectionContainer {
                    Text(item.hashes.keys.sorted().joinToString("\n"), style = MaterialTheme.typography.bodyMedium)
                }
                if (item.file.confirmedOnAndroid(item.mod.id)) {
                    Caption("Tested on Android", Icons.Outlined.Verified, MaterialTheme.colorScheme.primary)
                } else if (item.experimental) Caption("Experimental", Icons.Outlined.Science, MaterialTheme.colorScheme.tertiary)
            }
        }
    }
}
