package app.wywoz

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
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

object Updates {
    const val CHECK_MS = 24 * 60 * 60 * 1000L
    private const val LATEST_URL = "https://api.github.com/repos/regov124356/MPO-Krakow/releases/latest"
    private const val CHANNEL = "updates"
    private const val JOB_ID = 1001

    val current: Int get() = BuildConfig.VERSION_CODE
    val currentName: String get() = BuildConfig.VERSION_NAME

    fun versionCode(name: String): Int {
        val p = Regex("""^v?(\d+)\.(\d+)\.(\d+)$""").matchEntire(name.trim())?.groupValues ?: return 0
        return p[1].toInt() * 10000 + p[2].toInt() * 100 + p[3].toInt()
    }

    fun check(context: Context): Int? {
        val latest = runCatching { fetchLatest() }.getOrNull() ?: return null
        val store = Store(context)
        store.latestVersion = versionCode(latest.name)
        store.latestName = latest.name
        store.latestUrl = latest.url
        store.latestNotes = latest.notes
        store.lastUpdateCheck = System.currentTimeMillis()
        notifyIfNeeded(context, store, store.latestVersion)
        return store.latestVersion
    }

    fun apkFile(context: Context) = File(context.cacheDir, "update.apk")

    fun downloadedVersion(context: Context): Int {
        val file = apkFile(context)
        if (!file.exists()) return 0
        val info = context.packageManager.getPackageArchiveInfo(file.path, 0) ?: return 0
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else info.versionCode
    }

    fun download(context: Context, onProgress: (Int) -> Unit) {
        val tmp = File(context.cacheDir, "update.part")
        val url = Store(context).latestUrl ?: throw IOException("Brak adresu nowej wersji")
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 20_000
            c.readTimeout = 60_000
            c.useCaches = false
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val total = c.contentLengthLong
            c.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var read = 0L
                    var shown = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        val p = if (total > 0) (read * 100 / total).toInt() else 0
                        if (p != shown) {
                            shown = p
                            onProgress(p)
                        }
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        val file = apkFile(context)
        file.delete()
        if (!tmp.renameTo(file)) throw IOException("Nie udało się zapisać pliku")
        if (downloadedVersion(context) <= current) {
            file.delete()
            throw IOException("Pobrany plik nie jest nowszą wersją")
        }
    }

    fun installIntent(): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("content://${ApkProvider.AUTHORITY}/update.apk"), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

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

    private class Latest(val name: String, val url: String, val notes: String)

    private fun fetchLatest(): Latest {
        val c = URL(LATEST_URL).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 15_000
            c.useCaches = false
            c.setRequestProperty("Accept", "application/vnd.github+json")
            val json = JSONObject(c.inputStream.use { it.bufferedReader().readText() })
            val assets = json.getJSONArray("assets")
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.first { it.getString("name").endsWith(".apk") }
            return Latest(json.getString("tag_name").removePrefix("v"), apk.getString("browser_download_url"), json.optString("body").trim())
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
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        manager.notify(
            1,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Dostępna nowa wersja")
                .setContentText("Wywóz śmieci ${store.latestName}. Dotknij, aby zaktualizować.")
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
