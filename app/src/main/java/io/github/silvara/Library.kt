package io.github.silvara

import android.os.ParcelFileDescriptor
import org.json.JSONObject
import java.io.File

data class Installed(
    val mod: Mod, val file: Download, val name: String, val sha: String,
    val enabled: Boolean, val conflict: Boolean = false,
    val companions: Map<String, String> = emptyMap(), val experimental: Boolean = false,
    val character: String = ""
) {
    val hashes get() = companions + (name to sha)
    fun json() = JSONObject().apply {
        put("id", mod.id); put("title", mod.title); put("author", mod.author); put("image", mod.image)
        put("file", file.id); put("archive", file.name); put("version", file.version)
        put("added", file.added); put("size", file.size); put("md5", file.md5)
        put("companions", JSONObject(companions))
        put("experimental", experimental)
        put("character", character)
        put("name", name); put("sha", sha); put("enabled", enabled)
    }

    companion object {
        fun read(json: JSONObject) = with(json) {
            Installed(
                Mod(getInt("id"), getString("title"), getString("author"), getString("image")),
                Download(getInt("file"), getString("archive"), getString("version"),
                    getLong("added"), getLong("size"), getString("md5")),
                validateName(getString("name")), getString("sha").also {
                    require(it.matches(Regex("[0-9a-f]{64}")))
                }, getBoolean("enabled"),
                companions = optJSONObject("companions")?.let { parts ->
                    parts.keys().asSequence().associate { name ->
                        validateName(name) to parts.getString(name).also { require(it.matches(Regex("[0-9a-f]{64}"))) }
                    }
                }.orEmpty(),
                experimental = optBoolean("experimental"), character = optString("character")
            )
        }
    }
}

fun String.checked(): String {
    check(!startsWith('!')) { drop(1) }
    return this
}

const val CLOSE_GAME = "Silver Palace is still running. Close it completely before changing active mods."

interface GameFiles {
    fun isRunning(): Boolean
    fun hash(name: String): String
    fun put(name: String, expected: String, sha: String, source: File)
    fun remove(name: String, expected: String)
}

class RemoteFiles(private val service: IPaks) : GameFiles {
    override fun isRunning() = service.isRunning()
    override fun hash(name: String) = service.hash(name).checked()
    override fun put(name: String, expected: String, sha: String, source: File) {
        ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use {
            service.put(name, expected, sha, it).checked()
        }
    }
    override fun remove(name: String, expected: String) {
        service.remove(name, expected).checked()
    }
}

/** All operations are serialized by the view model, including reconciling after process death. */
class Library(private val root: File) {
    private fun Installed.dir() = File(root, mod.id.toString()).apply { mkdirs() }
    private fun Installed.payload(hash: String) = File(dir(), "$hash.pak")
    private fun File.record() = if (exists()) Installed.read(JSONObject(readText())) else null
    private fun Installed.save(filename: String = "current") {
        val part = File(dir(), "record.tmp")
        part.outputStream().use { it.write(json().toString().toByteArray()); it.fd.sync() }
        check(part.renameTo(File(dir(), filename))) { "Could not save the mod library." }
    }

    private fun Installed.active() = if (enabled) hashes else emptyMap()

    // Complete sets are switched on with the PAK last, and switched off with the PAK first.
    // A pending record also survives a process death between two Binder calls.
    private fun apply(game: GameFiles, before: Installed?, after: Installed) {
        val old = before?.active().orEmpty()
        val next = after.active()
        val names = after.hashes.keys.sortedBy { if (it == after.name) 1 else 0 }
        if (names.any { game.hash(it) != old[it].orEmpty() }) error("A game file changed. Nothing was overwritten.")
        after.save("pending")
        try {
            for (name in if (after.enabled) names else names.reversed()) {
                val hash = next[name]
                if (hash == old[name]) continue
                if (hash == null) game.remove(name, old.getValue(name))
                else game.put(name, old[name].orEmpty(), hash, after.payload(hash))
            }
            after.save()
            File(after.dir(), "pending").delete()
        } catch (e: Exception) {
            recover(game, before, after)
            throw e
        }
    }

