package com.kanz

import android.app.Application
import com.kanz.di.startKanz
import com.kanz.platform.initPlatform
import org.koin.android.ext.koin.androidContext

class KanzApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initPlatform(this)
        startKanz { androidContext(this@KanzApplication) }
    }
}
