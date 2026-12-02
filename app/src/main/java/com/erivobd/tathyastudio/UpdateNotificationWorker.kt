package com.erivobd.tathyastudio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class UpdateNotificationWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = try {
        val update = fetchLatestStudioUpdate(applicationContext)
        if (update != null) showNotification(update.versionName)
        Result.success()
    } catch (_: Exception) { Result.retry() }

    private fun showNotification(versionName: String) {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Tathya Studio আপডেট", NotificationManager.IMPORTANCE_DEFAULT))
        val launch = Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = android.app.PendingIntent.getActivity(applicationContext, 7310, launch,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(applicationContext, CHANNEL_ID) else {
            @Suppress("DEPRECATION") Notification.Builder(applicationContext)
        }
        builder.setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("Tathya Studio-এর নতুন আপডেট")
            .setContentText("সংস্করণ $versionName পাওয়া গেছে। আপডেট করতে ট্যাপ করো।")
            .setContentIntent(pending).setAutoCancel(true)
        manager.notify(NOTIFICATION_ID, builder.build())
    }
    companion object {
        private const val CHANNEL_ID = "tathya_app_updates"
        private const val NOTIFICATION_ID = 7210
        fun schedule(context: Context) {
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val request = PeriodicWorkRequestBuilder<UpdateNotificationWorker>(24, TimeUnit.HOURS).setConstraints(constraints).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("tathya_studio_update_check", ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
