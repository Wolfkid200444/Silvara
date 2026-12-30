package io.github.silvara

import android.os.ParcelFileDescriptor
import org.json.JSONObject
import java.io.File

data class Installed(
    val mod: Mod, val file: Download, val name: String, val sha: String,
    val enabled: Boolean, val conflict: Boolean = false,
    val companions: Map<String, String> = emptyMap(), val experimental: Boolean = false,
    val character: String = "",
    val category: String = if (character.isBlank()) "Other" else "Skins",
    val installedAt: Long = 0,
    val readme: String = "",
    val localPreviews: List<String> = emptyList()
) {
    val hashes get() = companions + (name to sha)
    fun json() = JSONObject().apply {
        put("id", mod.id); put("title", mod.title); put("author", mod.author); put("image", mod.image)
        put("file", file.id); put("archive", file.name); put("version", file.version)
        put("added", file.added); put("size", file.size); put("md5", file.md5)
        put("companions", JSONObject(companions))
        put("experimental", experimental)
        put("character", character); put("category", category); put("installedAt", installedAt)
        if (readme.isNotBlank()) put("readme", readme)
        if (localPreviews.isNotEmpty()) put("localPreviews", org.json.JSONArray(localPreviews))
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
                experimental = optBoolean("experimental"), character = optString("character"),
                category = optString("category").ifBlank { if (optString("character").isBlank()) "Other" else "Skins" },
                installedAt = optLong("installedAt"),
                readme = optString("readme"),
                localPreviews = optJSONArray("localPreviews")?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { p -> p.isNotBlank() } }
                }.orEmpty()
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
    fun managed(): Map<String, String> = emptyMap()
    fun purgeAll(): Int = 0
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
    override fun managed(): Map<String, String> {
        val files = JSONObject(service.managed().checked()).optJSONObject("files") ?: return emptyMap()
        return linkedMapOf<String, String>().apply {
            files.keys().forEach { key ->
                val sha = files.optString(key)
                if (runCatching { validateName(key) }.isSuccess && sha.matches(Regex("[0-9a-f]{64}"))) {
                    put(key, sha)
                }
            }
        }
    }
    override fun purgeAll() = service.purge().checked().toInt()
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

    fun profiles() = Loadouts.read(root)

    fun createProfile(name: String) {
        val state = profiles()
        check(!state.restoring) { "Reconnect to restore the previous profile first." }
        state.create(name, records(null).enabledIds()).save(root)
    }

    fun deleteProfile(name: String) = profiles().delete(name).save(root)

    fun switchProfile(game: GameFiles?, name: String) {
        val items = read(game)
        val state = profiles()
        check(!state.restoring) { "Reconnect to restore the previous profile first." }
        if (state.active == name) return
        val before = items.enabledIds()
        val target = state.sets.getValue(name)
        val saved = state.copy(sets = state.sets + (state.active to before))
        if (before != target) {
            check(game != null) { "Connect Shizuku to switch active mods." }
            check(!game.isRunning()) { CLOSE_GAME }
            check(items.none { it.conflict }) { "Resolve file conflicts before switching profiles." }
            // A process death or failed Binder call must not leave a partially applied set.
            saved.copy(restoring = true).save(root)
            try {
                applySet(game, items, target)
                saved.copy(active = name).save(root)
            } catch (failure: Exception) {
                runCatching { read(game) }.onFailure { failure.addSuppressed(it) }
                throw failure
            }
        } else saved.copy(active = name).save(root)
    }

    private fun applySet(game: GameFiles, items: List<Installed>, target: Set<Int>) {
        val desired = items.map { it.copy(enabled = it.mod.id in target) }
        desired.forEach { checkCharacter(desired, it) }
        for (item in items.sortedByDescending { it.enabled }) {
            if (item.enabled == (item.mod.id in target)) continue
            check(!game.isRunning()) { CLOSE_GAME }
            check(!item.conflict) { "Check the game files before switching profiles." }
            apply(game, item, item.copy(enabled = !item.enabled))
        }
    }

    fun read(game: GameFiles? = null): List<Installed> {
        val items = records(game)
        val state = profiles()
        if (game == null || !state.restoring) return items
        applySet(game, items, state.sets.getValue(state.active))
        state.copy(restoring = false).save(root)
        return records(game)
    }

    fun verify(game: GameFiles): List<Installed> = read(game).also { items ->
        for (item in items) {
            check(!item.conflict && item.hashes.values.all { item.payload(it).digest() == it }) {
                "File mismatch for ${item.mod.title}."
            }
        }
    }

    fun orphans(game: GameFiles): Map<String, String> {
        val tracked = records(null).flatMap { it.hashes.keys }.map { it.lowercase() }.toSet()
        return game.managed().filter { (name, sha) ->
            name.lowercase() !in tracked && game.hash(name) == sha
        }
    }

    fun cleanOrphans(game: GameFiles): Int {
        check(!game.isRunning()) { CLOSE_GAME }
        val leftovers = orphans(game)
        for ((name, sha) in leftovers) {
            game.remove(name, sha)
        }
        return leftovers.size
    }

    fun purgeGameFolder(game: GameFiles): Int {
        check(!game.isRunning()) { CLOSE_GAME }
        val removed = game.purgeAll()
        read(game)
        return removed
    }

    private fun records(game: GameFiles?): List<Installed> = root.listFiles().orEmpty()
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

    fun install(game: GameFiles, profile: Profile, unpacked: UnpackedArchive, autoEnable: Boolean = true) {
        val file = requireNotNull(profile.download)
        val all = read(game)
        val old = all.find { it.mod.id == profile.mod.id }
        check(old == null || file.newerThan(old.file)) { "This version is already installed." }
        val primaryName = validateName(unpacked.primary)
        val primaryFile = unpacked.files.getValue(unpacked.primary)
        val extras = unpacked.files.filterKeys { it != unpacked.primary }.entries.associate { (k, v) ->
            validateName(k) to v.digest()
        }
        val inUse = profile.character.isNotBlank() && all.any { it.enabled && it.character == profile.character }
        val enable = old?.enabled ?: (autoEnable && !inUse && !game.isRunning())
        if (old?.enabled == true) check(!game.isRunning()) { CLOSE_GAME }

        val modDir = File(root, profile.mod.id.toString()).apply { mkdirs() }
        val savedPreviews = if (unpacked.images.isNotEmpty()) {
            val destPreviews = File(modDir, "previews").apply { deleteRecursively(); mkdirs() }
            unpacked.images.mapIndexed { idx, img ->
                val target = File(destPreviews, "preview_$idx.${img.extension.ifBlank { "png" }}")
                img.copyTo(target, overwrite = true)
                target.absolutePath
            }
        } else old?.localPreviews.orEmpty()

        val effectiveMod = if (profile.mod.image.isBlank() && savedPreviews.isNotEmpty()) {
            profile.mod.copy(image = savedPreviews.first())
        } else profile.mod

        val item = Installed(effectiveMod, file, primaryName, primaryFile.digest(), enable,
            companions = extras, experimental = profile.experimental, character = profile.character,
            category = if (profile.character.isNotBlank()) "Skins" else profile.category,
            installedAt = old?.installedAt ?: System.currentTimeMillis(),
            readme = unpacked.readme.ifBlank { old?.readme.orEmpty() },
            localPreviews = savedPreviews)
        checkCharacter(all, item)
        check(old?.conflict != true && (old == null || old.hashes.keys == item.hashes.keys)) {
            "The mod’s file set changed. Review and remove the old version before installing."
        }
        val itemNames = item.hashes.keys.map { it.lowercase() }.toSet()
        check(all.none { other -> other.mod.id != profile.mod.id && other.hashes.keys.any { it.lowercase() in itemNames } }) {
            "Another mod already manages this file."
        }
        item.hashes.forEach { (filename, hash) ->
            val source = unpacked.files.getValue(filename)
            val payload = item.payload(hash)
            if (payload.exists() && payload.digest() == hash) source.delete()
            else check(source.renameTo(payload) || (source.copyTo(payload, overwrite = true).let { source.delete(); true })) {
                "Could not save the mod to the library."
            }
        }
        apply(game, old, item)
    }

    fun install(game: GameFiles, profile: Profile, name: String, pak: File, autoEnable: Boolean = true) {
        val primaryExt = validateName(name).substringAfterLast('.').lowercase()
        val files = linkedMapOf(validateName(name) to pak)
        modExtensions.filter { it != primaryExt && pak.part(it, primaryExt).exists() }.forEach { ext ->
            val sideName = validateName(name.substringBeforeLast('.') + ".$ext")
            files[sideName] = pak.part(ext, primaryExt)
        }
        install(game, profile, UnpackedArchive(validateName(name), files), autoEnable)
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
            val state = profiles()
            state.copy(sets = state.sets.mapValues { it.value - item.mod.id }).save(root)
            check(File(item.dir(), "current").delete()) { "Cannot remove the library entry." }
            item.hashes.values.forEach { item.payload(it).delete() }
            File(item.dir(), "previews").deleteRecursively()
            item.dir().delete()
        }
    }
}
