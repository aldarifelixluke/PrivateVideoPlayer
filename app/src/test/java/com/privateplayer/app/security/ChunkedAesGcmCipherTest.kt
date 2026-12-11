package com.privateplayer.app.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.security.SecureRandom
import javax.crypto.spec.SecretKeySpec

class ChunkedAesGcmCipherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun encryptVerifyAndRandomAccessSeekAcrossChunks() {
        val keyBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val key = SecretKeySpec(keyBytes, "AES")

        // Gunakan ukuran chunk kecil (4096) dan data 2.7 chunk (11059 byte)
        val chunkSize = 4096
        val plaintext = ByteArray(11059).also { SecureRandom().nextBytes(it) }
        val outFile = File(tempFolder.root, "sample.pvp")

        val encRes = ChunkedAesGcmCipher.encryptStream(
            input = ByteArrayInputStream(plaintext),
            outputFile = outFile,
            key = key,
            chunkSize = chunkSize
        )

        assertEquals(plaintext.size.toLong(), encRes.plaintextSize)
        assertTrue(
            ChunkedAesGcmCipher.verifyEncryptedFile(
                encryptedFile = outFile,
                key = key,
                expectedSize = encRes.plaintextSize,
                expectedSha256Hex = encRes.sha256Hex
            )
        )
        assertFalse(
            ChunkedAesGcmCipher.verifyEncryptedFile(
                encryptedFile = outFile,
                key = key,
                expectedSize = encRes.plaintextSize + 1,
                expectedSha256Hex = encRes.sha256Hex
            )
        )

        // Uji baca lintas batas chunk (seek acak)
        ChunkedAesGcmCipher.ChunkedReader(outFile, key).use { reader ->
            assertEquals(plaintext.size.toLong(), reader.plaintextSize)

            val sliceOffset = 3500
            val sliceLen = 5000
            val actualSlice = ByteArray(sliceLen)
            val read = reader.read(sliceOffset.toLong(), actualSlice, 0, sliceLen)

            assertEquals(sliceLen, read)
            assertArrayEquals(
                plaintext.copyOfRange(sliceOffset, sliceOffset + sliceLen),
                actualSlice
            )

            // Uji baca di akhir berkas (tail)
            val tailOffset = 10900
            val tailBuf = ByteArray(500)
            val tailRead = reader.read(tailOffset.toLong(), tailBuf, 0, tailBuf.size)
            assertEquals(plaintext.size - tailOffset, tailRead)
            assertArrayEquals(
                plaintext.copyOfRange(tailOffset, plaintext.size),
                tailBuf.copyOfRange(0, tailRead)
            )
        }
    }

    @Test
    fun encryptAndDecryptSmallBytesRoundTrip() {
        val keyBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val key = SecretKeySpec(keyBytes, "AES")
        val payload = "rahasia-pin-dan-thumbnail".toByteArray()

        val encrypted = ChunkedAesGcmCipher.encryptBytes(payload, key)
        val decrypted = ChunkedAesGcmCipher.decryptBytes(encrypted, key)

        assertArrayEquals(payload, decrypted)
    }
}
