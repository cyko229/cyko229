package com.cyko.invisible.profile

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle

class AdminReceiver : DeviceAdminReceiver() {
    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        // Android 8–11 path (on 12+ PolicyComplianceActivity runs first; setup is idempotent).
        ProfileAdmin(context).setUp(intent.adminExtras())
    }

    companion object {
        fun component(context: Context) = ComponentName(context, AdminReceiver::class.java)
    }
}

@Suppress("DEPRECATION")
internal fun Intent.adminExtras(): PersistableBundle? =
    if (Build.VERSION.SDK_INT >= 33)
        getParcelableExtra(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE, PersistableBundle::class.java)
    else getParcelableExtra(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE)
