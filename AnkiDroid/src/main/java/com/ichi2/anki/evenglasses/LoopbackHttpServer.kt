// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.concurrent.thread

class HttpRequest(
    val method: String,
    val path: String,
    /** header names are lower case */
    val headers: Map<String, String>,
    /** fields of an `application/x-www-form-urlencoded` body */
    val form: Map<String, String> = emptyMap(),
)

class HttpResponse(
    val status: Int,
    val json: String = "",
)

/**
 * A very small HTTP server which only listens on 127.0.0.1, so it can't be reached from the network.
 *
 * @param port the port to listen on, or 0 for any free port
 */
class LoopbackHttpServer(
    port: Int,
    private val handler: (HttpRequest) -> HttpResponse,
) : AutoCloseable {
    private val serverSocket = ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"))
    private val workers = Executors.newFixedThreadPool(4)

    val port: Int get() = serverSocket.localPort

    init {
        thread(name = "even-glasses-http", isDaemon = true) {
            while (!serverSocket.isClosed) {
                try {
                    val socket = serverSocket.accept()
                    try {
                        workers.execute { serve(socket) }
                    } catch (_: RejectedExecutionException) {
                        // closed between accepting and serving: would otherwise crash the app
                        socket.close()
                    }
                } catch (_: IOException) {
                    // the server was closed, or a single connection failed to be accepted
                }
            }
        }
    }

    override fun close() {
        serverSocket.close()
        workers.shutdown()
    }

    private fun serve(socket: Socket) {
        try {
            socket.use {
                it.soTimeout = 5_000
                val request = read(BufferedInputStream(it.getInputStream())) ?: return
                val response =
                    try {
                        handler(request)
                    } catch (e: Exception) {
                        HttpResponse(500, toJson(mapOf("error" to (e.message ?: e.javaClass.simpleName))))
                    }
                it.getOutputStream().write(encode(response))
            }
        } catch (_: IOException) {
            // the client went away
        }
    }

    private fun read(input: InputStream): HttpRequest? {
        val requestLine = readLine(input)?.split(' ') ?: return null
        if (requestLine.size != 3) return null
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readLine(input) ?: return null
            if (line.isEmpty()) break
            if (headers.size >= MAX_HEADERS) return null
            headers[line.substringBefore(':').trim().lowercase()] = line.substringAfter(':', "").trim()
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        if (length !in 0..MAX_BODY) return null
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = input.read(body, read, length - read)
            if (count < 0) return null
            read += count
        }
        return HttpRequest(requestLine[0], requestLine[1].substringBefore('?'), headers, parseForm(body.decodeToString()))
    }

    private fun readLine(input: InputStream): String? {
        val line = ByteArrayOutputStream()
        while (line.size() <= MAX_LINE) {
            when (val byte = input.read()) {
                -1 -> return null
                '\n'.code -> return line.toByteArray().decodeToString().removeSuffix("\r")
                else -> line.write(byte)
            }
        }
        return null
    }

    private fun parseForm(body: String): Map<String, String> =
        body
            .split('&')
            .filter { '=' in it }
            .mapNotNull {
                try {
                    URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
                } catch (_: IllegalArgumentException) {
                    null
                }
            }.toMap()

    private fun encode(response: HttpResponse): ByteArray {
        val body = response.json.toByteArray()
        val head =
            listOf(
                "HTTP/1.1 ${response.status} ${REASONS[response.status] ?: "Error"}",
                "Content-Type: application/json; charset=utf-8",
                "Content-Length: ${body.size}",
                "Connection: close",
                "Cache-Control: no-store",
                // The origin of a plugin inside the Even app is undocumented; the pairing code is the guard.
                "Access-Control-Allow-Origin: *",
                "Access-Control-Allow-Methods: GET, POST, OPTIONS",
                "Access-Control-Allow-Headers: Authorization, Content-Type",
                "Access-Control-Allow-Private-Network: true",
                "Access-Control-Max-Age: 600",
            ).joinToString("\r\n", postfix = "\r\n\r\n")
        return head.toByteArray() + body
    }

    private companion object {
        const val MAX_LINE = 8_192
        const val MAX_HEADERS = 64
        const val MAX_BODY = 4_096
        val REASONS =
            mapOf(
                200 to "OK",
                204 to "No Content",
                400 to "Bad Request",
                401 to "Unauthorized",
                404 to "Not Found",
                409 to "Conflict",
                500 to "Internal Server Error",
            )
    }
}
