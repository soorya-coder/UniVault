package com.univault.app.data.privatevault

import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import com.google.crypto.tink.subtle.AesGcmJce
import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.SecureRandom

/**
 * Password-based KDF abstraction so JVM unit tests can swap out native Argon2kt.
 */
fun interface PrivateVaultKdf {
    fun deriveKey(
        password: CharArray,
        salt: ByteArray,
        memoryKiB: Int,
        iterations: Int,
        parallelism: Int
    ): ByteArray
}

class Argon2IdKdf : PrivateVaultKdf {
    private val argon2 by lazy { Argon2Kt() }

    override fun deriveKey(
        password: CharArray,
        salt: ByteArray,
        memoryKiB: Int,
        iterations: Int,
        parallelism: Int
    ): ByteArray {
        val safeMem = memoryKiB.coerceIn(PrivateVaultHeader.DEFAULT_MEMORY_KIB, PrivateVaultHeader.MAX_MEMORY_KIB)
        val safeIter = iterations.coerceIn(PrivateVaultHeader.DEFAULT_ITERATIONS, PrivateVaultHeader.MAX_ITERATIONS)
        val safePar = parallelism.coerceIn(1, PrivateVaultHeader.MAX_PARALLELISM)

        val charBuffer = CharBuffer.wrap(password)
        val encoded = StandardCharsets.UTF_8.encode(charBuffer)
        val passwordBytes = ByteArray(encoded.remaining())
        encoded.get(passwordBytes)
        if (encoded.hasArray()) {
            encoded.array().fill(0)
        }

        val pwdDirect = ByteBuffer.allocateDirect(passwordBytes.size).apply {
            put(passwordBytes)
            flip()
        }
        val saltDirect = ByteBuffer.allocateDirect(salt.size).apply {
            put(salt)
            flip()
        }
        return try {
            val result = argon2.hash(
                mode = Argon2Mode.ARGON2_ID,
                password = pwdDirect,
                salt = saltDirect,
                tCostInIterations = safeIter,
                mCostInKibibyte = safeMem,
                parallelism = safePar,
                hashLengthInBytes = PrivateVaultCrypto.KEY_SIZE_BYTES
            )
            val out = result.rawHashAsByteArray().copyOf()
            result.rawHashAsByteArray().fill(0)
            out
        } finally {
            passwordBytes.fill(0)
            wipeDirectBuffer(pwdDirect)
            wipeDirectBuffer(saltDirect)
        }
    }

    private fun wipeDirectBuffer(buf: ByteBuffer) {
        buf.clear()
        while (buf.hasRemaining()) buf.put(0)
        buf.clear()
    }
}

object PrivateVaultCrypto {
    const val KEY_SIZE_BYTES = 32
    const val SALT_SIZE_BYTES = 16
    const val STREAM_SEGMENT_SIZE_BYTES = 1024 * 1024 // 1 MB segments
    private const val HKDF_ALG = "HmacSha256"

    private val secureRandom = SecureRandom()

    fun generateKey256(): ByteArray = ByteArray(KEY_SIZE_BYTES).also { secureRandom.nextBytes(it) }

    fun generateSalt(): ByteArray = ByteArray(SALT_SIZE_BYTES).also { secureRandom.nextBytes(it) }

    fun headerAssociatedData(
        version: Int,
        memoryKiB: Int,
        iterations: Int,
        parallelism: Int
    ): ByteArray = "pv-header-v$version:m=$memoryKiB:t=$iterations:p=$parallelism"
        .toByteArray(StandardCharsets.UTF_8)

    fun indexAssociatedData(version: Int): ByteArray =
        "pv-index-v$version".toByteArray(StandardCharsets.UTF_8)

    fun itemAssociatedData(itemId: String, kind: String): ByteArray =
        "pv-item:$itemId:$kind".toByteArray(StandardCharsets.UTF_8)

    fun encryptBytes(key: ByteArray, plaintext: ByteArray, aad: ByteArray): ByteArray {
        val aead = AesGcmJce(key)
        return aead.encrypt(plaintext, aad)
    }

    fun decryptBytes(key: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray {
        val aead = AesGcmJce(key)
        return aead.decrypt(ciphertext, aad)
    }

    fun streamingAead(fileKey: ByteArray): StreamingAead {
        return AesGcmHkdfStreaming(
            fileKey,
            HKDF_ALG,
            KEY_SIZE_BYTES,
            STREAM_SEGMENT_SIZE_BYTES,
            0
        )
    }
}

fun ByteArray.wipe() {
    fill(0)
}

fun CharArray.wipe() {
    fill('\u0000')
}
