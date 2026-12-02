package com.erivobd.tathyastudio

import android.app.DownloadManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class StudioUpdate(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val releaseNotes: String
)

class AppUpdateManager(
    private val activity: ComponentActivity,
    private val onStatus: (String) -> Unit
) {
    companion object {
        private const val MANIFEST_URL =
            "https://raw.githubusercontent.com/erivobd/Erivo/main/tathya-studio-updates/latest.json"
        private const val CHANNEL_ID = "tathya_app_updates"
        private const val NOTIFICATION_ID = 7210
    }

    private var pendingDownloadId = -1L
    private var currentUpdate: StudioUpdate? = null

    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id == pendingDownloadId) installDownloadedApk(id)
        }
    }

    init {
        createNotificationChannel()
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= 33) {
            activity.registerReceiver(downloadReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            activity.registerReceiver(downloadReceiver, filter)
        }
    }

    suspend fun checkForUpdate(): StudioUpdate? = withContext(Dispatchers.IO) {
        onStatus("নতুন সংস্করণ খোঁজা হচ্ছে...")
        try {
            val connection = (URL(MANIFEST_URL).openConnection() as HttpURLConnection)
            connection.requestMethod = "GET"
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.setRequestProperty("Cache-Control", "no-cache")
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    throw IllegalStateException("Update server returned HTTP ${connection.responseCode}")
                }
                val json = connection.inputStream.bufferedReader().use { it.readText() }
                val data = JSONObject(json)
                val code = data.optInt("versionCode", 0)
                val name = data.optString("versionName", "")
                val apk = data.optString("apkUrl", "")
                val notes = data.optString("releaseNotes", "নতুন সংস্করণ উপলব্ধ।")
                val installed = activity.packageManager.getPackageInfo(activity.packageName, 0).longVersionCode.toInt()
                if (code > installed && name.isNotBlank() && apk.startsWith("https://") && apk.endsWith(".apk")) {
                    StudioUpdate(code, name, apk, notes)
                } else null
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }.also { update ->
        currentUpdate = update
        onStatus(if (update == null) "তুমি সর্বশেষ সংস্করণ ব্যবহার করছো।" else "নতুন সংস্করণ ${update.versionName} পাওয়া গেছে")
        if (update != null) notifyUpdate(update)
    }

    fun downloadAndInstall() {
        val update = currentUpdate ?: return
        if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
            val permissionIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${activity.packageName}")
            )
            activity.startActivity(permissionIntent)
            onStatus("ইনস্টল অনুমতি চালু করে অ্যাপে ফিরে এসে Update Now চাপো।")
            return
        }
        try {
            val request = DownloadManager.Request(Uri.parse(update.apkUrl))
                .setTitle("Tathya Studio ${update.versionName}")
                .setDescription("নতুন সংস্করণ ডাউনলোড হচ্ছে...")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(
                    activity,
                    android.os.Environment.DIRECTORY_DOWNLOADS,
                    "tathya-studio-update.apk"
                )
            pendingDownloadId = (activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager)
                .enqueue(request)
            onStatus("আপডেট ডাউনলোড হচ্ছে...")
        } catch (e: Exception) {
            onStatus("ডাউনলোড শুরু করা যায়নি: ${e.localizedMessage ?: "ত্রুটি"}")
        }
    }

    private fun installDownloadedApk(id: Long) {
        val manager = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val apkUri = manager.getUriForDownloadedFile(id) ?: run {
            onStatus("APK ডাউনলোড ব্যর্থ হয়েছে। আবার চেষ্টা করো।")
            return
        }
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activity.startActivity(installIntent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Tathya Studio আপডেট",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            activity.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notifyUpdate(update: StudioUpdate) {
        if (Build.VERSION.SDK_INT >= 33 &&
            activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val launch = Intent(activity, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = android.app.PendingIntent.getActivity(
            activity, NOTIFICATION_ID, launch,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(activity, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(activity)
        }
        builder.setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Tathya Studio-এর নতুন আপডেট")
            .setContentText("সংস্করণ ${update.versionName} পাওয়া গেছে")
            .setAutoCancel(true)
            .setContentIntent(pending)
        activity.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, builder.build())
    }

    fun release() {
        try { activity.unregisterReceiver(downloadReceiver) } catch (_: Exception) {}
    }
}
