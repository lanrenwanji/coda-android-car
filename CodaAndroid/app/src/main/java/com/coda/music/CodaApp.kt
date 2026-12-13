package com.coda.music

import android.app.Application

class CodaApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        container = AppContainer(this)
        container.warmUp()
    }

    companion object {
        const val VERSION_NAME = "1.0.0"
        lateinit var instance: CodaApp
            private set
        val container: AppContainer get() = instance.container
    }
}
