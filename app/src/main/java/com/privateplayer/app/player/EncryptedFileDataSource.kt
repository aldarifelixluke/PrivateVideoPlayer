package com.privateplayer.app.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import com.privateplayer.app.security.ChunkedAesGcmCipher
import com.privateplayer.app.security.KeystoreKeyProvider
import java.io.File
import java.io.IOException
import kotlin.math.min

/**
 * Custom Media3 DataSource untuk memutar berkas video terenkripsi AES-256-GCM (.pvp)
 * langsung di memori secara seekable tanpa membuat salinan plaintext di penyimpanan.
 */
@OptIn(UnstableApi::class)
class EncryptedFileDataSource(
    private val keyProvider: KeystoreKeyProvider
) : BaseDataSource(/* isNetwork = */ false) {

    private var reader: ChunkedAesGcmCipher.ChunkedReader? = null
    private var uri: Uri? = null
    private var currentPosition: Long = 0L
    private var bytesRemaining: Long = 0L
    private var opened: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)

        val filePath = dataSpec.uri.path
            ?: throw IOException("URI berkas terenkripsi tidak memiliki path: ${dataSpec.uri}")
        val file = File(filePath)
        if (!file.exists()) {
            throw IOException("Berkas terenkripsi tidak ditemukan: $filePath")
        }

        val chunkReader = ChunkedAesGcmCipher.ChunkedReader(file, keyProvider.getOrCreateVaultDek())
        reader = chunkReader

        currentPosition = dataSpec.position
        if (currentPosition < 0L || currentPosition > chunkReader.plaintextSize) {
            chunkReader.close()
            reader = null
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }

        val available = chunkReader.plaintextSize - currentPosition
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            min(dataSpec.length, available)
        } else {
            available
        }

        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        val activeReader = reader ?: return C.RESULT_END_OF_INPUT
        val toRead = min(length.toLong(), bytesRemaining).toInt()
        val readCount = activeReader.read(currentPosition, buffer, offset, toRead)
        if (readCount <= 0) {
            return C.RESULT_END_OF_INPUT
        }

        currentPosition += readCount
        bytesRemaining -= readCount
        bytesTransferred(readCount)
        return readCount
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        try {
            reader?.close()
        } finally {
            reader = null
            if (opened) {
                opened = false
                transferEnded()
            }
        }
    }

    class Factory(private val keyProvider: KeystoreKeyProvider) : DataSource.Factory {
        override fun createDataSource(): DataSource = EncryptedFileDataSource(keyProvider)
    }

    companion object {
        fun buildEncryptedUri(encryptedFilePath: String): Uri =
            Uri.Builder()
                .scheme("pvp")
                .authority("vault")
                .path(encryptedFilePath)
                .build()
    }
}
