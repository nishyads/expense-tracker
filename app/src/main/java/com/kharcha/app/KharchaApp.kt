package com.kharcha.app

import android.app.Application
import com.kharcha.app.data.AppDatabase
import com.kharcha.app.data.Repository
import com.kharcha.app.data.Settings
import com.kharcha.app.ui.common.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class KharchaApp : Application() {
    lateinit var repository: Repository
        private set
    lateinit var settings: Settings
        private set

    /** For work that should finish even if the screen closes (reading messages, saving). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        repository = Repository(AppDatabase.create(this).dao(), settings)
        Notifier.createChannel(this)
        appScope.launch { repository.seedIfEmpty() }
    }
}
