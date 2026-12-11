package com.privateplayer.app.ui.screens

import androidx.biometric.BiometricManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.privateplayer.app.security.AuthManager
import com.privateplayer.app.security.AuthMode
import com.privateplayer.app.ui.MainViewModel

@Composable
fun SettingsScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val authManager = viewModel.authManager
    val currentAuthMode by authManager.authMode.collectAsState()

    var pendingModeWithPin by remember { mutableStateOf<AuthMode?>(null) }
    var showChangePinOnly by remember { mutableStateOf(false) }

    val biometricAvailable = remember(context) {
        val bm = BiometricManager.from(context)
        bm.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = "Pengaturan",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            // Anti-Screenshot Permanen (tidak ada opsi menonaktifkan)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Anti-Screenshot & Rekaman Layar (Aktif Permanen)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "FLAG_SECURE terkunci aktif secara permanen untuk memblokir screenshot, perekaman layar standar Android, dan menyembunyikan pratinjau Recent Apps.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Mode Autentikasi
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Kunci Aplikasi & Autentikasi",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        AuthMode.entries.forEach { mode ->
                            val needsBiometric = mode == AuthMode.BIOMETRIC || mode == AuthMode.PIN_AND_BIOMETRIC
                            val enabled = !needsBiometric || biometricAvailable

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = enabled) {
                                        val needsPin = mode == AuthMode.PIN || mode == AuthMode.PIN_AND_BIOMETRIC
                                        if (needsPin && !authManager.hasPinConfigured()) {
                                            pendingModeWithPin = mode
                                        } else {
                                            viewModel.updateAuthMode(mode)
                                        }
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = currentAuthMode == mode,
                                    onClick = {
                                        if (enabled) {
                                            val needsPin = mode == AuthMode.PIN || mode == AuthMode.PIN_AND_BIOMETRIC
                                            if (needsPin && !authManager.hasPinConfigured()) {
                                                pendingModeWithPin = mode
                                            } else {
                                                viewModel.updateAuthMode(mode)
                                            }
                                        }
                                    },
                                    enabled = enabled
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = if (!enabled) "Sidik jari belum tersedia atau belum terdaftar di perangkat" else mode.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { showChangePinOnly = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Pin, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (authManager.hasPinConfigured()) "Ubah PIN" else "Atur PIN")
                            }
                            if (currentAuthMode != AuthMode.NONE) {
                                Button(
                                    onClick = { authManager.forceLock() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Kunci Sekarang")
                                }
                            }
                        }
                    }
                }
            }

            // Informasi Keamanan Penyimpanan
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Arsitektur Keamanan Brankas",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "• Enkripsi video AES-256-GCM berbasis chunk 256 KB.\n" +
                                    "• Kunci brankas dilindungi Android Keystore.\n" +
                                    "• Pemutaran langsung di memori tanpa file plaintext permanen.\n" +
                                    "• Verifikasi SHA-256 & ukuran setiap impor.\n" +
                                    "• 100% offline tanpa izin jaringan (INTERNET).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    pendingModeWithPin?.let { targetMode ->
        SetPinDialog(
            title = "Atur PIN untuk ${targetMode.label}",
            onDismiss = { pendingModeWithPin = null },
            onSave = { pin ->
                viewModel.configurePinAndMode(pin, targetMode)
                pendingModeWithPin = null
            }
        )
    }

    if (showChangePinOnly) {
        SetPinDialog(
            title = if (authManager.hasPinConfigured()) "Ubah PIN Brankas" else "Atur PIN Brankas",
            onDismiss = { showChangePinOnly = false },
            onSave = { pin ->
                val targetMode = if (currentAuthMode == AuthMode.NONE) AuthMode.PIN else currentAuthMode
                viewModel.configurePinAndMode(pin, targetMode)
                showChangePinOnly = false
            }
        )
    }
}

@Composable
private fun SetPinDialog(
    title: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) pin = it },
                    label = { Text("PIN Baru (minimal ${AuthManager.MIN_PIN_LENGTH} digit)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) confirmPin = it },
                    label = { Text("Konfirmasi PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when {
                        pin.length < AuthManager.MIN_PIN_LENGTH ->
                            error = "PIN minimal ${AuthManager.MIN_PIN_LENGTH} digit"
                        pin != confirmPin ->
                            error = "Konfirmasi PIN tidak cocok"
                        else -> onSave(pin)
                    }
                }
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}
