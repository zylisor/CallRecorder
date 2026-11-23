package com.sakib.callrecorder

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifs.ensureChannels(this)
        AppLog.d(this, "App process started")
    }
}
