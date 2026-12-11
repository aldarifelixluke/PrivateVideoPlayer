package com.privateplayer.app.security

import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.min

/**
 * Enkripsi & dekripsi AES-256-GCM berbasis chunk (256 KB per chunk) dengan akses acak (seekable).
 *
 * Format berkas terenkripsi (.pvp):
 * - Header 32 byte:
 *   [0..3]   Magic "PVP1"
 *   [4..11]  Ukuran plaintext total (Long, big-endian)
 *   [12..15] Ukuran chunk plaintext (Int, big-endian, default 262144)
 *   [16..23] Base nonce acak 8 byte
 *   [24..31] Cadangan (nol)
 * - Diikuti chunk ke-0, ke-1, ..., ke-(N-1):
 *   Setiap chunk dienkripsi dengan IV 12 byte = baseNonce (8 byte) || chunkIndex (4 byte big-endian)
 *   dan AAD = chunkIndex (4 byte big-endian), menghasilkan ciphertext + tag GCM 16 byte.
 */
object ChunkedAesGcmCipher {

    private val MAGIC = byteArrayOf('P'.code.toByte(), 'V'.code.toByte(), 'P'.code.toByte(), '1'.code.toByte())
    const val HEADER_SIZE = 32
    const val DEFAULT_CHUNK_SIZE = 256 * 1024 // 256 KB, hemat RAM & cepat untuk seek Media3
    const val GCM_IV_BYTES = 12
    const val GCM_TAG_BYTES = 16
    const val GCM_TAG_BITS = 128
    private const val TRANSFORM = "AES/GCM/NoPadding"

    data class EncryptResult(
        val plaintextSize: Long,
        val sha256Hex: String,
        val encryptedFileSize: Long
    )

    data class Header(
        val plaintextSize: Long,
        val chunkSize: Int,
        val baseNonce: ByteArray
    )

    fun encryptStream(
        input: InputStream,
        outputFile: File,
        key: SecretKeySpec,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
        onBytesProcessed: (Long) -> Unit = {}
    ): EncryptResult {
        require(chunkSize > 0) { "chunkSize harus > 0" }
        outputFile.parentFile?.mkdirs()

        val random = SecureRandom()
        val baseNonce = ByteArray(8).also { random.nextBytes(it) }
        val digest = MessageDigest.getInstance("SHA-256")
        val cipher = Cipher.getInstance(TRANSFORM)

        val readBuffer = ByteArray(chunkSize)
        var totalPlaintext = 0L
        var chunkIndex = 0

        RandomAccessFile(outputFile, "rw").use { raf ->
            raf.setLength(0L)
            // Tulis placeholder header 32 byte dulu
            raf.write(encodeHeader(0L, chunkSize, baseNonce))

            while (true) {
                val bytesRead = readFully(input, readBuffer)
                if (bytesRead <= 0) break

                digest.update(readBuffer, 0, bytesRead)
                totalPlaintext += bytesRead
                onBytesProcessed(totalPlaintext)

                val iv = buildChunkIv(baseNonce, chunkIndex)
                val aad = intToBytes(chunkIndex)
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.updateAAD(aad)
                val encryptedChunk = cipher.doFinal(readBuffer, 0, bytesRead)
                raf.write(encryptedChunk)
                chunkIndex++
            }

            // Perbarui header dengan ukuran plaintext final
            raf.seek(0L)
            raf.write(encodeHeader(totalPlaintext, chunkSize, baseNonce))
        }

        readBuffer.fill(0)
        val sha256Hex = digest.digest().joinToString("") { "%02x".format(it) }
        return EncryptResult(
            plaintextSize = totalPlaintext,
            sha256Hex = sha256Hex,
            encryptedFileSize = outputFile.length()
        )
    }

    /**
     * Memverifikasi integritas file terenkripsi dengan mendekripsi seluruh chunk di RAM
     * dan mencocokkan ukuran plaintext serta hash SHA-256.
     */
    fun verifyEncryptedFile(
        encryptedFile: File,
        key: SecretKeySpec,
        expectedSize: Long,
        expectedSha256Hex: String
    ): Boolean {
        if (!encryptedFile.exists()) return false
        val digest = MessageDigest.getInstance("SHA-256")
        var totalRead = 0L

        ChunkedReader(encryptedFile, key).use { reader ->
            if (reader.plaintextSize != expectedSize) return false
            val buffer = ByteArray(reader.chunkSize)
            try {
                var position = 0L
                while (position < reader.plaintextSize) {
                    val read = reader.read(position, buffer, 0, buffer.size)
                    if (read <= 0) return false
                    digest.update(buffer, 0, read)
                    position += read
                    totalRead += read
                }
            } finally {
                buffer.fill(0)
            }
        }

        if (totalRead != expectedSize) return false
        val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
        return actualSha.equals(expectedSha256Hex, ignoreCase = true)
    }

    fun encryptBytes(plaintext: ByteArray, key: SecretKeySpec): ByteArray {
        val iv = ByteArray(GCM_IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext)
        return iv + ciphertext
    }

