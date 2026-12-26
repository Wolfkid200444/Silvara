package io.github.silvara

import android.text.Html
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun Discover(m: Manager) {
    val focus = LocalFocusManager.current
    fun search() { focus.clearFocus(); m.search() }
    LaunchedEffect(Unit) {
        if (m.results == null && !m.searching) m.search()
    }
    Heading("Discover")
    OutlinedTextField(value = m.query, onValueChange = { m.query = it.take(180) }, singleLine = true,
        placeholder = { Text("Mod name, ID or link") }, modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        leadingIcon = { IconButton(onClick = ::search) { Icon(Icons.Outlined.Search, "Search GameBanana") } },
        trailingIcon = {
            if (m.query.isNotEmpty()) IconButton(onClick = { m.query = ""; search() }) {
                Icon(Icons.Outlined.Close, "Clear search")
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { search() }))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        for ((id, label) in listOf(0 to "Android", SKINS to "Skins", CINDERELLA to "Cinderella")) {
            FilterChip(selected = m.category == id && m.query.isEmpty(), onClick = {
                focus.clearFocus()
                m.browse(id)
            }, label = { Text(label) })
        }
    }
    if (m.category != 0) {
        var show by remember { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()) {
            Text("Character skins", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Box {
                TextButton(onClick = { show = true }) {
                    Text(m.characters[m.category] ?: "Character")
                    Icon(Icons.Outlined.ArrowDropDown, null)
                }
                DropdownMenu(expanded = show, onDismissRequest = { show = false }) {
                    m.characters.forEach { (id, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { show = false; m.browse(id) })
                    }
                }
            }
        }
        Hint("These GameBanana skins may be made for PC. Try one at a time and disable it if the game won’t load.")
        if (m.category == CINDERELLA) {
            val ashley = m.ashley?.mod ?: m.results?.find { it.id == ASHLEY_ID }
            if (ashley != null) {
                val tested = m.ashley?.download?.confirmedOnAndroid(ASHLEY_ID) == true
                SearchRow(ashley, if (tested) "Combat outfit · Confirmed on Android" else "Ashley · Default combat outfit") {
                    m.open(ashley)
                }
            }
        }
    } else if (m.query.isBlank()) {
        Featured(m)
    } else Hint("Search all Silver Palace mods on GameBanana. Open a result to check its files.")
    if (m.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (m.searchError.isNotEmpty()) {
        Hint(m.searchError)
        OutlinedButton(onClick = ::search) { Text("Retry search") }
    }
    m.results?.let { list ->
        val results = list.filter { (it.id != MAP_ID || m.query.isNotBlank()) &&
            (it.id != ASHLEY_ID || m.category != CINDERELLA) }
        if (results.isNotEmpty()) {
            Text(when {
                m.category != 0 -> "More skins"
                m.query.isBlank() -> "Also mentions Android"
                else -> "Search results"
            },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            results.forEach { mod ->
                SearchRow(mod, m.mods.find { it.mod.id == mod.id }?.let { "Installed · ${it.file.label}" }
                    ?: mod.author) { m.open(mod) }
            }
        } else if (m.query.isNotBlank()) Hint("No matches. Try a GameBanana mod ID or link.")
        if (m.more) OutlinedButton(onClick = { m.search(append = true) }, modifier = Modifier.fillMaxWidth()) {
            Text("Load more skins")
        }
    }
}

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
            val images = profile?.previews.orEmpty().ifEmpty { listOf(mod.image) }
            val pager = rememberPagerState { images.size }
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)) {
                HorizontalPager(pager, Modifier.fillMaxWidth().height(245.dp)) { index ->
                    AsyncImage(model = images[index], contentDescription = "${mod.title}, preview ${index+1}",
                        contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                }
                if (images.size > 1) Surface(Modifier.align(Alignment.BottomEnd).padding(9.dp),
                    shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)) {
                    Text("${pager.currentPage + 1} / ${images.size}", Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium)
                }
            }
            Column {
                Heading(mod.title)
                Hint("By ${mod.author}  ·  GameBanana")
            }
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
                if (summary.isNotEmpty()) Text(summary, style = MaterialTheme.typography.bodyMedium,
                    maxLines = 7, overflow = TextOverflow.Ellipsis)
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
                            current -> { dismiss(); m.page = Page.Library }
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
