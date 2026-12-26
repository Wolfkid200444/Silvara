package io.github.silvara

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test

class AppOptionsTest {
    @Test fun settingsRoundTripAndUnknownThemesUseSystem() {
        val store = mutableMapOf<Any, Any>()
        val editor = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)) {
            proxy, method, args ->
            when (method.name) {
                "putString", "putBoolean" -> { store[args[0]] = args[1]; proxy }
                "apply" -> null
                else -> error(method.name)
            }
        }
        val prefs = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) {
            _, method, args ->
            when (method.name) {
                "edit" -> editor
                "getString", "getBoolean" -> store[args[0]] ?: args[1]
                else -> error(method.name)
            }
        } as SharedPreferences
        assertEquals(AppOptions(), AppOptions.read(prefs))
        val changed = AppOptions(ThemeMode.Dark, dynamic = true, autoCheck = false,
            autoEnable = false, confirmToggle = true, libraryGrid = true, catalogGrid = false)
        changed.save(prefs)
        assertEquals(changed, AppOptions.read(prefs))
        store["theme"] = "unknown"
        assertEquals(changed.copy(theme = ThemeMode.System), AppOptions.read(prefs))
    }
}
