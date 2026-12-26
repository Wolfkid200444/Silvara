package io.github.silvara

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LibraryTest {
    @get:Rule val temp = TemporaryFolder()
    private val name = "SPInteractiveMap_99_P.pak"
    private val library by lazy { Library(temp.newFolder()) }
    private val profile = Profile(Mod(MAP_ID, "Map", "Author", ""),
        Download(1, "map_android.zip", "0.8", 123, 1234, "0".repeat(32)), "", "")
    private val update = profile.copy(download = profile.download!!.copy(id = 2, version = "0.9", added = 456))

    private fun payload(marker: Byte = 1): File = temp.newFile().apply {
        writeBytes(ByteArray(100) { marker } + byteArrayOf(0xe1.toByte(), 0x12, 0x6f, 0x5a) + ByteArray(200))
    }

    private class Game : GameFiles {
        var active = ""
        var interrupted = false
        var running = false
        override fun isRunning() = running
        override fun hash(name: String) = active
        override fun put(name: String, expected: String, sha: String, source: File) {
            check(active == expected && sha == source.digest() && !running)
            active = sha
            check(!interrupted)
        }
        override fun remove(name: String, expected: String) {
            check(expected == active && !running)
            active = ""
        }
    }
    private val game = Game()
    private fun current() = library.read(game).single()

    @Test fun updatesPreserveEnabledAndDisabledStates() {
        for (disable in listOf(false, true)) {
            library.install(game, profile, name, payload())
            val old = current()
            assertTrue(old.enabled)
            if (disable) library.change(game, old, false)
            library.install(game, update, name, payload(2))
            assertEquals(!disable, current().enabled)
            assertEquals("0.9", current().file.version)
            assertNotEquals(old.sha, current().sha)
            if (disable) library.change(game, current(), false)
            assertEquals(current().sha, game.active)
            library.change(game, current(), true)
            assertEquals("", game.active)
            assertTrue(library.read(game).isEmpty())
        }
    }

    @Test fun interruptedUpdateRecoversAfterRename() {
        library.install(game, profile, name, payload())
        game.interrupted = true
        assertThrows(IllegalStateException::class.java) { library.install(game, update, name, payload(2)) }
        assertEquals(game.active, current().sha)
        assertEquals(2, current().file.id)
    }

    @Test fun refusesUnmanagedAndExternallyEditedFiles() {
        game.active = "foreign"
        assertThrows(IllegalStateException::class.java) { library.install(game, profile, name, payload()) }
        assertTrue(library.read(game).isEmpty())
        game.active = ""
        library.install(game, profile, name, payload())
        val old = current()
        game.active = "edited"
        assertTrue(current().conflict)
        assertThrows(IllegalStateException::class.java) { library.change(game, old, true) }
        assertThrows(IllegalStateException::class.java) { library.install(game, update, name, payload(2)) }
        assertEquals("edited", game.active)
    }

    @Test fun failedActivationLeavesPreviousVersionIntact() {
        library.install(game, profile, name, payload())
        val old = current()
        game.running = true
        assertThrows(IllegalStateException::class.java) { library.install(game, update, name, payload(2)) }
        assertEquals(old, current())
        assertEquals(old.sha, game.active)
    }

    @Test fun duplicateNamesAndDowngradesAreRejected() {
        library.install(game, profile, name, payload())
        assertThrows(IllegalStateException::class.java) {
            library.install(game, update.copy(mod = profile.mod.copy(id = 3)), name.uppercase(), payload())
        }
        library.install(game, update, name, payload(2))
        assertThrows(IllegalStateException::class.java) { library.install(game, profile, name, payload()) }
    }

    private fun zip(vararg names: String) = temp.newFile().apply {
        ZipOutputStream(outputStream()).use { zip ->
            names.forEach {
                zip.putNextEntry(ZipEntry(it))
                zip.write(payload().readBytes())
                zip.closeEntry()
            }
        }
    }

    @Test fun extractsOnePakAndRejectsMixedOrUnsafeArchives() {
        assertEquals(name, unpack(zip("mod/$name", "readme.txt"), "map.zip", temp.newFile()))
        for (bad in listOf(zip("../$name"), zip("/$name"), zip("..\\$name"), zip(name, "other.pak"),
            zip("editor.exe", name), zip("file.utoc", name), zip("readme.txt"))) {
            assertThrows(IllegalArgumentException::class.java) { unpack(bad, "map.zip", temp.newFile()) }
        }
        assertThrows(IllegalArgumentException::class.java) { requirePak(temp.newFile()) }
        assertThrows(IllegalArgumentException::class.java) { validateName("path/$name") }
        assertThrows(IllegalArgumentException::class.java) {
            ByteArray(80).inputStream().transferBounded(java.io.ByteArrayOutputStream(), 50)
        }
    }

    @Test fun externalMapSmokeTest() {
        // Optional local integration test. Neither the download nor the PAK is committed.
        val archive = System.getenv("SILVARA_MAP_ZIP")
        org.junit.Assume.assumeTrue(archive != null)
        val zip = File(archive!!)
        val pak = temp.newFile()
        assertEquals("9a879fa33c0ba45cfc312539601c5410", zip.digest("MD5"))
        assertEquals(name, unpack(zip, "map.zip", pak))
        assertEquals("4c7b3faa93eec744d928fb7b91ca8d3f0a50e97182ffaddb845f0cddc4e6fce2", pak.digest())
    }

    private class Multi : GameFiles {
        var running = false
        override fun isRunning() = running
        val files = mutableMapOf<String, String>()
        var fail: String? = null
        override fun hash(name: String) = files[name].orEmpty()
        override fun put(name: String, expected: String, sha: String, source: File) {
            check(hash(name) == expected && sha == source.digest() && fail != name)
            files[name] = sha
        }
        override fun remove(name: String, expected: String) {
            check(hash(name) == expected && fail != name)
            files.remove(name)
        }
    }

    private fun triple(seed: Int = 1) = payload().apply {
        part("utoc").writeText("-==--==--==--==-$seed")
        part("ucas").writeText("contents$seed")
    }

    @Test fun sidecarsRollBackOnBothInstallAndUpdate() {
        val target = Multi()
        target.fail = name.replace(".pak", ".utoc")
        assertThrows(IllegalStateException::class.java) { library.install(target, profile, name, triple()) }
        assertTrue(target.files.isEmpty())
        target.fail = null
        library.install(target, profile, name, triple())
        val original = target.files.toMap()
        assertEquals(3, original.size)
        target.fail = name.replace(".pak", ".utoc")
        assertThrows(IllegalStateException::class.java) { library.install(target, update, name, triple(2)) }
        assertEquals(original, target.files)
        val item = library.read(target).single()
        assertEquals(1, item.file.id)
        assertThrows(IllegalStateException::class.java) { library.change(target, item, true) }
        assertEquals(original, target.files)
        target.fail = null
        library.change(target, item, false)
        assertTrue(target.files.isEmpty())
        library.change(target, library.read(target).single(), false)
        assertEquals(original, target.files)
        library.change(target, item, true)
        assertTrue(target.files.isEmpty())
    }

    @Test fun refusesTwoSkinsForOneCharacter() {
        val target = Multi()
        val first = profile.copy(character = "Cinderella", experimental = true)
        library.install(target, first, name, triple())
        val second = first.copy(mod = profile.mod.copy(id = 10))
        library.install(target, second, "other.pak", triple())
        val saved = library.read(target).single { it.mod.id == 10 }
        assertFalse(saved.enabled)
        assertThrows(IllegalStateException::class.java) { library.change(target, saved, false) }
        assertEquals(3, target.files.size)
    }

    @Test fun downloadsRemainPrivateWhileRunningAndEnableLaterWithoutRedownload() {
        val target = Multi()
        target.running = true
        library.install(target, profile, name, triple())
        val saved = library.read(target).single()
        assertFalse(saved.enabled)
        assertTrue(target.files.isEmpty())
        val error = assertThrows(IllegalStateException::class.java) { library.change(target, saved, false) }
        assertEquals(CLOSE_GAME, error.message)
        target.running = false
        library.change(target, saved, false)
        assertEquals(saved.hashes, target.files)
    }

    @Test fun automaticEnableCanBeTurnedOff() {
        library.install(game, profile, name, payload(), autoEnable = false)
        assertFalse(current().enabled)
        assertTrue(game.active.isEmpty())
        library.change(game, current(), false)
        assertTrue(current().enabled)
    }

    @Test fun externalBackgroundGameSmokeTest() {
        val dir = System.getenv("SILVARA_SKIN_DIR")
        org.junit.Assume.assumeTrue(dir != null)
        for (id in listOf(1955420, 1943919)) {
            val target = Multi()
            target.running = true
            val main = temp.newFile()
            val filename = unpack(File(dir, "$id.zip"), "mod.zip", main)
            library.install(target, profile, filename, main)
            val saved = library.read(target).single()
            assertFalse(saved.enabled)
            assertTrue(target.files.isEmpty())
            target.running = false
            library.change(target, saved, false)
            assertEquals(saved.hashes, target.files)
            library.change(target, library.read(target).single(), true)
        }
    }

    @Test fun externalSkinSmokeTest() {
        val dir = System.getenv("SILVARA_SKIN_DIR")
        org.junit.Assume.assumeTrue(dir != null)
        for (id in listOf(1940180, 1955586, 1955297)) {
            val target = Multi()
            val main = temp.newFile()
            val name = unpack(File(dir, "$id.zip"), "mod.zip", main)
            library.install(target, profile, name, main)
            assertEquals(3, target.files.size)
            library.change(target, library.read(target).single(), true)
            assertTrue(target.files.isEmpty())
        }
        assertThrows(IllegalArgumentException::class.java) {
            unpack(File(dir, "1950183.zip"), "mod.zip", temp.newFile())
        }
    }
}
