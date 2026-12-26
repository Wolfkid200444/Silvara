package io.github.silvara

import android.content.Intent
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.ui.platform.LocalContext

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val GUIDE = "https://shizuku.rikka.app/guide/setup/"
private const val PLAY = "https://play.google.com/store/apps/details?id="
private const val USB_COMMAND = """adb shell '$(dirname $(pm path moe.shizuku.privileged.api | head -1 | cut -d: -f2))/lib/arm64/libshizuku.so'"""

@Composable
fun Palace(title: String, subtitle: String, button: @Composable (() -> Unit)? = null) {
    val context = LocalContext.current
    val icon = remember(context) {
        runCatching { context.packageManager.getApplicationIcon(GAME).toBitmap(192, 192).asImageBitmap() }.getOrNull()
    }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
        .background(Brush.linearGradient(listOf(colors.secondaryContainer, colors.surfaceContainerHigh)))
        .padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (icon != null) Image(icon, null, Modifier.size(62.dp).clip(RoundedCornerShape(17.dp)))
            else Icon(Icons.Outlined.SportsEsports, null, Modifier.size(42.dp), tint = colors.primary)
            Column(Modifier.weight(1f)) {
                Text(title, color = colors.onSurface, style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
                Text(subtitle, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        button?.invoke()
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(11.dp), content = content)
    }
}

@Composable
fun Hint(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp)
}

@Composable
fun Status(icon: ImageVector, title: String, info: String, good: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
            Icon(icon, null, Modifier.padding(11.dp).size(24.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Hint(info)
        }
        if (good) Icon(Icons.Outlined.CheckCircle, "Ready", tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun Setup(m: Manager, dismiss: () -> Unit) {
    val context = LocalContext.current
    var usb by rememberSaveable { mutableStateOf(Build.VERSION.SDK_INT < 30) }
    val granted = m.access in listOf(Access.Ready, Access.Connecting, Access.Failed)
    Palace(if (m.onboarding) "Welcome" else "Connection", "Silver Palace for Android")
    Heading(if (m.ready) "You’re all set" else "Connect your game")
    Hint(if (m.ready) "Silvara can manage mods on this device. You can unplug the USB cable."
        else "Android protects game folders. Silvara uses Shizuku to add and remove PAK files without root.")
    Panel {
        Status(Icons.Outlined.SportsEsports, "Silver Palace",
            if (m.gameFound) "Google Play edition" else "Install the Google Play edition", m.gameFound)
        HorizontalDivider()
        Status(Icons.Outlined.Shield, "Shizuku", when (m.access) {
            Access.Missing -> "Install to continue"
            Access.Stopped -> "Start the service"
            Access.Permission -> "Waiting for your approval"
            Access.Connecting -> "Checking game folder…"
            Access.Ready -> "Folder access verified"
            Access.Failed -> "Check game folder access"
        }, m.ready)
        if (m.accessError.isNotBlank()) Hint(m.accessError)
        if (!m.gameFound) OutlinedButton(onClick = { context.browse(PLAY + GAME) }) { Text("Get Silver Palace") }
        when (m.access) {
            Access.Connecting -> LinearProgressIndicator(Modifier.fillMaxWidth())
            Access.Missing -> Button(onClick = { context.browse("https://shizuku.rikka.app/download/") }) { Text("Get Shizuku") }
            Access.Permission -> Button(onClick = m::grant, modifier = Modifier.fillMaxWidth()) {
                Text("Allow Shizuku access")
            }
            Access.Ready -> Button(onClick = dismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                Text(if (m.onboarding) "Open library" else "Done")
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(19.dp))
            }
            else -> Button(onClick = { context.launchApp(SHIZUKU, GUIDE) }) { Text("Open Shizuku") }
        }
    }
    if (m.access == Access.Stopped || m.access == Access.Missing) {
        Heading("Start Shizuku")
        if (Build.VERSION.SDK_INT >= 30) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(!usb, onClick = { usb = false }, label = { Text("Wireless") },
                leadingIcon = { Icon(Icons.Outlined.Wifi, null, Modifier.size(18.dp)) })
            FilterChip(usb, onClick = { usb = true }, label = { Text("USB + PC") },
                leadingIcon = { Icon(Icons.Outlined.Usb, null, Modifier.size(18.dp)) })
        }
        Panel {
            if (usb) {
                Hint("1. Install Android Platform Tools on your computer. Enable USB debugging in Developer options.")
                Hint("2. Connect the phone with a data cable and approve your computer.")
                Hint("3. Run the command shown in Shizuku on your computer. For recent ARM64 installs on macOS or Linux, you can use this command.")
                SelectionContainer { Text(USB_COMMAND, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
            } else {
                Hint("1. Connect to Wi-Fi. Turn on Wireless debugging in Developer options.")
                Hint("2. Open Shizuku, choose Pairing and allow notifications. Select Pair device with pairing code in Android settings.")
                Hint("3. Enter the code in the Shizuku notification, then tap Start in Shizuku.")
                OutlinedButton(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                        .onFailure { context.browse(GUIDE) }
                }) { Text("Developer options") }
            }
            TextButton(onClick = { context.browse(GUIDE) }) { Text("Official setup guide") }
        }
    }
    if (granted && m.ready) {
        Panel {
            Text("Game folder", fontWeight = FontWeight.SemiBold)
            SelectionContainer { Text(PAK_PATH, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp) }
        }
    }
    if (!m.ready) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = m::refresh) { Text("Check again") }
            TextButton(onClick = dismiss) { Text("Browse for now") }
        }
        if (m.access == Access.Permission) TextButton(onClick = { context.launchApp(SHIZUKU, GUIDE) }) {
            Text("Manage authorized apps")
        }
    }
    Hint("After a restart, start Shizuku again. You can browse mods without connecting.")
    TextButton(onClick = { context.browse(GITHUB) }) {
        Text("Silvara ${BuildConfig.VERSION_NAME}  ·  GitHub")
    }
}
