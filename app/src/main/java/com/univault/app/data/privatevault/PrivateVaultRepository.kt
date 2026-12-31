package com.univault.app.data.privatevault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.SeekableByteChannel
import java.security.GeneralSecurityException
import java.util.Base64
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

sealed class UnlockResult {
    data object Success : UnlockResult()
    data class WrongPassword(val lockoutSeconds: Int) : UnlockResult()
    data class LockedOut(val remainingSeconds: Int) : UnlockResult()
    data class Error(val message: String) : UnlockResult()
}

data class ImportProgress(
    val currentIndex: Int,
    val totalCount: Int,
    val fileName: String,
    val bytesCopied: Long,
    val totalBytes: Long
)

data class ImportSummary(
    val importedCount: Int,
    val failedCount: Int,
    val lastError: String? = null
)

private class ByteBoundedLruCache(private val maxBytes: Long) {
    private val map = LinkedHashMap<String, ByteArray>(32, 0.75f, true)
    private var totalBytes: Long = 0L

    @Synchronized
    fun get(key: String): ByteArray? = map[key]

    @Synchronized
    fun put(key: String, value: ByteArray) {
        map.remove(key)?.let { totalBytes -= it.size }
        map[key] = value
        totalBytes += value.size
        val it = map.entries.iterator()
        while (totalBytes > maxBytes && it.hasNext()) {
            val evicted = it.next()
            totalBytes -= evicted.value.size
            evicted.value.wipe()
            it.remove()
        }
    }

    @Synchronized
    fun remove(key: String) {
        map.remove(key)?.let {
            totalBytes -= it.size
            it.wipe()
        }
    }

    @Synchronized
    fun evictAll() {
        map.values.forEach { it.wipe() }
        map.clear()
        totalBytes = 0L
    }
}

/**
 * Simple, self-contained encrypted Private Vault repository.
 * Holds VMK & per-file keys ONLY in memory while unlocked, wiping them on lock().
 */
