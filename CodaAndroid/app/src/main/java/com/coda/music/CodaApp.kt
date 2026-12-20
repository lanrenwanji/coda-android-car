package com.coda.music

import android.app.Application
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.request.allowHardware

class CodaApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        // 关闭硬件位图：MuMu/Android 12 上硬件位图拷不出像素，底栏真实背景模糊需要用软件位图渲染整页。
        SingletonImageLoader.setSafe { context ->
            val builder = ImageLoader.Builder(context)
            builder.allowHardware(false)
            builder.build()
        }
        container = AppContainer(this)
        container.warmUp()
    }

    companion object {
        const val VERSION_NAME = "1.0.12"
        lateinit var instance: CodaApp
            private set
        val container: AppContainer get() = instance.container
    }
}

