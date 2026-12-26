package io.github.silvara

import android.os.ParcelFileDescriptor
import java.io.File
import kotlin.system.exitProcess

/** Shizuku user service. Its entire write surface is flat Unreal mod files in Saved/Paks. */
class PakService : IPaks.Stub() {
    private val dir = File("/storage/emulated/0/$PAK_PATH")

    override fun destroy() = exitProcess(0)

    private fun result(block: () -> String): String = try {
        block()
    } catch (e: Exception) {
        "!" + (e.message ?: "Could not access the game folder.")
    }

    private fun checkFolder() {
        check(dir.isDirectory && dir.canRead() && dir.canWrite()) {
            "Open Silver Palace once to finish downloading game data, then check access again."
        }
    }

    private fun target(name: String): File {
        checkFolder()
        val file = File(dir, validateName(name))
        check(file.canonicalFile.parentFile == dir.canonicalFile)
        return file
    }

    private fun current(file: File): String {
        if (!file.exists()) return ""
        check(file.isFile && file.length() <= MAX_BYTES) { "Another file uses this name." }
        return file.digest()
    }

    private fun checkChange(file: File, expected: String) {
        check(current(file) == expected) { "This PAK changed outside Silvara. Nothing was overwritten." }
        val pidof = ProcessBuilder("/system/bin/pidof", GAME).start()
        val processes = pidof.inputStream.bufferedReader().use { it.readText().trim() }
        check(pidof.waitFor() == 1 && processes.isEmpty()) {
            "Close Silver Palace completely before changing mods."
        }
    }

    override fun probe() = result { checkFolder(); "" }
    override fun hash(name: String) = result { current(target(name)) }

    @Synchronized
    override fun put(name: String, expected: String, digest: String, source: ParcelFileDescriptor) = result {
        ParcelFileDescriptor.AutoCloseInputStream(source).use { input ->
            val file = target(name)
            val stage = File.createTempFile(".silvara-", ".tmp", dir)
            try {
                stage.outputStream().use {
                    input.transferBounded(it, MAX_BYTES)
                    it.fd.sync()
                }
                validateContent(name, stage)
                check(stage.digest() == digest) { "PAK verification failed." }
                checkChange(file, expected)
                check(stage.renameTo(file)) { "Android could not activate the PAK." }
            } finally {
                stage.delete()
            }
        }
        ""
    }

    @Synchronized
    override fun remove(name: String, expected: String) = result {
        val file = target(name)
        require(expected.isNotEmpty())
        checkChange(file, expected)
        check(file.delete()) { "Android could not remove the PAK." }
        ""
    }
}
