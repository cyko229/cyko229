package com.cyko.invisible.profile

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import com.cyko.invisible.core.Protocol
import com.cyko.invisible.core.Protocol.Command

/**
 * Entry point of the private space. Invisible in the main profile starts this
 * activity for result; Android forwards the intent across the profile boundary
 * and the result back. It has no UI and finishes at once.
 */
class ProfileCommandActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val admin = ProfileAdmin(this)
        val out = Bundle()
        val ok = try {
            when {
                !admin.isProfileOwner -> fail(out, "Cette copie d'Invisible ne gère pas l'espace privé.")
                !admin.tokenMatches(intent.getStringExtra(Protocol.EXTRA_TOKEN)) -> fail(out, "Commande refusée : jeton invalide.")
                else -> run(admin, out)
            }
        } catch (t: Throwable) {
            Log.w("ProfileCommand", "command failed", t)
            fail(out, t.message ?: t.javaClass.simpleName)
        }
        out.putBoolean(Protocol.RESULT_OK, ok)
        setResult(RESULT_OK, Intent().putExtras(out))
        finish()
    }

    private fun run(admin: ProfileAdmin, out: Bundle): Boolean {
        val cmd = runCatching { Command.valueOf(intent.getStringExtra(Protocol.EXTRA_COMMAND) ?: "") }.getOrNull()
            ?: return fail(out, "Commande inconnue.")
        val pkg = intent.getStringExtra(Protocol.EXTRA_PACKAGE)
        val flag = intent.getBooleanExtra(Protocol.EXTRA_FLAG, false)
        fun needPkg() = pkg ?: error("Paquet manquant.")

        val ok = when (cmd) {
            Command.PING -> true
            Command.LIST -> true
            Command.ADD -> admin.add(needPkg(), lockNow = flag)
                .also { if (!it) out.putString(Protocol.RESULT_ERROR, "Android a refusé de copier cette application dans l'espace privé.") }
            Command.LOCK -> admin.setHidden(needPkg(), true)
            Command.UNLOCK -> admin.setHidden(needPkg(), false)
            Command.LOCK_ALL -> { admin.lockAll(); AutoLockService.clear(this); true }
            Command.LAUNCH -> admin.launch(needPkg())
                .also { if (!it) out.putString(Protocol.RESULT_ERROR, "Cette application n'a pas d'écran de lancement.") }
            Command.SET_NOTIFICATIONS -> admin.setNotificationsAllowed(needPkg(), flag)
                .also { if (!it) out.putString(Protocol.RESULT_ERROR, "Réglage des notifications indisponible (Android 13 requis).") }
            Command.REMOVE -> {
                val p = needPkg()
                admin.setHidden(p, false)
                admin.forget(p)
                // A non-affiliated profile owner cannot uninstall silently: Android asks the user.
                startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$p")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }
            Command.SET_POLICY -> {
                val policy = Protocol.Policy.valueOf(intent.getStringExtra(Protocol.EXTRA_POLICY) ?: error("Réglage manquant."))
                admin.setPolicy(policy, flag); true
            }
            Command.OPEN_PROFILE_LOCK -> {
                // Started from inside the profile, this sets the space's own lock.
                startActivity(Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
            }
            Command.OPEN_STORE -> {
                if (admin.enableStore()) {
                    startActivity(packageManager.getLaunchIntentForPackage(ProfileAdmin.STORE)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
                } else fail(out, "Le Play Store n'est pas disponible dans l'espace privé sur cet appareil.")
            }
            Command.DELETE_SPACE -> { admin.deleteSpace(); true }
        }
        if (cmd != Command.DELETE_SPACE) admin.describe(out)
        return ok
    }

    private fun fail(out: Bundle, message: String): Boolean {
        out.putString(Protocol.RESULT_ERROR, message)
        return false
    }
}
