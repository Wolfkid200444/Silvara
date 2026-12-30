package io.github.silvara

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
    private fun file(id: Int, label: String) = JSONObject().apply {
        put("_idRow", id)
        put("_sFile", "sp_interactive_map_080_$label.zip")
        put("_sDescription", "SP Interactive Map for $label")
        put("_sVersion", "0.8")
        put("_nFilesize", 71940)
        put("_tsDateAdded", 1798135997)
        put("_sAvResult", "clean")
        put("_sAnalysisResult", "ok")
        put("_sMd5Checksum", "9a879fa33c0ba45cfc312539601c5410")
    }

    private fun mod(vararg files: JSONObject) = JSONObject().apply {
        put("_idRow", MAP_ID)
        put("_sName", "SP Interactive Map")
        put("_aGame", JSONObject().put("_idRow", GAME_ID))
        put("_sModelName", "Mod")
        put("_bHasFiles", true)
        put("_aFiles", JSONArray(files.toList()))
    }

    @Test fun selectsOnlyTheAndroidFile() {
        val json = mod(file(1952281, "Windows"), file(1952279, "android"))
        val result = parseProfile(MAP_ID, json)
        assertEquals("0.8", result.download?.version)
        assertEquals(1952279, result.download?.id)
        assertTrue(result.download!!.confirmedOnAndroid(MAP_ID))
        assertEquals(Availability.Tested, result.availability)
        assertEquals(Availability.Android, parseProfile(MAP_ID, mod(file(1952280, "Android"))).availability)
        assertEquals(Availability.Unavailable, parseProfile(MAP_ID, mod(file(1952281, "Windows"))).availability)
    }

    @Test fun combatReportOnlyAppliesToTheTestedSkinArchive() {
        val archive = file(1940180, "costume")
            .put("_sMd5Checksum", "e782e866a6a770787cb446cc5fa96ab8")
        val json = mod(archive).put("_idRow", ASHLEY_ID)
            .put("_aCategory", JSONObject().put("_idRow", CINDERELLA).put("_sName", "Cinderella"))
        fun profile() = parseProfile(ASHLEY_ID, json, setOf(CINDERELLA))
        val tested = profile()
        assertFalse(tested.experimental)
        assertTrue(tested.download!!.confirmedOnAndroid(ASHLEY_ID))
        assertFalse(tested.download.confirmedOnAndroid(MAP_ID))
        archive.put("_idRow", 1940181)
        assertTrue(profile().experimental)
        assertEquals(Availability.Experimental, profile().availability)
        archive.put("_idRow", 1940180).put("_sMd5Checksum", "0".repeat(32))
        assertTrue(profile().experimental)
        archive.put("_sMd5Checksum", "e782e866a6a770787cb446cc5fa96ab8").put("_sAvResult", "pending")
        assertNull(profile().download)
    }

    @Test fun excludesUnsupportedAndUnscannedFiles() {
        for (f in listOf(
            file(1, "Windows"),
            file(1, "Android").put("_bIsArchived", true),
            file(1, "Android").put("_sAvResult", "pending"),
            file(1, "Android").put("_nFilesize", MAX_BYTES + 1),
            file(1, "Android").put("_sFile", "android.exe"),
            file(1, "Android").put("_sMd5Checksum", ""),
            file(1, "Android").put("_sDescription", "not for Android")
        )) assertNull(parseProfile(MAP_ID, mod(f).put("_sText", "Android support planned")).download)
        assertNull(parseProfile(MAP_ID, mod(file(1, "Android"), file(2, "Android"))).download)
    }

    @Test fun rejectsOtherGamesAndMismatchedIds() {
        val other = mod().put("_aGame", JSONObject().put("_idRow", 1))
        assertThrows(IllegalArgumentException::class.java) { parseProfile(MAP_ID, other) }
        assertThrows(IllegalArgumentException::class.java) { parseProfile(2, mod()) }
        val results = JSONArray().put(other).put(mod()).put(mod()).put(mod().put("_bHasContentRatings", true))
        assertEquals(listOf(MAP_ID), parseListings(JSONObject().put("_aRecords", results)).map { it.mod.id })
    }

    @Test fun indexReadsCharacterCreatorAndCountsAndSkipsUnavailableListings() {
        val skin = mod().put("_idRow", ASHLEY_ID).put("_sName", "Assistant")
            .put("_aRootCategory", JSONObject().put("_sName", "Skins"))
            .put("_aSubCategory", JSONObject().put("_sName", "Cinderella"))
            .put("_aSubmitter", JSONObject().put("_sName", "balticag"))
            .put("_tsDateAdded", 123).put("_tsDateModified", 456).put("_nLikeCount", 78)
        val rows = JSONArray().put(mod().put("_bHasContentRatings", true))
            .put(mod().put("_bHasFiles", false)).put(mod().put("_sModelName", "Tool"))
            .put(mod().put("_bIsObsolete", true)).put(mod().put("_bIsPrivate", true))
            .put(mod().put("_bIsWithheld", true)).put(JSONObject()).put(skin).put(skin)
        assertEquals(Listing(Mod(ASHLEY_ID, "Assistant", "balticag", ""), "Skins", "Cinderella",
            123, 456, 78), parseListings(JSONObject().put("_aRecords", rows)).single())
    }

    private fun release() = JSONObject().apply {
        put("tag_name", "v1.10.2")
        put("assets", JSONArray().put(JSONObject().apply {
            put("name", "Silvara-1.10.2.apk")
            put("browser_download_url", "$GITHUB/releases/download/v1.10.2/Silvara-1.10.2.apk")
            put("digest", "sha256:" + "a".repeat(64))
            put("size", 1234)
        }))
    }

    @Test fun comparesNumericVersionsAndSkipsDrafts() {
        assertEquals(1010002, parseRelease(release(), 1009999)?.code)
        assertNull(parseRelease(release(), 1010002))
        assertNull(parseRelease(release(), 1011000))
        assertNull(parseRelease(release().put("prerelease", true), 1))
        assertNull(parseRelease(release().put("draft", true), 1))
    }

    @Test fun requiresExactApkAndDigest() {
        for (key in listOf("browser_download_url", "name", "digest", "size")) {
            val json = release()
            json.getJSONArray("assets").getJSONObject(0).remove(key)
            assertThrows(Exception::class.java) { parseRelease(json, 1) }
        }
    }

    @Test fun variantsRequireExplicitChoiceAndExcludeUnsafeFiles() {
        val result = parseProfile(MAP_ID, mod(file(1, "Android"), file(2, "Android"),
            file(3, "Windows"), file(4, "Android").put("_sAvResult", "pending")))
        assertNull(result.download)
        assertEquals(Availability.Variants, result.availability)
        assertEquals(listOf(1, 2), result.variants.map { it.id })
    }

    @Test fun allowsUnlabeledNonSkinModsAndIoStoreExtensions() {
        val uidOnly = file(1937231, "hideuid").put("_sFile", "hideuid_55a65.zip")
            .put("_sDescription", "Only hides your UID")
            .put("_sMd5Checksum", "7ae8241c7662296d210aeb15a183a19f")
        val uidPing = file(1937476, "hideuid_ping").put("_sFile", "hideuid_ping.zip")
            .put("_sDescription", "Hides the ping label as well.")
            .put("_sMd5Checksum", "264f0a30c930165a22edba9fc9676cb2")
        val hideUid = mod(uidOnly, uidPing).put("_idRow", 757630).put("_sName", "Hide UID")
            .put("_aCategory", JSONObject().put("_idRow", 42897).put("_sName", "Other/Misc"))
        val parsed = parseProfile(757630, hideUid)
        assertEquals(Availability.Tested, parsed.availability)
        assertEquals(listOf(1937231, 1937476), parsed.variants.map { it.id })
        assertTrue(parsed.variants.all { it.confirmedOnAndroid(757630) })

        val directUtoc = file(1950001, "iostore").put("_sFile", "NoHud_P.utoc")
            .put("_sDescription", "IoStore table")
        val single = parseProfile(757630, mod(directUtoc).put("_idRow", 757630))
        assertEquals(1950001, single.download?.id)
        assertEquals(Availability.Experimental, single.availability)

        val reshade = file(1950002, "reshade").put("_sFile", "preset_reshade.zip")
            .put("_sDescription", "ReShade preset")
        assertEquals(Availability.Unavailable, parseProfile(757630, mod(reshade).put("_idRow", 757630)).availability)
    }
}
