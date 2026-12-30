package io.github.silvara

import org.json.JSONArray
import org.json.JSONObject

const val ASHLEY_ID = 758581
const val SKINS = 52707
const val CINDERELLA = 52712
const val MAP_ID = 759392
const val GAME_ID = 24145
const val REPO = "Wolfkid200444/Silvara"
const val GITHUB = "https://github.com/$REPO"
const val GB = "https://gamebanana.com"
const val SHIZUKU = "moe.shizuku.privileged.api"

data class Mod(val id: Int, val title: String, val author: String, val image: String) {
    val local get() = id < 0
    val url get() = "$GB/mods/$id"
}

object VerifiedMods {
    private val entries: Map<Int, Set<Pair<Int, String>>> by lazy {
        val text = VerifiedMods::class.java.classLoader
            ?.getResourceAsStream("verified-mods.json")
            ?.bufferedReader()
            ?.use { it.readText() }
            ?: return@lazy emptyMap()
        JSONArray(text).objects().associate { entry ->
            val modId = entry.getInt("modId")
            val files = entry.optJSONArray("files").objects().map { f ->
                f.getInt("id") to f.getString("md5").lowercase()
            }.toSet()
            modId to files
        }
    }

    val modIds: Set<Int> get() = entries.keys

    fun isVerified(modId: Int, fileId: Int, md5: String): Boolean =
        entries[modId]?.contains(fileId to md5.lowercase()) == true
}

data class Download(val id: Int, val name: String, val version: String, val added: Long,
                    val size: Long, val md5: String) {
    val label get() = when {
        version.startsWith("#") -> "File $id"
        version.firstOrNull()?.isDigit() == true -> "v$version"
        else -> version
    }

    fun confirmedOnAndroid(modId: Int) = VerifiedMods.isVerified(modId, id, md5)

    fun newerThan(old: Download) = id != old.id && (added > old.added || added == old.added && id > old.id)
}

data class Profile(val mod: Mod, val download: Download?, val summary: String, val reason: String,
                   val experimental: Boolean = false, val character: String = "",
                   val previews: List<String> = emptyList(),
                   val category: String = "Other", val variants: List<Download> = emptyList(),
                   val likes: Int = 0, val downloads: Int = 0, val views: Int = 0)

fun JSONArray?.objects() = (0 until (this?.length() ?: 0)).mapNotNull { this?.optJSONObject(it) }

private fun JSONObject.text(key: String) = optString(key).takeUnless { it == "null" }.orEmpty().trim()
private fun JSONObject.mod(): Mod {
    require(getJSONObject("_aGame").getInt("_idRow") == GAME_ID) { "Choose a Silver Palace mod." }
    require(!optBoolean("_bIsTrashed") && !optBoolean("_bIsWithheld") &&
        !optBoolean("_bIsPrivate") && !optBoolean("_bIsObsolete")) { "This mod is unavailable." }
    val picture = optJSONObject("_aPreviewMedia")?.optJSONArray("_aImages")?.optJSONObject(0)
    val image = picture?.let { it.text("_sFile530").ifEmpty { it.text("_sFile") } }.orEmpty()
    return Mod(getInt("_idRow"), getString("_sName").take(120),
        optJSONObject("_aSubmitter")?.text("_sName")?.take(80) ?: "GameBanana",
        if (image.matches(Regex("[a-zA-Z0-9_.-]+"))) "https://images.gamebanana.com/img/ss/mods/$image" else "")
}

fun parseListings(json: JSONObject): List<Listing> = json.getJSONArray("_aRecords").objects()
    .filter { it.text("_sModelName") == "Mod" && !it.optBoolean("_bHasContentRatings") && it.optBoolean("_bHasFiles") }
    .mapNotNull { record ->
        val mod = runCatching { record.mod() }.getOrNull() ?: return@mapNotNull null
        val category = record.optJSONObject("_aRootCategory")?.text("_sName").orEmpty()
        val character = if (category == "Skins") record.optJSONObject("_aSubCategory")?.text("_sName").orEmpty() else ""
        Listing(mod, category.ifBlank { "Other" }, character, record.optLong("_tsDateAdded"),
            record.optLong("_tsDateModified"), record.optInt("_nLikeCount"))
    }.distinctBy { it.mod.id }

private val androidLabel = Regex("(^|[^a-z])android([^a-z]|$)", RegexOption.IGNORE_CASE)
private val desktopLabel = Regex("(^|[^a-z])(windows|win32|win64|pc|desktop|no android|not for android)([^a-z]|$)", RegexOption.IGNORE_CASE)

