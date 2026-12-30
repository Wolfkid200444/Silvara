package io.github.silvara

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileTabs(m: Manager, connect: () -> Unit) {
    val focus = LocalFocusManager.current
    val profiles = m.loadouts
    val active = profiles.active
    val live = m.mods.enabledIds()
    val sets = profiles.sets + (active to live)
    val scroll = rememberLazyListState()
    var manage by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(active) { scroll.scrollToItem(sets.keys.indexOf(active)) }
    fun select(name: String) {
        focus.clearFocus()
        manage = false
        when {
            name == active -> manage = true
            sets[name] == live -> m.switchProfile(name)
            !m.ready -> connect()
            else -> target = name
        }
    }
    LazyRow(state = scroll, verticalAlignment = Alignment.CenterVertically) {
        items(sets.keys.toList(), key = { it }) { name ->
            val selected = active == name
            Tab(selected, onClick = { select(name) }, enabled = m.busy == null) {
                Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(name, Modifier.widthIn(max = 156.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Surface(shape = CircleShape, color = if (selected) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Text(sets.getValue(name).size.toString(), Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (selected) HorizontalDivider(Modifier.fillParentMaxWidth(0.18f), 3.dp, MaterialTheme.colorScheme.primary)
            }
        }
        item { IconButton(onClick = { focus.clearFocus(); creating = true }, enabled = m.busy == null) {
            Icon(Icons.Outlined.Add, "New profile", tint = MaterialTheme.colorScheme.primary)
        } }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    if (manage) ModalBottomSheet(onDismissRequest = { manage = false }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Heading("Mod profiles")
            Hint("Profiles share downloads and remember which mods are enabled. New downloads use the active profile.")
            sets.forEach { (name, ids) ->
                Surface(onClick = { select(name) }, shape = MaterialTheme.shapes.large,
                    color = if (name == active) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.titleMedium)
                            Text("${ids.size} enabled", style = MaterialTheme.typography.bodySmall)
                        }
                        if (name == active) Icon(Icons.Outlined.CheckCircle, "Active")
                        else if (name != DEFAULT_PROFILE) IconButton(onClick = { deleting = name }) {
                            Icon(Icons.Outlined.DeleteOutline, "Delete $name")
                        }
                    }
                }
            }
            Button(onClick = { manage = false; creating = true }, modifier = Modifier.fillMaxWidth()) { Text("New profile") }
        }
    }
    if (creating) {
        var name by remember { mutableStateOf("") }
        val duplicate = sets.keys.any { it.equals(name.trim(), true) }
        AlertDialog(onDismissRequest = { creating = false }, title = { Text("New profile") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Hint("Start with the switches from $active. Changes will be saved separately.")
                OutlinedTextField(name, { name = it.take(32) }, singleLine = true, isError = duplicate,
                    label = { Text("Profile name") })
                if (duplicate) Text("This name is already in use.", color = MaterialTheme.colorScheme.error)
            } },
            confirmButton = { TextButton(onClick = { creating = false; m.createProfile(name.trim()) },
                enabled = name.isNotBlank() && !duplicate) { Text("Create & use") } },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } })
    }
    target?.let { name ->
        val next = sets.getValue(name)
        AlertDialog(onDismissRequest = { target = null }, title = { Text("Apply $name?") },
            text = { Text("Enable ${(next - live).size} and disable ${(live - next).size} mods. Close Silver Palace first.") },
            confirmButton = { TextButton(onClick = { target = null; m.switchProfile(name) }) { Text("Apply") } },
            dismissButton = { TextButton(onClick = { target = null }) { Text("Cancel") } })
    }
    deleting?.let { name ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete $name?") },
            text = { Text("Your downloaded mods will stay on this device.") },
            confirmButton = { TextButton(onClick = { deleting = null; m.deleteProfile(name) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
}
