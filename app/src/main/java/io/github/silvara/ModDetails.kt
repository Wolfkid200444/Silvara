package io.github.silvara

import android.text.Html
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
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
    var choice by remember(m.detail) { mutableStateOf<Download?>(null) }
    val profile = m.detail?.let { detail ->
        val file = choice ?: detail.download
        detail.copy(download = file, experimental = detail.experimental && file?.confirmedOnAndroid(mod.id) != true)
    }
    val dismiss = { m.selected = null }
    var confirm by remember(mod.id) { mutableStateOf(false) }
    if (confirm && profile != null) AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("Try ${mod.title}?") },
        text = { Text("Android compatibility is unknown. Close Silver Palace before enabling this mod. If the game crashes, return to Silvara and switch this mod off before relaunching. Mods can affect your account or violate game rules.") },
        confirmButton = { TextButton(onClick = { confirm = false; m.install(profile) }) { Text("Try mod") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
    if (confirm) return
    val file = profile?.download
    val current = item != null && file != null && item.file.id == file.id
    val older = item != null && file != null && !current && !file.newerThan(item.file)
    val saveOnly = item == null && (m.gameRunning || !m.options.autoEnable ||
        profile != null && profile.character.isNotBlank() && m.mods.any { it.character == profile.character && it.enabled })
    ModalBottomSheet(onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val images = profile?.previews.orEmpty()
                .ifEmpty { item?.localPreviews.orEmpty() }
                .ifEmpty { listOfNotNull(mod.image.takeIf { it.isNotBlank() }) }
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
                    Hint(if (mod.local) "Local import" else "By ${mod.author}  ·  GameBanana #${mod.id}")
                }
                if (profile != null || item != null || m.listings.any { it.mod.id == mod.id }) FavoriteButton(m, mod)
            }
            if (item != null) InstalledFiles(item)
            if (item?.readme?.isNotBlank() == true) {
                Panel {
                    Text("Bundled documentation", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    SelectionContainer {
                        Text(item.readme, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (mod.local) {
                Hint("Imported files have no online compatibility report. Enable only files you trust.")
            } else if (profile == null) {
                if (m.detailError.isBlank()) LinearProgressIndicator(Modifier.fillMaxWidth())
                else {
                    Hint(m.detailError)
                    OutlinedButton(onClick = { m.open(mod) }) { Text("Try again") }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((label, number) in listOf("Likes" to profile.likes, "Downloads" to profile.downloads,
                        "Views" to profile.views)) {
                        Surface(Modifier.weight(1f), shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(number.toString(), fontWeight = FontWeight.SemiBold)
                                Caption(label)
                            }
                        }
                    }
                }
                if (profile.variants.size > 1) {
                    Text("Select file to install", style = MaterialTheme.typography.titleMedium)
                    for (variant in profile.variants) {
                        Surface(shape = RoundedCornerShape(16.dp),
                            color = if (file == variant) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer) {
                            Row(Modifier.fillMaxWidth().selectable(file == variant, role = Role.RadioButton,
                                onClick = { choice = variant }).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(variant.name, style = MaterialTheme.typography.titleSmall)
                                    Text("${variant.label} · ${Formatter.formatFileSize(context, variant.size)}",
                                        style = MaterialTheme.typography.bodySmall)
                                }
                                RadioButton(selected = file == variant, onClick = null)
                            }
                        }
                    }
                }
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
                if (file == null && profile.variants.isEmpty()) {
                    Panel {
                        Status(Icons.Outlined.Info, "No eligible download", profile.reason, false)
                    }
                } else if (file != null) {
                    Panel {
                        Status(if (profile.experimental) Icons.Outlined.Science else Icons.Outlined.Android,
                            if (profile.experimental) "Experimental · ${profile.character.ifBlank { profile.category }}" else "Android · ${file.label}",
                            Formatter.formatFileSize(context, file.size), !profile.experimental)
                        if (file.confirmedOnAndroid(mod.id)) {
                            Hint("Confirmed to work on mobile.")
                        }
                        Hint(file.name)
                    }
                    if (older) Hint("This file predates your installed version. Remove the installed mod before changing to this file.")
                    else if (!current) Hint(when {
                        saveOnly -> "This download will stay off in your library until you enable it. Only download mods you trust."
                        else -> "Close the game first. Third-party mods can break after a game update. Only install mods you trust."
                    })
                    if (m.busy != null) Hint("Another operation is in progress. Wait for it to finish.")
                    if (!current) Caption("Profile  ·  ${m.loadouts.active}", Icons.Outlined.Layers)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (!mod.local) FilledTonalButton(onClick = { context.browse(mod.url) }) {
                Text("Web")
                Spacer(Modifier.width(5.dp))
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open GameBanana", Modifier.size(16.dp))
            }
            if (file != null) {
                Button(onClick = {
                    when {
                        current || older -> { dismiss(); m.showInLibrary(mod.id) }
                        !m.ready -> { dismiss(); connect() }
                        profile.experimental -> confirm = true
                        else -> m.install(profile)
                    }
                }, modifier = Modifier.weight(1f).heightIn(min = 52.dp), enabled = m.busy == null) {
                    Text(when {
                        current || older -> "View in Mods"
                        !m.ready -> "Connect to install"
                        item != null -> "Update to ${file.label}"
                        saveOnly -> "Download to Mods"
                        profile.experimental -> if (profile.character.isNotBlank()) "Try experimental skin" else "Try experimental mod"
                        else -> "Download & enable"
                    })
                }
            } else if (item != null && m.page != Page.Mods) {
                Button(onClick = { dismiss(); m.showInLibrary(mod.id) }, modifier = Modifier.weight(1f)) { Text("View in Mods") }
            } else TextButton(onClick = dismiss) { Text("Close") }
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
