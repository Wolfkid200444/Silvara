package io.github.silvara

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class BrowseTest {
    @get:Rule val temp = TemporaryFolder()

    private val skin = Listing(Mod(ASHLEY_ID, "Ashley's Assistant outfit", "balticag", ""),
        "Skins", "Cinderella", 10, 90, 4)
    private val map = Listing(Mod(MAP_ID, "SP Interactive Map", "Ovolya", "https://images.gamebanana.com/preview.jpg"),
        "Other/Misc", "", 15, 80, 15)
    private val rex = Listing(Mod(33, "Blue suit", "Painter", ""), "Skins", "Rex", 20, 85, 5)
    private val hud = Listing(Mod(44, "HUD", "Ovolya", ""), "Gameplay", "", 30, 70, 23)
    private val all = listOf(map, skin, rex, hud)
    private val saved = setOf(ASHLEY_ID, hud.mod.id)
    private val checked = mapOf(MAP_ID to Availability.Tested, ASHLEY_ID to Availability.Experimental,
        rex.mod.id to Availability.Unavailable, hud.mod.id to Availability.Android)

    private fun catalog(text: String = "", filter: CatalogFilter = CatalogFilter.All,
                        character: String = "", sort: CatalogSort = CatalogSort.Newest) =
        CatalogQuery(text, filter, character, sort).select(all, saved, checked)

    @Test fun multipleWordsCanSpanTitleAuthorAndCharacter() {
        assertEquals(listOf(skin), catalog("  cinderELLA   balticag  Ashley’s\t"))
        assertEquals(listOf(hud, map), catalog("ovolya"))
        assertEquals(listOf(rex), catalog("rex blue"))
        assertTrue(catalog("not present").isEmpty())
    }

    @Test fun acceptsOnlyPositiveIdsOrGameBananaModLinks() {
        for (query in listOf(" $MAP_ID ", "https://www.gamebanana.com/mods/$MAP_ID/",
            "https://gamebanana.com/mods/$MAP_ID?ref=share", "gamebanana.com/mods/$MAP_ID#Files")) {
            assertEquals(MAP_ID, submissionId(query))
            assertEquals(listOf(map), catalog(query))
        }
        for (bad in listOf("0", "99999999999", "-123", "abc/$MAP_ID", "gamebanana.com/tools/$MAP_ID",
            "https://gamebanana.com.bad.test/mods/$MAP_ID", "https://example.org/mods/$MAP_ID"))
            assertNull(submissionId(bad))
    }

    @Test fun categoriesFavoritesAndCheckedDownloadsAreSeparate() {
        assertEquals(listOf(map), catalog(filter = CatalogFilter.Tested))
        assertEquals(listOf(hud, skin), catalog(filter = CatalogFilter.Favorites))
        assertEquals(listOf(rex, skin), catalog(filter = CatalogFilter.Skins))
        assertEquals(listOf(skin), catalog(filter = CatalogFilter.Skins, character = "Cinderella"))
        assertEquals(listOf(hud), catalog(filter = CatalogFilter.Gameplay))
        assertEquals(listOf(map), catalog(filter = CatalogFilter.Other))
        assertEquals(listOf(hud), catalog("Ovolya", CatalogFilter.Favorites))
        assertTrue(CatalogQuery(filter = CatalogFilter.Tested).select(all, saved, emptyMap()).isEmpty())
    }

    @Test fun eachSortUsesItsOwnField() {
        assertEquals(listOf(hud, rex, map, skin), catalog())
        assertEquals(listOf(skin, rex, map, hud), catalog(sort = CatalogSort.Updated))
        assertEquals(listOf(hud, map, rex, skin), catalog(sort = CatalogSort.Likes))
        assertEquals(listOf(skin, rex, hud, map), catalog(sort = CatalogSort.Name))
    }

    private fun installed(entry: Listing, size: Long, enabled: Boolean) = Installed(entry.mod,
        Download(20, "archive_${entry.mod.id}.zip", "1", 1, size, "0".repeat(32)),
        "test_${entry.mod.id}.pak", "a".repeat(64), enabled, character = entry.character)
    private val library = listOf(installed(rex, 3, true), installed(map, 8, true), installed(skin, 5, false))
    private fun libraryIds(text: String = "", filter: LibraryFilter = LibraryFilter.All,
                           sort: LibrarySort = LibrarySort.Title) =
        LibraryQuery(text, filter, sort).select(library, saved, setOf(MAP_ID)).map { it.mod.id }

    @Test fun librarySupportsFileSearchAndStatusFiltersIncludingSharedFavorites() {
        assertEquals(listOf(33), libraryIds("TEST_33.PAK"))
        assertEquals(listOf(MAP_ID), libraryIds("archive_$MAP_ID"))
        assertEquals(listOf(MAP_ID), libraryIds(map.mod.url))
        assertEquals(listOf(ASHLEY_ID), libraryIds("Cinderella balticag"))
        assertEquals(listOf(33, MAP_ID), libraryIds(filter = LibraryFilter.Enabled))
        assertEquals(listOf(ASHLEY_ID), libraryIds(filter = LibraryFilter.Disabled))
        assertEquals(listOf(ASHLEY_ID), libraryIds(filter = LibraryFilter.Favorites))
        assertEquals(listOf(MAP_ID), libraryIds(filter = LibraryFilter.Updates))
        assertTrue(libraryIds("rex", LibraryFilter.Disabled).isEmpty())
    }

    @Test fun librarySortsByTitleCharacterEnabledStateAndDownloadSize() {
        assertEquals(listOf(ASHLEY_ID, 33, MAP_ID), libraryIds())
        assertEquals(listOf(ASHLEY_ID, 33, MAP_ID), libraryIds(sort = LibrarySort.Character))
        assertEquals(listOf(33, MAP_ID, ASHLEY_ID), libraryIds(sort = LibrarySort.Active))
        assertEquals(listOf(MAP_ID, ASHLEY_ID, 33), libraryIds(sort = LibrarySort.Size))
    }

    @Test fun catalogCacheRoundTripsReplacesAndIgnoresCorruption() {
        val file = File(temp.root, "catalog.json")
        val cache = CatalogCache(file)
        assertTrue(cache.read().isEmpty())
        cache.write(all)
        assertEquals(all, cache.read())
        cache.write(listOf(rex, rex))
        assertEquals(listOf(rex), cache.read())
        file.writeText("[{broken")
        assertTrue(cache.read().isEmpty())
        assertFalse(File(temp.root, "catalog.tmp").exists())
    }

    @Test fun paginationHandlesEmptyFilteredPagesAndDuplicateSubmissions() = runBlocking {
        val pages = listOf(listOf(map, skin), emptyList(), listOf(skin, rex, hud))
        val previews = mutableListOf<List<Listing>>()
        val loaded = fetchCatalog(fetch = { pages[it - 1] to (it == pages.size) },
            preview = { previews.add(it) })
        assertEquals(all, loaded)
        assertEquals(listOf(listOf(map, skin), listOf(map, skin)), previews)
    }

    @Test fun interruptedEnumerationNeverReturnsAPartialSnapshot() {
        var requests = 0
        assertThrows(IOException::class.java) {
            runBlocking {
                fetchCatalog(fetch = {
                    requests++
                    if (it == 2) throw IOException("No connection")
                    listOf(map) to false
                })
            }
        }
        assertEquals(2, requests)
    }

    @Test fun characterCategoryAndStatusCombineWithLocalInstallOrder() {
        val items = library.mapIndexed { i, mod -> mod.copy(installedAt = i.toLong() + 1) }
        assertEquals(items.reversed(), LibraryQuery().select(items, saved, emptySet()))
        val query = LibraryQuery(character = "Cinderella", category = "Skins", filter = LibraryFilter.Disabled)
        assertEquals(listOf(items.last()), query.select(items, saved, emptySet()))
        assertTrue(query.copy(category = "Other").select(items, saved, emptySet()).isEmpty())
        assertEquals(listOf(skin), catalog(filter = CatalogFilter.Favorites, character = "Cinderella"))
    }
}
