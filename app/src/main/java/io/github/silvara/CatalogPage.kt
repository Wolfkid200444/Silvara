package io.github.silvara

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.font.FontWeight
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
        m.listings.filter { it.character.isNotBlank() }.distinctBy { it.character }.sortedBy { it.character }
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
                SearchBarRow(m, library = false) {
                    FilledTonalIconButton(onClick = { m.loadCatalog(force = true) }, enabled = !m.loadingCatalog) {
                        Icon(Icons.Outlined.Refresh, "Refresh GameBanana")
                    }
                }
                if (characters.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf(null) + characters, key = { it?.character.orEmpty() }) { listing ->
                            val name = listing?.character.orEmpty()
                            val selected = name == query.character
                            val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            Column(Modifier.width(64.dp).clip(RoundedCornerShape(14.dp)).clickable {
                                focus.clearFocus()
                                val filter = if (name.isNotEmpty() && query.filter in listOf(CatalogFilter.Gameplay,
                                    CatalogFilter.Other)) CatalogFilter.All else query.filter
                                m.catalogQuery = query.copy(character = name, filter = filter)
                            }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                val shape = RoundedCornerShape(16.dp)
                                Box(Modifier.size(50.dp).border(2.dp, color, shape).padding(4.dp)
                                    .clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                    if (listing != null) Cover(listing.mod, Modifier.fillMaxSize())
                                    else Icon(Icons.Outlined.Apps, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(name.ifBlank { "All" }, style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = if (selected) color else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                FilterStrip(CatalogFilter.entries, query.filter, { it.label }) {
                    val clear = it in listOf(CatalogFilter.Other, CatalogFilter.Gameplay, CatalogFilter.All)
                    m.catalogQuery = query.copy(filter = it, character = if (clear) "" else query.character)
                }
                Caption("GameBanana  ·  ${results.size} mods  ·  ${query.sort.label}")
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
        } else Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(mod, Modifier.size(width = 90.dp, height = 112.dp).clip(RoundedCornerShape(14.dp)))
            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(mod.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Caption("by ${mod.author}  ·  ${entry.group}")
                val date = android.text.format.DateUtils.getRelativeTimeSpanString(entry.added * 1000,
                    System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS)
                Caption("${entry.likes}  ·  $date", Icons.Outlined.ThumbUp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        if (inLibrary == null) FileStatus(m.availability[mod.id]) else Caption(inLibrary)
                    }
                    FilledTonalButton(onClick = open, contentPadding = PaddingValues(horizontal = 12.dp)) {
                        Text(when {
                            mod.id in m.updates -> "Update"
                            item != null -> "Open"
                            m.availability[mod.id] == Availability.Unavailable -> "Details"
                            m.availability[mod.id] == null -> "View"
                            else -> "Install"
                        })
                    }
                }
            }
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
        Availability.Variants -> Caption("Variants", Icons.Outlined.Layers)
        Availability.Tested -> Caption("Tested", Icons.Outlined.Verified, colors.primary)
        Availability.Android -> Caption("Android file", Icons.Outlined.Android, colors.primary)
        Availability.Experimental -> Caption("Experimental", Icons.Outlined.Science, colors.tertiary)
        Availability.Unavailable -> Caption("No eligible file", Icons.Outlined.Block)
        null -> Caption("Unverified", Icons.AutoMirrored.Outlined.HelpOutline)
    }
}
