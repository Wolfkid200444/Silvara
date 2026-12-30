package io.github.silvara

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Listing(val mod: Mod, val category: String, val character: String,
                   val added: Long, val updated: Long, val likes: Int) {
    val group get() = character.ifBlank { category }
    fun json() = JSONObject().apply {
        put("id", mod.id); put("name", mod.title); put("author", mod.author); put("image", mod.image)
        put("category", category); put("character", character)
        put("added", added); put("updated", updated); put("likes", likes)
    }
}

enum class CatalogFilter(val label: String) {
    All("All"), Tested("Tested"), Skins("Skins"), Favorites("Favorites"), Gameplay("Gameplay"), Other("Other")
}
enum class CatalogSort(val label: String) {
    Newest("Newest"), Likes("Most liked"), Updated("Recently updated"), Name("A–Z")
}
enum class LibraryFilter(val label: String) {
    All("All"), Enabled("Enabled"), Disabled("Disabled"), Favorites("Favorites"), Updates("Updates")
}
enum class LibrarySort(val label: String) {
    Newest("Date added"), Title("Name"), Character("Character"), Active("Enabled first"), Size("Largest download")
}

enum class Availability { Variants, Tested, Android, Experimental, Unavailable }

val Profile.availability get() = when {
    download?.confirmedOnAndroid(mod.id) == true || variants.any { it.confirmedOnAndroid(mod.id) } -> Availability.Tested
    download == null && variants.isNotEmpty() -> Availability.Variants
    download == null -> Availability.Unavailable
    experimental -> Availability.Experimental
    else -> Availability.Android
}

private val link = Regex("(?i)(?:(?:https?://)?(?:www[.])?gamebanana[.]com/mods/)?([0-9]{1,9})/?(?:[?#].*)?")
fun submissionId(text: String) = link.matchEntire(text.trim())?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }

private val spaces = Regex("\\s+")
private fun String.searchable() = lowercase().replace('’', '\'')

private class Search(text: String) {
    private val id = submissionId(text)
    private val words = text.trim().searchable().split(spaces)

    fun matches(mod: Mod, group: String): Boolean {
        if (id != null) return mod.id == id
        val haystack = "${mod.title} ${mod.author} $group".searchable()
        return words.all { it in haystack }
    }
}

data class CatalogQuery(val text: String = "", val filter: CatalogFilter = CatalogFilter.All,
                        val character: String = "", val sort: CatalogSort = CatalogSort.Newest) {
    fun select(items: List<Listing>, favorites: Set<Int>, availability: Map<Int, Availability>): List<Listing> {
        val search = Search(text)
        val filtered = items.filter {
            (character.isEmpty() || it.character == character) &&
            search.matches(it.mod, "${it.character} ${it.category}") && when (filter) {
                CatalogFilter.All -> true
                CatalogFilter.Tested -> availability[it.mod.id] == Availability.Tested
                CatalogFilter.Favorites -> it.mod.id in favorites
                CatalogFilter.Skins -> it.category == "Skins"
                CatalogFilter.Gameplay -> it.category == "Gameplay"
                CatalogFilter.Other -> it.category != "Skins" && it.category != "Gameplay"
            }
        }
        return when (sort) {
            CatalogSort.Newest -> filtered.sortedByDescending { it.added }
            CatalogSort.Updated -> filtered.sortedByDescending { it.updated }
            CatalogSort.Likes -> filtered.sortedByDescending { it.likes }
            CatalogSort.Name -> filtered.sortedBy { it.mod.title.lowercase() }
        }
    }
}

data class LibraryQuery(val text: String = "", val filter: LibraryFilter = LibraryFilter.All,
                        val sort: LibrarySort = LibrarySort.Newest, val character: String = "",
                        val category: String = "") {
    fun select(items: List<Installed>, favorites: Set<Int>, updates: Set<Int>): List<Installed> {
        val search = Search(text)
        val filtered = items.filter {
            (character.isEmpty() || it.character == character) &&
            (category.isEmpty() || it.category == category) &&
            search.matches(it.mod, "${it.character} ${it.category} ${it.name} ${it.file.name}") && when (filter) {
                LibraryFilter.All -> true
                LibraryFilter.Enabled -> it.enabled
                LibraryFilter.Disabled -> !it.enabled
                LibraryFilter.Favorites -> it.mod.id in favorites
                LibraryFilter.Updates -> it.mod.id in updates
            }
        }.sortedBy { it.mod.title.lowercase() }
        return when (sort) {
            LibrarySort.Newest -> filtered.sortedByDescending { it.installedAt }
            LibrarySort.Title -> filtered
            LibrarySort.Character -> filtered.sortedBy { it.character.ifBlank { "\uffff" } }
            LibrarySort.Active -> filtered.sortedByDescending { it.enabled }
            LibrarySort.Size -> filtered.sortedByDescending { it.file.size }
        }
    }
}

/** The index can shift between page requests. Only complete snapshots belong in the disk cache. */
suspend fun fetchCatalog(
    fetch: suspend (Int) -> Pair<List<Listing>, Boolean>,
    preview: (List<Listing>) -> Unit = {}
): List<Listing> {
    val fresh = linkedMapOf<Int, Listing>()
    for (page in 1..40) {
        val (batch, complete) = fetch(page)
        batch.forEach { fresh[it.mod.id] = it }
        if (complete) return fresh.values.toList()
        preview(fresh.values.toList())
    }
    error("Catalog is too large to refresh in one pass.")
}

class CatalogCache(private val file: File) {
    fun read(): List<Listing> = runCatching {
        JSONArray(file.readText()).objects().map {
            Listing(Mod(it.getInt("id"), it.getString("name"), it.getString("author"), it.getString("image")),
                it.getString("category"), it.getString("character"), it.getLong("added"),
                it.getLong("updated"), it.getInt("likes"))
        }.distinctBy { it.mod.id }
    }.getOrDefault(emptyList())

    fun write(items: List<Listing>) {
        val temp = File(file.parentFile, "catalog.tmp")
        try {
            temp.writeText(JSONArray(items.map { it.json() }).toString())
            check(temp.renameTo(file))
        } finally {
            temp.delete()
        }
    }
}
