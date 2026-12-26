package io.github.silvara

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun CatalogPage(m: Manager) {
    LaunchedEffect(Unit) { m.loadCatalog() }
    val query = m.catalogQuery
    val grid = m.options.catalogGrid
    val state = rememberLazyGridState()
    val focus = LocalFocusManager.current
    val results = remember(m.listings, query, m.favorites, m.availability) {
        query.select(m.listings, m.favorites, m.availability)
    }
    val installed = remember(m.mods) { m.mods.associateBy { it.mod.id } }
    val characters = remember(m.listings) {
        m.listings.map { it.character }.filter(String::isNotBlank).distinct().sorted()
    }
    val id = submissionId(query.text)
    val direct = id != null && m.listings.none { it.mod.id == id }
    val tested = query.filter == CatalogFilter.Tested
    val error = when {
        m.catalogError.isNotBlank() -> m.catalogError
        tested && m.reportError -> "Couldn’t verify all tested downloads."
        else -> ""
    }
    fun reset() {
        focus.clearFocus()
        m.catalogQuery = CatalogQuery(sort = query.sort)
    }

    BrowseGrid(grid, state) {
        fullRow("catalog-controls") {
            Column {
                BrowseBar("Catalog", CatalogSort.entries, query.sort, { it.label },
                    { m.catalogQuery = query.copy(sort = it) }, grid,
                    { m.configure(m.options.copy(catalogGrid = !grid)) }) {
                    IconButton(onClick = { m.loadCatalog(force = true) }, enabled = !m.loadingCatalog) {
                        Icon(Icons.Outlined.Refresh, "Refresh catalog")
                    }
                }
                Spacer(Modifier.height(6.dp))
                QueryField(query.text, "Mod, creator, ID or link") { m.catalogQuery = query.copy(text = it) }
                Spacer(Modifier.height(4.dp))
                FilterStrip(CatalogFilter.entries, query.filter, { it.label }) {
                    m.catalogQuery = query.copy(filter = it, character = "")
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val count = if (results.size == 1) "1 mod" else "${results.size} mods"
                    Box(Modifier.weight(1f)) {
                        Caption("$count  ·  ${query.sort.label}")
                    }
                    if (query.filter == CatalogFilter.Skins) {
                        CharacterMenu(query.character, characters) { m.catalogQuery = query.copy(character = it) }
                    } else Caption("GameBanana")
                }
                if (tested) {
                    Spacer(Modifier.height(6.dp))
                    Hint("Only downloads confirmed in game on Android.")
                }
                if (m.loadingCatalog) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                if (error.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Hint(error) }
                        TextButton(onClick = { m.loadCatalog(force = true) }, enabled = !m.loadingCatalog) {
                            Text("Retry")
                        }
                    }
                }
            }
        }
        if (direct) {
            fullRow("open-id") {
                FilledTonalButton(onClick = { focus.clearFocus(); m.openId(id) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Look up GameBanana #$id")
                }
            }
        } else if (results.isEmpty() && !m.loadingCatalog && error.isEmpty()) {
            fullRow("empty") {
                if (query.filter == CatalogFilter.Favorites && m.favorites.isEmpty()) {
                    EmptyResults(Icons.Outlined.FavoriteBorder, "No favorites yet",
                        "Tap the heart on any mod to save it here.", "Browse all mods", ::reset)
                } else {
                    EmptyResults(Icons.Outlined.SearchOff, "No matching mods",
                        "Try a different name, creator or character.", "Clear filters", ::reset)
                }
            }
        }
        items(results, key = { it.mod.id }) { listing ->
            CatalogCard(m, listing, grid, installed[listing.mod.id]) {
                focus.clearFocus()
                m.open(listing.mod)
            }
        }
    }
}

@Composable
private fun CharacterMenu(selected: String, characters: List<String>, choose: (String) -> Unit) {
    var show by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { show = true }) {
            Text(selected.ifBlank { "All characters" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Outlined.ArrowDropDown, null)
        }
        DropdownMenu(expanded = show, onDismissRequest = { show = false }) {
            for (name in listOf("") + characters) {
                DropdownMenuItem(text = { Text(name.ifBlank { "All characters" }) },
                    trailingIcon = { if (name == selected) Icon(Icons.Outlined.Check, "Selected") },
                    onClick = { show = false; choose(name) })
            }
        }
    }
}

@Composable
private fun CatalogCard(m: Manager, entry: Listing, grid: Boolean, item: Installed?, open: () -> Unit) {
    val mod = entry.mod
    val inLibrary = when {
        mod.id in m.updates -> "Update"
        item == null -> null
        item.conflict -> "Conflict"
        item.enabled -> "Enabled"
        else -> "In library"
    }
    Surface(onClick = open, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        if (grid) Column {
            Box {
                Cover(mod, Modifier.fillMaxWidth().aspectRatio(1.48f))
                Box(Modifier.align(Alignment.TopEnd).padding(2.dp)) {
                    FavoriteButton(m, mod, overlay = true)
                }
                if (inLibrary != null) Surface(modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                    shape = CircleShape, color = Color(0xDE0B171B)) {
                    Text(inLibrary, Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium, color = Color.White)
                }
            }
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ListingInfo(entry)
                ModTitle(mod.title, true)
                Caption(mod.author)
                FileStatus(m.availability[mod.id])
            }
        } else Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Cover(mod, Modifier.size(width = 86.dp, height = 94.dp).clip(RoundedCornerShape(13.dp)))
            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                ListingInfo(entry)
                ModTitle(mod.title, false)
                Caption(if (inLibrary == null) mod.author else "$inLibrary  ·  ${mod.author}")
                FileStatus(m.availability[mod.id])
            }
            FavoriteButton(m, mod)
        }
    }
}

@Composable
private fun ListingInfo(entry: Listing) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.weight(1f)) {
            Caption(entry.group, color = MaterialTheme.colorScheme.primary)
        }
        Caption(entry.likes.toString(), Icons.Outlined.ThumbUp)
    }
}

@Composable
private fun FileStatus(status: Availability?) {
    val colors = MaterialTheme.colorScheme
    when (status) {
        Availability.Tested -> Caption("Tested", Icons.Outlined.Verified, colors.primary)
        Availability.Android -> Caption("Android file", Icons.Outlined.Android, colors.primary)
        Availability.Experimental -> Caption("Experimental", Icons.Outlined.Science, colors.tertiary)
        Availability.Unavailable -> Caption("No eligible file", Icons.Outlined.Block)
        null -> Caption("Unverified", Icons.AutoMirrored.Outlined.HelpOutline)
    }
}
