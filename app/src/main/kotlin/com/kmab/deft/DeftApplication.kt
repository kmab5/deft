package com.kmab.deft

import android.app.Application
import android.content.Context
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.kmab.deft.data.backup.BackupRecovery
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class DeftApplication :
    Application(),
    Configuration.Provider {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        BackupRecovery.applyPending(this)
    }

    @Inject lateinit var workerFactory: HiltWorkerFactory
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()
}
