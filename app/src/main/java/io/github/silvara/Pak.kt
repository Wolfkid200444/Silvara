package io.github.silvara

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.ZipFile

const val MAX_BYTES = 256L * 1024 * 1024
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

val sidecars = listOf("ucas", "utoc")
fun File.part(ext: String) = if (ext == "pak") this else File(parentFile, "$name.$ext")
fun File.removeParts() = (sidecars + "pak").forEach { part(it).delete() }

fun validateContent(name: String, file: File) {
    require(file.length() in 1..MAX_BYTES) { "Invalid mod file size." }
    when (name.substringAfterLast('.').lowercase()) {
        "pak" -> requirePak(file)
        "utoc" -> {
            val magic = ByteArray(16)
            file.inputStream().use { java.io.DataInputStream(it).readFully(magic) }
            require(String(magic, Charsets.US_ASCII) == "-==--==--==--==-") { "Invalid IoStore table." }
        }
        "ucas" -> Unit // Raw IoStore data has no independent magic.
        else -> error("Unsupported file.")
    }
}

fun unpack(archive: File, filename: String, out: File): String {
    if (filename.endsWith(".pak", true)) {
        validateName(filename)
        archive.copyTo(out, overwrite = true)
        requirePak(out)
        return filename
    }
    return ZipFile(archive).use { zip ->
        require(zip.size() in 1..100) { "Unsupported archive size." }
        val entries = zip.entries().asSequence().filterNot { it.isDirectory }.filterNot {
            it.name.substringAfterLast('.').lowercase() in setOf("md","txt","png","jpg","jpeg","webp")
        }.toList()
        val pak = entries.singleOrNull { it.name.endsWith(".pak", true) }
            ?: throw IllegalArgumentException("Choose a ZIP containing one PAK, with optional matching UCAS and UTOC files.")
        val path = pak.name.replace('\\', '/')
        require(!path.startsWith('/') && ':' !in path && ".." !in path.split('/')) { "Unsafe ZIP path." }
        val leaf = validateName(path.substringAfterLast('/'))
        val expected = if (entries.size == 1) setOf("pak") else setOf("pak", "ucas", "utoc")
        require(entries.size == expected.size && entries.map { it.name.substringAfterLast('.').lowercase() }.toSet() == expected &&
            entries.all { it.name.substringBeforeLast('.') == pak.name.substringBeforeLast('.') }) {
            "This archive has extra or mismatched files. A single matching Unreal set is required."
        }
        require(entries.all { it.size in 1..MAX_BYTES } && entries.sumOf { it.size } <= MAX_BYTES) {
            "Unpacked files exceed 256 MB or are empty."
        }
        entries.forEach { entry ->
            val dest = out.part(entry.name.substringAfterLast('.').lowercase())
            zip.getInputStream(entry).use { input ->
                dest.outputStream().use { require(input.transferBounded(it, entry.size) == entry.size) }
            }
            validateContent(entry.name, dest)
        }
        leaf
    }
}
