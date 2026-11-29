package com.cyko.invisible.profile

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.util.Log
import com.cyko.invisible.core.Protocol
import com.cyko.invisible.core.Protocol.Notif
import com.cyko.invisible.core.Protocol.Policy
import java.io.ByteArrayOutputStream

/**
 * Everything the private-space copy of Invisible does as PROFILE OWNER.
 *
 * These calls only work because Invisible created the managed profile and owns
 * it; a normal app has none of these powers over other apps.
 */
class ProfileAdmin(private val context: Context) {
    private val dpm = context.getSystemService(DevicePolicyManager::class.java)
    private val pm = context.packageManager
    private val admin = AdminReceiver.component(context)
    private val prefs = context.getSharedPreferences("space", Context.MODE_PRIVATE)

    val isProfileOwner: Boolean get() = dpm.isProfileOwnerApp(context.packageName)

    /** Idempotent: called from both provisioning-complete paths. */
    fun setUp(extras: PersistableBundle?) {
        check(isProfileOwner) { "not profile owner" }
        extras?.getString(Protocol.PROVISIONING_TOKEN)?.let { prefs.edit().putString(KEY_TOKEN, it).apply() }

        dpm.setProfileName(admin, "Invisible")
        // Let the main-profile vault reach us, and only through our own action.
        dpm.clearCrossProfileIntentFilters(admin)
        dpm.addCrossProfileIntentFilter(
            admin,
            IntentFilter(Protocol.ACTION_COMMAND).apply { addCategory("android.intent.category.DEFAULT") },
            DevicePolicyManager.FLAG_PARENT_CAN_ACCESS_MANAGED
        )
        setComponent(ProfileCommandActivity::class.java.name, true)
        // No second Invisible icon in the "Work" tab: this copy is only a back-end.
        setComponent("com.cyko.invisible.LauncherAlias", false)

        if (Build.VERSION.SDK_INT >= 33) {
            dpm.setPermissionGrantState(
                admin, context.packageName, Manifest.permission.POST_NOTIFICATIONS,
                DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED
            )
        }
        // Privacy defaults: nothing from the space leaks into the main profile.
        dpm.setCrossProfileCallerIdDisabled(admin, true)
        dpm.setCrossProfileContactsSearchDisabled(admin, true)
        dpm.setBluetoothContactSharingDisabled(admin, true)
        setPolicy(Policy.REDACT_LOCKSCREEN_NOTIFICATIONS, true)

        dpm.setProfileEnabled(admin)
        prefs.edit().putBoolean(KEY_SET_UP, true).apply()
    }

    /**
     * The token normally arrives with the provisioning extras. If a ROM drops
     * them, the first command after creation pairs the space (trust on first
     * use) — a window that only exists right after the user created the space.
     */
    fun tokenMatches(token: String?): Boolean {
        if (token.isNullOrEmpty()) return false
        val mine = prefs.getString(KEY_TOKEN, null)
        if (mine == null) {
            prefs.edit().putString(KEY_TOKEN, token).apply()
            return true
        }
        return java.security.MessageDigest.isEqual(mine.toByteArray(), token.toByteArray())
    }

    // ---- apps -------------------------------------------------------------

    /** Clones an app the main profile already has into the space (same APK, fresh data). */
    fun add(pkg: String, lockNow: Boolean): Boolean {
        val ok = dpm.installExistingPackage(admin, pkg)
        if (ok) {
            managed = managed + pkg
            if (lockNow) setHidden(pkg, true)
        }
        return ok
    }

    /**
     * "Locked" = hidden by the profile owner. A hidden app is treated by Android
     * as not installed for this profile: no icon, not in Settings > Apps of the
     * space, cannot run, cannot post notifications, its tasks leave Recents.
     */
    fun setHidden(pkg: String, hidden: Boolean): Boolean = dpm.setApplicationHidden(admin, pkg, hidden)

    fun isHidden(pkg: String): Boolean = dpm.isApplicationHidden(admin, pkg)

    fun lockAll() = privateApps().forEach { setHidden(it.packageName, true) }

