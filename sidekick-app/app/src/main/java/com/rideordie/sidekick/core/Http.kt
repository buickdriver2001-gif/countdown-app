package com.rideordie.sidekick.core

import java.io.IOException
import java.net.HttpURLConnection

/** A finished HTTP exchange. */
class HttpResponse(val code: Int, val headers: Map<String, List<String>>, val body: ByteArray) {
    val text: String get() = String(body, Charsets.UTF_8)

    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()
}

/** The one thing the core needs from the network (swapped for a fake in tests). */
interface Http {
    @Throws(IOException::class)
    fun request(method: String, url: String, headers: Map<String, String>, body: ByteArray?, timeoutMs: Int): HttpResponse
}

/** Plain java.net networking: works the same on a phone and in local tests. */
class UrlHttp(private val maxBytes: Int = 4 * 1024 * 1024) : Http {
    override fun request(method: String, url: String, headers: Map<String, String>, body: ByteArray?, timeoutMs: Int): HttpResponse {
        val conn = java.net.URI(url).toURL().openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = minOf(timeoutMs, 15_000)
            conn.readTimeout = timeoutMs
            conn.useCaches = false
            conn.instanceFollowRedirects = true
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            if (body != null) {
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(body.size)
                conn.outputStream.use { it.write(body) }
            }
            val code = conn.responseCode
            val stream = if (code >= 400) conn.errorStream else conn.inputStream
            val bytes = stream?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > maxBytes) throw IOException("The answer was too large")
                }
                out.toByteArray()
            } ?: ByteArray(0)
            val hdrs = HashMap<String, List<String>>()
            for ((k, v) in conn.headerFields) if (k != null) hdrs[k] = v
            return HttpResponse(code, hdrs, bytes)
        } finally {
            conn.disconnect()
        }
    }
}
