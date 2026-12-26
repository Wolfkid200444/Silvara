package io.github.silvara

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
    val libraryGrid: Boolean = false,
    val catalogGrid: Boolean = true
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
    Heading("Settings")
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
    Panel {
        Text("Connection", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        OutlinedButton(onClick = connect, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.Shield, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Check Shizuku")
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        Hint("Silvara ${BuildConfig.VERSION_NAME}")
        TextButton(onClick = { context.browse(GITHUB) }) { Text("GitHub") }
    }
}
