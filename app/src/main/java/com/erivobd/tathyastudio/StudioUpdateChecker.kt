package com.erivobd.tathyastudio

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

data class StudioUpdate(val versionCode: Int, val versionName: String, val apkUrl: String, val releaseNotes: String, val downloadToken: String)

internal suspend fun fetchLatestStudioUpdate(context: Context): StudioUpdate? = withContext(Dispatchers.IO) {
    val token = GitHubStudioClient(context).getAuthorizedToken()
    val connection = URL("https://api.github.com/repos/erivobd/tathya-studio-2/releases?per_page=10").openConnection() as HttpURLConnection
    connection.requestMethod = "GET"
    connection.connectTimeout = 15000
    connection.readTimeout = 15000
    connection.setRequestProperty("Accept", "application/vnd.github+json")
    connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
    connection.setRequestProperty("User-Agent", "Tathya-Studio-Android")
    connection.setRequestProperty("Authorization", "Bearer $token")
    try {
        if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IllegalStateException("GitHub API HTTP ${connection.responseCode}")
        val releases = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()
        for (i in 0 until releases.length()) {
            val release = releases.getJSONObject(i)
            if (release.optBoolean("draft", false)) continue
            val versionName = release.optString("tag_name", "").removePrefix("v")
            val body = release.optString("body", "")
            val versionCode = Regex("versionCode\\s*:\\s*(\\d+)", RegexOption.IGNORE_CASE).find(body)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: continue
            val assets = release.optJSONArray("assets") ?: continue
            var apkUrl = ""
            for (j in 0 until assets.length()) {
                val asset = assets.getJSONObject(j)
                if (asset.optString("name") == "tathya-studio-2.apk") { apkUrl = asset.optString("url", ""); break }
            }
            if (versionCode > installed && versionName.isNotBlank() && apkUrl.startsWith("https://api.github.com/repos/erivobd/tathya-studio-2/releases/assets/")) {
                return@withContext StudioUpdate(versionCode, versionName, apkUrl, body.substringAfter("\n\n", "নতুন সংস্করণ উপলব্ধ।").take(1200), token)
            }
        }
        null
    } finally { connection.disconnect() }
}
