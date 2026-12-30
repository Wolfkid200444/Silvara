package io.github.silvara

import android.text.format.DateFormat
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Date

@Composable
fun Updates(m: Manager) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Heading("Updates")
        FilledTonalButton(onClick = m::checkUpdates, enabled = !m.checking && m.busy == null) {
            Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text("Check now")
        }
    }
    if (m.checking) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (m.checkError.isNotEmpty()) Text(m.checkError, color = MaterialTheme.colorScheme.error)
    else if (m.lastChecked > 0) Hint("Last checked at " + DateFormat.getTimeFormat(context).format(Date(m.lastChecked)))
    Panel {
        val update = m.release
        Status(Icons.Outlined.SystemUpdate, "Silvara", "v${BuildConfig.VERSION_NAME}  ·  GitHub", false)
        if (update != null) {
            Hint(if (BuildConfig.DEBUG) "A public release is available. Development builds install separately."
                else "Version ${update.version} is ready. If Android asks, allow installs from Silvara and tap Update again.")
            Button(onClick = { requestInstall(context, m, update) }, enabled = m.busy == null) {
                Text(if (BuildConfig.DEBUG) "View v${update.version}" else "Update to v${update.version}")
            }
        } else {
            Hint(when {
                m.checking -> "Checking GitHub releases…"
                m.checkError.contains("GitHub") -> "The release check failed."
                m.lastChecked == 0L -> "Tap Check now to look for a newer release."
                BuildConfig.DEBUG -> "Development build. Signed updates will be available through GitHub releases."
                else -> "No newer stable release found."
            })
            TextButton(onClick = { context.browse("$GITHUB/releases") }) { Text("View releases") }
        }
    }
    Text("GameBanana mods", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    val remote = m.mods.filterNot { it.mod.local }
    when {
        remote.isEmpty() -> Panel {
            Status(Icons.Outlined.Widgets, "No mods installed", "GameBanana downloads will appear here.", false)
        }
        else -> remote.forEach { item ->
            val newer = m.updates[item.mod.id]?.download
            val status = when {
                newer != null -> "Update · ${item.file.label} → ${newer.label}"
                m.checking -> "Checking…"
                m.checkError.contains(item.mod.title) -> "Check failed"
                m.lastChecked == 0L -> "${item.file.label} · Not checked"
                m.availability[item.mod.id] == Availability.Variants -> "${item.file.label} · Review variants"
                else -> "${item.file.label} · Up to date"
            }
            SearchRow(item.mod, status) { m.open(item.mod) }
        }
    }
    Hint(if (m.options.autoCheck) "Silvara checks on startup. You choose when to install each update."
        else "Automatic checks are off in Settings. You can still check manually.")
}
