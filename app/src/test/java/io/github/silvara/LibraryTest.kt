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
        for (bad in listOf(zip("../$name"), zip("/$name"), zip("..\\$name"),
            zip("editor.exe", name), zip("readme.txt"))) {
            assertThrows(IllegalArgumentException::class.java) { unpack(bad, "map.zip", temp.newFile()) }
        }
        assertThrows(IllegalArgumentException::class.java) { requirePak(temp.newFile()) }
        assertThrows(IllegalArgumentException::class.java) { validateName("path/$name") }
        assertThrows(IllegalArgumentException::class.java) {
            ByteArray(80).inputStream().transferBounded(java.io.ByteArrayOutputStream(), 50)
        }
    }

    @Test fun installsMultiPakArchivesAndKeepsDocsAndPreviewsPrivate() {
        val multiZip = temp.newFile().apply {
            ZipOutputStream(outputStream()).use { z ->
                z.putNextEntry(ZipEntry("PartA_P.pak"))
                z.write(payload(1).readBytes())
                z.closeEntry()
                z.putNextEntry(ZipEntry("PartB_P.pak"))
                z.write(payload(2).readBytes())
                z.closeEntry()
                z.putNextEntry(ZipEntry("README.md"))
                z.write("Install instructions".toByteArray())
                z.closeEntry()
                z.putNextEntry(ZipEntry("preview.png"))
                z.write(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47))
                z.closeEntry()
            }
        }
        val stage = temp.newFolder()
        val unpacked = unpackAll(multiZip, "multi.zip", stage)
        assertEquals(setOf("PartA_P.pak", "PartB_P.pak"), unpacked.files.keys)
        assertEquals("Install instructions", unpacked.readme)
        assertEquals(1, unpacked.images.size)

        val target = Multi()
        val localProfile = profile.copy(mod = profile.mod.copy(id = -1, image = ""))
        library.install(target, localProfile, unpacked)
        assertEquals(setOf("PartA_P.pak", "PartB_P.pak"), target.files.keys)
        val saved = library.read(target).single()
        assertEquals("Install instructions", saved.readme)
        assertEquals(1, saved.localPreviews.size)
        assertTrue(File(saved.localPreviews.single()).exists())
        library.change(target, saved, true)
        assertTrue(target.files.isEmpty())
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

    @Test fun profilesShareDownloadsAndRestoreSwitchesAcrossRestarts() {
        val root = temp.newFolder()
        val store = Library(root)
        assertEquals(DEFAULT_PROFILE, store.profiles().active)
        store.install(game, profile, name, payload())
        val original = store.read(game).single()
        store.createProfile("No mods")
        store.change(game, original, false)
        assertEquals("No mods", Library(root).profiles().active)
        assertTrue(game.active.isEmpty())
        store.switchProfile(game, DEFAULT_PROFILE)
        assertEquals(original, store.verify(game).single())
        game.running = true
        assertThrows(IllegalStateException::class.java) { store.switchProfile(game, "No mods") }
        assertEquals(DEFAULT_PROFILE, store.profiles().active)
        game.running = false
        store.switchProfile(game, "No mods")
        val off = store.read(game).single()
        assertFalse(off.enabled)
        store.install(game, update, name, payload(2))
        assertEquals(original.installedAt, store.read(game).single().installedAt)
        store.change(game, store.read(game).single(), true)
        assertTrue(store.profiles().sets.values.all { it.isEmpty() })
    }

    @Test fun failedProfileChangeRestoresPreviousFilesAndProfile() {
        val remote = Multi()
        library.install(remote, profile, name, triple())
        val other = profile.copy(mod = profile.mod.copy(id = 42))
        library.install(remote, other, "other.pak", payload(), autoEnable = false)
        library.createProfile("Alternate")
        library.read(remote).forEach { library.change(remote, it, false) }
        val before = remote.files.toMap()
        remote.fail = name
        assertThrows(IllegalStateException::class.java) { library.switchProfile(remote, DEFAULT_PROFILE) }
        assertEquals(before, remote.files)
        assertEquals("Alternate", library.profiles().active)
        assertFalse(library.profiles().restoring)
    }

    @Test fun restoresInterruptedProfileSwitchBeforeNextOperation() {
        val root = temp.newFolder()
        val store = Library(root)
        store.install(game, profile, name, payload())
        val item = store.read(game).single()
        store.change(game, item, false)
        Loadouts(sets = mapOf(DEFAULT_PROFILE to setOf(item.mod.id)), restoring = true).save(root)
        assertEquals(item, Library(root).read(game).single())
        assertFalse(store.profiles().restoring)
    }

    @Test fun extractsModJsonAndIoStoreSetsWithoutPak() {
        val hideUidZip = temp.newFile().apply {
            ZipOutputStream(outputStream()).use { z ->
                z.putNextEntry(ZipEntry("global.ucas"))
                z.write("pc-global-ignored".toByteArray())
                z.closeEntry()
                z.putNextEntry(ZipEntry("global.utoc"))
                z.write("-==--==--==--==-pc".toByteArray())
                z.closeEntry()
                z.putNextEntry(ZipEntry("HideUID_99_P.pak"))
                z.write(payload().readBytes())
                z.closeEntry()
                z.putNextEntry(ZipEntry("HideUID_99_P.ucas"))
                z.write("iostore-data".toByteArray())
                z.closeEntry()
                z.putNextEntry(ZipEntry("HideUID_99_P.utoc"))
                z.write("-==--==--==--==-table".toByteArray())
                z.closeEntry()
                z.putNextEntry(ZipEntry("mod.json"))
                z.write("""{"name":"Hide UID"}""".toByteArray())
                z.closeEntry()
            }
        }
        val out1 = temp.newFile()
        assertEquals("HideUID_99_P.pak", unpack(hideUidZip, "hideuid_55a65.zip", out1))
        val target = Multi()
        library.install(target, profile, "HideUID_99_P.pak", out1)
        assertEquals(setOf("HideUID_99_P.pak", "HideUID_99_P.ucas", "HideUID_99_P.utoc"), target.files.keys)

        val ioStoreOnlyZip = temp.newFile().apply {
            ZipOutputStream(outputStream()).use { z ->
                z.putNextEntry(ZipEntry("IoOnly_99_P.ucas"))
                z.write("iostore-only".toByteArray())
                z.closeEntry()
                z.putNextEntry(ZipEntry("IoOnly_99_P.utoc"))
                z.write("-==--==--==--==-only".toByteArray())
                z.closeEntry()
            }
        }
        val out2 = temp.newFile()
        assertEquals("IoOnly_99_P.utoc", unpack(ioStoreOnlyZip, "ioonly.zip", out2))
        val ioProfile = profile.copy(mod = profile.mod.copy(id = 757630, title = "IoOnly"))
        library.install(target, ioProfile, "IoOnly_99_P.utoc", out2)
        assertTrue(setOf("IoOnly_99_P.utoc", "IoOnly_99_P.ucas").all { it in target.files })
        val saved = library.read(target).single { it.mod.id == 757630 }
        library.change(target, saved, false)
        assertFalse("IoOnly_99_P.utoc" in target.files)
        assertFalse("IoOnly_99_P.ucas" in target.files)
        library.change(target, library.read(target).single { it.mod.id == 757630 }, true)
        assertTrue(library.read(target).none { it.mod.id == 757630 })
    }

    @Test fun detectsAndCleansOrphanedManifestFiles() {
        val target = object : GameFiles {
            var running = false
            val files = mutableMapOf<String, String>()
            val manifest = mutableMapOf<String, String>()
            override fun isRunning() = running
            override fun hash(name: String) = files[name].orEmpty()
            override fun put(name: String, expected: String, sha: String, source: File) {
                check(hash(name) == expected && sha == source.digest())
                files[name] = sha
                manifest[name] = sha
            }
            override fun remove(name: String, expected: String) {
                check(hash(name) == expected)
                files.remove(name)
                manifest.remove(name)
            }
            override fun managed() = manifest.toMap()
        }
        val firstInstall = Library(temp.newFolder())
        firstInstall.install(target, profile, name, triple())
        assertTrue(firstInstall.orphans(target).isEmpty())

        // Simulate reinstalling Silvara (fresh empty private library, same Saved/Paks manifest).
        val reinstalled = Library(temp.newFolder())
        assertEquals(3, reinstalled.orphans(target).size)
        target.running = true
        assertThrows(IllegalStateException::class.java) { reinstalled.cleanOrphans(target) }
        target.running = false
        assertEquals(3, reinstalled.cleanOrphans(target))
        assertTrue(target.files.isEmpty())
        assertTrue(reinstalled.orphans(target).isEmpty())
    }

    @Test fun defaultAndActiveProfilesCannotBeDeleted() {
        library.createProfile("Evening")
        assertThrows(IllegalArgumentException::class.java) { library.createProfile("evening") }
        assertThrows(IllegalArgumentException::class.java) { library.deleteProfile(DEFAULT_PROFILE) }
        assertThrows(IllegalArgumentException::class.java) { library.deleteProfile("Evening") }
        library.switchProfile(null, DEFAULT_PROFILE)
        library.deleteProfile("Evening")
        assertEquals(Loadouts(), library.profiles())
    }
}
