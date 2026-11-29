package com.cyko.invisible.core

/**
 * The wire format between the two copies of Invisible: the vault in the main
 * profile and the profile owner running inside the private space.
 *
 * Android only lets intents cross the profile boundary through filters that
 * the profile owner registers, and only for activities. So each command is one
 * startActivityForResult() on [ACTION_COMMAND]; the system's forwarder hands
 * it to ProfileCommandActivity in the private space and passes its result back.
 */
object Protocol {
    const val ACTION_COMMAND = "com.cyko.invisible.action.COMMAND"

    const val EXTRA_TOKEN = "token"
    const val EXTRA_COMMAND = "cmd"
    const val EXTRA_PACKAGE = "pkg"
    const val EXTRA_FLAG = "flag"
    const val EXTRA_POLICY = "policy"

    // Result extras
    const val RESULT_OK = "ok"
    const val RESULT_ERROR = "error"
    const val RESULT_PACKAGES = "packages"
    const val RESULT_LABELS = "labels"
    const val RESULT_HIDDEN = "hidden"
    const val RESULT_NOTIFS = "notifs"
    const val RESULT_ICONS = "icons"
    const val RESULT_POLICIES = "policies"
    const val RESULT_PROFILE_LOCKED_SEPARATELY = "separateLock"

    /** Admin-extras key carrying the pairing token into the new profile. */
    const val PROVISIONING_TOKEN = "invisible_token"

    enum class Command {
        PING, LIST, ADD, LOCK, UNLOCK, LOCK_ALL, LAUNCH, SET_NOTIFICATIONS,
        REMOVE, SET_POLICY, OPEN_PROFILE_LOCK, OPEN_STORE, DELETE_SPACE
    }

    /** Space-wide privacy switches the profile owner can enforce. */
    enum class Policy { SCREEN_CAPTURE_BLOCKED, REDACT_LOCKSCREEN_NOTIFICATIONS, CALLER_ID_HIDDEN }

    /** Notification state for one private app, as reported by the profile. */
    object Notif {
        const val ALLOWED = 1
        const val BLOCKED = 0
        const val UNSUPPORTED = -1 // POST_NOTIFICATIONS is a runtime permission only on Android 13+
    }
}
