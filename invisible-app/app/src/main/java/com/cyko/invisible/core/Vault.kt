package com.cyko.invisible.core

import android.content.Context
import android.util.Base64
import java.security.SecureRandom

/** Main-profile storage: the hashed vault code, the brute-force counter and the pairing token. */
class Vault(context: Context) {
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)

    val hasPin: Boolean get() = prefs.contains(KEY_HASH)

    fun setPin(pin: String) {
        require(PinHasher.isValidPin(pin))
        val salt = PinHasher.newSalt()
        prefs.edit()
            .putString(KEY_SALT, salt.b64())
            .putString(KEY_HASH, PinHasher.hash(pin, salt).b64())
            .putInt(KEY_FAILURES, 0)
            .putLong(KEY_LOCK_UNTIL, 0)
            .apply()
    }

    /** Milliseconds the user still has to wait before another attempt (0 = may try now). */
    fun remainingLockout(now: Long = System.currentTimeMillis()): Long =
        (prefs.getLong(KEY_LOCK_UNTIL, 0) - now).coerceAtLeast(0)

    sealed interface Check {
        data object Ok : Check
        data class Wrong(val lockoutMillis: Long) : Check
        data class LockedOut(val remainingMillis: Long) : Check
    }

    fun check(pin: String, now: Long = System.currentTimeMillis()): Check {
        val wait = remainingLockout(now)
        if (wait > 0) return Check.LockedOut(wait)
        val salt = prefs.getString(KEY_SALT, null)?.unb64() ?: return Check.Wrong(0)
        val hash = prefs.getString(KEY_HASH, null)?.unb64() ?: return Check.Wrong(0)
        if (PinHasher.verify(pin, salt, hash)) {
            prefs.edit().putInt(KEY_FAILURES, 0).putLong(KEY_LOCK_UNTIL, 0).apply()
            return Check.Ok
        }
        val failures = prefs.getInt(KEY_FAILURES, 0) + 1
        val lockout = PinHasher.lockoutMillis(failures)
        prefs.edit().putInt(KEY_FAILURES, failures).putLong(KEY_LOCK_UNTIL, now + lockout).apply()
        return Check.Wrong(lockout)
    }

    /** Secret shared with the private space at creation; every command must carry it. */
    var token: String?
        get() = prefs.getString(KEY_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_TOKEN, value).apply()

    fun newToken(): String = ByteArray(32).also { SecureRandom().nextBytes(it) }.b64()

    private fun ByteArray.b64() = Base64.encodeToString(this, Base64.NO_WRAP)
    private fun String.unb64() = Base64.decode(this, Base64.NO_WRAP)

    private companion object {
        const val KEY_SALT = "salt"
        const val KEY_HASH = "hash"
        const val KEY_FAILURES = "failures"
        const val KEY_LOCK_UNTIL = "lockUntil"
        const val KEY_TOKEN = "token"
    }
}
