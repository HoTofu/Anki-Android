// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import android.content.Context
import android.net.Uri
import com.evenrealities.devices.EnterpriseLicenseBundle
import com.ichi2.utils.openInputStreamSafe
import java.io.File
import java.io.IOException

/**
 * Holds the license file exported from the Even developer portal. It is imported at runtime and
 * kept in private storage: signed licenses must not be committed or shipped in a public build.
 */
object EnterpriseLicenseStore {
    private const val FILE_NAME = "even_enterprise_license.json"
    private const val MAX_BYTES = 64 * 1024

    private fun file(context: Context) = File(context.filesDir, FILE_NAME)

    /** @return null if no usable license file has been imported */
    fun load(context: Context): EnterpriseLicenseBundle? =
        file(context).takeIf { it.exists() }?.let {
            try {
                EnterpriseLicenseBundle.fromJsonString(it.readText())
            } catch (_: IllegalArgumentException) {
                null
            }
        }

    /**
     * @throws IOException if the file can't be read
     * @throws IllegalArgumentException if it is not a license file
     */
    fun import(
        context: Context,
        uri: Uri,
    ) {
        val input = context.contentResolver.openInputStreamSafe(uri) ?: throw IOException("Could not open the file")
        val text =
            input.use { stream ->
                val buffer = CharArray(MAX_BYTES)
                val reader = stream.reader()
                var length = 0
                while (length < buffer.size) {
                    val count = reader.read(buffer, length, buffer.size - length)
                    if (count < 0) break
                    length += count
                }
                String(buffer, 0, length)
            }
        EnterpriseLicenseBundle.fromJsonString(text)
        file(context).writeText(text)
    }
}
