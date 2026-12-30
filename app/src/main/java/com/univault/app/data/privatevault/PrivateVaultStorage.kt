package com.univault.app.data.privatevault

import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Isolated on-disk layout strictly under noBackupFilesDir/private_vault/.
 * Never uses VaultRepository, LocalFileStorage, UniVaultDatabase, PublicFolderSync, or cacheDir.
 */
class PrivateVaultStorage(val rootDir: File) {

    val headerFile: File get() = File(rootDir, "header.bin")
    val indexFile: File get() = File(rootDir, "index.enc")
    val indexBackupFile: File get() = File(rootDir, "index.enc.bak")
    val lockoutFile: File get() = File(rootDir, "lockout.bin")
    val mediaDir: File get() = File(rootDir, "media")
    val thumbsDir: File get() = File(rootDir, "thumbs")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun ensureDirs() {
        rootDir.mkdirs()
        mediaDir.mkdirs()
        thumbsDir.mkdirs()
    }

    fun isInitialized(): Boolean = headerFile.exists() && headerFile.length() > 0L

    fun cleanupTempFiles() {
        listOf(rootDir, mediaDir, thumbsDir).forEach { dir ->
            if (dir.exists()) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && f.name.endsWith(".tmp")) {
                        runCatching { f.delete() }
                    }
                }
            }
        }
    }

    fun readHeader(): PrivateVaultHeader? {
        if (!headerFile.exists()) return null
        return runCatching {
            json.decodeFromString<PrivateVaultHeader>(headerFile.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    fun writeHeader(header: PrivateVaultHeader) {
        ensureDirs()
        atomicWriteBytes(headerFile, json.encodeToString(PrivateVaultHeader.serializer(), header).toByteArray(Charsets.UTF_8))
    }

    fun writeIndex(encryptedIndex: ByteArray) {
        ensureDirs()
        if (indexFile.exists() && indexFile.length() > 0L) {
            runCatching {
                atomicWriteBytes(indexBackupFile, indexFile.readBytes())
            }
        }
        atomicWriteBytes(indexFile, encryptedIndex)
    }

    fun readLockout(): PrivateVaultLockoutState {
        if (!lockoutFile.exists()) return PrivateVaultLockoutState()
        return runCatching {
            json.decodeFromString<PrivateVaultLockoutState>(lockoutFile.readText(Charsets.UTF_8))
        }.getOrDefault(PrivateVaultLockoutState())
    }

    fun writeLockout(state: PrivateVaultLockoutState) {
        ensureDirs()
        runCatching {
            atomicWriteBytes(
                lockoutFile,
                json.encodeToString(PrivateVaultLockoutState.serializer(), state).toByteArray(Charsets.UTF_8)
            )
        }
    }

    fun mediaFile(fileName: String): File = safeChild(mediaDir, fileName)

    fun thumbFile(fileName: String): File = safeChild(thumbsDir, fileName)

    fun newTempFile(dir: File, prefix: String): File {
        dir.mkdirs()
        return File(dir, "${prefix}_${System.nanoTime()}.tmp")
    }

    fun atomicReplace(temp: File, target: File) {
        if (!temp.renameTo(target)) {
            if (target.exists() && !target.delete()) {
                throw IOException("Failed to replace existing file: ${target.name}")
            }
            if (!temp.renameTo(target)) {
                throw IOException("Failed to rename temp file into ${target.name}")
            }
        }
    }

    fun atomicWriteBytes(target: File, data: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(data)
                out.flush()
                out.fd.sync()
            }
            atomicReplace(tmp, target)
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            throw t
        }
    }

    private fun safeChild(dir: File, fileName: String): File {
        require(fileName.isNotBlank() && !fileName.contains('/') && !fileName.contains('\\') && !fileName.contains("..")) {
            "Invalid vault filename"
        }
        return File(dir, fileName)
    }
}
