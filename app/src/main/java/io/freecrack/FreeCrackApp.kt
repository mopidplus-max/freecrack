package io.freecrack

import android.app.Application
import io.freecrack.core.Settings
import io.freecrack.download.Downloads

class FreeCrackApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Downloads.init(this)
        Settings.init(this)
    }
}
