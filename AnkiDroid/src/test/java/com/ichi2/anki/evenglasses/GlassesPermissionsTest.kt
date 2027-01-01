// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import android.Manifest
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.junit.Test

class GlassesPermissionsTest {
    @Test
    fun `notifications are asked for on Android 13`() {
        assertThat(
            GlassesPermissions.toRequest(sdk = 33) { false },
            contains(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS),
        )
    }

    @Test
    fun `notifications are not required to connect`() {
        val granted = { permission: String -> permission != Manifest.permission.POST_NOTIFICATIONS }
        assertThat(GlassesPermissions.missingForBluetooth(sdk = 33, granted), empty())
    }

    @Test
    fun `older versions scan with the location permission`() {
        assertThat(GlassesPermissions.toRequest(sdk = 30) { false }, contains(Manifest.permission.ACCESS_FINE_LOCATION))
    }
}
