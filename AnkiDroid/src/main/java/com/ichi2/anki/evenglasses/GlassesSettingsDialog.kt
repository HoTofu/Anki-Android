// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import android.content.Context
import androidx.appcompat.app.AlertDialog
import com.ichi2.anki.R
import com.ichi2.utils.show

/**
 * Starts or stops glasses review, either directly over Bluetooth or through the Even Hub plugin.
 *
 * @param startBluetooth requests permissions, then starts [EnterpriseGlassesService]
 * @param startPlugin asks to show notifications, then starts [GlassesReviewService]
 * @param importLicense asks for the license file
 */
fun showGlassesSettingsDialog(
    context: Context,
    startBluetooth: () -> Unit,
    importLicense: () -> Unit,
    startPlugin: () -> Unit,
) {
    val licensed = EnterpriseLicenseStore.load(context) != null
    val bluetooth = EnterpriseGlassesService.isRunning
    val plugin = GlassesReviewService.isRunning
    val actions = mutableListOf<Pair<String, () -> Unit>>()

    fun add(
        label: Int,
        action: () -> Unit,
    ) = actions.add(context.getString(label) to action)

    if (bluetooth) {
        add(R.string.even_glasses_bluetooth_stop) { EnterpriseGlassesService.stop(context) }
    } else {
        if (licensed) add(R.string.even_glasses_bluetooth_start, startBluetooth)
        add(R.string.even_glasses_import_license, importLicense)
    }
    if (plugin) {
        add(R.string.even_glasses_plugin_stop) { GlassesReviewService.stop(context) }
    } else {
        add(R.string.even_glasses_plugin_start, startPlugin)
    }
    if (plugin) add(R.string.even_glasses_show_code) { showPairingCode(context) }

    AlertDialog.Builder(context).show {
        setTitle(R.string.even_glasses_title)
        setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
    }
}

fun showPairingCode(context: Context) {
    AlertDialog.Builder(context).show {
        setTitle(R.string.even_glasses_title)
        setMessage(context.getString(R.string.even_glasses_pairing_code, GlassesReviewService.pairingCode(context)))
        setPositiveButton(android.R.string.ok, null)
    }
}
