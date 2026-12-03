package com.eastonseidel.joyncon

import android.app.Application
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.engine.Engine
import com.eastonseidel.joyncon.service.ConnectionState
import com.eastonseidel.joyncon.shizuku.ShizukuHelper

class JoynConApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppPrefs.init(this)
        ShizukuHelper.init(this)
        ConnectionState.init(this)
        Engine.init(this)
    }
}
