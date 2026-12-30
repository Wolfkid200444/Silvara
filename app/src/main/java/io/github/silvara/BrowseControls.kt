package io.github.silvara

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun BrowseGrid(grid: Boolean, state: LazyGridState, launch: Boolean = false, content: LazyGridScope.() -> Unit) {
    val scope = rememberCoroutineScope()
    val awayFromTop by remember(state) { derivedStateOf { state.firstVisibleItemIndex > 4 } }
    Box(Modifier.widthIn(max = 920.dp).fillMaxSize()) {
        val minCell = 138.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        LazyVerticalGrid(columns = if (grid) GridCells.Adaptive(minCell) else GridCells.Fixed(1),
            state = state, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = if (launch) 104.dp else 72.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
        if (awayFromTop) SmallFloatingActionButton(
            onClick = { scope.launch { state.animateScrollToItem(0) } },
            modifier = Modifier.align(if (launch) Alignment.BottomStart else Alignment.BottomEnd).padding(16.dp),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            shape = CircleShape
        ) { Icon(Icons.Outlined.ArrowUpward, "Back to top") }
    }
}

fun LazyGridScope.fullRow(key: String, body: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = key) { body() }
}

@Composable
fun SearchBarRow(m: Manager, library: Boolean, action: @Composable () -> Unit) {
    val focus = LocalFocusManager.current
    var filters by remember { mutableStateOf(false) }
    val local = m.libraryQuery
    val remote = m.catalogQuery
    val value = if (library) local.text else remote.text
    val active = if (library) local != LibraryQuery(text = value) else remote != CatalogQuery(text = value)
    fun change(text: String) {
        if (library) m.libraryQuery = local.copy(text = text.take(180))
        else m.catalogQuery = remote.copy(text = text.take(180))
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextField(value = value, onValueChange = ::change, singleLine = true,
            placeholder = { Text(if (library) "Search mods…" else "Search GameBanana",
                maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.weight(1f), shape = CircleShape,
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (value.isNotEmpty()) IconButton(onClick = { change("") }) {
                        Icon(Icons.Outlined.Close, "Clear search")
                    }
                    FilledTonalButton(onClick = { focus.clearFocus(); filters = true },
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.padding(end = 8.dp)) {
                        BadgedBox(badge = { if (active) Badge() }) {
                            Icon(Icons.Outlined.Tune, "Filter and sort", Modifier.size(19.dp))
                        }
                        if (value.isEmpty() && LocalDensity.current.fontScale <= 1.2f) {
                            Spacer(Modifier.width(6.dp))
                            Text("Filter")
                        }
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }))
        action()
    }
    if (filters) FilterSheet(m, library) { filters = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: String, values: List<T>, selected: T, label: (T) -> String, select: (T) -> Unit) {
    if (values.size < 2) return
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { option ->
            FilterChip(selected = option == selected, onClick = { select(option) },
                label = { Text(label(option)) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(m: Manager, library: Boolean, dismiss: () -> Unit) {
    var local by remember { mutableStateOf(m.libraryQuery) }
    var remote by remember { mutableStateOf(m.catalogQuery) }
    val grid = if (library) m.options.libraryGrid else m.options.catalogGrid
    val characterNames = remember(library, m.mods, m.listings, m.allCharacters) {
        val base = if (library) m.mods.map { it.character } else (m.allCharacters + m.listings.map { it.character })
        (listOf("") + base.filter { it.isNotBlank() }).distinct().sorted()
    }
    val characterArt = remember(m.listings, m.mods) {
        buildMap<String, Mod> {
            m.listings.forEach { if (it.character.isNotBlank()) putIfAbsent(it.character, it.mod) }
            m.mods.forEach { if (it.character.isNotBlank()) putIfAbsent(it.character, it.mod) }
        }
    }
    val count = if (library) local.select(m.mods, m.favorites, m.updates.keys).size
        else remote.select(m.listings, m.favorites, m.availability).size
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Heading("Filter & sort") }
                TextButton(onClick = {
                    local = LibraryQuery(text = local.text)
                    remote = CatalogQuery(text = remote.text)
                }) { Text("Reset all") }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (library) {
                    Choices("Sort by", LibrarySort.entries, local.sort, { it.label }) { local = local.copy(sort = it) }
                    Choices("Category", (listOf("") + m.mods.map { it.category }).distinct().sorted(),
                        local.category, { it.ifBlank { "All" } }) { local = local.copy(category = it) }
                } else {
                    Choices("Sort by", CatalogSort.entries, remote.sort, { it.label }) { remote = remote.copy(sort = it) }
                    Choices("Category", CatalogFilter.entries, remote.filter, { it.label }) {
                        remote = remote.copy(filter = it)
                    }
                }
                if (characterNames.size >= 2) {
                    val selectedChar = if (library) local.character else remote.character
                    Text("Character", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(characterNames, key = { it }) { name ->
                            val selected = name == selectedChar
                            val borderColor = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            val art = characterArt[name]
                            Column(
                                Modifier.width(64.dp).clip(RoundedCornerShape(14.dp)).clickable {
                                    if (library) local = local.copy(character = name)
                                    else {
                                        val filter = if (name.isNotEmpty() && remote.filter in listOf(CatalogFilter.Gameplay,
                                            CatalogFilter.Other)) CatalogFilter.All else remote.filter
                                        remote = remote.copy(character = name, filter = filter)
                                    }
                                }.padding(vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val shape = RoundedCornerShape(16.dp)
                                Box(Modifier.size(50.dp).border(2.dp, borderColor, shape).padding(3.dp)
                                    .clip(RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                    when {
                                        name.isEmpty() -> Icon(Icons.Outlined.Apps, null,
                                            tint = if (selected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant)
                                        art != null -> Cover(art, Modifier.fillMaxSize())
                                        else -> Icon(Icons.Outlined.PersonOutline, null,
                                            tint = if (selected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Text(name.ifBlank { "All" }, style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (library) Choices("Status", LibraryFilter.entries, local.filter,
                    { it.label }) { local = local.copy(filter = it) }
                TextButton(onClick = {
                    m.configure(if (library) m.options.copy(libraryGrid = !grid) else m.options.copy(catalogGrid = !grid))
                }) {
                    Icon(if (grid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (grid) "Use list view" else "Use grid view")
                }
            }
            Button(onClick = {
                if (library) m.libraryQuery = local else m.catalogQuery = remote
                dismiss()
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(if (count == 1) "Show 1 matching mod" else "Show $count matching mods")
            }
        }
    }
}

@Composable
fun <T> FilterStrip(values: List<T>, selected: T, label: (T) -> String, choose: (T) -> Unit) {
    val focus = LocalFocusManager.current
    val state = rememberLazyListState()
    val width by remember(state) { derivedStateOf { state.layoutInfo.viewportSize.width } }
    LaunchedEffect(selected, width) {
        val index = values.indexOf(selected)
        val visible = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        if (index >= 0 && width > 0 && (visible == null || visible.offset < 0 || visible.offset + visible.size > width)) {
            state.scrollToItem(index)
        }
    }
    LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(values.size) { index ->
            val value = values[index]
            FilterChip(selected = selected == value, onClick = {
                focus.clearFocus()
                choose(value)
            }, shape = CircleShape, label = { Text(label(value)) })
        }
    }
}

@Composable
fun FavoriteButton(m: Manager, mod: Mod, overlay: Boolean = false) {
    val saved = mod.id in m.favorites
    IconToggleButton(checked = saved, onCheckedChange = { m.favorite(mod.id) },
        modifier = Modifier.size(48.dp),
        colors = if (overlay) IconButtonDefaults.iconToggleButtonColors(
            containerColor = Color(0xBE0B171B), checkedContainerColor = Color(0xE50B171B),
            contentColor = Color.White, checkedContentColor = Color(0xFFFFB3C4)
        ) else IconButtonDefaults.iconToggleButtonColors()) {
        Icon(if (saved) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            if (saved) "Remove ${mod.title} from favorites" else "Favorite ${mod.title}", Modifier.size(21.dp))
    }
}

@Composable
fun ModTitle(text: String, grid: Boolean) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp, lineHeight = 20.sp, minLines = if (grid) 3 else 1,
        maxLines = 3, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Caption(text: String, icon: ImageVector? = null, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (icon != null) Icon(icon, null, Modifier.size(15.dp), tint = color)
        Text(text, color = color, style = MaterialTheme.typography.labelMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun EmptyResults(icon: ImageVector, title: String, note: String, action: String, click: () -> Unit) {
    Panel {
        Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Hint(note)
        FilledTonalButton(onClick = click) { Text(action) }
    }
}
