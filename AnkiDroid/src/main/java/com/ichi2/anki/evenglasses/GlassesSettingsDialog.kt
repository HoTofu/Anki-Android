// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import android.content.Context
import androidx.appcompat.app.AlertDialog
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.utils.show

/** Shows the pairing code and starts or stops [GlassesReviewService]. */
fun showGlassesSettingsDialog(context: Context) {
    val running = GlassesReviewService.isRunning
    val status = if (running) R.string.even_glasses_running else R.string.even_glasses_stopped
    AlertDialog.Builder(context).show {
        setTitle(R.string.even_glasses_title)
        setMessage(
            context.getString(status) + "\n\n" +
                context.getString(R.string.even_glasses_pairing_code, GlassesReviewService.pairingCode(context)),
        )
        setPositiveButton(if (running) R.string.even_glasses_stop else R.string.even_glasses_start) { _, _ ->
            if (running) GlassesReviewService.stop(context) else GlassesReviewService.start(context)
        }
        setNegativeButton(CommonString.dialog_cancel, null)
    }
}
