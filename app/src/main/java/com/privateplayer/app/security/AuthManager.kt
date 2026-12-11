package com.privateplayer.app.security

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Mengelola konfigurasi autentikasi (Tanpa Kunci, PIN, Sidik Jari, PIN + Sidik Jari),
 * penyimpanan hash PIN terproteksi Keystore, serta status terkunci aplikasi.
 */
class AuthManager(
    context: Context,
    private val keyProvider: KeystoreKeyProvider
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _authMode = MutableStateFlow(loadAuthMode())
    val authMode: StateFlow<AuthMode> = _authMode.asStateFlow()

    private val _isLocked = MutableStateFlow(loadAuthMode() != AuthMode.NONE)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    private val _biometricPassedInSession = MutableStateFlow(false)
    val biometricPassedInSession: StateFlow<Boolean> = _biometricPassedInSession.asStateFlow()

    fun hasPinConfigured(): Boolean =
        prefs.contains(KEY_PIN_SALT) && prefs.contains(KEY_PIN_PAYLOAD)

    fun setAuthMode(mode: AuthMode): Result<Unit> {
        if ((mode == AuthMode.PIN || mode == AuthMode.PIN_AND_BIOMETRIC) && !hasPinConfigured()) {
            return Result.failure(IllegalStateException("Atur PIN terlebih dahulu sebelum mengaktifkan mode ini"))
        }
        prefs.edit().putString(KEY_AUTH_MODE, mode.name).apply()
        _authMode.value = mode
        if (mode == AuthMode.NONE) {
            _isLocked.value = false
            _biometricPassedInSession.value = false
        }
        return Result.success(Unit)
    }

    fun setPin(pin: String): Result<Unit> {
        if (pin.length < MIN_PIN_LENGTH || !pin.all { it.isDigit() }) {
            return Result.failure(IllegalArgumentException("PIN harus berupa angka minimal $MIN_PIN_LENGTH digit"))
        }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derivePbkdf2(pin, salt)
        val dek = keyProvider.getOrCreateVaultDek()
        val encryptedHash = ChunkedAesGcmCipher.encryptBytes(hash, dek)
        hash.fill(0)

        prefs.edit()
            .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PIN_PAYLOAD, Base64.encodeToString(encryptedHash, Base64.NO_WRAP))
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL_MS, 0L)
            .apply()
        return Result.success(Unit)
    }

    fun getRemainingLockoutMs(nowMs: Long = System.currentTimeMillis()): Long {
        val until = prefs.getLong(KEY_LOCKOUT_UNTIL_MS, 0L)
        return (until - nowMs).coerceAtLeast(0L)
    }

    fun verifyPin(pin: String): PinCheckResult {
        val now = System.currentTimeMillis()
        val lockout = getRemainingLockoutMs(now)
        if (lockout > 0L) {
            return PinCheckResult.LockedOut(lockout)
        }

        val saltStr = prefs.getString(KEY_PIN_SALT, null)
        val payloadStr = prefs.getString(KEY_PIN_PAYLOAD, null)
        if (saltStr == null || payloadStr == null) {
            return PinCheckResult.Invalid(0L)
        }

        val salt = Base64.decode(saltStr, Base64.NO_WRAP)
        val encryptedHash = Base64.decode(payloadStr, Base64.NO_WRAP)
        val dek = keyProvider.getOrCreateVaultDek()
        val storedHash = ChunkedAesGcmCipher.decryptBytes(encryptedHash, dek)
        val candidate = derivePbkdf2(pin, salt)

        val matched = try {
            MessageDigest.isEqual(storedHash, candidate)
        } finally {
            storedHash.fill(0)
            candidate.fill(0)
        }

        return if (matched) {
            resetFailures()
            if (_authMode.value == AuthMode.PIN) {
                _isLocked.value = false
            } else if (_authMode.value == AuthMode.PIN_AND_BIOMETRIC && _biometricPassedInSession.value) {
                _isLocked.value = false
            }
            PinCheckResult.Success
        } else {
            val cooldown = recordFailure(now)
            if (cooldown > 0L) PinCheckResult.LockedOut(cooldown) else PinCheckResult.Invalid(0L)
        }
    }

    fun onBiometricSuccess() {
        _biometricPassedInSession.value = true
        when (_authMode.value) {
            AuthMode.BIOMETRIC -> _isLocked.value = false
            AuthMode.PIN_AND_BIOMETRIC -> {
                // Jika PIN sudah terverifikasi sebelumnya atau menunggu PIN langkah 2
            }
            else -> Unit
        }
    }

    fun lockIfRequired() {
        _biometricPassedInSession.value = false
        if (_authMode.value != AuthMode.NONE) {
            _isLocked.value = true
        }
    }

    fun forceLock() {
        _biometricPassedInSession.value = false
        if (_authMode.value != AuthMode.NONE) {
            _isLocked.value = true
        }
    }

    private fun loadAuthMode(): AuthMode {
        val name = prefs.getString(KEY_AUTH_MODE, AuthMode.NONE.name)
        return AuthMode.entries.firstOrNull { it.name == name } ?: AuthMode.NONE
    }

    private fun recordFailure(nowMs: Long): Long {
        val failures = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        val cooldownMs = when {
            failures >= 10 -> 120_000L
            failures >= 7 -> 60_000L
            failures >= 5 -> 15_000L
            else -> 0L
        }
        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, failures)
            .putLong(KEY_LOCKOUT_UNTIL_MS, if (cooldownMs > 0L) nowMs + cooldownMs else 0L)
            .apply()
        return cooldownMs
    }

    private fun resetFailures() {
        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL_MS, 0L)
            .apply()
    }

    private fun derivePbkdf2(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    sealed interface PinCheckResult {
        data object Success : PinCheckResult
        data class Invalid(val cooldownMs: Long) : PinCheckResult
        data class LockedOut(val cooldownMs: Long) : PinCheckResult
    }

    companion object {
        const val MIN_PIN_LENGTH = 4
        private const val PREFS_NAME = "private_player_auth_prefs"
        private const val KEY_AUTH_MODE = "auth_mode"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_PAYLOAD = "pin_payload"
        private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        private const val KEY_LOCKOUT_UNTIL_MS = "lockout_until_ms"
        private const val PBKDF2_ITERATIONS = 120_000
    }
}
