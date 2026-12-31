// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.PendingIntentCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.ichi2.anki.NotificationChannel
import com.ichi2.anki.R
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.common.utils.android.showThemedToast
import timber.log.Timber
import java.io.IOException
import java.security.SecureRandom

/**
 * Keeps the API used by the Even G2 plugin available while AnkiDroid is in the background.
 * Runs only after the user starts it.
 */
class GlassesReviewService : Service() {
    private var server: LoopbackHttpServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        // must be called promptly after startForegroundService
        showNotification()
        if (server == null) {
            try {
                val api = GlassesApi(CollectionGlassesBackend(), pairingCode(this))
                server = LoopbackHttpServer(PORT, api::handle)
                isRunning = true
            } catch (e: IOException) {
                Timber.w(e, "Could not listen on port %d", PORT)
                showThemedToast(this, getString(R.string.even_glasses_start_failed), false)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        server?.close()
        server = null
        isRunning = false
        super.onDestroy()
    }

    private fun showNotification() {
        val stop = Intent(this, GlassesReviewService::class.java).setAction(ACTION_STOP)
        val notification =
            NotificationCompat
                .Builder(this, NotificationChannel.EVEN_GLASSES.id)
                .setSmallIcon(R.drawable.ic_star_notify)
                .setContentTitle(getString(R.string.even_glasses_title))
                .setContentText(getString(R.string.even_glasses_notification))
                .setOngoing(true)
                .addAction(0, getString(R.string.even_glasses_stop), PendingIntentCompat.getService(this, 0, stop, 0, false))
                .build()
        // 'dataSync' is limited to a few hours a day from Android 15, so use 'specialUse'
        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    companion object {
        /** Also listed in `even-g2/app.json` and `even-g2/src/api.ts` */
        const val PORT = 47823

        private const val NOTIFICATION_ID = 47823
        private const val ACTION_STOP = "com.ichi2.anki.evenglasses.STOP"
        private const val PREF_PAIRING_CODE_KEY = "evenGlassesPairingCode"

        /** No 0/O or 1/I/L, as the code is typed by hand */
        private const val CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

        @Volatile
        var isRunning = false
            private set

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, GlassesReviewService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, GlassesReviewService::class.java))
        }

        fun pairingCode(context: Context): String {
            context.sharedPrefs().getString(PREF_PAIRING_CODE_KEY, null)?.let { return it }
            val random = SecureRandom()
            val code = String(CharArray(8) { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] })
            context.sharedPrefs().edit { putString(PREF_PAIRING_CODE_KEY, code) }
            return code
        }
    }
}
