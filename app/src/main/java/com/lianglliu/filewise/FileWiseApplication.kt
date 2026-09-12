package com.lianglliu.filewise

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import com.lianglliu.filewise.core.model.Limits
import com.lianglliu.filewise.di.AppContainer
import com.lianglliu.filewise.di.DefaultAppContainer

class FileWiseApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        val memoryClassMb = (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).memoryClass
        container = DefaultAppContainer(this, Limits.forMemoryClass(memoryClassMb))
    }
}
