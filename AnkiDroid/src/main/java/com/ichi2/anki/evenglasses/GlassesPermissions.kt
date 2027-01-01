// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** The runtime permissions used by glasses review */
@SuppressLint("InlinedApi") // only requested on versions which have them
object GlassesPermissions {
    /** Those still needed to scan for and connect to the glasses */
    fun missingForBluetooth(
        sdk: Int,
        isGranted: (String) -> Boolean,
    ): List<String> {
        val needed =
            if (sdk >= Build.VERSION_CODES.S) {
                listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                listOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        return needed.filterNot(isGranted)
    }

    /** Without it, the status and Stop button of a running mode are hidden. Optional. */
    fun missingForNotification(
        sdk: Int,
        isGranted: (String) -> Boolean,
    ): List<String> =
        if (sdk >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.POST_NOTIFICATIONS).filterNot(isGranted)
        } else {
            emptyList()
        }

    /** Everything to ask for before connecting over Bluetooth */
    fun toRequest(
        sdk: Int = Build.VERSION.SDK_INT,
        isGranted: (String) -> Boolean,
    ): List<String> = missingForBluetooth(sdk, isGranted) + missingForNotification(sdk, isGranted)

    fun isGranted(context: Context): (String) -> Boolean =
        { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
}
