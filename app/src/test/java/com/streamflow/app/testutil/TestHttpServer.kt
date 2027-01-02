package com.streamflow.app.testutil

import java.io.BufferedInputStream
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Minimal localhost HTTP/1.1 test server built on a plain [ServerSocket] so JVM unit tests can
 * exercise real OkHttp/network cancellation paths without MockWebServer or platform modules.
 */
class TestHttpServer : Closeable {

    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val routes = ConcurrentHashMap<String, (TestExchange) -> Unit>()
    private val executor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "streamflow-test-http").apply { isDaemon = true }
    }
    @Volatile
    private var running = false
    private val connectionIds = AtomicInteger()

    val baseUrl: String get() = "http://127.0.0.1:${server.localPort}"

    fun url(path: String): String = baseUrl + if (path.startsWith("/")) path else "/$path"

    fun route(path: String, handler: (TestExchange) -> Unit) {
        routes[path] = handler
    }

    fun start() {
        if (running) return
        running = true
        Thread({
            while (running) {
                try {
                    val socket = server.accept()
                    executor.execute { handle(socket) }
                } catch (_: SocketException) {
                    break
                } catch (_: Exception) {
                    if (!running) break
                }
            }
        }, "streamflow-test-http-accept").apply {
            isDaemon = true
            start()
        }
    }

    private fun handle(socket: Socket) {
        val id = connectionIds.incrementAndGet()
        try {
            socket.use { s ->
                s.soTimeout = 15_000
                val input = BufferedInputStream(s.getInputStream())
                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(' ')
                val method = parts.getOrElse(0) { "GET" }
                val rawTarget = parts.getOrElse(1) { "/" }
                val path = rawTarget.substringBefore('?')
                val headers = LinkedHashMap<String, String>()
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        headers[line.substring(0, colon).trim().lowercase()] =
                            line.substring(colon + 1).trim()
                    }
                }
                val length = headers["content-length"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                val body = if (length > 0) {
                    val bytes = ByteArray(length)
                    var read = 0
                    while (read < length) {
                        val n = input.read(bytes, read, length - read)
                        if (n < 0) break
                        read += n
                    }
                    String(bytes, 0, read, Charsets.UTF_8)
                } else {
                    ""
                }

                val exchange = TestExchange(method, rawTarget, path, headers, body, id)
                val handler = routes[path]
                if (handler == null) {
                    exchange.respond(404, "not found", "text/plain")
                } else {
                    try {
                        handler(exchange)
                    } catch (_: Exception) {
                        // Handler errors are surfaced as a failed request to the client.
                    }
                }
                val response = exchange.buildResponse()
                s.getOutputStream().apply {
                    write(response)
                    flush()
                }
            }
        } catch (_: Exception) {
            // Client cancellation or server shutdown closes the socket mid-request.
        }
    }

    private fun readLine(input: BufferedInputStream): String? {
        val out = StringBuilder()
        while (out.length < 16_384) {
            val b = input.read()
            if (b < 0) return if (out.isEmpty()) null else out.toString()
            if (b == '\n'.code) return out.toString().trimEnd('\r')
            out.append(b.toChar())
        }
        return out.toString()
    }

    override fun close() {
        running = false
        runCatching { server.close() }
        executor.shutdownNow()
    }
}

class TestExchange(
    val method: String,
    val rawTarget: String,
    val path: String,
    val headers: Map<String, String>,
    val requestBody: String,
    internal val id: Int,
) {
    private var responseCode: Int? = null
    private var responseBody: String = ""
    private var responseContentType: String = "application/json; charset=utf-8"

    fun respond(
        code: Int,
        body: String,
        contentType: String = "application/json; charset=utf-8",
    ) {
        responseCode = code
        responseBody = body
        responseContentType = contentType
    }

    internal fun buildResponse(): ByteArray {
        val code = responseCode ?: 500
        val bodyBytes = responseBody.toByteArray(Charsets.UTF_8)
        val reason = when (code) {
            200 -> "OK"
            202 -> "Accepted"
            204 -> "No Content"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            429 -> "Too Many Requests"
            500 -> "Internal Server Error"
            503 -> "Service Unavailable"
            else -> "Status"
        }
        val head = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
            append("Content-Type: ").append(responseContentType).append("\r\n")
            append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }.toByteArray(Charsets.US_ASCII)
        return head + bodyBytes
    }
}
