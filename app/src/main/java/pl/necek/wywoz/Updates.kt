package pl.necek.wywoz

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.net.HttpURLConnection
import java.net.URL

object Updates {
    const val APK_URL = "https://github.com/regov124356/MPO-Krakow/releases/download/apk/wywoz.apk"
    const val CHECK_MS = 24 * 60 * 60 * 1000L
    private const val VERSION_URL = "https://raw.githubusercontent.com/regov124356/MPO-Krakow/main/version.txt"
    private const val CHANNEL = "updates"
    private const val JOB_ID = 1001

    val current: Int get() = BuildConfig.VERSION_CODE

    fun check(context: Context): Int? {
        val latest = runCatching { fetchLatest() }.getOrNull() ?: return null
        val store = Store(context)
        store.latestVersion = latest
        store.lastUpdateCheck = System.currentTimeMillis()
        notifyIfNeeded(context, store, latest)
        return latest
    }

    fun openDownload(context: Context) {
        runCatching { context.startActivity(downloadIntent()) }
    }

    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (scheduler.getPendingJob(JOB_ID) != null) return
        scheduler.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, UpdateJobService::class.java))
                .setPeriodic(CHECK_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build()
        )
    }

    private fun downloadIntent() =
        Intent(Intent.ACTION_VIEW, Uri.parse(APK_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun fetchLatest(): Int {
        val c = URL(VERSION_URL).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 15_000
            c.useCaches = false
            return c.inputStream.use { it.bufferedReader().readText() }.trim().toInt()
        } finally {
            c.disconnect()
        }
    }

    private fun notifyIfNeeded(context: Context, store: Store, latest: Int) {
        if (latest <= current || latest <= store.notifiedVersion) return
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Aktualizacje", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val pending = PendingIntent.getActivity(
            context, 0, downloadIntent(), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        manager.notify(
            1,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Dostępna nowa wersja")
                .setContentText("Wywóz śmieci, wersja $latest. Dotknij, aby pobrać.")
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
        )
        store.notifiedVersion = latest
    }
}

class UpdateJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            Updates.check(applicationContext)
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
