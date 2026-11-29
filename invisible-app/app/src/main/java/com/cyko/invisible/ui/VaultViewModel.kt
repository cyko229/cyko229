package com.cyko.invisible.ui

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.result.ActivityResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cyko.invisible.core.CommandResult
import com.cyko.invisible.core.MainApp
import com.cyko.invisible.core.PrivateApp
import com.cyko.invisible.core.Protocol.Command
import com.cyko.invisible.core.Protocol.Policy
import com.cyko.invisible.core.SpaceClient
import com.cyko.invisible.core.SpaceSnapshot
import com.cyko.invisible.core.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Gate { SETUP, LOCKED, OPEN }
enum class Page { HOME, ADD, SETTINGS, LIMITS }

sealed interface SpaceState {
    data object Unknown : SpaceState
    data class Absent(val canCreate: Boolean) : SpaceState
    data class Ready(val snapshot: SpaceSnapshot) : SpaceState
    data class Unreachable(val reason: String) : SpaceState
}

class VaultViewModel(app: Application) : AndroidViewModel(app) {
    private val vault = Vault(app)
    private val client = SpaceClient(app)

    var gate by mutableStateOf(if (vault.hasPin) Gate.LOCKED else Gate.SETUP); private set
    var page by mutableStateOf(Page.HOME)
    var space by mutableStateOf<SpaceState>(SpaceState.Unknown); private set
    var mainApps by mutableStateOf<List<MainApp>>(emptyList()); private set
    var busy by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null)
    var pinError by mutableStateOf<String?>(null); private set
    /** After a successful copy: offer to remove the original from the main profile. */
    var offerMainUninstall by mutableStateOf<MainApp?>(null)

    /** Set by the activity: starts an intent for result and suspends until it returns. */
    var runner: (suspend (Intent) -> ActivityResult)? = null
    /** Set by the activity: plain startActivity (system dialogs). */
    var starter: ((Intent) -> Unit)? = null

    /** True while we are expecting to come back from an activity we started ourselves. */
    var expectingReturn = false; private set

    // ---- vault code ------------------------------------------------------

    fun createPin(pin: String, confirm: String) {
        pinError = when {
            !com.cyko.invisible.core.PinHasher.isValidPin(pin) -> "Le code doit comporter de 4 à 12 chiffres."
            pin != confirm -> "Les deux codes ne correspondent pas."
            else -> null
        }
        if (pinError != null) return
        viewModelScope.launch {
            busy = true
            withContext(Dispatchers.Default) { vault.setPin(pin) }
            busy = false
            open()
        }
    }

    fun unlock(pin: String) {
        viewModelScope.launch {
            busy = true
            val res = withContext(Dispatchers.Default) { vault.check(pin) }
            busy = false
            when (res) {
                Vault.Check.Ok -> { pinError = null; open() }
                is Vault.Check.Wrong -> pinError =
                    if (res.lockoutMillis > 0) "Code incorrect. Réessayez dans ${res.lockoutMillis / 1000} s."
                    else "Code incorrect."
                is Vault.Check.LockedOut -> pinError = "Trop d'essais. Réessayez dans ${res.remainingMillis / 1000} s."
            }
        }
    }

    fun changePin(old: String, new: String, confirm: String, done: () -> Unit) {
        viewModelScope.launch {
            busy = true
            val res = withContext(Dispatchers.Default) { vault.check(old) }
            busy = false
            pinError = when {
                res !is Vault.Check.Ok -> "Code actuel incorrect."
                !com.cyko.invisible.core.PinHasher.isValidPin(new) -> "Le nouveau code doit comporter de 4 à 12 chiffres."
                new != confirm -> "Les deux nouveaux codes ne correspondent pas."
                else -> null
            }
            if (pinError == null) {
                withContext(Dispatchers.Default) { vault.setPin(new) }
                message = "Code modifié."
                done()
            }
        }
    }

    fun clearPinError() { pinError = null }

    private fun open() {
        gate = Gate.OPEN
        page = Page.HOME
        refresh()
    }

    /** Called when the vault leaves the screen: everything is hidden behind the code again. */
    fun lockVault() {
        if (gate == Gate.OPEN) gate = Gate.LOCKED
        space = SpaceState.Unknown
        mainApps = emptyList()
        offerMainUninstall = null
        page = Page.HOME
    }

    /** Set when a system dialog (uninstall) may change the lists behind our back. */
    private var refreshOnResume = false

    fun onResumed() {
        expectingReturn = false
        if (refreshOnResume && gate == Gate.OPEN) {
            refreshOnResume = false
            refresh()
        }
    }

    // ---- private space ---------------------------------------------------

    fun refresh() {
        viewModelScope.launch {
            val user = client.spaceUser()
            val token = vault.token
            space = when {
                user == null -> SpaceState.Absent(client.canCreateSpace())
                token == null -> SpaceState.Unreachable(
                    "Un espace Invisible existe mais n'est plus appairé à cette installation " +
                        "(données de l'app effacées ?). Supprimez le profil depuis Paramètres → " +
                        "Comptes / Utilisateurs → Profil professionnel, puis recréez l'espace."
                )
                else -> when (val r = send(Command.LIST)) {
                    is CommandResult.Ok -> r.snapshot?.let { SpaceState.Ready(it) } ?: SpaceState.Unreachable("Réponse vide.")
                    is CommandResult.Failed -> SpaceState.Unreachable(r.message)
                }
            }
        }
    }

    fun createSpace() {
        val token = vault.newToken()
        vault.token = token
        viewModelScope.launch {
            val result = run(client.provisioningIntent(token)) ?: return@launch
            if (result.resultCode == android.app.Activity.RESULT_OK) {
                message = "Espace privé créé."
            } else {
                message = "Création de l'espace annulée ou refusée par l'appareil."
            }
            refresh()
        }
    }

    fun loadMainApps() {
        viewModelScope.launch {
            mainApps = withContext(Dispatchers.Default) { client.mainProfileApps() }
        }
    }

    fun add(app: MainApp, lockNow: Boolean) = act(Command.ADD, app.packageName, lockNow) {
        message = "${app.label} est maintenant dans l'espace privé."
        page = Page.HOME
        if (!app.system) offerMainUninstall = app
    }

    fun setLocked(app: PrivateApp, locked: Boolean) =
        act(if (locked) Command.LOCK else Command.UNLOCK, app.packageName) {
            message = if (locked) "${app.label} verrouillée." else "${app.label} visible dans l'espace privé."
        }

    fun lockAll() = act(Command.LOCK_ALL) { message = "Toutes les applications privées sont verrouillées." }

    fun setNotifications(app: PrivateApp, allowed: Boolean) =
        act(Command.SET_NOTIFICATIONS, app.packageName, allowed) {
            message = if (allowed) "Notifications de ${app.label} autorisées." else "Notifications de ${app.label} bloquées."
        }

    fun remove(app: PrivateApp) = act(Command.REMOVE, app.packageName) { refreshOnResume = true }

    fun setPolicy(policy: Policy, on: Boolean) = act(Command.SET_POLICY, policy = policy, flag = on) {}

    fun openSpaceLock() = act(Command.OPEN_PROFILE_LOCK) {}

    fun openStore() = act(Command.OPEN_STORE) {}

    fun deleteSpace() {
        viewModelScope.launch {
            send(Command.DELETE_SPACE)
            vault.token = null
            message = "Espace privé supprimé."
            refresh()
        }
    }

    /**
     * Opening a private app: the space unhides and starts it. The vault locks
     * itself right away, so coming back to Invisible asks for the code again.
     */
    fun launch(app: PrivateApp) {
        val token = vault.token ?: return
        val intent = client.command(token, Command.LAUNCH, app.packageName)
        try {
            starter?.invoke(intent)
            lockVault()
        } catch (_: ActivityNotFoundException) {
            message = UNREACHABLE
        }
    }

    fun uninstallFromMain(pkg: String) {
        offerMainUninstall = null
        expectingReturn = true
        refreshOnResume = true
        starter?.invoke(client.uninstallFromMainIntent(pkg))
    }

    fun stillInMain(pkg: String) = client.isInstalledHere(pkg)

    private fun act(
        cmd: Command, pkg: String? = null, flag: Boolean = false, policy: Policy? = null,
        onOk: () -> Unit,
    ) {
        viewModelScope.launch {
            when (val r = send(cmd, pkg, flag, policy)) {
                is CommandResult.Ok -> { r.snapshot?.let { space = SpaceState.Ready(it) }; onOk() }
                is CommandResult.Failed -> { r.snapshot?.let { space = SpaceState.Ready(it) }; message = r.message }
            }
        }
    }

    private suspend fun send(cmd: Command, pkg: String? = null, flag: Boolean = false, policy: Policy? = null): CommandResult {
        val token = vault.token ?: return CommandResult.Failed("Espace privé non appairé.")
        val result = run(client.command(token, cmd, pkg, flag, policy))
            ?: return CommandResult.Failed(UNREACHABLE)
        return client.parse(result.data)
    }

    private suspend fun run(intent: Intent): ActivityResult? {
        val r = runner ?: return null
        busy = true
        expectingReturn = true
        return try {
            r(intent)
        } catch (_: ActivityNotFoundException) {
            null
        } catch (_: SecurityException) {
            null
        } finally {
            busy = false
            expectingReturn = false
        }
    }

    private companion object {
        const val UNREACHABLE = "Espace privé inaccessible. S'il est en pause, réactivez-le puis réessayez."
    }
}
