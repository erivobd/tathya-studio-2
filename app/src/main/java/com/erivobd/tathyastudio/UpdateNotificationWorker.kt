package com.erivobd.tathyastudio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

class UpdateNotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (Build.VERSION.SDK_INT >= 33 &&
            applicationContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()

        return try {
            val connection = URL(MANIFEST_URL).openConnection() as HttpURLConnection
            connection.connectTimeout = 12000
            connection.readTimeout = 12000
            val json = try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return Result.retry()
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
            val data = JSONObject(json)
            val code = data.optInt("versionCode", 0)
            val name = data.optString("versionName", "")
            val apk = data.optString("apkUrl", "")
            val current = applicationContext.packageManager
                .getPackageInfo(applicationContext.packageName, 0).longVersionCode.toInt()

            if (code > current && name.isNotBlank() && apk.startsWith("https://") && apk.endsWith(".apk")) {
                showNotification(name)
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun showNotification(versionName: String) {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Tathya Studio আপডেট", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val launch = Intent(applicationContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = android.app.PendingIntent.getActivity(
            applicationContext, 7310, launch,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(applicationContext, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(applicationContext)
        }
        builder.setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Tathya Studio-এর নতুন আপডেট")
            .setContentText("সংস্করণ $versionName পাওয়া গেছে। আপডেট করতে ট্যাপ করো।")
            .setContentIntent(pending)
            .setAutoCancel(true)
        manager.notify(NOTIFICATION_ID, builder.build())
    }

    companion object {
        private const val MANIFEST_URL =
            "https://raw.githubusercontent.com/erivobd/Erivo/main/tathya-studio-updates/latest.json"
        private const val CHANNEL_ID = "tathya_app_updates"
        private const val NOTIFICATION_ID = 7210

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<UpdateNotificationWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "tathya_studio_update_check",
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
