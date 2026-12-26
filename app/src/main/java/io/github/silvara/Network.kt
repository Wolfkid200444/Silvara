package io.github.silvara

import android.content.Context
import android.content.pm.PackageManager
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

object Network {
    private val client = OkHttpClient.Builder()
        .callTimeout(5, TimeUnit.MINUTES)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val url = chain.request().url
            if (!url.isHttps || url.port != 443 || !(url.host == "gamebanana.com" ||
                    url.host.endsWith(".gamebanana.com") || url.host == "api.github.com" ||
                    url.host == "github.com" || url.host == "release-assets.githubusercontent.com" ||
                    url.host == "objects.githubusercontent.com")) throw IOException("Unexpected download host.")
            chain.proceed(chain.request())
        }.build()

    private fun get(url: String): Response {
        val request = Request.Builder().url(url)
            .header("User-Agent", "Silvara/${BuildConfig.VERSION_NAME} ($GITHUB)").build()
        return client.newCall(request).execute()
    }

    private fun json(url: String, optional: Boolean = false): JSONObject? = get(url).use {
        if (optional && it.code == 404) return null
        check(it.isSuccessful) { "Update server returned HTTP ${it.code}." }
        val data = ByteArrayOutputStream()
        it.body!!.byteStream().transferBounded(data, 4L * 1024 * 1024)
        JSONObject(data.toString("UTF-8"))
    }

    fun release() = json("https://api.github.com/repos/$REPO/releases/latest", true)
        ?.let { parseRelease(it, BuildConfig.VERSION_CODE) }

    private val skinCategories by lazy {
        val url = "$GB/apiv11/Mod/Categories?_idCategoryRow=$SKINS&_sSort=a_to_z&_bShowEmpty=true"
        get(url).use {
            check(it.isSuccessful)
            val data = ByteArrayOutputStream()
            it.body!!.byteStream().transferBounded(data, 1024 * 1024L)
            JSONArray(data.toString("UTF-8")).objects().filter { c -> c.optInt("_nItemCount") > 0 }
                .associate { c -> c.getInt("_idRow") to c.getString("_sName") }
        }
    }

    fun characters() = runCatching { skinCategories }.getOrDefault(mapOf(CINDERELLA to "Cinderella", 52725 to "Rex"))

    fun profile(id: Int): Profile {
        val data = json("$GB/apiv11/Mod/$id/ProfilePage")!!
        val categories = if (id == MAP_ID) emptySet() else characters().keys
        return parseProfile(id, data, categories)
    }

    fun category(id: Int, page: Int): Pair<List<Mod>, Boolean> {
        val url = "$GB/apiv11/Mod/Index".toHttpUrl().newBuilder()
            .addQueryParameter("_nPage", page.toString())
            .addQueryParameter("_nPerpage", "20")
            .addQueryParameter("_aFilters[Generic_Category]", id.toString()).build()
        val data = json(url.toString())!!
        return parseSearch(data) to (data.optJSONObject("_aMetadata")?.optBoolean("_bIsComplete", true) == false)
    }

    fun search(query: String): List<Mod> {
        val id = Regex("(?i)(?:https?://(?:www[.])?gamebanana[.]com/mods/)?([0-9]{1,9})/?")
            .matchEntire(query)?.groupValues?.get(1)?.toInt()
        if (id != null) return listOf(profile(id).mod)
        val url = "$GB/apiv11/Util/Search/Results".toHttpUrl().newBuilder()
            .addQueryParameter("_sSearchString", query.ifBlank { "android" })
            .addQueryParameter("_idGameRow", GAME_ID.toString())
            .addQueryParameter("_sModelName", "Mod")
            .addQueryParameter("_nPage", "1").build()
        return parseSearch(json(url.toString())!!)
    }

    private fun download(url: String, file: File, bytes: Long, progress: ((Long) -> Unit)? = null) {
        get(url).use { response ->
            check(response.isSuccessful) { "Download failed (HTTP ${response.code})." }
            file.outputStream().use {
                check(response.body!!.byteStream().transferBounded(it, bytes, progress) == bytes) {
                    "Incomplete download. Please try again."
                }
            }
        }
    }

    fun fetchPak(file: Download, cache: File, out: File, progress: (Long) -> Unit): String {
        val archive = File.createTempFile("mod", ".part", cache)
        try {
            download("$GB/dl/${file.id}", archive, file.size, progress)
            check(archive.digest("MD5") == file.md5) { "GameBanana checksum mismatch." }
            return unpack(archive, file.name, out)
        } finally {
            archive.delete()
        }
    }

    @Suppress("DEPRECATION")
    fun fetchApp(context: Context, release: Release): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val apk = File(dir, "Silvara.apk")
        val temp = File(dir, "Silvara.part")
        try {
            download(release.url, temp, release.size)
            check(temp.digest() == release.sha) { "GitHub APK checksum mismatch." }
            check(temp.renameTo(apk))
            val pm = context.packageManager
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            val local = pm.getPackageInfo(context.packageName, flags)
            val update = pm.getPackageArchiveInfo(apk.path, flags) ?: error("Cannot read APK.")
            val signers = local.signingInfo?.apkContentsSigners?.toSet()
            check(update.packageName == local.packageName && update.longVersionCode == release.code.toLong() &&
                update.longVersionCode > local.longVersionCode && !signers.isNullOrEmpty() &&
                update.signingInfo?.apkContentsSigners?.toSet() == signers) {
                "APK version, package or signing certificate mismatch."
            }
            return apk
        } catch (e: Exception) {
            apk.delete()
            throw e
        } finally {
            temp.delete()
        }
    }
}
