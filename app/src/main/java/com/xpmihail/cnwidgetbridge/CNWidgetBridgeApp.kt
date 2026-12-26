package com.xpmihail.cnwidgetbridge

import android.app.Application
import com.topjohnwu.superuser.Shell

class CNWidgetBridgeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Shell.enableVerboseLogging = BuildConfig.DEBUG
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setFlags(Shell.FLAG_MOUNT_MASTER)
                .setTimeout(10),
        )
    }
}