fun parseProfile(id: Int, json: JSONObject, skinIds: Set<Int> = emptySet()): Profile {
    val mod = json.mod()
    require(mod.id == id) { "Unexpected GameBanana submission." }
    val category = json.optJSONObject("_aCategory")
    val character = if (category?.optInt("_idRow") in skinIds) category?.text("_sName").orEmpty() else ""
    val supported = json.optJSONArray("_aFiles").objects().filter {
        val name = it.text("_sFile")
        val label = name + " " + it.text("_sDescription")
        !it.optBoolean("_bIsArchived") &&
            !desktopLabel.containsMatchIn(label) && name.substringAfterLast('.').lowercase() in setOf("pak", "ucas", "utoc", "zip", "7z")
    }
    val mobile = supported.filter { androidLabel.containsMatchIn(it.text("_sFile") + " " + it.text("_sDescription")) }
    val unlabeled = mobile.isEmpty()
    val candidates = if (unlabeled) supported.filterNot {
        Regex("silverium|3dmigoto|xxmi|ue4ss|reshade", RegexOption.IGNORE_CASE)
            .containsMatchIn(it.text("_sFile") + " " + it.text("_sDescription"))
    } else mobile
    val variants = candidates.filter {
        it.text("_sAvResult") == "clean" && it.text("_sAnalysisResult") == "ok" &&
            it.optLong("_nFilesize") in 1..MAX_BYTES && it.optInt("_idRow") > 0 &&
            it.text("_sMd5Checksum").matches(Regex("[a-fA-F0-9]{32}"))
    }.map {
        Download(it.getInt("_idRow"), it.text("_sFile"),
            it.text("_sVersion").ifEmpty { json.text("_sVersion") }.ifEmpty { "#${it.getInt("_idRow")}" },
            it.getLong("_tsDateAdded"), it.getLong("_nFilesize"), it.text("_sMd5Checksum").lowercase())
    }
    val file = variants.singleOrNull()
    val reason = when {
        candidates.isEmpty() -> "No standalone mod ZIP, 7Z, PAK, UTOC or UCAS found. Desktop loaders are unsupported."
        variants.size > 1 -> "Select a file to install."
        file == null -> "This file needs a clean scan, a checksum and a size under 512 MB."
        else -> ""
    }
    val html = json.text("_sText")
    val summary = Regex("(?is)<i>(.{30,1400}?)</i>").find(html)?.groupValues?.get(1)
        ?: html.replace(Regex("(?is)<!--.*?-->|<img[^>]*>"), "").take(850)
    val previews = json.optJSONObject("_aPreviewMedia")?.optJSONArray("_aImages").objects()
        .map { it.text("_sFile530").ifBlank { it.text("_sFile") } }
        .filter { it.matches(Regex("[a-zA-Z0-9_.-]+")) }
        .take(15).map { "https://images.gamebanana.com/img/ss/mods/$it" }
    val experimental = unlabeled && file?.confirmedOnAndroid(id) != true
    return Profile(mod, file, summary, reason, experimental, character, previews,
        if (character.isNotBlank()) "Skins" else category?.text("_sName").orEmpty().ifBlank { "Other" },
        variants, json.optInt("_nLikeCount"), json.optInt("_nDownloadCount"), json.optInt("_nViewCount"))
}

data class Release(val version: String, val code: Int, val url: String, val sha: String, val size: Long)

fun parseRelease(json: JSONObject, installed: Int): Release? {
    if (json.optBoolean("prerelease") || json.optBoolean("draft")) return null
    val tag = json.getString("tag_name")
    require(tag.matches(Regex("v(0|[1-9][0-9]{0,3})(\\.(0|[1-9][0-9]{0,2})){2}"))) { "Unexpected release version." }
    val version = tag.drop(1)
    val (major, minor, patch) = version.split('.').map(String::toInt)
    require(major <= 2099)
    val code = major * 1_000_000 + minor * 1_000 + patch
    if (code <= installed) return null
    val filename = "Silvara-$version.apk"
    val asset = json.getJSONArray("assets").objects().singleOrNull { it.text("name") == filename }
        ?: error("No Silvara APK attached to $tag.")
    val url = "$GITHUB/releases/download/$tag/$filename"
    require(asset.text("browser_download_url") == url) { "Unexpected release source." }
    val sha = asset.text("digest")
    require(sha.matches(Regex("sha256:[0-9a-f]{64}")) && asset.optLong("size") in 1..MAX_BYTES) {
        "No verified APK available for $tag."
    }
    return Release(version, code, url, sha.removePrefix("sha256:"), asset.getLong("size"))
}
