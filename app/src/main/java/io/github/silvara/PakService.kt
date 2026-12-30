package io.github.silvara

import android.os.ParcelFileDescriptor
import org.json.JSONObject
import java.io.File
import kotlin.system.exitProcess

/** Shizuku user service. Its entire write surface is flat Unreal mod files in Saved/Paks. */
class PakService : IPaks.Stub() {
    private val dir = File("/storage/emulated/0/$PAK_PATH")
    private val manifestFile = File(dir, ".silvara.json")

    private fun readManifest(): MutableMap<String, String> {
        if (!manifestFile.isFile) return linkedMapOf()
        return runCatching {
            val files = JSONObject(manifestFile.readText()).optJSONObject("files") ?: return@runCatching linkedMapOf()
            linkedMapOf<String, String>().apply {
                files.keys().forEach { key ->
                    val sha = files.optString(key)
                    if (runCatching { validateName(key) }.isSuccess && sha.matches(Regex("[0-9a-f]{64}"))) {
                        put(key, sha)
                    }
                }
            }
        }.getOrDefault(linkedMapOf())
    }

    private fun writeManifest(entries: Map<String, String>) {
        if (entries.isEmpty()) {
            manifestFile.delete()
            return
        }
        val stage = File.createTempFile(".silvara-manifest-", ".tmp", dir)
        try {
            val payload = JSONObject().put("files", JSONObject(entries)).toString().toByteArray()
            stage.outputStream().use { it.write(payload); it.fd.sync() }
            stage.renameTo(manifestFile)
        } finally {
            stage.delete()
        }
    }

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

    override fun isRunning(): Boolean {
        val pidof = ProcessBuilder("/system/bin/pidof", GAME).redirectErrorStream(true).start()
        val output = pidof.inputStream.bufferedReader().use { it.readText().trim() }
        val result = pidof.waitFor()
        check(result == 0 || result == 1 && output.isEmpty()) { "Could not check Silver Palace. Reconnect Shizuku." }
        return result == 0
    }

    // Called only from the confirmation dialog. No caller-provided commands or packages.
    @Synchronized
    override fun stopGame() = result {
        if (isRunning()) {
            val stop = ProcessBuilder("/system/bin/cmd", "activity", "force-stop", "--user", "0", GAME)
                .redirectErrorStream(true).start()
            val output = stop.inputStream.bufferedReader().use { it.readText() }
            check(stop.waitFor() == 0 && !output.contains("Exception")) {
                "Android blocked the stop request. Open Silver Palace’s app info to force stop it."
            }
            repeat(12) {
                if (!isRunning()) return@result ""
                Thread.sleep(150)
            }
            error("Silver Palace is still running. Close it in Android settings.")
        }
        ""
    }

    private fun checkChange(file: File, expected: String) {
        check(current(file) == expected) { "This file changed outside Silvara. Nothing was overwritten." }
        check(!isRunning()) { CLOSE_GAME }
    }

    override fun probe() = result { checkFolder(); "" }
    override fun hash(name: String) = result { current(target(name)) }
    @Synchronized
    override fun managed() = result {
        checkFolder()
        JSONObject().put("files", JSONObject(readManifest())).toString()
    }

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
                writeManifest(readManifest().apply { put(file.name, digest) })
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
        writeManifest(readManifest().apply { remove(file.name) })
        ""
    }

    @Synchronized
    override fun purge() = result {
        checkFolder()
        check(!isRunning()) { CLOSE_GAME }
        var removed = 0
        dir.listFiles().orEmpty().forEach { entry ->
            if (entry.isFile && entry.extension.lowercase() in modExtensions) {
                check(entry.delete()) { "Android could not remove ${entry.name}." }
                removed++
            }
        }
        manifestFile.delete()
        removed.toString()
    }
}
