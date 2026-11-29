package com.cyko.invisible

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.pm.PackageManager
import com.cyko.invisible.profile.ProfileCommandActivity

class InvisibleApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // The same APK runs in both profiles. In the main profile the command
        // activity must stay off: otherwise our own copy would answer the
        // command intent alongside the cross-profile forwarder, and Android
        // would show a chooser instead of reaching the private space.
        // The private-space copy re-enables it explicitly during setup.
        val dpm = getSystemService(DevicePolicyManager::class.java)
        if (!dpm.isProfileOwnerApp(packageName)) {
            val cmd = ComponentName(this, ProfileCommandActivity::class.java)
            if (packageManager.getComponentEnabledSetting(cmd) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                packageManager.setComponentEnabledSetting(
                    cmd, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP
                )
            }
        }
    }
}
