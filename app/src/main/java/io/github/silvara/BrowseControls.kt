package io.github.silvara

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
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
fun BrowseGrid(grid: Boolean, state: LazyGridState, content: LazyGridScope.() -> Unit) {
    val scope = rememberCoroutineScope()
    val awayFromTop by remember(state) { derivedStateOf { state.firstVisibleItemIndex > 4 } }
    Box(Modifier.widthIn(max = 920.dp).fillMaxSize()) {
        val minCell = 138.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        LazyVerticalGrid(columns = if (grid) GridCells.Adaptive(minCell) else GridCells.Fixed(1),
            state = state, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 72.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
        if (awayFromTop) SmallFloatingActionButton(
            onClick = { scope.launch { state.animateScrollToItem(0) } },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            shape = CircleShape
        ) { Icon(Icons.Outlined.ArrowUpward, "Back to top") }
    }
}

fun LazyGridScope.fullRow(key: String, body: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = key) { body() }
}

@Composable
fun <T> BrowseBar(title: String, sorts: List<T>, selected: T, label: (T) -> String, sort: (T) -> Unit,
                  grid: Boolean, toggleGrid: () -> Unit, action: @Composable () -> Unit) {
    var sorting by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Heading(title) }
        action()
        Box {
            IconButton(onClick = { sorting = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, "Sort by ${label(selected)}") }
            DropdownMenu(expanded = sorting, onDismissRequest = { sorting = false }) {
                sorts.forEach { value ->
                    DropdownMenuItem(text = { Text(label(value)) },
                        trailingIcon = { if (selected == value) Icon(Icons.Outlined.Check, "Selected") },
                        onClick = { sorting = false; sort(value) })
                }
            }
        }
        IconButton(onClick = toggleGrid) {
            if (grid) Icon(Icons.AutoMirrored.Outlined.ViewList, "List view") else Icon(Icons.Outlined.GridView, "Grid view")
        }
    }
}

@Composable
fun QueryField(value: String, placeholder: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    TextField(value = value, onValueChange = { onChange(it.take(180)) }, singleLine = true,
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier.fillMaxWidth(), shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        leadingIcon = { Icon(Icons.Outlined.Search, "Search") },
        trailingIcon = {
            if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) {
                Icon(Icons.Outlined.Close, "Clear search")
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }))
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
