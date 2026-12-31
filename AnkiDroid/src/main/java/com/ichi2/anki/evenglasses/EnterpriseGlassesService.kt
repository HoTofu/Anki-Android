// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.PendingIntentCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.evenrealities.devices.EnterpriseLicenseBundle
import com.evenrealities.devices.EvenDevicesAndroidBle
import com.evenrealities.devices.G2Endpoint
import com.evenrealities.devices.G2EvenHubEvent
import com.ichi2.anki.NotificationChannel
import com.ichi2.anki.R
import org.json.JSONException
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Reviews on G2 glasses over Bluetooth with Even's Enterprise SDK: no plugin or Even app.
 *
 * SDK calls and callbacks are handled on the main thread. The review flow runs on [worker], as
 * [CollectionGlassesBackend] blocks and needs the main thread to notify open screens.
 */
@SuppressLint("MissingPermission") // checked by missingPermissions before the service starts
class EnterpriseGlassesService : Service() {
    private val sdk = EvenDevicesAndroidBle.instance
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val controller = GlassesReviewController(CollectionGlassesBackend()) { view -> main.post { display(view) } }

    /** Gestures made while one is being processed are dropped, so a double tap can't answer twice */
    private val busy = AtomicBoolean(false)

    private var licenses: EnterpriseLicenseBundle? = null

    /** left and right temples seen while scanning, by serial number */
    private val discovered = mutableMapOf<String, MutableMap<String, G2Endpoint>>()
    private var pair: Pair<G2Endpoint, G2Endpoint>? = null
    private var pageOpen = false
    private var lastSwipe = 0L

    /** What should be on screen, and what has been confirmed to be there */
    private var wanted: GlassesView? = null
    private var shown: GlassesView? = null
    private var sending = false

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
        showStatus(R.string.even_glasses_searching)
        if (licenses != null) return START_NOT_STICKY
        val bundle = EnterpriseLicenseStore.load(this)
        if (bundle == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            sdk.initialize(
                context = applicationContext,
                licenses = bundle,
                onEvent = { event -> main.post { onScanEvent(event.type.name, event.value) } },
                onG2AuthEvent = { event -> main.post { onReady(event.ready) } },
                onEvenHubEvent = { event -> main.post { onPageEvent(event) } },
            )
            licenses = bundle
            isRunning = true
            sdk.scan()
        } catch (e: Exception) {
            Timber.w(e, "Could not start the glasses connection")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if (licenses != null) {
            try {
                sdk.reset()
            } catch (e: Exception) {
                Timber.w(e, "Could not release the glasses")
            }
        }
        worker.shutdown()
        isRunning = false
        super.onDestroy()
    }

    /** `SCAN_RESULT` events carry JSON text describing one temple or both */
    private fun onScanEvent(
        type: String,
        value: Any?,
    ) {
        if (type != "SCAN_RESULT" || pair != null) return
        val result =
            try {
                JSONObject(value as? String ?: return)
            } catch (_: JSONException) {
                return
            }
        val sn = result.optString("sn")
        // only glasses in the license file can be connected
        if (licenses?.findProof(sn) == null) return
        val devices = result.optJSONArray("devices") ?: return
        val temples = discovered.getOrPut(sn) { mutableMapOf() }
        for (i in 0 until devices.length()) {
            val device = devices.optJSONObject(i) ?: continue
            if (device.optString("belongConfig") != EvenDevicesAndroidBle.G2_CONFIG || device.optString("sn") != sn) continue
            val address = device.optString("uuid").ifEmpty { continue }
            val name = device.optString("name")
            val side =
                when {
                    name.contains("_L_", ignoreCase = true) -> "left"
                    name.contains("_R_", ignoreCase = true) -> "right"
                    else -> continue
                }
            temples[side] = G2Endpoint(address, name)
        }
        val left = temples["left"] ?: return
        val right = temples["right"] ?: return
        try {
            sdk.stopScan()
            sdk.connectG2(sn, left, right)
            pair = left to right
            showStatus(R.string.even_glasses_connecting)
        } catch (e: Exception) {
            Timber.w(e, "Could not connect")
            stopSelf()
        }
    }

    private fun onReady(ready: Boolean) {
        if (!ready) {
            // start over: the SDK does not reconnect by itself
            pageOpen = false
            sending = false
            shown = null
            pair = null
            discovered.clear()
            showStatus(R.string.even_glasses_searching)
            main.postDelayed({ runCatching { sdk.scan() }.onFailure { Timber.w(it) } }, RECONNECT_DELAY_MS)
            return
        }
        if (pageOpen) return
        showStatus(R.string.even_glasses_connected)
        command("createPage", mapOf("textObjects" to listOf(BODY, FOOTER))) {
            pageOpen = true
            worker.execute { controller.start() }
        }
    }

