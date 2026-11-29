package com.cyko.invisible.core

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.CrossProfileApps
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.net.Uri
import android.os.Bundle
import android.os.PersistableBundle
import android.os.Process
import android.os.UserHandle
import com.cyko.invisible.core.Protocol.Command
import com.cyko.invisible.core.Protocol.Policy
import com.cyko.invisible.profile.AdminReceiver

data class PrivateApp(
    val packageName: String,
    val label: String,
    val locked: Boolean,
    val notifications: Int,
    val icon: Bitmap?,
    /** Still installed in the main profile, i.e. still listed in its Settings > Apps. */
    val stillInMainProfile: Boolean,
)

data class MainApp(val packageName: String, val label: String, val icon: Bitmap?, val system: Boolean)

data class SpaceSnapshot(
    val apps: List<PrivateApp>,
    val policies: Map<Policy, Boolean>,
    val separateLock: Boolean,
)

sealed interface CommandResult {
    data class Ok(val snapshot: SpaceSnapshot?) : CommandResult
    data class Failed(val message: String, val snapshot: SpaceSnapshot? = null) : CommandResult
}

/** Main-profile view of the private space (managed profile owned by Invisible). */
class SpaceClient(private val context: Context) {
    private val dpm = context.getSystemService(DevicePolicyManager::class.java)
    private val pm = context.packageManager

    /** The profile that runs our own package, i.e. the space we created. */
    fun spaceUser(): UserHandle? =
        context.getSystemService(CrossProfileApps::class.java).targetUserProfiles.firstOrNull()

    fun canCreateSpace(): Boolean = dpm.isProvisioningAllowed(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE)

    fun provisioningIntent(token: String): Intent =
        Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE)
            .putExtra(DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME, AdminReceiver.component(context))
            .putExtra(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE,
                PersistableBundle().apply { putString(Protocol.PROVISIONING_TOKEN, token) })
            .putExtra(DevicePolicyManager.EXTRA_PROVISIONING_SKIP_EDUCATION_SCREENS, true)

    fun command(token: String, cmd: Command, pkg: String? = null, flag: Boolean = false, policy: Policy? = null): Intent =
        Intent(Protocol.ACTION_COMMAND)
            .addCategory(Intent.CATEGORY_DEFAULT)
            .putExtra(Protocol.EXTRA_TOKEN, token)
            .putExtra(Protocol.EXTRA_COMMAND, cmd.name)
            .putExtra(Protocol.EXTRA_FLAG, flag)
            .apply {
                pkg?.let { putExtra(Protocol.EXTRA_PACKAGE, it) }
                policy?.let { putExtra(Protocol.EXTRA_POLICY, it.name) }
            }

    fun parse(data: Intent?): CommandResult {
        val extras = data?.extras ?: return CommandResult.Failed("L'espace privé n'a pas répondu.")
        val snapshot = snapshot(extras)
        return if (extras.getBoolean(Protocol.RESULT_OK)) CommandResult.Ok(snapshot)
        else CommandResult.Failed(extras.getString(Protocol.RESULT_ERROR) ?: "Opération refusée par Android.", snapshot)
    }

    private fun snapshot(b: Bundle): SpaceSnapshot? {
        val pkgs = b.getStringArrayList(Protocol.RESULT_PACKAGES) ?: return null
        val labels = b.getStringArrayList(Protocol.RESULT_LABELS) ?: return null
        val hidden = b.getBooleanArray(Protocol.RESULT_HIDDEN) ?: return null
        val notifs = b.getIntArray(Protocol.RESULT_NOTIFS) ?: return null
        val icons = b.getBundle(Protocol.RESULT_ICONS) ?: Bundle()
        val policies = b.getBundle(Protocol.RESULT_POLICIES) ?: Bundle()
        return SpaceSnapshot(
            apps = pkgs.indices.map { i ->
                PrivateApp(
                    packageName = pkgs[i],
                    label = labels[i],
                    locked = hidden[i],
                    notifications = notifs[i],
                    icon = icons.getByteArray(pkgs[i])?.let { BitmapFactory.decodeByteArray(it, 0, it.size) },
                    stillInMainProfile = isInstalledHere(pkgs[i]),
                )
            },
            policies = Policy.entries.associateWith { policies.getBoolean(it.name) },
            separateLock = b.getBoolean(Protocol.RESULT_PROFILE_LOCKED_SEPARATELY),
        )
    }

    fun isInstalledHere(pkg: String): Boolean = try {
        pm.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_INSTALLED != 0
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** Apps with a launcher icon in the main profile, candidates for the space. */
    fun mainProfileApps(): List<MainApp> {
        val launcher = context.getSystemService(LauncherApps::class.java)
        return launcher.getActivityList(null, Process.myUserHandle())
            .distinctBy { it.componentName.packageName }
            .filter { it.componentName.packageName != context.packageName }
            .map { info ->
                MainApp(
                    packageName = info.componentName.packageName,
                    label = info.label.toString(),
                    icon = runCatching { info.getIcon(0).toBitmap(96) }.getOrNull(),
                    system = info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    /** System uninstall dialog, for the main-profile copy only (the space keeps its own). */
    fun uninstallFromMainIntent(pkg: String): Intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))

    private fun android.graphics.drawable.Drawable.toBitmap(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        setBounds(0, 0, size, size)
        draw(Canvas(bmp))
        return bmp
    }
}
