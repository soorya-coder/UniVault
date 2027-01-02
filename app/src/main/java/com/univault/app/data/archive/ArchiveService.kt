package com.univault.app.data.archive

import com.github.junrar.Archive
import com.github.junrar.exception.RarException
import com.univault.app.domain.model.ArchiveEntryItem
import com.univault.app.domain.util.FileTypeResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale

class ArchiveService {

    /**
     * Strict Zip Slip / path traversal validator.
     */
    @Throws(SecurityException::class)
    private fun safeResolve(destDir: File, entryPath: String): File {
        val normalized = entryPath.replace('\\', '/').trimStart('/')
        val candidate = File(destDir, normalized)
        val destCanonical = destDir.canonicalPath
        val candCanonical = candidate.canonicalPath
        if (candCanonical != destCanonical && !candCanonical.startsWith(destCanonical + File.separator)) {
            throw SecurityException("Blocked path traversal entry in archive: $entryPath")
        }
        return candidate
    }

    private fun detectFormat(file: File): String {
        val name = file.name.lowercase(Locale.ROOT)
        val byName = when {
            name.endsWith(".tar.gz") || name.endsWith(".tgz") -> "tgz"
            name.endsWith(".zip") -> "zip"
            name.endsWith(".7z") -> "7z"
            name.endsWith(".tar") -> "tar"
            name.endsWith(".gz") -> "gz"
            name.endsWith(".rar") -> "rar"
            else -> ""
        }
        if (byName.isNotEmpty()) return byName
        // Fallback: inspect magic bytes when content URI omitted an extension
        val header = ByteArray(8)
        val read = runCatching {
            FileInputStream(file).use { it.read(header) }
        }.getOrDefault(0)
        return when {
            read >= 4 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
                (header[2] == 0x03.toByte() || header[2] == 0x05.toByte() || header[2] == 0x07.toByte()) -> "zip"
            read >= 6 && header[0] == 0x37.toByte() && header[1] == 0x7A.toByte() &&
                header[2] == 0xBC.toByte() && header[3] == 0xAF.toByte() &&
                header[4] == 0x27.toByte() && header[5] == 0x1C.toByte() -> "7z"
            read >= 4 && header[0] == 0x52.toByte() && header[1] == 0x61.toByte() &&
                header[2] == 0x72.toByte() && header[3] == 0x21.toByte() -> "rar"
            read >= 2 && header[0] == 0x1F.toByte() && header[1] == 0x8B.toByte() -> "gz"
            else -> FileTypeResolver.extractExtension(file.name)
        }
    }