    private fun recover(game: GameFiles, before: Installed?, after: Installed) {
        val next = after.active()
        val old = before?.active().orEmpty()
        val actual = after.hashes.keys.associateWith { game.hash(it) }
        if (actual.all { (name, hash) -> hash == next[name].orEmpty() }) {
            after.save()
        } else {
            // Restore only files we can prove we changed. Never claim foreign data.
            for ((name, current) in actual.entries.sortedBy { if (it.key == after.name) 1 else 0 }) {
                if (current == old[name].orEmpty() || current != next[name].orEmpty()) continue
                val previous = old[name]
                if (previous == null) game.remove(name, current)
                else game.put(name, current, previous, requireNotNull(before).payload(previous))
            }
        }
        File(after.dir(), "pending").delete()
    }

    fun read(game: GameFiles? = null): List<Installed> = root.listFiles().orEmpty()
        .filter { it.isDirectory && it.name.toIntOrNull() != null }.mapNotNull { folder ->
            val current = File(folder, "current")
            if (game != null) File(folder, "pending").record()?.let { recover(game, current.record(), it) }
            val record = current.record()
            if (game != null) {
                val hashes = record?.hashes?.values.orEmpty()
                folder.listFiles().orEmpty().filter { it.extension == "pak" && it.nameWithoutExtension !in hashes }
                    .forEach { it.delete() }
            }
            if (record == null || game == null) return@mapNotNull record
            val actual = record.hashes.keys.associateWith { game.hash(it) }
            val enabled = actual == record.hashes
            val conflict = !enabled && actual.values.any { it.isNotEmpty() }
            val result = record.copy(enabled = enabled, conflict = conflict)
            if (!conflict && enabled != record.enabled) result.save()
            result
        }.sortedBy { it.mod.title.lowercase() }

    private fun checkCharacter(all: List<Installed>, item: Installed) {
        if (!item.enabled || item.character.isBlank()) return
        val other = all.firstOrNull {
            it.enabled && it.mod.id != item.mod.id && it.character == item.character
        }
        check(other == null) { "Disable ${other?.mod?.title} before enabling another ${item.character} skin." }
    }

    fun install(game: GameFiles, profile: Profile, name: String, pak: File, autoEnable: Boolean = true) {
        val file = requireNotNull(profile.download)
        val all = read(game)
        val old = all.find { it.mod.id == profile.mod.id }
        check(old == null || file.newerThan(old.file)) { "This version is already installed." }
        val extras = sidecars.filter { pak.part(it).exists() }.associate {
            validateName(name.substringBeforeLast('.') + ".$it") to pak.part(it).digest()
        }
        check(extras.isEmpty() || extras.size == 2)
        // Downloads may finish after the user has returned to the game. Keep the files private
        // until they explicitly enable the mod when the game is closed.
        val inUse = profile.character.isNotBlank() && all.any { it.enabled && it.character == profile.character }
        val enable = old?.enabled ?: (autoEnable && !inUse && !game.isRunning())
        if (old?.enabled == true) check(!game.isRunning()) { CLOSE_GAME }
        val item = Installed(profile.mod, file, validateName(name), pak.digest(), enable,
            companions = extras, experimental = profile.experimental, character = profile.character)
        checkCharacter(all, item)
        check(old?.conflict != true && (old == null || old.hashes.keys == item.hashes.keys)) {
            "The mod’s file set changed. Review and remove the old version before installing."
        }
        check(all.none { it.mod.id != profile.mod.id && it.name.equals(name, true) }) {
            "Another mod already manages this file."
        }
        item.hashes.forEach { (filename, hash) ->
            val source = pak.part(filename.substringAfterLast('.').lowercase())
            val payload = item.payload(hash)
            if (payload.exists() && payload.digest() == hash) source.delete()
            else check(source.renameTo(payload)) { "Could not save the mod to the library." }
        }
        apply(game, old, item)
    }

    fun change(game: GameFiles, item: Installed, remove: Boolean) {
        val all = read(game)
        check(!item.conflict && item == all.find { it.mod.id == item.mod.id }) {
            "The installed files changed. Refresh the library first."
        }
        val next = item.copy(enabled = !remove && !item.enabled)
        checkCharacter(all, next)
        if (item.enabled != next.enabled) {
            check(!game.isRunning()) { CLOSE_GAME }
            apply(game, item, next)
        }
        if (remove) {
            check(File(item.dir(), "current").delete()) { "Cannot remove the library entry." }
            item.hashes.values.forEach { item.payload(it).delete() }
            item.dir().delete()
        }
    }
}
