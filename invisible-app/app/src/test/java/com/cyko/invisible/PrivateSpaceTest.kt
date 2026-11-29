package com.cyko.invisible

import android.app.Activity
import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.PersistableBundle
import androidx.test.core.app.ApplicationProvider
import com.cyko.invisible.core.CommandResult
import com.cyko.invisible.core.Protocol
import com.cyko.invisible.core.Protocol.Command
import com.cyko.invisible.core.Protocol.Policy
import com.cyko.invisible.core.SpaceClient
import com.cyko.invisible.core.Vault
import com.cyko.invisible.profile.AdminReceiver
import com.cyko.invisible.profile.ProfileAdmin
import com.cyko.invisible.profile.ProfileCommandActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * Drives the private-space back-end through the real Android framework classes
 * (Robolectric), the same way the main-profile vault does on a device.
 */
@RunWith(RobolectricTestRunner::class)
class PrivateSpaceTest {
    private val ctx: Application = ApplicationProvider.getApplicationContext()
    private val dpm get() = ctx.getSystemService(DevicePolicyManager::class.java)
    private val token = "secret-pairing-token"
    private val victim = "com.example.chat"

    @Before fun becomeProfileOwner() {
        shadowOf(dpm).setProfileOwner(AdminReceiver.component(ctx))
        // An app the user wants to hide, installed for this (profile) user.
        val ai = ApplicationInfo().apply {
            packageName = victim; name = "Chat"; flags = ApplicationInfo.FLAG_INSTALLED
            nonLocalizedLabel = "Chat"
        }
        shadowOf(ctx.packageManager).installPackage(PackageInfo().apply { packageName = victim; applicationInfo = ai })
        ProfileAdmin(ctx).setUp(PersistableBundle().apply { putString(Protocol.PROVISIONING_TOKEN, token) })
    }

    private fun send(cmd: Command, pkg: String? = null, flag: Boolean = false, policy: Policy? = null, tok: String = token): CommandResult {
        val intent = SpaceClient(ctx).command(tok, cmd, pkg, flag, policy).setClass(ctx, ProfileCommandActivity::class.java)
        val activity = Robolectric.buildActivity(ProfileCommandActivity::class.java, intent).create().get()
        val shadow = shadowOf(activity)
        assertEquals(Activity.RESULT_OK, shadow.resultCode)
        assertTrue(activity.isFinishing)
        return SpaceClient(ctx).parse(shadow.resultIntent)
    }

