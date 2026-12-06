package com.yourcompany.callercrm

import android.app.Application
import com.yourcompany.callercrm.di.AppContainer

class CallerCrmApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
