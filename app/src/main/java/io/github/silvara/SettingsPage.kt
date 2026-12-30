package io.github.silvara

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import android.text.format.Formatter
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit

enum class ThemeMode { System, Light, Dark }

data class AppOptions(
    val theme: ThemeMode = ThemeMode.System,
    val dynamic: Boolean = false,
    val autoCheck: Boolean = true,
    val autoEnable: Boolean = true,
    val confirmToggle: Boolean = false,
    val libraryGrid: Boolean = true,
    val catalogGrid: Boolean = false
) {
    fun save(prefs: SharedPreferences) = prefs.edit {
        putString("theme", theme.name)
        putBoolean("dynamic", dynamic)
        putBoolean("autoCheck", autoCheck)
        putBoolean("autoEnable", autoEnable)
        putBoolean("confirmToggle", confirmToggle)
        putBoolean("libraryGrid", libraryGrid)
        putBoolean("catalogGrid", catalogGrid)
    }

    companion object {
        fun read(prefs: SharedPreferences): AppOptions {
            val defaults = AppOptions()
            val theme = prefs.getString("theme", null)
            return AppOptions(
                ThemeMode.entries.find { it.name == theme } ?: defaults.theme,
                prefs.getBoolean("dynamic", defaults.dynamic),
                prefs.getBoolean("autoCheck", defaults.autoCheck),
                prefs.getBoolean("autoEnable", defaults.autoEnable),
                prefs.getBoolean("confirmToggle", defaults.confirmToggle),
                prefs.getBoolean("libraryGrid", defaults.libraryGrid),
                prefs.getBoolean("catalogGrid", defaults.catalogGrid)
            )
        }
    }
}

@Composable
private fun Option(title: String, note: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = change)
        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Hint(note)
        }
        Switch(checked = value, onCheckedChange = null)
    }
}

@Composable
fun SettingsPage(m: Manager, connect: () -> Unit) {
    val opt = m.options
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Heading("Settings") }
        Caption("Silvara v${BuildConfig.VERSION_NAME}")
    }
    Text("Android access", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
    Panel {
        Status(Icons.Outlined.Shield, "Shizuku service",
            "${m.access.serviceInfo} · ${m.access.permissionInfo}", m.ready)
        FilledTonalButton(onClick = connect, modifier = Modifier.fillMaxWidth()) {
            Text(if (m.ready) "Manage access" else m.access.label)
        }
    }
    Text("Storage & game files", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
    Panel {
        val storage by produceState<Triple<Long, Long, Long>?>(null, m.mods) {
            value = withContext(Dispatchers.IO) {
                val root = context.filesDir
                val mods = root.resolve("mods").walkTopDown().filter { it.isFile && it.extension == "pak" }.sumOf { it.length() }
                val stats = android.os.StatFs(root.path)
                Triple(stats.totalBytes, stats.availableBytes, mods)
            }
        }
        storage?.let { (total, free, mods) ->
            fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${size(total - free)} used", style = MaterialTheme.typography.labelLarge)
                Text("${size(free)} free", style = MaterialTheme.typography.labelLarge)
            }
            LinearProgressIndicator(progress = { 1f - free.toFloat() / total.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().height(9.dp))
            Hint("Private mod files  ·  ${size(mods)}")
        }
        HorizontalDivider()
        Status(Icons.Outlined.FolderOpen, "Silver Palace", m.access.folderInfo(m.gameFound), m.ready)
        SelectionContainer {
            Text(PAK_PATH, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
        if (m.orphans.isNotEmpty()) {
            HorizontalDivider()
            Status(Icons.Outlined.CleaningServices,
                "${m.orphans.size} leftover mod ${if (m.orphans.size == 1) "file" else "files"} found",
                "Left in Silver Palace from an earlier Silvara install.", false)
            FilledTonalButton(onClick = { if (m.ready) m.cleanOrphans() else connect() },
                enabled = m.busy == null, modifier = Modifier.fillMaxWidth()) {
                Text("Clean leftover files")
            }
        }
        var confirmPurge by remember { mutableStateOf(false) }
        if (confirmPurge) AlertDialog(
            onDismissRequest = { confirmPurge = false },
            title = { Text("Purge game folder?") },
            text = { Text("This removes every .pak, .utoc, and .ucas mod file from Silver Palace’s Saved/Paks folder, including files installed outside Silvara. BaseResource and your downloaded library in Silvara are kept intact.") },
            confirmButton = {
                TextButton(onClick = { confirmPurge = false; m.purgeGameFolder() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Text("Purge")
                }
            },
            dismissButton = { TextButton(onClick = { confirmPurge = false }) { Text("Cancel") } }
        )
        OutlinedButton(onClick = { if (m.ready) m.verifyFiles() else connect() },
            enabled = m.busy == null, modifier = Modifier.fillMaxWidth()) { Text("Verify mod files") }
        OutlinedButton(onClick = { if (m.ready) confirmPurge = true else connect() },
            enabled = m.busy == null,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth()) { Text("Purge game folder") }
    }
    FilledTonalButton(onClick = { m.page = Page.Updates }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(Icons.Outlined.SystemUpdateAlt, null, Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(if (m.count == 0) "App & mod updates" else "App & mod updates (${m.count})")
    }
    Panel {
        Text("Appearance", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ThemeMode.entries.forEachIndexed { index, mode ->
                SegmentedButton(selected = opt.theme == mode,
                    onClick = { m.configure(opt.copy(theme = mode)) },
                    shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                    icon = {}) { Text(mode.name) }
            }
        }
        if (Build.VERSION.SDK_INT >= 31) {
            Option("Wallpaper colors", "Use your Android color palette.", opt.dynamic) {
                m.configure(opt.copy(dynamic = it))
            }
        }
    }
    Panel {
        Text("Mods and updates", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        Option("Enable new mods", "Only when the game is closed and no other skin is active for that character.", opt.autoEnable) {
            m.configure(opt.copy(autoEnable = it))
        }
        HorizontalDivider()
        Option("Confirm switches", "Ask before enabling or disabling a mod.", opt.confirmToggle) {
            m.configure(opt.copy(confirmToggle = it))
        }
        HorizontalDivider()
        Option("Check for updates", "Check Silvara and installed mods automatically on startup and when returning after an hour.", opt.autoCheck) {
            m.configure(opt.copy(autoCheck = it))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        Hint("Silvara ${BuildConfig.VERSION_NAME}")
        TextButton(onClick = { context.browse(GITHUB) }) { Text("GitHub") }
    }
}