    private fun onPageEvent(event: G2EvenHubEvent) {
        if (event.phase == "closed" || event.phase == "failed") {
            // the wearer confirmed the exit prompt; a lost connection is reported as "failed"
            if (event.phase == "closed") stopSelf()
            return
        }
        if (event.phase != "input") return
        when (event.event) {
            "click" -> onGesture(GlassesInput.TAP)
            "scrollUp" -> onSwipe(GlassesInput.UP)
            "scrollDown" -> onSwipe(GlassesInput.DOWN)
            // asks the wearer to confirm, as Even requires for leaving an app
            "doubleClick" -> command("shutdownPage", mapOf("exitMode" to 1)) {}
        }
    }

    /** One physical swipe can be reported more than once */
    private fun onSwipe(input: GlassesInput) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastSwipe < SWIPE_DEBOUNCE_MS) return
        lastSwipe = now
        onGesture(input)
    }

    private fun onGesture(input: GlassesInput) {
        if (!busy.compareAndSet(false, true)) return
        worker.execute {
            try {
                controller.input(input)
            } finally {
                busy.set(false)
            }
        }
    }

    private fun display(view: GlassesView) {
        wanted = view
        sendNext()
    }

    /** The SDK takes one command at a time: update whichever part of the screen is out of date. */
    private fun sendNext() {
        val view = wanted ?: return
        if (!pageOpen || sending || view == shown) return
        val bodyIsStale = shown?.body != view.body
        val content = (if (bodyIsStale) view.body else view.footer).ifEmpty { " " }
        val container = if (bodyIsStale) BODY else FOOTER
        sending = true
        val parameters =
            mapOf(
                "containerId" to container.getValue("containerId"),
                "containerName" to container.getValue("containerName"),
                "content" to content,
            )
        command("updateText", parameters) {
            sending = false
            val previous = shown
            shown =
                if (bodyIsStale) {
                    GlassesView(view.body, previous?.footer ?: "\u0000")
                } else {
                    view.copy(body = previous?.body ?: view.body)
                }
            sendNext()
        }
    }

    /** Runs a page command, retrying while the SDK is busy, for instance with its own heartbeat. */
    private fun command(
        name: String,
        parameters: Map<String, Any>,
        attempt: Int = 0,
        onSuccess: () -> Unit,
    ) {
        val retry = { error: Throwable ->
            if (attempt < MAX_ATTEMPTS) {
                main.postDelayed({ command(name, parameters, attempt + 1, onSuccess) }, RETRY_DELAY_MS)
            } else {
                Timber.w(error, "%s failed", name)
                sending = false
            }
        }
        try {
            sdk.executeEvenHubCommand(name, parameters) { result ->
                result.onSuccess { onSuccess() }.onFailure { retry(it) }
            }
        } catch (e: Exception) {
            retry(e)
        }
    }

    private fun showStatus(message: Int) {
        val stop = Intent(this, EnterpriseGlassesService::class.java).setAction(ACTION_STOP)
        val notification =
            NotificationCompat
                .Builder(this, NotificationChannel.EVEN_GLASSES.id)
                .setSmallIcon(R.drawable.ic_star_notify)
                .setContentTitle(getString(R.string.even_glasses_title))
                .setContentText(getString(message))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(0, getString(R.string.even_glasses_stop), PendingIntentCompat.getService(this, 1, stop, 0, false))
                .build()
        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    companion object {
        private const val NOTIFICATION_ID = 47824
        private const val ACTION_STOP = "com.ichi2.anki.evenglasses.STOP_BLUETOOTH"
        private const val RECONNECT_DELAY_MS = 3_000L
        private const val RETRY_DELAY_MS = 250L
        private const val MAX_ATTEMPTS = 12
        private const val SWIPE_DEBOUNCE_MS = 250L

        private val BODY: Map<String, Any> =
            mapOf(
                "containerId" to 1,
                "containerName" to "body",
                "width" to 576,
                "height" to 220,
                "paddingLength" to 4,
                "content" to "Loading…",
            )

        /** Captures input: its text never overflows, so every swipe is reported */
        private val FOOTER: Map<String, Any> =
            mapOf(
                "containerId" to 2,
                "containerName" to "footer",
                "yPosition" to 222,
                "width" to 576,
                "height" to 66,
                "paddingLength" to 4,
                "isEventCapture" to true,
                "content" to " ",
            )

        @Volatile
        var isRunning = false
            private set

        /** The runtime permissions still needed to scan for and connect to the glasses */
        fun missingPermissions(context: Context): List<String> {
            val needed =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
                } else {
                    listOf(Manifest.permission.ACCESS_FINE_LOCATION)
                }
            return needed.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        }

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, EnterpriseGlassesService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, EnterpriseGlassesService::class.java))
        }
    }
}
