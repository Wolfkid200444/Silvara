package io.github.silvara

import org.apache.commons.compress.archivers.sevenz.SevenZFile
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.ZipFile

const val MAX_BYTES = 512L * 1024 * 1024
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

private fun isIgnoredArchiveEntry(rawName: String, isDirectory: Boolean): Boolean {
    if (isDirectory) return true
    val normalized = rawName.replace('\\', '/')
    val leaf = normalized.substringAfterLast('/')
    return normalized.startsWith("__MACOSX/") || leaf.equals(".DS_Store", true) ||
        leaf.equals("Thumbs.db", true) ||
        leaf.substringBeforeLast('.').equals("global", true) ||
        leaf.substringAfterLast('.', "").lowercase() in ignoredArchiveExts
}

private fun selectModSet(items: List<ArchiveItem>): Pair<String, String> {
    require(items.isNotEmpty()) {
        "Choose an archive containing an Unreal PAK, UTOC or UCAS mod set."
    }
    require(items.all { item ->
        !item.path.startsWith('/') && ':' !in item.path && ".." !in item.path.split('/')
    }) { "Unsafe archive path." }
    val exts = items.map { it.path.substringAfterLast('.', "").lowercase() }
    require(exts.all { it in modExtensions } && exts.size == exts.toSet().size) {
        "This archive has extra or mismatched files. A single matching Unreal set is required."
    }
    val stems = items.map { it.path.substringBeforeLast('.') }.toSet()
    val extSet = exts.toSet()
    val validCombo = extSet == setOf("pak") ||
        extSet == setOf("pak", "ucas", "utoc") ||
        extSet == setOf("ucas", "utoc") ||
        extSet == setOf("utoc") ||
        extSet == setOf("ucas")
    require(stems.size == 1 && validCombo) {
        "This archive has extra or mismatched files. A single matching Unreal set is required."
    }
    require(items.all { it.size in 1..MAX_BYTES } && items.sumOf { it.size } <= MAX_BYTES) {
        "Unpacked files exceed 512 MB or are empty."
    }
    val primaryExt = modExtensions.first { it in extSet }
    val primaryPath = items.first { it.path.substringAfterLast('.', "").lowercase() == primaryExt }.path
    return primaryExt to validateName(primaryPath.substringAfterLast('/'))
}

fun unpack(archive: File, filename: String, out: File): String {
    val directExt = filename.substringAfterLast('.', "").lowercase()
    if (directExt in modExtensions) {
        validateName(filename)
        archive.copyTo(out, overwrite = true)
        validateContent(filename, out)
        return filename
    }
    if (directExt == "7z") {
        return SevenZFile.Builder().setFile(archive).get().use { sevenZ ->
            val allEntries = sevenZ.entries.toList()
            require(allEntries.size in 1..100) { "Unsupported archive size." }
            val items = allEntries.filterNot { isIgnoredArchiveEntry(it.name, it.isDirectory) }
                .map { ArchiveItem(it.name, it.name.replace('\\', '/'), it.size) }
            val (primaryExt, leaf) = selectModSet(items)
            val wanted = items.associateBy { it.rawName }
            var extracted = 0
            while (true) {
                val entry = sevenZ.nextEntry ?: break
                val item = wanted[entry.name] ?: continue
                val ext = item.path.substringAfterLast('.', "").lowercase()
                val entryLeaf = validateName(item.path.substringAfterLast('/'))
                val dest = out.part(ext, primaryExt)
                sevenZ.getInputStream(entry).use { input ->
                    dest.outputStream().use { require(input.transferBounded(it, item.size) == item.size) }
                }
                validateContent(entryLeaf, dest)
                extracted++
            }
            require(extracted == items.size) { "Incomplete 7Z archive." }
            leaf
        }
    }
    return ZipFile(archive).use { zip ->
        require(zip.size() in 1..100) { "Unsupported archive size." }
        val entries = zip.entries().asSequence().filterNot { isIgnoredArchiveEntry(it.name, it.isDirectory) }.toList()
        val items = entries.map { ArchiveItem(it.name, it.name.replace('\\', '/'), it.size) }
        val (primaryExt, leaf) = selectModSet(items)
        entries.zip(items).forEach { (entry, item) ->
            val ext = item.path.substringAfterLast('.', "").lowercase()
            val entryLeaf = validateName(item.path.substringAfterLast('/'))
            val dest = out.part(ext, primaryExt)
            zip.getInputStream(entry).use { input ->
                dest.outputStream().use { require(input.transferBounded(it, item.size) == item.size) }
            }
            validateContent(entryLeaf, dest)
        }
        leaf
    }
}