    /** Unhides and opens [pkg]; the auto-lock service hides it again on screen-off. */
    fun launch(pkg: String): Boolean {
        setHidden(pkg, false)
        val launch = pm.getLaunchIntentForPackage(pkg) ?: return false
        AutoLockService.track(context, pkg)
        context.startActivity(launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    fun setNotificationsAllowed(pkg: String, allowed: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        return dpm.setPermissionGrantState(
            admin, pkg, Manifest.permission.POST_NOTIFICATIONS,
            if (allowed) DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT
            else DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED
        )
    }

    fun notificationState(pkg: String): Int {
        if (Build.VERSION.SDK_INT < 33) return Notif.UNSUPPORTED
        val state = dpm.getPermissionGrantState(admin, pkg, Manifest.permission.POST_NOTIFICATIONS)
        return if (state == DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED) Notif.BLOCKED else Notif.ALLOWED
    }

    fun forget(pkg: String) {
        managed = managed - pkg
    }

    /**
     * Apps that belong to the space: the ones we added, plus anything the user
     * installed directly inside it (e.g. from the Play Store of the space).
     * Hidden apps only show up with MATCH_UNINSTALLED_PACKAGES.
     */
    fun privateApps(): List<ApplicationInfo> {
        val mine = managed
        return pm.getInstalledApplications(PackageManager.MATCH_UNINSTALLED_PACKAGES).filter { ai ->
            val installedHere = ai.flags and ApplicationInfo.FLAG_INSTALLED != 0
            val userApp = ai.flags and ApplicationInfo.FLAG_SYSTEM == 0
            installedHere && ai.packageName != context.packageName && (userApp || ai.packageName in mine)
        }.sortedBy { pm.getApplicationLabel(it).toString().lowercase() }
    }

    fun describe(result: Bundle) {
        val apps = privateApps()
        result.putStringArrayList(Protocol.RESULT_PACKAGES, ArrayList(apps.map { it.packageName }))
        result.putStringArrayList(Protocol.RESULT_LABELS, ArrayList(apps.map { pm.getApplicationLabel(it).toString() }))
        result.putBooleanArray(Protocol.RESULT_HIDDEN, apps.map { isHidden(it.packageName) }.toBooleanArray())
        result.putIntArray(Protocol.RESULT_NOTIFS, apps.map { notificationState(it.packageName) }.toIntArray())
        result.putBundle(Protocol.RESULT_ICONS, Bundle().apply {
            apps.forEach { ai -> runCatching { putByteArray(ai.packageName, iconPng(ai)) } }
        })
        result.putBundle(Protocol.RESULT_POLICIES, Bundle().apply {
            Policy.entries.forEach { putBoolean(it.name, policy(it)) }
        })
        result.putBoolean(Protocol.RESULT_PROFILE_LOCKED_SEPARATELY, hasSeparateLock())
    }

    private fun iconPng(ai: ApplicationInfo): ByteArray {
        val size = 96 // small on purpose: the whole list travels in one Binder transaction
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        pm.getApplicationIcon(ai).apply { setBounds(0, 0, size, size); draw(Canvas(bmp)) }
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    // ---- space-wide policies ---------------------------------------------

    fun policy(p: Policy): Boolean = when (p) {
        Policy.SCREEN_CAPTURE_BLOCKED -> dpm.getScreenCaptureDisabled(admin)
        Policy.REDACT_LOCKSCREEN_NOTIFICATIONS ->
            dpm.getKeyguardDisabledFeatures(admin) and DevicePolicyManager.KEYGUARD_DISABLE_UNREDACTED_NOTIFICATIONS != 0
        Policy.CALLER_ID_HIDDEN -> dpm.getCrossProfileCallerIdDisabled(admin)
    }

    fun setPolicy(p: Policy, on: Boolean) {
        when (p) {
            Policy.SCREEN_CAPTURE_BLOCKED -> dpm.setScreenCaptureDisabled(admin, on)
            Policy.REDACT_LOCKSCREEN_NOTIFICATIONS -> {
                val flag = DevicePolicyManager.KEYGUARD_DISABLE_UNREDACTED_NOTIFICATIONS
                val cur = dpm.getKeyguardDisabledFeatures(admin)
                dpm.setKeyguardDisabledFeatures(admin, if (on) cur or flag else cur and flag.inv())
            }
            Policy.CALLER_ID_HIDDEN -> dpm.setCrossProfileCallerIdDisabled(admin, on)
        }
    }

    /** True when the space has its own lock (the "work challenge"), separate from the phone's. */
    fun hasSeparateLock(): Boolean = runCatching { !dpm.isUsingUnifiedPassword(admin) }.getOrDefault(false)

    /** Makes sure the Play Store is usable inside the space, so new apps can be installed there directly. */
    fun enableStore(): Boolean = runCatching {
        if (pm.getLaunchIntentForPackage(STORE) == null) dpm.enableSystemApp(admin, STORE)
        pm.getLaunchIntentForPackage(STORE) != null
    }.getOrDefault(false)

    /** Removes the managed profile entirely, with every app and file inside it. */
    fun deleteSpace() {
        @Suppress("DEPRECATION")
        dpm.wipeData(0)
    }

    private fun setComponent(className: String, enabled: Boolean) = runCatching {
        pm.setComponentEnabledSetting(
            ComponentName(context.packageName, className),
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }.onFailure { Log.w(TAG, "component $className", it) }

    private var managed: Set<String>
        get() = prefs.getStringSet(KEY_MANAGED, emptySet())!!.toSet()
        set(value) = prefs.edit().putStringSet(KEY_MANAGED, value).apply()

    companion object {
        private const val TAG = "ProfileAdmin"
        private const val KEY_TOKEN = "token"
        private const val KEY_SET_UP = "setUp"
        private const val KEY_MANAGED = "managed"
        const val STORE = "com.android.vending"
    }
}
