package com.univault.app

import android.app.Application
import com.univault.app.data.worker.NotificationHelper
import com.univault.app.di.AppContainer

class UniVaultApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        NotificationHelper.createChannels(this)
    }
}
