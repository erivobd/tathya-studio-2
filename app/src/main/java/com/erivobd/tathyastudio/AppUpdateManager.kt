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

class AppUpdateManager(private val activity: ComponentActivity, private val onStatus: (String) -> Unit) {
    companion object { private const val CHANNEL_ID = "tathya_app_updates"; private const val NOTIFICATION_ID = 7210 }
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
        if (Build.VERSION.SDK_INT >= 33) activity.registerReceiver(downloadReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else { @Suppress("DEPRECATION") activity.registerReceiver(downloadReceiver, filter) }
    }
    suspend fun checkForUpdate(): StudioUpdate? {
        onStatus("GitHub-এ নতুন সংস্করণ খোঁজা হচ্ছে...")
        return try {
            fetchLatestStudioUpdate(activity).also {
                currentUpdate = it
                onStatus(if (it == null) "তুমি সর্বশেষ সংস্করণ ব্যবহার করছো।" else "নতুন সংস্করণ ${it.versionName} পাওয়া গেছে")
                if (it != null) notifyUpdate(it)
            }
        } catch (_: Exception) { onStatus("আপডেট সার্ভারে সংযোগ করা যায়নি। ইন্টারনেট পরীক্ষা করো।"); null }
    }
    fun downloadAndInstall() {
        val update = currentUpdate ?: return
        if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
            activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
            onStatus("এই অ্যাপের জন্য APK ইনস্টল অনুমতি চালু করে ফিরে এসে আবার Update চাপো.")
            return
        }
        try {
            val request = DownloadManager.Request(Uri.parse(update.apkUrl))
                .setTitle("Tathya Studio ${update.versionName}").setDescription("নতুন সংস্করণ ডাউনলোড হচ্ছে...")
                .setMimeType("application/vnd.android.package-archive")\n                .addRequestHeader("Authorization", "Bearer ${update.downloadToken}")\n                .addRequestHeader("Accept", "application/octet-stream")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(activity, android.os.Environment.DIRECTORY_DOWNLOADS, "tathya-studio-update.apk")
            pendingDownloadId = (activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
            onStatus("আপডেট ডাউনলোড হচ্ছে...")
        } catch (e: Exception) { onStatus("ডাউনলোড শুরু করা যায়নি: ${e.localizedMessage ?: "ত্রুটি"}") }
    }
    private fun installDownloadedApk(id: Long) {
        val apkUri = (activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).getUriForDownloadedFile(id) ?: run {
            onStatus("APK ডাউনলোড ব্যর্থ হয়েছে। আবার চেষ্টা করো।"); return
        }
        activity.startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) activity.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL_ID, "Tathya Studio আপডেট", NotificationManager.IMPORTANCE_DEFAULT))
    }
    private fun notifyUpdate(update: StudioUpdate) {
        if (Build.VERSION.SDK_INT >= 33 && activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val launch = Intent(activity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = android.app.PendingIntent.getActivity(activity, NOTIFICATION_ID, launch,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(activity, CHANNEL_ID) else {
            @Suppress("DEPRECATION") Notification.Builder(activity)
        }
        builder.setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("Tathya Studio-এর নতুন আপডেট")
            .setContentText("সংস্করণ ${update.versionName} পাওয়া গেছে").setAutoCancel(true).setContentIntent(pending)
        activity.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, builder.build())
    }
    fun release() { try { activity.unregisterReceiver(downloadReceiver) } catch (_: Exception) {} }
}