    @Test fun setUpOpensOnlyOurCommandChannelAndHidesOwnIcon() {
        val pm = ctx.packageManager
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            pm.getComponentEnabledSetting(ComponentName(ctx, ProfileCommandActivity::class.java)),
        )
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            pm.getComponentEnabledSetting(ComponentName(ctx.packageName, "com.cyko.invisible.LauncherAlias")),
        )
        // (Caller-ID / screen-capture policies are not simulated by Robolectric, so they are not asserted here.)
        assertTrue(ProfileAdmin(ctx).policy(Policy.REDACT_LOCKSCREEN_NOTIFICATIONS))
    }

    @Test fun commandWithWrongTokenIsRefusedAndChangesNothing() {
        val r = send(Command.LOCK, victim, tok = "forged")
        assertTrue(r is CommandResult.Failed)
        assertFalse(dpm.isApplicationHidden(AdminReceiver.component(ctx), victim))
    }

    @Test fun lockHidesAndUnlockRevealsTheApp() {
        val locked = send(Command.LOCK, victim)
        assertTrue(locked is CommandResult.Ok)
        assertTrue(dpm.isApplicationHidden(AdminReceiver.component(ctx), victim))
        val app = (locked as CommandResult.Ok).snapshot!!.apps.single { it.packageName == victim }
        assertTrue(app.locked)
        assertEquals("Chat", app.label)

        send(Command.UNLOCK, victim)
        assertFalse(dpm.isApplicationHidden(AdminReceiver.component(ctx), victim))
    }

    @Test fun lockAllHidesEveryPrivateApp() {
        send(Command.LOCK_ALL)
        assertTrue(dpm.isApplicationHidden(AdminReceiver.component(ctx), victim))
    }

    @Test fun policiesRoundTrip() {
        val flag = DevicePolicyManager.KEYGUARD_DISABLE_UNREDACTED_NOTIFICATIONS
        val off = send(Command.SET_POLICY, policy = Policy.REDACT_LOCKSCREEN_NOTIFICATIONS, flag = false) as CommandResult.Ok
        assertEquals(0, dpm.getKeyguardDisabledFeatures(AdminReceiver.component(ctx)) and flag)
        assertFalse(off.snapshot!!.policies[Policy.REDACT_LOCKSCREEN_NOTIFICATIONS]!!)
        val on = send(Command.SET_POLICY, policy = Policy.REDACT_LOCKSCREEN_NOTIFICATIONS, flag = true) as CommandResult.Ok
        assertEquals(flag, dpm.getKeyguardDisabledFeatures(AdminReceiver.component(ctx)) and flag)
        assertTrue(on.snapshot!!.policies[Policy.REDACT_LOCKSCREEN_NOTIFICATIONS]!!)
    }

    @Test fun notificationsCanBeBlockedPerApp() {
        val r = send(Command.SET_NOTIFICATIONS, victim, flag = false) as CommandResult.Ok
        assertEquals(Protocol.Notif.BLOCKED, r.snapshot!!.apps.single { it.packageName == victim }.notifications)
        val r2 = send(Command.SET_NOTIFICATIONS, victim, flag = true) as CommandResult.Ok
        assertEquals(Protocol.Notif.ALLOWED, r2.snapshot!!.apps.single { it.packageName == victim }.notifications)
    }

    @Test fun launchUnhidesStartsTheAppAndArmsAutoLock() {
        send(Command.LOCK, victim)
        shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(victim, "$victim.Main"))
        shadowOf(ctx.packageManager).addIntentFilterForActivity(
            ComponentName(victim, "$victim.Main"),
            android.content.IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
        val r = send(Command.LAUNCH, victim)
        assertTrue(r.toString(), r is CommandResult.Ok)
        assertFalse(dpm.isApplicationHidden(AdminReceiver.component(ctx), victim))
        val started = shadowOf(ctx).nextStartedService
        assertNotNull("auto-lock service should run while the app is unlocked", started)
    }

    @Test fun unknownCommandIsRejected() {
        val intent = Intent(Protocol.ACTION_COMMAND).setClass(ctx, ProfileCommandActivity::class.java)
            .putExtra(Protocol.EXTRA_TOKEN, token).putExtra(Protocol.EXTRA_COMMAND, "FORMAT_PHONE")
        val a = Robolectric.buildActivity(ProfileCommandActivity::class.java, intent).create().get()
        assertTrue(SpaceClient(ctx).parse(shadowOf(a).resultIntent) is CommandResult.Failed)
    }
}

@RunWith(RobolectricTestRunner::class)
class VaultTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Test fun codeChecksAndThrottles() {
        val v = Vault(ctx)
        assertFalse(v.hasPin)
        v.setPin("13579")
        assertTrue(v.hasPin)
        val t0 = 1_000_000L
        assertEquals(Vault.Check.Ok, v.check("13579", t0))
        repeat(4) { assertEquals(Vault.Check.Wrong(0), v.check("00000", t0)) }
        assertEquals(Vault.Check.Wrong(30_000), v.check("00000", t0))
        // Even the right code is refused during the lock-out…
        assertTrue(v.check("13579", t0 + 1_000) is Vault.Check.LockedOut)
        // …and accepted afterwards, which resets the counter.
        assertEquals(Vault.Check.Ok, v.check("13579", t0 + 31_000))
        assertEquals(Vault.Check.Wrong(0), v.check("00000", t0 + 32_000))
    }

    @Test fun mainProfileCopyDisablesTheCommandActivity() {
        // Not profile owner here: Application.onCreate must have switched it off,
        // so the command intent can only resolve to the cross-profile forwarder.
        assertEquals(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            ctx.packageManager.getComponentEnabledSetting(ComponentName(ctx, ProfileCommandActivity::class.java)),
        )
    }

    @Test fun provisioningIntentCarriesAdminAndToken() {
        val i = SpaceClient(ctx).provisioningIntent("tok")
        assertEquals(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE, i.action)
        @Suppress("DEPRECATION")
        val extras = i.getParcelableExtra<PersistableBundle>(DevicePolicyManager.EXTRA_PROVISIONING_ADMIN_EXTRAS_BUNDLE)
        assertEquals("tok", extras!!.getString(Protocol.PROVISIONING_TOKEN))
        assertEquals(AdminReceiver.component(ctx),
            i.getParcelableExtra(DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME, ComponentName::class.java))
    }
}
