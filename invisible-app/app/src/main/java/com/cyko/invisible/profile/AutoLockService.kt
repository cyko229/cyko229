package com.cyko.invisible.profile

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Runs inside the private space while at least one private app is unlocked.
 * When the screen turns off (or the user taps "Reverrouiller"), every app opened
 * in this session is hidden again. The notification is discreet on purpose and
 * carries the profile badge, so it says "Invisible" and never the app's name.
 */
class AutoLockService : Service() {
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = relockAndStop()
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenOff, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(screenOff, filter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RELOCK) {
            relockAndStop(); return START_NOT_STICKY
        }
        val n = notification(session(this).size)
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIF_ID, n)
        return START_NOT_STICKY
    }

    private fun relockAndStop() {
        val admin = ProfileAdmin(this)
        session(this).forEach { runCatching { admin.setHidden(it, true) } }
        clear(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        unregisterReceiver(screenOff)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(count: Int): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Session déverrouillée", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
        )
        val relock = PendingIntent.getService(
            this, 0, Intent(this, AutoLockService::class.java).setAction(ACTION_RELOCK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("Invisible")
            .setContentText(if (count <= 1) "1 app déverrouillée · verrouillage à l'extinction de l'écran"
                            else "$count apps déverrouillées · verrouillage à l'extinction de l'écran")
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Reverrouiller", relock).build())
            .setContentIntent(relock)
            .build()
    }

    companion object {
        private const val CHANNEL = "session"
        private const val NOTIF_ID = 1
        private const val ACTION_RELOCK = "com.cyko.invisible.RELOCK"
        private const val PREFS = "session"
        private const val KEY = "unlocked"

        private fun session(c: Context): Set<String> =
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet())!!.toSet()

        /** Remember [pkg] as opened in this session and make sure the service is running. */
        fun track(c: Context, pkg: String) {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, session(c) + pkg).apply()
            c.startForegroundService(Intent(c, AutoLockService::class.java))
        }

        fun clear(c: Context) {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
            c.stopService(Intent(c, AutoLockService::class.java))
        }
    }
}
