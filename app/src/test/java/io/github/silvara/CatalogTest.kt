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
        assertEquals(listOf(MAP_ID), parseSearch(JSONObject().put("_aRecords", results)).map { it.id })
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
}
