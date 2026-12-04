package com.terminuke.app

import android.app.Application
import androidx.room.Room
import com.terminuke.app.crypto.AndroidCryptoProvider
import com.terminuke.app.crypto.CryptoManager
import com.terminuke.app.data.HostRepository
import com.terminuke.app.data.KeyRepository
import com.terminuke.app.data.PasswordVault
import com.terminuke.app.data.SettingsRepository
import com.terminuke.app.data.db.AppDatabase
import com.terminuke.app.ssh.AuthorizedKeyInstaller
import com.terminuke.app.ssh.SshSessionManager

class TerminukeApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        AndroidCryptoProvider.install()
        container = AppContainer(this)
    }
}

class AppContainer(application: Application) {
    val database: AppDatabase = Room.databaseBuilder(application, AppDatabase::class.java, "terminuke.db").build()
    val crypto = CryptoManager(application)
    val passwords = PasswordVault(crypto)
    val hosts = HostRepository(database.hostDao(), passwords)
    val keys = KeyRepository(database.keyDao(), crypto)
    val settings = SettingsRepository(application)
    val sessions = SshSessionManager(database.hostDao(), database.knownHostDao())
    val keyInstaller = AuthorizedKeyInstaller(database.knownHostDao())
}