    suspend fun listEntries(archiveFile: File, password: String? = null): Result<List<ArchiveEntryItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (detectFormat(archiveFile)) {
                    "zip" -> listZip(archiveFile)
                    "7z" -> list7z(archiveFile, password)
                    "tar" -> listTar(archiveFile, isGzipped = false)
                    "tgz" -> listTar(archiveFile, isGzipped = true)
                    "gz" -> listSingleGz(archiveFile)
                    "rar" -> listRar(archiveFile)
                    else -> throw IOException("Unsupported archive format: ${archiveFile.extension}")
                }
            }
        }

    private fun listZip(file: File): List<ArchiveEntryItem> {
        val out = mutableListOf<ArchiveEntryItem>()
        ZipFile.builder().setFile(file).get().use { zf ->
            val en = zf.entries
            while (en.hasMoreElements()) {
                val e = en.nextElement()
                out.add(
                    ArchiveEntryItem(
                        path = e.name,
                        name = e.name.trimEnd('/').substringAfterLast('/'),
                        isDirectory = e.isDirectory,
                        compressedSize = e.compressedSize.coerceAtLeast(0),
                        uncompressedSize = e.size.coerceAtLeast(0),
                        modifiedAt = e.time.coerceAtLeast(0),
                        isEncrypted = e.generalPurposeBit?.usesEncryption() == true
                    )
                )
            }
        }
        return out.sortedWith(compareByDescending<ArchiveEntryItem> { it.isDirectory }.thenBy { it.path.lowercase() })
    }

    private fun list7z(file: File, password: String?): List<ArchiveEntryItem> {
        val out = mutableListOf<ArchiveEntryItem>()
        val builder = SevenZFile.builder().setFile(file)
        if (!password.isNullOrEmpty()) builder.setPassword(password.toCharArray())
        builder.get().use { sz ->
            var e = sz.nextEntry
            while (e != null) {
                out.add(
                    ArchiveEntryItem(
                        path = e.name,
                        name = e.name.trimEnd('/').substringAfterLast('/'),
                        isDirectory = e.isDirectory,
                        compressedSize = 0L,
                        uncompressedSize = e.size.coerceAtLeast(0),
                        modifiedAt = if (e.hasLastModifiedDate) e.lastModifiedDate.time else 0L
                    )
                )
                e = sz.nextEntry
            }
        }
        return out.sortedWith(compareByDescending<ArchiveEntryItem> { it.isDirectory }.thenBy { it.path.lowercase() })
    }

    private fun listTar(file: File, isGzipped: Boolean): List<ArchiveEntryItem> {
        val out = mutableListOf<ArchiveEntryItem>()
        val baseStream = BufferedInputStream(FileInputStream(file))
        val input = if (isGzipped) GzipCompressorInputStream(baseStream) else baseStream
        TarArchiveInputStream(input).use { tis ->
            var e: TarArchiveEntry? = tis.nextEntry
            while (e != null) {
                out.add(
                    ArchiveEntryItem(
                        path = e.name,
                        name = e.name.trimEnd('/').substringAfterLast('/'),
                        isDirectory = e.isDirectory,
                        compressedSize = 0L,
                        uncompressedSize = e.size.coerceAtLeast(0),
                        modifiedAt = e.lastModifiedDate?.time ?: 0L
                    )
                )
                e = tis.nextEntry
            }
        }
        return out.sortedWith(compareByDescending<ArchiveEntryItem> { it.isDirectory }.thenBy { it.path.lowercase() })
    }

    private fun listSingleGz(file: File): List<ArchiveEntryItem> {
        val innerName = file.name.removeSuffix(".gz").ifEmpty { "extracted_file" }
        return listOf(
            ArchiveEntryItem(
                path = innerName,
                name = innerName,
                isDirectory = false,
                compressedSize = file.length(),
                uncompressedSize = file.length(),
                modifiedAt = file.lastModified()
            )
        )
    }

    private fun listRar(file: File): List<ArchiveEntryItem> {
        val out = mutableListOf<ArchiveEntryItem>()
        try {
            Archive(file).use { arch ->
                var header = arch.nextFileHeader()
                while (header != null) {
                    val path = header.fileName.replace('\\', '/')
                    out.add(
                        ArchiveEntryItem(
                            path = path,
                            name = path.trimEnd('/').substringAfterLast('/'),
                            isDirectory = header.isDirectory,
                            compressedSize = header.fullPackSize.coerceAtLeast(0),
                            uncompressedSize = header.fullUnpackSize.coerceAtLeast(0),
                            modifiedAt = header.mTime?.time ?: 0L,
                            isEncrypted = header.isEncrypted
                        )
                    )
                    header = arch.nextFileHeader()
                }
            }
        } catch (e: RarException) {
            throw IOException("RAR archive could not be read (RAR5 or encrypted archives may be unsupported): ${e.message}", e)
        }
        return out.sortedWith(compareByDescending<ArchiveEntryItem> { it.isDirectory }.thenBy { it.path.lowercase() })
    }

    /**
     * Extracts a single entry to targetDir safely (Zip Slip protected).
     */
    suspend fun extractEntry(
        archiveFile: File,
        entryPath: String,
        targetDir: File,
        password: String? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            targetDir.mkdirs()
            val outFile = safeResolve(targetDir, entryPath.substringAfterLast('/'))
            when (detectFormat(archiveFile)) {
                "zip" -> {
                    ZipFile.builder().setFile(archiveFile).get().use { zf ->
                        val entry = zf.getEntry(entryPath) ?: throw IOException("Entry not found: $entryPath")
                        zf.getInputStream(entry).use { ins ->
                            FileOutputStream(outFile).use { outs -> ins.copyTo(outs, 64 * 1024) }
                        }
                    }
                }
                "7z" -> {
                    val b = SevenZFile.builder().setFile(archiveFile)
                    if (!password.isNullOrEmpty()) b.setPassword(password.toCharArray())
                    b.get().use { sz ->
                        var e = sz.nextEntry
                        var found = false
                        while (e != null) {
                            if (e.name == entryPath && !e.isDirectory) {
                                FileOutputStream(outFile).use { outs ->
                                    val buf = ByteArray(32 * 1024)
                                    var n: Int
                                    while (sz.read(buf).also { n = it } != -1) outs.write(buf, 0, n)
                                }
                                found = true
                                break
                            }
                            e = sz.nextEntry
                        }
                        if (!found) throw IOException("Entry not found in 7z: $entryPath")
                    }
                }
                "tar", "tgz" -> {
                    val isGz = detectFormat(archiveFile) == "tgz"
                    val base = BufferedInputStream(FileInputStream(archiveFile))
                    TarArchiveInputStream(if (isGz) GzipCompressorInputStream(base) else base).use { tis ->
                        var e = tis.nextEntry
                        var found = false
                        while (e != null) {
                            if (e.name == entryPath && !e.isDirectory) {
                                FileOutputStream(outFile).use { outs -> tis.copyTo(outs, 64 * 1024) }
                                found = true
                                break
                            }
                            e = tis.nextEntry
                        }
                        if (!found) throw IOException("Entry not found in tar: $entryPath")
                    }
                }
                "gz" -> {
                    GzipCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { gz ->
                        FileOutputStream(outFile).use { outs -> gz.copyTo(outs, 64 * 1024) }
                    }
                }
                "rar" -> {
                    Archive(archiveFile).use { arch ->
                        var h = arch.nextFileHeader()
                        var found = false
                        while (h != null) {
                            if (h.fileName.replace('\\', '/') == entryPath && !h.isDirectory) {
                                if (h.isEncrypted) throw IOException("Encrypted RAR entries are not supported")
                                FileOutputStream(outFile).use { outs -> arch.extractFile(h, outs) }
                                found = true
                                break
                            }
                            h = arch.nextFileHeader()
                        }
                        if (!found) throw IOException("Entry not found in RAR: $entryPath")
                    }
                }
                else -> throw IOException("Unsupported format")
            }
            outFile
        }
    }

    /**
     * Extracts all files in archive to targetDir with progress callback and Zip Slip protection.
     */
    suspend fun extractAll(
        archiveFile: File,
        targetDir: File,
        password: String? = null,
        onProgress: ((current: Int, entryName: String) -> Unit)? = null
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        runCatching {
            targetDir.mkdirs()
            val extracted = mutableListOf<File>()
            val maxExtractedBytes = 2L * 1024 * 1024 * 1024 // 2GB safety cap against zip bombs
            var totalBytes = 0L
            var count = 0

            fun checkSize(added: Long) {
                totalBytes += added
                if (totalBytes > maxExtractedBytes) {
                    throw SecurityException("Archive exceeds safe extraction limit (2 GB)")
                }
            }

            when (detectFormat(archiveFile)) {
                "zip" -> {
                    ZipFile.builder().setFile(archiveFile).get().use { zf ->
                        val en = zf.entries
                        while (en.hasMoreElements()) {
                            val e = en.nextElement()
                            val dest = safeResolve(targetDir, e.name)
                            if (e.isDirectory) {
                                dest.mkdirs()
                            } else {
                                dest.parentFile?.mkdirs()
                                zf.getInputStream(e).use { ins ->
                                    FileOutputStream(dest).use { outs ->
                                        val buf = ByteArray(64 * 1024)
                                        var r: Int
                                        while (ins.read(buf).also { r = it } != -1) {
                                            checkSize(r.toLong())
                                            outs.write(buf, 0, r)
                                        }
                                    }
                                }
                                extracted.add(dest)
                                onProgress?.invoke(++count, dest.name)
                            }
                        }
                    }
                }
                "7z" -> {
                    val b = SevenZFile.builder().setFile(archiveFile)
                    if (!password.isNullOrEmpty()) b.setPassword(password.toCharArray())
                    b.get().use { sz ->
                        var e = sz.nextEntry
                        while (e != null) {
                            val dest = safeResolve(targetDir, e.name)
                            if (e.isDirectory) {
                                dest.mkdirs()
                            } else {
                                dest.parentFile?.mkdirs()
                                FileOutputStream(dest).use { outs ->
                                    val buf = ByteArray(32 * 1024)
                                    var r: Int
                                    while (sz.read(buf).also { r = it } != -1) {
                                        checkSize(r.toLong())
                                        outs.write(buf, 0, r)
                                    }
                                }
                                extracted.add(dest)
                                onProgress?.invoke(++count, dest.name)
                            }
                            e = sz.nextEntry
                        }
                    }
                }
                "tar", "tgz" -> {
                    val isGz = detectFormat(archiveFile) == "tgz"
                    val base = BufferedInputStream(FileInputStream(archiveFile))
                    TarArchiveInputStream(if (isGz) GzipCompressorInputStream(base) else base).use { tis ->
                        var e = tis.nextEntry
                        while (e != null) {
                            val dest = safeResolve(targetDir, e.name)
                            if (e.isDirectory) {
                                dest.mkdirs()
                            } else {
                                dest.parentFile?.mkdirs()
                                FileOutputStream(dest).use { outs ->
                                    val buf = ByteArray(64 * 1024)
                                    var r: Int
                                    while (tis.read(buf).also { r = it } != -1) {
                                        checkSize(r.toLong())
                                        outs.write(buf, 0, r)
                                    }
                                }
                                extracted.add(dest)
                                onProgress?.invoke(++count, dest.name)
                            }
                            e = tis.nextEntry
                        }
                    }
                }
                "gz" -> {
                    val innerName = FileTypeResolver.sanitizeFileName(archiveFile.name.removeSuffix(".gz").ifEmpty { "file" })
                    val dest = safeResolve(targetDir, innerName)
                    GzipCompressorInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { gz ->
                        FileOutputStream(dest).use { outs ->
                            val buf = ByteArray(64 * 1024)
                            var r: Int
                            while (gz.read(buf).also { r = it } != -1) {
                                checkSize(r.toLong())
                                outs.write(buf, 0, r)
                            }
                        }
                    }
                    extracted.add(dest)
                    onProgress?.invoke(1, dest.name)
                }
                "rar" -> {
                    Archive(archiveFile).use { arch ->
                        var h = arch.nextFileHeader()
                        while (h != null) {
                            val dest = safeResolve(targetDir, h.fileName.replace('\\', '/'))
                            if (h.isDirectory) {
                                dest.mkdirs()
                            } else if (!h.isEncrypted) {
                                dest.parentFile?.mkdirs()
                                FileOutputStream(dest).use { outs -> arch.extractFile(h, outs) }
                                checkSize(dest.length())
                                extracted.add(dest)
                                onProgress?.invoke(++count, dest.name)
                            }
                            h = arch.nextFileHeader()
                        }
                    }
                }
                else -> throw IOException("Unsupported archive format")
            }
            extracted
        }
    }

    /**
     * Creates a ZIP archive from a list of (displayName, file) pairs.
     */
    suspend fun createZip(
        items: List<Pair<String, File>>,
        outputFile: File,
        onProgress: ((current: Int, total: Int, name: String) -> Unit)? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            ZipArchiveOutputStream(outputFile).use { zos ->
                val usedNames = mutableSetOf<String>()
                items.forEachIndexed { idx, (rawName, file) ->
                    if (!file.exists() || !file.isFile) return@forEachIndexed
                    var safeName = FileTypeResolver.sanitizeFileName(rawName)
                    var counter = 1
                    val base = safeName.substringBeforeLast('.', safeName)
                    val ext = if (safeName.contains('.')) ".${safeName.substringAfterLast('.')}" else ""
                    while (!usedNames.add(safeName.lowercase(Locale.ROOT))) {
                        safeName = "$base ($counter)$ext"
                        counter++
                    }
                    val entry = ZipArchiveEntry(safeName)
                    entry.size = file.length()
                    zos.putArchiveEntry(entry)
                    FileInputStream(file).use { ins -> ins.copyTo(zos, 64 * 1024) }
                    zos.closeArchiveEntry()
                    onProgress?.invoke(idx + 1, items.size, safeName)
                }
                zos.finish()
            }
            outputFile
        }
    }
}
