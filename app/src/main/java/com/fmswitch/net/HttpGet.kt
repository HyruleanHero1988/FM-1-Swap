package com.fmswitch.net

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

const val HTTP_CONNECT_TIMEOUT_MS = 20_000
const val HTTP_READ_TIMEOUT_MS = 60_000

fun openHttpGet(
    url: String,
    userAgent: String,
    followRedirects: Boolean,
    attachGithubToken: Boolean = true,
): HttpURLConnection =
    (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = HTTP_CONNECT_TIMEOUT_MS
        readTimeout = HTTP_READ_TIMEOUT_MS
        instanceFollowRedirects = followRedirects
        requestMethod = "GET"
        setRequestProperty("User-Agent", userAgent)
        if (url.contains("api.github.com")) {
            setRequestProperty("Accept", "application/vnd.github+json")
            if (attachGithubToken) {
                val token = System.getenv("GITHUB_TOKEN") ?: System.getenv("GH_TOKEN")
                if (!token.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $token")
                }
            }
        }
    }

fun readHttpBody(connection: HttpURLConnection, maxBytes: Int?): ByteArray {
    connection.inputStream.use { input ->
        if (maxBytes == null) return input.readBytes()
        val out = ByteArrayOutputStream(maxBytes.coerceAtMost(64 * 1024))
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val n = input.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (n <= 0) break
            out.write(buf, 0, n)
            total += n
        }
        return out.toByteArray()
    }
}

fun readHttpBodyCapped(connection: HttpURLConnection, maxBytes: Int): ByteArray {
    val advertised = connection.contentLengthLong
    if (advertised > maxBytes) throw IllegalStateException("response too large")
    connection.inputStream.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw IllegalStateException("response too large")
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}