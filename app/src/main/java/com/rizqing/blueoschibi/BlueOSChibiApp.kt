package com.rizqing.blueoschibi

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.rizqing.blueoschibi.data.AppLogger
import com.rizqing.blueoschibi.data.ChibiPrefs
import com.rizqing.blueoschibi.overlay.ChibiOverlayService

class BlueOSChibiApp : Application() {

    private var startedActivities = 0

    override fun onCreate() {
        super.onCreate()
        AppLogger.init(this)
        ChibiPrefs.refreshRoster(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}

            override fun onActivityStarted(activity: Activity) {
                val wasBackground = startedActivities == 0
                startedActivities++
                isAppInForeground = true
                if (wasBackground && ChibiPrefs.load(this@BlueOSChibiApp).overlayEnabled) {
                    ChibiOverlayService.setInAppForeground(this@BlueOSChibiApp, true)
                }
            }

            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}

            override fun onActivityStopped(activity: Activity) {
                startedActivities = (startedActivities - 1).coerceAtLeast(0)
                if (startedActivities == 0) {
                    isAppInForeground = false
                    if (ChibiPrefs.load(this@BlueOSChibiApp).overlayEnabled) {
                        ChibiOverlayService.setInAppForeground(this@BlueOSChibiApp, false)
                    }
                }
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    companion object {
        @Volatile
        var isAppInForeground: Boolean = false
            private set
    }
}
