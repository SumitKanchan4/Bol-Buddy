package com.bolbuddy.downloads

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
import android.content.pm.ServiceInfo
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.PersistableBundle
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.bolbuddy.MainActivity
import com.bolbuddy.R
import com.bolbuddy.core.domain.ModelPackInfo
import com.bolbuddy.core.models.ModelPackStatus
import com.bolbuddy.di.BolBuddyApplication
import com.bolbuddy.voice.PackTransfers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Pack downloads the way Google asks for large ones the user started (ADR-043): a user-initiated data transfer job
 * from Android 14, and before that WorkManager running as a foreground service. Both survive the app being closed,
 * and a download that stops continues from where it was.
 */
class BackgroundPackTransfers(context: Context) : PackTransfers {
    private val appContext = context.applicationContext

    override fun start(pack: ModelPackInfo, overMobileData: Boolean): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // A built request leaves out VPNs, so a phone whose traffic all goes through one would wait for ever;
            // Android's own network types allow them, and so does this.
            val network = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .apply { if (!overMobileData) addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) }
                .build()
            val job = JobInfo.Builder(jobId(pack.id), ComponentName(appContext, PackDownloadJob::class.java))
                .setUserInitiated(true)
                .setRequiredNetwork(network)
                .setEstimatedNetworkBytes(pack.sizeBytes, 0L)
                .setExtras(PersistableBundle().apply {
                    putString(PACK_ID, pack.id)
                    putString(PACK_LANGUAGE, pack.language)
                })
                .build()
            // Scheduling again replaces a running job; it then continues from what has arrived.
            runCatching { jobs(appContext).schedule(job) == JobScheduler.RESULT_SUCCESS }
                .onFailure { Log.e(TAG, "Android would not start the download of ${pack.id}", it) }
                .getOrDefault(false)
        } else {
            val request = OneTimeWorkRequestBuilder<PackDownloadWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(if (overMobileData) NetworkType.CONNECTED else NetworkType.UNMETERED)
                        .build(),
                )
                .setInputData(workDataOf(PACK_ID to pack.id, PACK_LANGUAGE to pack.language))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, RETRY_AFTER_SECONDS, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(appContext).enqueueUniqueWork(workName(pack.id), ExistingWorkPolicy.REPLACE, request)
            true
        }

    override fun cancel(pack: ModelPackInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            jobs(appContext).cancel(jobId(pack.id))
        } else {
            WorkManager.getInstance(appContext).cancelUniqueWork(workName(pack.id))
        }
    }

    internal companion object {
        const val PACK_ID = "pack_id"
        const val PACK_LANGUAGE = "pack_language"
        private const val TAG = "PackDownloads"
        private const val RETRY_AFTER_SECONDS = 30L

        /** Its own namespace, so that WorkManager, which also schedules jobs, never cancels these as unknown. */
        private const val JOB_NAMESPACE = "packs"

        @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        fun jobs(context: Context): JobScheduler =
            context.getSystemService(JobScheduler::class.java).forNamespace(JOB_NAMESPACE)

        /** The same pack always has the same job, so that a second start replaces the first. */
        fun jobId(packId: String) = packId.hashCode()

        fun workName(packId: String) = "pack-$packId"
    }
}

/** Android 14 and later: one pack's download as a user-initiated data transfer job. */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class PackDownloadJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = ConcurrentHashMap<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val extras = params.extras
        val download = PackDownload.of(this, extras.getString(BackgroundPackTransfers.PACK_ID), extras.getString(BackgroundPackTransfers.PACK_LANGUAGE))
            ?: return false
        val show: suspend (Notification) -> Unit = {
            setNotification(params, download.notificationId, it, JOB_END_NOTIFICATION_POLICY_REMOVE)
        }
        setNotification(params, download.notificationId, download.notification(null), JOB_END_NOTIFICATION_POLICY_REMOVE)
        running[params.jobId] = scope.launch {
            val outcome = download.run(show)
            running.remove(params.jobId)
            jobFinished(params, outcome == PackDownload.Outcome.TRY_AGAIN)
        }
        return true
    }

    /** Android stopped it, as when the network went: what arrived is kept, and it goes on when Android runs it again. */
    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