class PrivateVaultRepository(
    val storage: PrivateVaultStorage,
    private val kdf: PrivateVaultKdf = Argon2IdKdf()
) {
    private val lock = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var masterKey: ByteArray? = null
    private val itemsMap = LinkedHashMap<String, PrivateVaultItem>()
    private val thumbCache = ByteBoundedLruCache(12L * 1024L * 1024L)

    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    private val _items = MutableStateFlow<List<PrivateVaultItem>>(emptyList())
    val items: StateFlow<List<PrivateVaultItem>> = _items.asStateFlow()

    // Set true only while launching our own Photo Picker so auto-lock won't fire prematurely.
    @Volatile
    var suppressAutoLockForPicker: Boolean = false

    fun isInitialized(): Boolean = storage.isInitialized()

    fun remainingLockoutSeconds(): Int {
        val state = storage.readLockout()
        val remainingMs = state.lockedUntilEpochMs - System.currentTimeMillis()
        return if (remainingMs > 0) ((remainingMs + 999) / 1000).toInt() else 0
    }

    suspend fun setup(password: CharArray): Result<Unit> = withContext(Dispatchers.IO) {
        lock.withLock {
            runCatching {
                require(password.size >= MIN_PASSWORD_LENGTH) {
                    "Password must be at least $MIN_PASSWORD_LENGTH characters."
                }
                if (storage.isInitialized()) {
                    throw IllegalStateException("Private Vault is already set up.")
                }
                storage.ensureDirs()
                storage.cleanupTempFiles()

                val salt = PrivateVaultCrypto.generateSalt()
                val vmk = PrivateVaultCrypto.generateKey256()
                val kek = kdf.deriveKey(
                    password = password,
                    salt = salt,
                    memoryKiB = PrivateVaultHeader.DEFAULT_MEMORY_KIB,
                    iterations = PrivateVaultHeader.DEFAULT_ITERATIONS,
                    parallelism = PrivateVaultHeader.DEFAULT_PARALLELISM
                )
                try {
                    val headerAad = PrivateVaultCrypto.headerAssociatedData(
                        PrivateVaultHeader.CURRENT_VERSION,
                        PrivateVaultHeader.DEFAULT_MEMORY_KIB,
                        PrivateVaultHeader.DEFAULT_ITERATIONS,
                        PrivateVaultHeader.DEFAULT_PARALLELISM
                    )
                    val wrapped = PrivateVaultCrypto.encryptBytes(kek, vmk, headerAad)
                    val header = PrivateVaultHeader(
                        version = PrivateVaultHeader.CURRENT_VERSION,
                        saltBase64 = Base64.getEncoder().encodeToString(salt),
                        argon2MemoryKiB = PrivateVaultHeader.DEFAULT_MEMORY_KIB,
                        argon2Iterations = PrivateVaultHeader.DEFAULT_ITERATIONS,
                        argon2Parallelism = PrivateVaultHeader.DEFAULT_PARALLELISM,
                        wrappedVmkBase64 = Base64.getEncoder().encodeToString(wrapped)
                    )
                    storage.writeHeader(header)
                    masterKey = vmk
                    synchronized(itemsMap) {
                        itemsMap.clear()
                    }
                    persistIndexLocked()
                    storage.writeLockout(PrivateVaultLockoutState(0, 0L))
                    _items.value = emptyList()
                    _isUnlocked.value = true
                } catch (t: Throwable) {
                    vmk.wipe()
                    masterKey = null
                    throw t
                } finally {
                    kek.wipe()
                    salt.wipe()
                }
            }
        }
    }

    suspend fun unlock(password: CharArray): UnlockResult = withContext(Dispatchers.IO) {
        lock.withLock {
            val wait = remainingLockoutSeconds()
            if (wait > 0) return@withLock UnlockResult.LockedOut(wait)

            val header = storage.readHeader()
                ?: return@withLock UnlockResult.Error("Private Vault header is missing or corrupted.")

            val salt = runCatching { Base64.getDecoder().decode(header.saltBase64) }.getOrNull()
            val wrapped = runCatching { Base64.getDecoder().decode(header.wrappedVmkBase64) }.getOrNull()
            if (salt == null || wrapped == null) {
                return@withLock UnlockResult.Error("Private Vault header is corrupted.")
            }

            val kek = try {
                kdf.deriveKey(
                    password = password,
                    salt = salt,
                    memoryKiB = header.argon2MemoryKiB,
                    iterations = header.argon2Iterations,
                    parallelism = header.argon2Parallelism
                )
            } catch (t: Throwable) {
                return@withLock UnlockResult.Error("Key derivation failed: ${t.message}")
            }

            val vmk = try {
                val headerAad = PrivateVaultCrypto.headerAssociatedData(
                    header.version,
                    header.argon2MemoryKiB,
                    header.argon2Iterations,
                    header.argon2Parallelism
                )
                PrivateVaultCrypto.decryptBytes(kek, wrapped, headerAad)
            } catch (_: GeneralSecurityException) {
                val secs = recordFailedAttemptLocked()
                return@withLock UnlockResult.WrongPassword(secs)
            } finally {
                kek.wipe()
            }

            try {
                storage.cleanupTempFiles()
                val loaded = loadIndexLocked(vmk)
                masterKey?.wipe()
                masterKey = vmk
                synchronized(itemsMap) {
                    itemsMap.clear()
                    loaded.items.forEach { itemsMap[it.id] = it }
                }
                storage.writeLockout(PrivateVaultLockoutState(0, 0L))
                _items.value = loaded.items.sortedByDescending { it.addedAtMs }
                _isUnlocked.value = true
                UnlockResult.Success
            } catch (t: Throwable) {
                vmk.wipe()
                UnlockResult.Error("Could not decrypt vault index: ${t.message}")
            }
        }
    }

    fun lockVault() {
        suppressAutoLockForPicker = false
        masterKey?.wipe()
        masterKey = null
        thumbCache.evictAll()
        synchronized(itemsMap) {
            itemsMap.clear()
        }
        _items.value = emptyList()
        _isUnlocked.value = false
    }

    suspend fun deleteItems(itemIds: Collection<String>): Result<Int> = withContext(Dispatchers.IO) {
        lock.withLock {
            runCatching {
                ensureUnlocked()
                var deleted = 0
                for (id in itemIds) {
                    val item = synchronized(itemsMap) { itemsMap.remove(id) } ?: continue
                    runCatching { storage.mediaFile(item.mediaFileName).delete() }
                    item.thumbFileName?.let { runCatching { storage.thumbFile(it).delete() } }
                    thumbCache.remove(id)
                    deleted++
                }
                if (deleted > 0) {
                    persistIndexLocked()
                    _items.value = synchronized(itemsMap) { itemsMap.values.sortedByDescending { it.addedAtMs } }
                }
                deleted
            }
        }
    }

    suspend fun importMedia(
        context: Context,
        uris: List<Uri>,
        onProgress: (ImportProgress) -> Unit
    ): ImportSummary = withContext(Dispatchers.IO) {
        var imported = 0
        var failed = 0
        var lastError: String? = null
        val total = uris.size

        for ((idx, uri) in uris.withIndex()) {
            coroutineContext.ensureActive()
            val vmkCopy = lock.withLock { masterKey?.copyOf() }
                ?: return@withContext ImportSummary(imported, failed + (total - idx), "Vault is locked.")
            vmkCopy.wipe()

            var tempMedia: File? = null
            var tempThumb: File? = null
            try {
                val (displayName, mimeType, sizeHint) = queryUriInfo(context, uri)
                val isVideo = mimeType.startsWith("video/")
                val mediaType = if (isVideo) PrivateVaultMediaType.VIDEO else PrivateVaultMediaType.PHOTO

                // Basic free space guard (require ~size + 16 MB headroom)
                val free = runCatching { StatFs(storage.rootDir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
                if (sizeHint > 0 && free < sizeHint + 16L * 1024L * 1024L) {
                    throw IllegalStateException("Not enough free storage space for $displayName")
                }

                val itemId = UUID.randomUUID().toString()
                val mediaFileName = "${UUID.randomUUID()}.enc"
                val fileKey = PrivateVaultCrypto.generateKey256()
                try {
                    val streaming = PrivateVaultCrypto.streamingAead(fileKey)
                    val mediaAad = PrivateVaultCrypto.itemAssociatedData(itemId, "media")
                    tempMedia = storage.newTempFile(storage.mediaDir, "m")

                    var copied = 0L
                    var lastProgressMs = 0L
                    onProgress(ImportProgress(idx + 1, total, displayName, 0L, sizeHint))
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(tempMedia).use { rawOut ->
                            streaming.newEncryptingStream(rawOut, mediaAad).use { encOut ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val read = input.read(buf)
                                    if (read <= 0) break
                                    encOut.write(buf, 0, read)
                                    copied += read
                                    val now = System.currentTimeMillis()
                                    if (now - lastProgressMs >= 120L) {
                                        lastProgressMs = now
                                        onProgress(ImportProgress(idx + 1, total, displayName, copied, sizeHint))
                                    }
                                }
                                encOut.flush()
                            }
                            if (rawOut.fd.valid()) {
                                runCatching { rawOut.fd.sync() }
                            }
                        }
                    } ?: throw IllegalStateException("Cannot read selected file.")
                    onProgress(ImportProgress(idx + 1, total, displayName, copied, sizeHint))

                    // Verify encrypted file by streaming-decrypting once before committing
                    FileInputStream(tempMedia).use { rawIn ->
                        streaming.newDecryptingStream(rawIn, mediaAad).use { decIn ->
                            val checkBuf = ByteArray(64 * 1024)
                            while (decIn.read(checkBuf) > 0) {
                                coroutineContext.ensureActive()
                            }
                        }
                    }

                    // Generate & encrypt thumbnail strictly in memory (never writes plaintext to disk/cache)
                    val thumbResult = runCatching { buildThumbnailAndMeta(context, uri, isVideo) }.getOrNull()
                    var thumbFileName: String? = null
                    if (thumbResult != null && thumbResult.jpegBytes.isNotEmpty()) {
                        val tName = "${UUID.randomUUID()}.enc"
                        val thumbAad = PrivateVaultCrypto.itemAssociatedData(itemId, "thumb")
                        val encThumb = PrivateVaultCrypto.encryptBytes(fileKey, thumbResult.jpegBytes, thumbAad)
                        tempThumb = storage.newTempFile(storage.thumbsDir, "t")
                        storage.atomicWriteBytes(tempThumb, encThumb)
                        storage.atomicReplace(tempThumb, storage.thumbFile(tName))
                        tempThumb = null
                        thumbFileName = tName
                    }

                    val targetMedia = storage.mediaFile(mediaFileName)
                    storage.atomicReplace(tempMedia, targetMedia)
                    tempMedia = null

                    val item = PrivateVaultItem(
                        id = itemId,
                        mediaFileName = mediaFileName,
                        thumbFileName = thumbFileName,
                        originalName = displayName,
                        mimeType = mimeType,
                        mediaType = mediaType,
                        sizeBytes = copied,
                        width = thumbResult?.width ?: 0,
                        height = thumbResult?.height ?: 0,
                        durationMs = thumbResult?.durationMs ?: 0L,
                        addedAtMs = System.currentTimeMillis(),
                        fileKeyBase64 = Base64.getEncoder().encodeToString(fileKey)
                    )

                    lock.withLock {
                        ensureUnlocked()
                        synchronized(itemsMap) {
                            itemsMap[item.id] = item
                        }
                        persistIndexLocked()
                        _items.value = synchronized(itemsMap) { itemsMap.values.sortedByDescending { it.addedAtMs } }
                    }
                    imported++
                } finally {
                    fileKey.wipe()
                }
            } catch (ce: CancellationException) {
                runCatching { tempMedia?.delete() }
                runCatching { tempThumb?.delete() }
                throw ce
            } catch (t: Throwable) {
                runCatching { tempMedia?.delete() }
                runCatching { tempThumb?.delete() }
                failed++
                lastError = t.message ?: "Import failed"
            }
        }
        ImportSummary(imported, failed, lastError)
    }

    suspend fun getDecryptedThumbnail(item: PrivateVaultItem): ByteArray? = withContext(Dispatchers.IO) {
        if (!_isUnlocked.value) return@withContext null
        thumbCache.get(item.id)?.let { return@withContext it }
        val tName = item.thumbFileName ?: return@withContext null
        val tFile = storage.thumbFile(tName)
        if (!tFile.exists()) return@withContext null
        val fileKey = decodeItemKey(item) ?: return@withContext null
        try {
            val aad = PrivateVaultCrypto.itemAssociatedData(item.id, "thumb")
            val plain = PrivateVaultCrypto.decryptBytes(fileKey, tFile.readBytes(), aad)
            thumbCache.put(item.id, plain)
            plain
        } catch (_: Throwable) {
            null
        } finally {
            fileKey.wipe()
        }
    }

    /**
     * Decrypts a photo strictly in memory, applies EXIF orientation, and downsamples to avoid OOM.
     */
    suspend fun decodePhotoInMemory(item: PrivateVaultItem, maxDimPx: Int = 2048): Bitmap? = withContext(Dispatchers.IO) {
        if (!_isUnlocked.value) return@withContext null
        val mFile = storage.mediaFile(item.mediaFileName)
        if (!mFile.exists()) return@withContext null
        val fileKey = decodeItemKey(item) ?: return@withContext null
        try {
            val streaming = PrivateVaultCrypto.streamingAead(fileKey)
            val aad = PrivateVaultCrypto.itemAssociatedData(item.id, "media")
            val bytes = ByteArrayOutputStream().use { out ->
                FileInputStream(mFile).use { rawIn ->
                    streaming.newDecryptingStream(rawIn, aad).use { dec ->
                        dec.copyTo(out, 64 * 1024)
                    }
                }
                out.toByteArray()
            }
            val orientation = runCatching {
                ExifInterface(ByteArrayInputStream(bytes))
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimPx)
            val decoded = BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return@withContext null
            bytes.wipe()
            rotateByExif(decoded, orientation)
        } catch (_: Throwable) {
            null
        } finally {
            fileKey.wipe()
        }
    }

    /**
     * Opens a seekable Tink decrypting channel for video playback without loading the video into RAM.
     */
    fun openSeekableMediaChannel(item: PrivateVaultItem): SeekableByteChannel {
        check(_isUnlocked.value) { "Private Vault is locked" }
        val fileKey = decodeItemKey(item) ?: throw IllegalStateException("Missing item key")
        return try {
            val mFile = storage.mediaFile(item.mediaFileName)
            val streaming = PrivateVaultCrypto.streamingAead(fileKey)
            val aad = PrivateVaultCrypto.itemAssociatedData(item.id, "media")
            val rawChannel = FileInputStream(mFile).channel
            streaming.newSeekableDecryptingChannel(rawChannel, aad)
        } finally {
            fileKey.wipe()
        }
    }

    fun getItem(itemId: String): PrivateVaultItem? =
        if (_isUnlocked.value) synchronized(itemsMap) { itemsMap[itemId] } else null

    private fun decodeItemKey(item: PrivateVaultItem): ByteArray? =
        runCatching { Base64.getDecoder().decode(item.fileKeyBase64) }.getOrNull()

    private fun ensureUnlocked() {
        check(masterKey != null && _isUnlocked.value) { "Private Vault is locked." }
    }

    private fun persistIndexLocked() {
        val vmk = masterKey ?: error("Vault is locked")
        val payload = PrivateVaultIndex(
            version = 1,
            items = synchronized(itemsMap) { itemsMap.values.toList() }
        )
        val plain = json.encodeToString(PrivateVaultIndex.serializer(), payload).toByteArray(Charsets.UTF_8)
        try {
            val aad = PrivateVaultCrypto.indexAssociatedData(1)
            val enc = PrivateVaultCrypto.encryptBytes(vmk, plain, aad)
            storage.writeIndex(enc)
        } finally {
            plain.wipe()
        }
    }

    private fun loadIndexLocked(vmk: ByteArray): PrivateVaultIndex {
        val aad = PrivateVaultCrypto.indexAssociatedData(1)
        fun tryRead(file: File): PrivateVaultIndex? {
            if (!file.exists() || file.length() == 0L) return null
            val plain = PrivateVaultCrypto.decryptBytes(vmk, file.readBytes(), aad)
            return try {
                json.decodeFromString<PrivateVaultIndex>(String(plain, Charsets.UTF_8))
            } finally {
                plain.wipe()
            }
        }
        return try {
            tryRead(storage.indexFile)
        } catch (_: Throwable) {
            null
        } ?: tryRead(storage.indexBackupFile)
            ?: PrivateVaultIndex()
    }

    private fun recordFailedAttemptLocked(): Int {
        val prev = storage.readLockout()
        val attempts = prev.failedAttempts + 1
        val delaySeconds = when {
            attempts <= 2 -> 0
            attempts == 3 -> 5
            attempts == 4 -> 15
            attempts == 5 -> 30
            attempts == 6 -> 60
            else -> 120
        }
        val until = if (delaySeconds > 0) System.currentTimeMillis() + delaySeconds * 1000L else 0L
        storage.writeLockout(PrivateVaultLockoutState(attempts, until))
        return delaySeconds
    }

    private fun queryUriInfo(context: Context, uri: Uri): Triple<String, String, Long> {
        var name = "private_${System.currentTimeMillis()}"
        var size = -1L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0 && !c.isNull(nIdx)) name = c.getString(nIdx)
                    if (sIdx >= 0 && !c.isNull(sIdx)) size = c.getLong(sIdx)
                }
            }
        }
        val mime = context.contentResolver.getType(uri)?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
        return Triple(name, mime, size.coerceAtLeast(0L))
    }

    private data class ThumbMeta(
        val jpegBytes: ByteArray,
        val width: Int,
        val height: Int,
        val durationMs: Long
    )

    private fun buildThumbnailAndMeta(context: Context, uri: Uri, isVideo: Boolean): ThumbMeta? {
        val maxThumb = 420
        return if (isVideo) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return ThumbMeta(ByteArray(0), w, h, dur)
                val scaled = scaleDown(frame, maxThumb)
                val jpeg = compressJpeg(scaled)
                if (scaled !== frame) scaled.recycle()
                frame.recycle()
                ThumbMeta(jpeg, w, h, dur)
            } finally {
                runCatching { retriever.release() }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxThumb)
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return null
            val scaled = scaleDown(bmp, maxThumb)
            val jpeg = compressJpeg(scaled)
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (scaled !== bmp) scaled.recycle()
            bmp.recycle()
            ThumbMeta(jpeg, w, h, 0L)
        }
    }

    private fun scaleDown(src: Bitmap, maxDim: Int): Bitmap {
        val longest = max(src.width, src.height)
        if (longest <= maxDim) return src
        val ratio = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            src,
            (src.width * ratio).roundToInt().coerceAtLeast(1),
            (src.height * ratio).roundToInt().coerceAtLeast(1),
            true
        )
    }

    private fun compressJpeg(bmp: Bitmap): ByteArray = ByteArrayOutputStream().use { out ->
        bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
        out.toByteArray()
    }

    private fun computeInSampleSize(w: Int, h: Int, maxDim: Int): Int {
        var sample = 1
        while (w / sample > maxDim * 2 || h / sample > maxDim * 2) {
            sample *= 2
        }
        return sample
    }

    private fun rotateByExif(bmp: Bitmap, orientation: Int): Bitmap {
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return bmp
        }
        val m = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (rotated !== bmp) bmp.recycle()
        return rotated
    }

    companion object {
        const val MIN_PASSWORD_LENGTH = 12
    }
}
