package com.erivobd.tathyastudio

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class GatewayClient(baseUrl: String, private val accessCode: String) {
    private val base = baseUrl.trim().trimEnd('/')

    private fun connection(path: String, method: String, contentType: String? = null): HttpURLConnection {
        require(base.startsWith("https://")) { "Gateway URL অবশ্যই HTTPS হতে হবে" }
        return (URL(base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 30_000
            readTimeout = 180_000
            setRequestProperty("X-Studio-Access-Code", accessCode)
            setRequestProperty("Accept", "application/json")
            if (contentType != null) setRequestProperty("Content-Type", contentType)
        }
    }

    private fun readJson(conn: HttpURLConnection): JSONObject {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw IllegalStateException("Gateway HTTP $code: " + runCatching { JSONObject(text).optString("error") }.getOrDefault(text))
        return JSONObject(text)
    }

    fun ping(): JSONObject {\n        val c = connection("/health", "GET")\n        return readJson(c).also { c.disconnect() }\n    }\n\n    fun createJob(): String {
        val c = connection("/api/jobs", "POST", "application/json")
        c.doOutput = true
        c.outputStream.use { it.write("{}".toByteArray()) }
        return readJson(c).getString("id").also { c.disconnect() }
    }

    fun uploadChunk(jobId: String, index: Int, file: File) {
        val c = connection("/api/jobs/$jobId/chunks/$index", "PUT", "application/octet-stream")
        c.doOutput = true
        c.setFixedLengthStreamingMode(file.length())
        BufferedOutputStream(c.outputStream).use { out ->
            BufferedInputStream(file.inputStream()).use { input ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                }
            }
        }
        readJson(c)
        c.disconnect()
    }

    fun finalizeJob(jobId: String, compositionId: String = "Main", crf: String = "20") {
        val c = connection("/api/jobs/$jobId/finalize", "POST", "application/json")
        c.doOutput = true
        val body = JSONObject().put("compositionId", compositionId).put("crf", crf).toString()
        c.outputStream.use { it.write(body.toByteArray()) }
        readJson(c)
        c.disconnect()
    }

    fun status(jobId: String): JSONObject {
        val c = connection("/api/jobs/$jobId", "GET")
        return readJson(c).also { c.disconnect() }
    }

    fun downloadVideo(jobId: String, destination: File, onProgress: (Long, Long) -> Unit = { _, _ -> }) {
        val c = connection("/api/jobs/$jobId/video", "GET")
        val code = c.responseCode
        if (code !in 200..299) {
            val msg = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
            c.disconnect()
            throw IllegalStateException("MP4 ডাউনলোড ব্যর্থ: HTTP $code $msg")
        }
        val total = c.contentLengthLong
        var received = 0L
        BufferedInputStream(c.inputStream).use { input ->
            destination.outputStream().buffered().use { output ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    received += n
                    onProgress(received, total)
                }
            }
        }
        c.disconnect()
    }

    fun deleteJob(jobId: String) {
        val c = connection("/api/jobs/$jobId", "DELETE")
        readJson(c)
        c.disconnect()
    }
}