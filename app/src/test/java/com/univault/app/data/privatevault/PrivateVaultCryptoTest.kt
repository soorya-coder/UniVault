package com.univault.app.data.privatevault

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.util.Random

class PrivateVaultCryptoTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    /** Deterministic JVM-only KDF so unit tests avoid loading native Argon2kt .so. */
    private val testKdf = PrivateVaultKdf { password, salt, _, _, _ ->
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        md.update(String(password).toByteArray(Charsets.UTF_8))
        md.digest()
    }

    @Test
    fun setupLockUnlockRoundTrip() = runTest {
        val dir = tempFolder.newFolder("vault_rt")
        val storage = PrivateVaultStorage(dir)
        val repo = PrivateVaultRepository(storage, testKdf)

        assertFalse(repo.isInitialized())
        val setupResult = repo.setup("correct-horse-battery-123".toCharArray())
        assertTrue(setupResult.isSuccess)
        assertTrue(repo.isInitialized())
        assertTrue(repo.isUnlocked.value)

        repo.lockVault()
        assertFalse(repo.isUnlocked.value)

        // Fresh repository instance simulating app restart
        val repo2 = PrivateVaultRepository(PrivateVaultStorage(dir), testKdf)
        val unlockResult = repo2.unlock("correct-horse-battery-123".toCharArray())
        assertEquals(UnlockResult.Success, unlockResult)
        assertTrue(repo2.isUnlocked.value)
    }

    @Test
    fun setupRejectsShortPassword() = runTest {
        val dir = tempFolder.newFolder("vault_short")
        val repo = PrivateVaultRepository(PrivateVaultStorage(dir), testKdf)
        val result = repo.setup("short-pass".toCharArray())
        assertTrue(result.isFailure)
        assertFalse(repo.isInitialized())
    }

    @Test
    fun wrongPasswordRejectedAndLockoutPersistsAcrossRestart() = runTest {
        val dir = tempFolder.newFolder("vault_lockout")
        val repo = PrivateVaultRepository(PrivateVaultStorage(dir), testKdf)
        assertTrue(repo.setup("super-secret-password!".toCharArray()).isSuccess)
        repo.lockVault()

        // First 2 failures have 0s delay
        val r1 = repo.unlock("wrong-password-1".toCharArray())
        val r2 = repo.unlock("wrong-password-2".toCharArray())
        assertEquals(UnlockResult.WrongPassword(0), r1)
        assertEquals(UnlockResult.WrongPassword(0), r2)

        // 3rd failure triggers 5s lockout persisted on disk
        val r3 = repo.unlock("wrong-password-3".toCharArray())
        assertEquals(UnlockResult.WrongPassword(5), r3)

        // Restarting repository still enforces lockout
        val restarted = PrivateVaultRepository(PrivateVaultStorage(dir), testKdf)
        val r4 = restarted.unlock("super-secret-password!".toCharArray())
        assertTrue("Expected LockedOut after restart, got $r4", r4 is UnlockResult.LockedOut)
        assertTrue((r4 as UnlockResult.LockedOut).remainingSeconds in 1..5)
    }

    @Test(expected = GeneralSecurityException::class)
    fun tamperedCiphertextRejected() {
        val key = PrivateVaultCrypto.generateKey256()
        val aad = PrivateVaultCrypto.itemAssociatedData("id-1", "thumb")
        val ct = PrivateVaultCrypto.encryptBytes(key, "hello secret".toByteArray(), aad)
        ct[ct.lastIndex] = (ct.last().toInt() xor 0xFF).toByte()
        PrivateVaultCrypto.decryptBytes(key, ct, aad)
    }

    @Test(expected = GeneralSecurityException::class)
    fun wrongAadRejectedForSwappedItem() {
        val key = PrivateVaultCrypto.generateKey256()
        val ct = PrivateVaultCrypto.encryptBytes(
            key,
            "thumbnail-bytes".toByteArray(),
            PrivateVaultCrypto.itemAssociatedData("item-A", "thumb")
        )
        // Trying to decrypt item-A ciphertext as item-B (or media instead of thumb) must fail
        PrivateVaultCrypto.decryptBytes(
            key,
            ct,
            PrivateVaultCrypto.itemAssociatedData("item-B", "thumb")
        )
    }

    @Test(expected = GeneralSecurityException::class)
    fun truncatedCiphertextRejected() {
        val key = PrivateVaultCrypto.generateKey256()
        val aad = PrivateVaultCrypto.itemAssociatedData("id-2", "thumb")
        val ct = PrivateVaultCrypto.encryptBytes(key, "secret payload".toByteArray(), aad)
        val truncated = ct.copyOf(ct.size - 4)
        PrivateVaultCrypto.decryptBytes(key, truncated, aad)
    }

    @Test
    fun streamingSeekableDecryptMatchesRandomOffsetsAcrossSegments() {
        val size = (2.5 * 1024 * 1024).toInt() // 2.5 MB across 3 x 1 MB segments
        val plain = ByteArray(size)
        Random(42L).nextBytes(plain)

        val fileKey = PrivateVaultCrypto.generateKey256()
        val streaming = PrivateVaultCrypto.streamingAead(fileKey)
        val aad = PrivateVaultCrypto.itemAssociatedData("video-1", "media")
        val encFile = File(tempFolder.root, "video.enc")

        FileOutputStream(encFile).use { rawOut ->
            streaming.newEncryptingStream(rawOut, aad).use { encOut ->
                encOut.write(plain)
            }
        }

        // Verify random seek reads across segment boundaries
        val rng = Random(99L)
        val probeOffsets = listOf(
            0,
            1,
            1024 * 1024 - 17,
            1024 * 1024,
            1024 * 1024 + 500,
            2 * 1024 * 1024 - 5,
            size - 4096
        ) + List(15) { rng.nextInt(size - 4096) }

        FileInputStream(encFile).channel.use { rawCh ->
            streaming.newSeekableDecryptingChannel(rawCh, aad).use { decCh ->
                assertEquals(size.toLong(), decCh.size())
                for (offset in probeOffsets) {
                    val len = minOf(4096, size - offset)
                    val buf = ByteBuffer.allocate(len)
                    decCh.position(offset.toLong())
                    var totalRead = 0
                    while (totalRead < len) {
                        val n = decCh.read(buf)
                        assertTrue("Unexpected EOF at offset=$offset", n > 0)
                        totalRead += n
                    }
                    val actual = buf.array()
                    val expected = plain.copyOfRange(offset, offset + len)
                    assertArrayEquals("Mismatch at offset=$offset", expected, actual)
                }
            }
        }

        // Wrong AAD must fail to decrypt
        var failedWrongAad = false
        try {
            FileInputStream(encFile).use { rawIn ->
                streaming.newDecryptingStream(rawIn, PrivateVaultCrypto.itemAssociatedData("video-2", "media")).use { decIn ->
                    ByteArrayOutputStream().use { decIn.copyTo(it) }
                }
            }
        } catch (_: Throwable) {
            failedWrongAad = true
        }
        assertTrue("Expected decryption failure for wrong AAD", failedWrongAad)
    }

    @Test
    fun indexFallbackUsesBackupWhenPrimaryCorrupted() = runTest {
        val dir = tempFolder.newFolder("vault_bak")
        val storage = PrivateVaultStorage(dir)
        val repo = PrivateVaultRepository(storage, testKdf)
        assertTrue(repo.setup("backup-fallback-pass!".toCharArray()).isSuccess)
        // Copy good index to backup, then corrupt primary
        storage.indexFile.copyTo(storage.indexBackupFile, overwrite = true)
        storage.indexFile.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        repo.lockVault()

        val restarted = PrivateVaultRepository(PrivateVaultStorage(dir), testKdf)
        assertEquals(UnlockResult.Success, restarted.unlock("backup-fallback-pass!".toCharArray()))
    }

    @Test(expected = IllegalArgumentException::class)
    fun storageRejectsPathTraversal() {
        val storage = PrivateVaultStorage(tempFolder.newFolder("vault_path"))
        storage.mediaFile("../escape.enc")
    }
}
