package com.privateplayer.app.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.privateplayer.app.security.AuthManager
import com.privateplayer.app.security.AuthMode
import kotlinx.coroutines.delay

@Composable
fun LockScreen(authManager: AuthManager) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity

    BackHandler(enabled = true) {
        (context as? Activity)?.moveTaskToBack(true)
    }
    val authMode by authManager.authMode.collectAsState()
    val biometricPassed by authManager.biometricPassedInSession.collectAsState()

    var pinInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lockoutRemainingMs by remember { mutableLongStateOf(authManager.getRemainingLockoutMs()) }

    LaunchedEffect(lockoutRemainingMs) {
        if (lockoutRemainingMs > 0L) {
            delay(1000L)
            lockoutRemainingMs = authManager.getRemainingLockoutMs()
        }
    }

    val launchBiometric: () -> Unit = remember(activity) {
        {
            if (activity != null) {
                val bm = BiometricManager.from(activity)
                val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
                if (bm.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS) {
                    val executor = ContextCompat.getMainExecutor(activity)
                    val prompt = BiometricPrompt(
                        activity,
                        executor,
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                errorMessage = null
                                authManager.onBiometricSuccess()
                            }

                            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                                    errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                                ) {
                                    errorMessage = errString.toString()
                                }
                            }

                            override fun onAuthenticationFailed() {
                                errorMessage = "Sidik jari tidak cocok"
                            }
                        }
                    )
                    val info = BiometricPrompt.PromptInfo.Builder()
                        .setTitle("Buka Brankas PrivateVideoPlayer")
                        .setSubtitle("Verifikasi sidik jari untuk melanjutkan")
                        .setNegativeButtonText("Batal")
                        .build()
                    prompt.authenticate(info)
                } else {
                    errorMessage = "Sensor sidik jari tidak tersedia atau belum terdaftar di perangkat"
                }
            }
        }
    }

    LaunchedEffect(authMode) {
        if (authMode == AuthMode.BIOMETRIC || (authMode == AuthMode.PIN_AND_BIOMETRIC && !biometricPassed)) {
            launchBiometric()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (authMode == AuthMode.BIOMETRIC) Icons.Default.Fingerprint else Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "PrivateVideoPlayer",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(6.dp))

            val subtitle = when {
                lockoutRemainingMs > 0L -> "Terlalu banyak percobaan. Coba lagi dalam ${(lockoutRemainingMs / 1000L) + 1} detik."
                authMode == AuthMode.BIOMETRIC -> "Tempelkan sidik jari untuk membuka brankas video"
                authMode == AuthMode.PIN_AND_BIOMETRIC && !biometricPassed ->
                    "Verifikasi Ganda (1/2): Verifikasi sidik jari terlebih dahulu"
                authMode == AuthMode.PIN_AND_BIOMETRIC && biometricPassed ->
                    "Verifikasi Ganda (2/2): Masukkan PIN Anda"
                else -> "Masukkan PIN untuk membuka brankas video"
            }

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            errorMessage?.let { msg ->
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            if (authMode == AuthMode.BIOMETRIC || (authMode == AuthMode.PIN_AND_BIOMETRIC && !biometricPassed)) {
                Button(onClick = launchBiometric) {
                    Icon(Icons.Default.Fingerprint, contentDescription = null)
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Pindai Sidik Jari")
                }
            } else {
                // PIN Dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dotCount = maxOf(4, pinInput.length)
                    repeat(dotCount) { index ->
                        val filled = index < pinInput.length
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(
                                    if (filled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                val submitPin = {
                    if (pinInput.length >= AuthManager.MIN_PIN_LENGTH) {
                        when (val res = authManager.verifyPin(pinInput)) {
                            AuthManager.PinCheckResult.Success -> {
                                errorMessage = null
                                pinInput = ""
                            }
                            is AuthManager.PinCheckResult.Invalid -> {
                                errorMessage = "PIN salah"
                                pinInput = ""
                            }
                            is AuthManager.PinCheckResult.LockedOut -> {
                                lockoutRemainingMs = res.cooldownMs
                                errorMessage = "Terkunci sementara"
                                pinInput = ""
                            }
                        }
                    } else {
                        errorMessage = "Minimal ${AuthManager.MIN_PIN_LENGTH} digit"
                    }
                }

                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("DEL", "0", "OK")
                )

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    rows.forEach { row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            row.forEach { key ->
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (key == "OK") MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceVariant
                                        )
                                        .clickable(enabled = lockoutRemainingMs == 0L) {
                                            when (key) {
                                                "DEL" -> if (pinInput.isNotEmpty()) pinInput = pinInput.dropLast(1)
                                                "OK" -> submitPin()
                                                else -> if (pinInput.length < 12) {
                                                    errorMessage = null
                                                    pinInput += key
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    when (key) {
                                        "DEL" -> Icon(
                                            Icons.AutoMirrored.Filled.Backspace,
                                            contentDescription = "Hapus",
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                        "OK" -> Icon(
                                            Icons.Default.Check,
                                            contentDescription = "Masuk",
                                            tint = MaterialTheme.colorScheme.onPrimary
                                        )
                                        else -> Text(
                                            text = key,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
