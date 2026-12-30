package io.github.silvara

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

const val DEFAULT_PROFILE = "Default"

fun List<Installed>.enabledIds() = filter { it.enabled }.map { it.mod.id }.toSet()

// The game folder is authoritative for the active profile. Snapshot it when switching away.
data class Loadouts(
    val active: String = DEFAULT_PROFILE,
    val sets: Map<String, Set<Int>> = mapOf(DEFAULT_PROFILE to emptySet()),
    val restoring: Boolean = false
) {
    fun create(name: String, enabled: Set<Int>): Loadouts {
        require(name.isNotBlank() && name == name.trim() && name.length <= 32)
        require(sets.keys.none { it.equals(name, true) }) { "That profile already exists." }
        return copy(active = name, sets = sets + (active to enabled) + (name to enabled))
    }

    fun delete(name: String): Loadouts {
        require(name != DEFAULT_PROFILE && name != active) { "Switch profiles before deleting this one." }
        return copy(sets = sets - name)
    }

    fun save(root: File) {
        root.mkdirs()
        val rows = sets.map { (name, ids) ->
            JSONObject().put("name", name).put("ids", JSONArray(ids.toList()))
        }
        val json = JSONObject().put("active", active).put("sets", JSONArray(rows)).put("restoring", restoring)
        val tmp = File(root, "profiles.tmp")
        tmp.outputStream().use { it.write(json.toString().toByteArray()); it.fd.sync() }
        check(tmp.renameTo(File(root, "profiles.json"))) { "Couldn’t save profiles." }
    }

    companion object {
        fun read(root: File): Loadouts {
            val file = File(root, "profiles.json")
            if (!file.exists()) return Loadouts()
            val json = JSONObject(file.readText())
            val sets = json.getJSONArray("sets").objects().associate { row ->
                val ids = row.getJSONArray("ids")
                row.getString("name") to (0 until ids.length()).map { ids.getInt(it) }.toSet()
            }
            val active = json.getString("active")
            check(DEFAULT_PROFILE in sets && active in sets) { "Invalid profile data." }
            return Loadouts(active, sets, json.getBoolean("restoring"))
        }
    }
}
