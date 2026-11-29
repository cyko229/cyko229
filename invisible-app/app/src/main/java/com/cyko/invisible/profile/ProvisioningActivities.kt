package com.cyko.invisible.profile

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Bundle

/** Android 12+: tells the provisioning wizard we want a managed (work-style) profile. */
class ProvisioningModeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val result = Intent().putExtra(
            DevicePolicyManager.EXTRA_PROVISIONING_MODE,
            DevicePolicyManager.PROVISIONING_MODE_MANAGED_PROFILE
        )
        intent.adminExtras()?.let {
            result.putExtra(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE, it)
        }
        setResult(RESULT_OK, result)
        finish()
    }
}

/** Android 12+: runs inside the freshly created profile, where we are already profile owner. */
class PolicyComplianceActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ok = runCatching { ProfileAdmin(this).setUp(intent.adminExtras()) }.isSuccess
        setResult(if (ok) RESULT_OK else RESULT_CANCELED)
        finish()
    }
}
