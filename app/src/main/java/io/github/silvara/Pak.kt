package io.github.silvara

import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.ZipFile

const val MAX_BYTES = 4L * 1024 * 1024 * 1024
const val GAME = "com.elementagames.silverpalace.google"
const val PAK_PATH = "Android/data/$GAME/files/UnrealGame/SilverPalace/SilverPalace/Saved/Paks"

private val safeName = Regex("[a-zA-Z0-9_][a-zA-Z0-9_ .+-]{0,118}\\.(pak|utoc|ucas)", RegexOption.IGNORE_CASE)

fun validateName(name: String): String {
    require(safeName.matches(name) && ".." !in name) { "Unsafe or unsupported mod filename." }
    return name
}

fun InputStream.transferBounded(output: OutputStream, limit: Long, progress: ((Long) -> Unit)? = null): Long {
    val block = ByteArray(65536)
    var count = 0L
    while (true) {
        val n = read(block)
        if (n == -1) return count
        count += n
        require(count <= limit) { "Download or extracted file exceeds the size limit." }
        output.write(block, 0, n)
        progress?.invoke(count)
    }
}

fun File.digest(algorithm: String = "SHA-256"): String {
    val digest = MessageDigest.getInstance(algorithm)
    inputStream().buffered().use { input ->
        val buffer = ByteArray(65536)
        while (true) {
            val size = input.read(buffer)
            if (size < 0) break
            digest.update(buffer, 0, size)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

// UE puts the little-endian PAK magic near EOF, ahead of version-specific fields.
fun requirePak(file: File) {
    require(file.length() in 48..MAX_BYTES) { "Invalid PAK size." }
    RandomAccessFile(file, "r").use {
        val tail = ByteArray(minOf(file.length(), 512).toInt())
        it.seek(file.length() - tail.size)
        it.readFully(tail)
        require((0..tail.size - 44).any { i ->
            tail[i] == 0xe1.toByte() && tail[i+1] == 0x12.toByte() &&
                tail[i+2] == 0x6f.toByte() && tail[i+3] == 0x5a.toByte()
        }) { "This file has no Unreal PAK footer." }
    }
}

val modExtensions = listOf("pak", "utoc", "ucas")
val sidecars = listOf("ucas", "utoc")
fun File.part(ext: String, primaryExt: String = "pak") = if (ext == primaryExt) this else File(parentFile, "$name.$ext")
fun File.removeParts() {
    delete()
    modExtensions.forEach { File(parentFile, "$name.$it").delete() }
}

private val ignoredArchiveExts = setOf("md", "txt", "json", "uplugin", "png", "jpg", "jpeg", "webp", "gif")
private val docArchiveExts = setOf("md", "txt")
private val imageArchiveExts = setOf("png", "jpg", "jpeg", "webp")
private const val MAX_DOC_BYTES = 32L * 1024
private const val MAX_IMAGE_BYTES = 8L * 1024 * 1024
private const val MAX_PREVIEW_IMAGES = 6

data class UnpackedArchive(
    val primary: String,
    val files: Map<String, File>,
    val readme: String = "",
    val images: List<File> = emptyList()
)

fun validateContent(name: String, file: File) {
    require(file.length() in 1..MAX_BYTES) { "Invalid mod file size." }
    when (name.substringAfterLast('.').lowercase()) {
        "pak" -> requirePak(file)
        "utoc" -> {
            require(file.length() >= 16) { "Invalid IoStore table." }
            val magic = ByteArray(16)
            file.inputStream().use { java.io.DataInputStream(it).readFully(magic) }
            require(String(magic, Charsets.US_ASCII) == "-==--==--==--==-") { "Invalid IoStore table." }
        }
        "ucas" -> Unit // Raw IoStore data has no independent magic.
        else -> error("Unsupported file.")
    }
}

private data class ArchiveItem(val rawName: String, val path: String, val size: Long)

private fun isSystemJunk(rawName: String, isDirectory: Boolean): Boolean {
    if (isDirectory) return true
    val normalized = rawName.replace('\\', '/')
    val leaf = normalized.substringAfterLast('/')
    return normalized.startsWith("__MACOSX/") || leaf.equals(".DS_Store", true) ||
        leaf.equals("Thumbs.db", true) ||
        leaf.substringBeforeLast('.').equals("global", true)
}

private fun isIgnoredArchiveEntry(rawName: String, isDirectory: Boolean): Boolean {
    if (isSystemJunk(rawName, isDirectory)) return true
    val leaf = rawName.replace('\\', '/').substringAfterLast('/')
    return leaf.substringAfterLast('.', "").lowercase() in ignoredArchiveExts
}

private fun validateArchiveModItems(items: List<ArchiveItem>): String {
    require(items.isNotEmpty()) {
        "Choose an archive containing Unreal PAK, UTOC or UCAS mod files."
    }
    require(items.all { item ->
        !item.path.startsWith('/') && ':' !in item.path && ".." !in item.path.split('/')
    }) { "Unsafe archive path." }
    val leaves = items.map { validateName(it.path.substringAfterLast('/')) }
    require(leaves.map { it.lowercase() }.toSet().size == leaves.size) {
        "This archive contains duplicate mod filenames."
    }
    val exts = leaves.map { it.substringAfterLast('.', "").lowercase() }
    require(exts.all { it in modExtensions }) {
        "This archive has unsupported files. Only Unreal PAK, UTOC and UCAS mod files are allowed."
    }
    require(items.all { it.size in 1..MAX_BYTES } && items.sumOf { it.size } <= MAX_BYTES) {
        "Unpacked files exceed 4 GB or are empty."
    }
    val primaryExt = modExtensions.first { it in exts }
    return leaves.first { it.substringAfterLast('.', "").lowercase() == primaryExt }
}

private fun selectModSet(items: List<ArchiveItem>): Pair<String, String> {
    val primaryLeaf = validateArchiveModItems(items)
    return primaryLeaf.substringAfterLast('.').lowercase() to primaryLeaf
}

fun unpackAll(archive: File, filename: String, outDir: File): UnpackedArchive {
    outDir.mkdirs()
    val directExt = filename.substringAfterLast('.', "").lowercase()
    if (directExt in modExtensions) {
        val leaf = validateName(filename)
        val dest = File(outDir, leaf)
        archive.copyTo(dest, overwrite = true)
        validateContent(leaf, dest)
        return UnpackedArchive(leaf, mapOf(leaf to dest))
    }

    val extractedMods = linkedMapOf<String, File>()
    val previewsDir = File(outDir, "previews")
    val extractedImages = mutableListOf<File>()
    var readmeText = ""
    var readmeIsPreferred = false

    fun collectExtra(path: String, size: Long, open: () -> InputStream) {
        val leaf = path.substringAfterLast('/')
        val ext = leaf.substringAfterLast('.', "").lowercase()
        if (ext in docArchiveExts && size in 1..MAX_DOC_BYTES) {
            val preferred = leaf.startsWith("readme", ignoreCase = true)
            if (readmeText.isEmpty() || (preferred && !readmeIsPreferred)) {
                val buf = java.io.ByteArrayOutputStream()
                open().use { it.transferBounded(buf, MAX_DOC_BYTES) }
                readmeText = buf.toString("UTF-8").trim()
                readmeIsPreferred = preferred
            }
        } else if (ext in imageArchiveExts && size in 1..MAX_IMAGE_BYTES && extractedImages.size < MAX_PREVIEW_IMAGES) {
            previewsDir.mkdirs()
            val imgFile = File(previewsDir, "preview_${extractedImages.size}.$ext")
            open().use { input -> imgFile.outputStream().use { input.transferBounded(it, MAX_IMAGE_BYTES) } }
            extractedImages.add(imgFile)
        }
    }

    if (directExt == "7z") {
        SevenZFile.Builder().setFile(archive).get().use { sevenZ ->
            val allEntries = sevenZ.entries.toList()
            require(allEntries.size in 1..150) { "Unsupported archive size." }
            val modItems = allEntries.filterNot { isIgnoredArchiveEntry(it.name, it.isDirectory) }
                .map { ArchiveItem(it.name, it.name.replace('\\', '/'), it.size) }
            val primaryLeaf = validateArchiveModItems(modItems)
            val wantedMods = modItems.associateBy { it.rawName }
            while (true) {
                val entry = sevenZ.nextEntry ?: break
                if (isSystemJunk(entry.name, entry.isDirectory)) continue
                val modItem = wantedMods[entry.name]
                if (modItem != null) {
                    val leaf = validateName(modItem.path.substringAfterLast('/'))
                    val dest = File(outDir, leaf)
                    sevenZ.getInputStream(entry).use { input ->
                        dest.outputStream().use { require(input.transferBounded(it, modItem.size) == modItem.size) }
                    }
                    validateContent(leaf, dest)
                    extractedMods[leaf] = dest
                } else {
                    collectExtra(entry.name.replace('\\', '/'), entry.size) { sevenZ.getInputStream(entry) }
                }
            }
            require(extractedMods.size == modItems.size) { "Incomplete 7Z archive." }
            return UnpackedArchive(primaryLeaf, extractedMods, readmeText, extractedImages)
        }
    }

    ZipFile(archive).use { zip ->
        require(zip.size() in 1..150) { "Unsupported archive size." }
        val allEntries = zip.entries().asSequence().toList()
        val modEntries = allEntries.filterNot { isIgnoredArchiveEntry(it.name, it.isDirectory) }
        val modItems = modEntries.map { ArchiveItem(it.name, it.name.replace('\\', '/'), it.size) }
        val primaryLeaf = validateArchiveModItems(modItems)
        val modSet = modEntries.map { it.name }.toSet()
        for (entry in allEntries) {
            if (isSystemJunk(entry.name, entry.isDirectory)) continue
            val path = entry.name.replace('\\', '/')
            if (entry.name in modSet) {
                val leaf = validateName(path.substringAfterLast('/'))
                val dest = File(outDir, leaf)
                zip.getInputStream(entry).use { input ->
                    dest.outputStream().use { require(input.transferBounded(it, entry.size) == entry.size) }
                }
                validateContent(leaf, dest)
                extractedMods[leaf] = dest
            } else {
                collectExtra(path, entry.size) { zip.getInputStream(entry) }
            }
        }
        return UnpackedArchive(primaryLeaf, extractedMods, readmeText, extractedImages)
    }
}

fun unpack(archive: File, filename: String, out: File): String {
    val tmpDir = File(out.parentFile, "${out.name}.dir").apply { deleteRecursively(); mkdirs() }
    try {
        val result = unpackAll(archive, filename, tmpDir)
        val primaryExt = result.primary.substringAfterLast('.').lowercase()
        val primaryFile = result.files.getValue(result.primary)
        primaryFile.copyTo(out, overwrite = true)
        result.files.forEach { (leaf, file) ->
            if (leaf != result.primary) {
                val ext = leaf.substringAfterLast('.').lowercase()
                file.copyTo(out.part(ext, primaryExt), overwrite = true)
            }
        }
        return result.primary
    } finally {
        tmpDir.deleteRecursively()
    }
}
