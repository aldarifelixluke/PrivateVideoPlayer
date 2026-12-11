package com.privateplayer.app

import android.app.Application
import com.privateplayer.app.data.db.AppDatabase
import com.privateplayer.app.data.repository.VaultVideoRepository
import com.privateplayer.app.security.AuthManager
import com.privateplayer.app.security.KeystoreKeyProvider

class PrivatePlayerApp : Application() {

    lateinit var keyProvider: KeystoreKeyProvider
        private set

    lateinit var authManager: AuthManager
        private set

    lateinit var database: AppDatabase
        private set

    lateinit var repository: VaultVideoRepository
        private set

    override fun onCreate() {
        super.onCreate()
        keyProvider = KeystoreKeyProvider(this)
        authManager = AuthManager(this, keyProvider)
        database = AppDatabase.getInstance(this)
        repository = VaultVideoRepository(this, database, keyProvider)
    }
}
