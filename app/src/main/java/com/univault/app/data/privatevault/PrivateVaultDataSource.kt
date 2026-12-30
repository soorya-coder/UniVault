package com.univault.app.data.privatevault

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import java.io.EOFException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import kotlin.math.min

/**
 * Custom Media3 DataSource backed by Tink's seekable decrypting channel.
 * Streams decrypted bytes directly to ExoPlayer without ever loading the whole video into RAM
 * or writing plaintext to disk/cache.
 */
@UnstableApi
class PrivateVaultDataSource(
    private val openChannel: () -> SeekableByteChannel,
    private val plaintextSizeBytes: Long
) : BaseDataSource(/* isNetwork = */ false) {

    private var channel: SeekableByteChannel? = null
    private var uri: Uri? = null
    private var bytesRemaining: Long = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val ch = try {
            openChannel()
        } catch (t: Throwable) {
            throw IOException("Unable to open encrypted media", t)
        }
        channel = ch
        val totalSize = plaintextSizeBytes.takeIf { it >= 0 } ?: ch.size()
        if (dataSpec.position > totalSize) {
            throw EOFException("Position ${dataSpec.position} beyond size $totalSize")
        }
        ch.position(dataSpec.position)
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            min(dataSpec.length, totalSize - dataSpec.position)
        } else {
            totalSize - dataSpec.position
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val ch = channel ?: return C.RESULT_END_OF_INPUT
        val toRead = min(length.toLong(), bytesRemaining).toInt()
        val byteBuffer = ByteBuffer.wrap(buffer, offset, toRead)
        val read = ch.read(byteBuffer)
        if (read == -1) return C.RESULT_END_OF_INPUT
        bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        try {
            channel?.close()
        } catch (_: Throwable) {
        } finally {
            channel = null
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }
}
