package com.privateplayer.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Melindungi kunci enkripsi data (DEK 256-bit) menggunakan Master Key di Android Keystore.
 */
class KeystoreKeyProvider(private val context: Context) {

    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    private val securityDir: File
        get() = File(context.filesDir, "security").apply { mkdirs() }

    @Volatile
    private var cachedDek: SecretKeySpec? = null

    private fun getOrCreateMasterKek(): SecretKey {
        val existing = keyStore.getKey(MASTER_KEK_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEK_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    @Synchronized
    fun getOrCreateVaultDek(): SecretKeySpec {
        cachedDek?.let { return it }

        val dekFile = File(securityDir, "vault.dek")
        val kek = getOrCreateMasterKek()

        val dek = if (dekFile.exists()) {
            val payload = dekFile.readBytes()
            require(payload.size > ChunkedAesGcmCipher.GCM_IV_BYTES) { "Kunci brankas rusak" }
            val iv = payload.copyOfRange(0, ChunkedAesGcmCipher.GCM_IV_BYTES)
            val ciphertext = payload.copyOfRange(ChunkedAesGcmCipher.GCM_IV_BYTES, payload.size)

            val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(ChunkedAesGcmCipher.GCM_TAG_BITS, iv))
            val rawKey = cipher.doFinal(ciphertext)
            try {
                SecretKeySpec(rawKey, "AES")
            } finally {
                rawKey.fill(0)
            }
        } else {
            val rawKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
            try {
                val cipher = Cipher.getInstance(AES_GCM_TRANSFORM)
                cipher.init(Cipher.ENCRYPT_MODE, kek)
                val iv = cipher.iv
                val wrapped = cipher.doFinal(rawKey)
                dekFile.writeBytes(iv + wrapped)
                SecretKeySpec(rawKey, "AES")
            } finally {
                rawKey.fill(0)
            }
        }

        cachedDek = dek
        return dek
    }

    @Synchronized
    fun clearCachedKey() {
        cachedDek = null
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEK_ALIAS = "private_video_player_kek_v1"
        private const val AES_GCM_TRANSFORM = "AES/GCM/NoPadding"
    }
}
