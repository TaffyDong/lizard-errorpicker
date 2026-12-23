package com.lizard.errorpicker

import android.app.Application
import com.lizard.errorpicker.data.backup.BackupManager
import com.lizard.errorpicker.data.db.AppDatabase
import com.lizard.errorpicker.data.prefs.AppPrefs
import com.lizard.errorpicker.data.repository.AppRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {

    lateinit var prefs: AppPrefs
    lateinit var repository: AppRepository
    lateinit var backupManager: BackupManager

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = AppPrefs(this)
        repository = AppRepository(this)
        backupManager = BackupManager(
            context = this,
            resetDb = { AppDatabase.closeAndReset() },
            dbFile = { getDatabasePath("lizard_errorpicker.db") }
        )
        appScope.launch {
            repository.seedIfNeeded()
            if (prefs.currentChildId.isNullOrBlank()) {
                prefs.currentChildId = repository.children().firstOrNull()?.childId
            }
        }
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
