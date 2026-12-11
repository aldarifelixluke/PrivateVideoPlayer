package com.privateplayer.app.security

enum class AuthMode(val label: String, val description: String) {
    NONE(
        label = "Tanpa Kunci",
        description = "Buka aplikasi langsung tanpa autentikasi"
    ),
    PIN(
        label = "PIN",
        description = "Kunci aplikasi dengan PIN minimal 4 digit"
    ),
    BIOMETRIC(
        label = "Sidik Jari",
        description = "Gunakan BiometricPrompt perangkat untuk membuka brankas"
    ),
    PIN_AND_BIOMETRIC(
        label = "PIN + Sidik Jari",
        description = "Verifikasi ganda menggunakan sidik jari dan PIN"
    )
}