    fun decryptBytes(payload: ByteArray, key: SecretKeySpec): ByteArray {
        require(payload.size > GCM_IV_BYTES + GCM_TAG_BYTES) { "Payload terenkripsi tidak valid" }
        val iv = payload.copyOfRange(0, GCM_IV_BYTES)
        val ciphertext = payload.copyOfRange(GCM_IV_BYTES, payload.size)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    class ChunkedReader(
        file: File,
        private val key: SecretKeySpec
    ) : Closeable {
        private val raf = RandomAccessFile(file, "r")
        private val channel: FileChannel = raf.channel
        private val cipher: Cipher = Cipher.getInstance(TRANSFORM)
        private val header: Header = readHeader(channel)

        val plaintextSize: Long get() = header.plaintextSize
        val chunkSize: Int get() = header.chunkSize

        private val encryptedStride: Long = header.chunkSize.toLong() + GCM_TAG_BYTES
        private var cachedChunkIndex: Long = -1L
        private var cachedPlaintext: ByteArray = ByteArray(0)

        @Synchronized
        fun read(position: Long, dest: ByteArray, destOffset: Int, length: Int): Int {
            if (length == 0) return 0
            if (position >= plaintextSize || position < 0L) return -1

            val totalToRead = min(length.toLong(), plaintextSize - position).toInt()
            var remaining = totalToRead
            var currentPos = position
            var outOffset = destOffset

            while (remaining > 0) {
                val chunkIndex = currentPos / chunkSize
                val offsetInChunk = (currentPos % chunkSize).toInt()
                val chunkData = getDecryptedChunk(chunkIndex)
                val available = chunkData.size - offsetInChunk
                if (available <= 0) break

                val copyLen = min(remaining, available)
                System.arraycopy(chunkData, offsetInChunk, dest, outOffset, copyLen)
                currentPos += copyLen
                outOffset += copyLen
                remaining -= copyLen
            }

            return totalToRead - remaining
        }

        private fun getDecryptedChunk(chunkIndex: Long): ByteArray {
            if (chunkIndex == cachedChunkIndex) return cachedPlaintext

            val startPlainOffset = chunkIndex * chunkSize
            val expectedPlainLen = min(chunkSize.toLong(), plaintextSize - startPlainOffset).toInt()
            val expectedCipherLen = expectedPlainLen + GCM_TAG_BYTES
            val fileOffset = HEADER_SIZE.toLong() + chunkIndex * encryptedStride

            val cipherBuffer = ByteArray(expectedCipherLen)
            val byteBuffer = ByteBuffer.wrap(cipherBuffer)
            var readTotal = 0
            channel.position(fileOffset)
            while (readTotal < expectedCipherLen) {
                val n = channel.read(byteBuffer)
                if (n < 0) break
                readTotal += n
            }
            require(readTotal == expectedCipherLen) {
                "Chunk terenkripsi terpotong pada indeks $chunkIndex"
            }

            val iv = buildChunkIv(header.baseNonce, chunkIndex.toInt())
            val aad = intToBytes(chunkIndex.toInt())
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aad)
            val plaintext = cipher.doFinal(cipherBuffer)

            cachedPlaintext.fill(0)
            cachedPlaintext = plaintext
            cachedChunkIndex = chunkIndex
            return plaintext
        }

        override fun close() {
            cachedPlaintext.fill(0)
            cachedPlaintext = ByteArray(0)
            cachedChunkIndex = -1L
            channel.close()
            raf.close()
        }
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val n = input.read(buffer, total, buffer.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun encodeHeader(plaintextSize: Long, chunkSize: Int, baseNonce: ByteArray): ByteArray {
        val buf = ByteBuffer.allocate(HEADER_SIZE)
        buf.put(MAGIC)
        buf.putLong(plaintextSize)
        buf.putInt(chunkSize)
        buf.put(baseNonce)
        return buf.array()
    }

    private fun readHeader(channel: FileChannel): Header {
        val buf = ByteBuffer.allocate(HEADER_SIZE)
        channel.position(0L)
        while (buf.hasRemaining()) {
            val n = channel.read(buf)
            if (n < 0) break
        }
        require(buf.position() == HEADER_SIZE) { "Header berkas terenkripsi tidak lengkap" }
        buf.flip()
        val magic = ByteArray(4)
        buf.get(magic)
        require(magic.contentEquals(MAGIC)) { "Format berkas .pvp tidak dikenali" }
        val plaintextSize = buf.getLong()
        val chunkSize = buf.getInt()
        val baseNonce = ByteArray(8)
        buf.get(baseNonce)
        require(plaintextSize >= 0L && chunkSize > 0) { "Metadata header tidak valid" }
        return Header(plaintextSize, chunkSize, baseNonce)
    }

    private fun buildChunkIv(baseNonce: ByteArray, chunkIndex: Int): ByteArray {
        val iv = ByteArray(GCM_IV_BYTES)
        System.arraycopy(baseNonce, 0, iv, 0, 8)
        val idxBytes = intToBytes(chunkIndex)
        System.arraycopy(idxBytes, 0, iv, 8, 4)
        return iv
    }

    private fun intToBytes(value: Int): ByteArray = ByteBuffer.allocate(4).putInt(value).array()
}