/** Android 8 to 13: one pack's download in WorkManager, as a foreground service so that it goes on with the app closed. */
class PackDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val download = PackDownload.of(
            applicationContext,
            inputData.getString(BackgroundPackTransfers.PACK_ID),
            inputData.getString(BackgroundPackTransfers.PACK_LANGUAGE),
        ) ?: return Result.failure()
        val show: suspend (Notification) -> Unit = {
            // From Android 12 a retry that starts in the background may not show itself; it still runs for a while,
            // and the next one continues from there.
            runCatching { setForeground(ForegroundInfo(download.notificationId, it, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)) }
        }
        show(download.notification(null))
        return when (download.run(show)) {
            PackDownload.Outcome.DONE -> Result.success()
            PackDownload.Outcome.TRY_AGAIN -> Result.retry()
            PackDownload.Outcome.FAILED -> Result.failure()
        }
    }
}

/** One pack's download, shared by the job and the worker: it tells the app how far it has got, and shows it. */
internal class PackDownload private constructor(
    private val context: Context,
    private val packId: String,
    private val language: String,
) {
    enum class Outcome { DONE, TRY_AGAIN, FAILED }

    private val container = (context.applicationContext as BolBuddyApplication).container

    /** One notification for each pack, so that two downloads at once do not take each other's place. */
    val notificationId = NOTIFICATION_BASE + BackgroundPackTransfers.jobId(packId).mod(NOTIFICATION_SPREAD)

    suspend fun run(show: suspend (Notification) -> Unit): Outcome {
        val pack = runCatching { container.modelRepository.loadManifest(preferRemote = true) }.getOrNull()
            ?.packs?.firstOrNull { it.id == packId }
            ?: return Outcome.TRY_AGAIN // no manifest yet, as with no network: try again later
        var last: ModelPackStatus = ModelPackStatus.NotInstalled
        var shownMegabytes = -1
        var shownAt = 0L
        container.modelRepository.downloadAndInstall(pack).collect { status ->
            last = status
            container.voicePackManager.report(pack, status)
            val now = SystemClock.elapsedRealtime()
            // Android drops a notification updated more than a few times a second.
            if (status is ModelPackStatus.Downloading && status.megabytesDownloaded != shownMegabytes && now - shownAt >= SHOW_EVERY_MS) {
                shownMegabytes = status.megabytesDownloaded
                shownAt = now
                show(notification(status))
            }
        }
        return when {
            last is ModelPackStatus.Ready -> Outcome.DONE
            (last as? ModelPackStatus.Failed)?.canResume == true -> Outcome.TRY_AGAIN
            else -> Outcome.FAILED
        }
    }

    /** [progress] null while it is getting ready to start. */
    fun notification(progress: ModelPackStatus.Downloading?): Notification {
        val texts = ContextCompat.getContextForLanguage(context) // the language chosen in the app, not that of the phone
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, texts.getString(R.string.download_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            context,
            notificationId,
            Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(texts.getString(R.string.download_title))
            .setContentText(texts.getString(whatIsComing()))
            .setSubText(progress?.let { texts.getString(R.string.download_amount, it.megabytesDownloaded, it.megabytesTotal) })
            .setProgress(PERCENT, progress?.let { (it.progress * PERCENT).toInt() } ?: 0, progress == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .build()
    }

    /** Named as the parent knows it: Mithu's voice, or his ears for a language. */
    private fun whatIsComing() = when {
        packId.startsWith(SPEAKING_PACK_PREFIX) -> R.string.download_voice
        language.startsWith(HINDI) -> R.string.download_ears_hindi
        else -> R.string.download_ears_english
    }

    companion object {
        private const val CHANNEL = "pack_downloads"
        private const val PERCENT = 100
        private const val SHOW_EVERY_MS = 1_000L
        private const val NOTIFICATION_BASE = 7_000
        private const val NOTIFICATION_SPREAD = 1_000
        private const val SPEAKING_PACK_PREFIX = "tts-"
        private const val HINDI = "hi"

        fun of(context: Context, packId: String?, language: String?): PackDownload? =
            packId?.let { PackDownload(context, it, language.orEmpty()) }
    }
}
