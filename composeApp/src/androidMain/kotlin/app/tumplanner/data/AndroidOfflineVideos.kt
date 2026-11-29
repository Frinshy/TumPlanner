package app.tumplanner.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.offline.DownloadHelper
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Scheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import androidx.media3.exoplayer.offline.Download as Media3Download

private const val DOWNLOAD_THREADS = 2

/**
 * The one download cache of the app: Media3's [DownloadManager] writing HLS segments into a private folder that
 * is never evicted (the user removes recordings, or they go once watched). The player reads through [readOnly],
 * so a saved recording plays from disk and anything else streams as before.
 */
@OptIn(UnstableApi::class)
object Recordings {
    @Volatile private var holder: Holder? = null

    class Holder(
        context: Context,
    ) {
        private val db = StandaloneDatabaseProvider(context)
        val cache = SimpleCache(File(context.filesDir, "recordings"), NoOpCacheEvictor(), db)
        val http: DataSource.Factory = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
        val manager =
            DownloadManager(context, db, cache, http, Executors.newFixedThreadPool(DOWNLOAD_THREADS)).apply {
                maxParallelDownloads = 1
            }

        /** Reads saved segments from disk, the rest from the network; never writes, so streaming stays uncached. */
        val readOnly: DataSource.Factory =
            CacheDataSource
                .Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory(DefaultDataSource.Factory(context, http))
                .setCacheWriteDataSinkFactory(null)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /** Created on first use, on the main thread (the download manager runs on the looper it was made on). */
    fun get(context: Context): Holder = holder ?: synchronized(this) { holder ?: Holder(context.applicationContext).also { holder = it } }
}

/** [OfflineVideos] on Media3: downloads run in [RecordingDownloadService], so they go on with the app closed. */
@OptIn(UnstableApi::class)
class AndroidOfflineVideos(
    context: Context,
) : OfflineVideos {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val state = MutableStateFlow(emptyMap<String, Download>())
    private val metas = ConcurrentHashMap<String, String>()
    override val supported = true
    override val downloads: StateFlow<Map<String, Download>> = state.asStateFlow()
    private val recordings by lazy { Recordings.get(this.context) }

    init {
        main.post {
            val m = recordings.manager
            m.addListener(
                object : DownloadManager.Listener {
                    override fun onDownloadChanged(
                        downloadManager: DownloadManager,
                        download: Media3Download,
                        finalException: Exception?,
                    ) = publish()

                    override fun onDownloadRemoved(
                        downloadManager: DownloadManager,
                        download: Media3Download,
                    ) = publish()

                    override fun onInitialized(downloadManager: DownloadManager) = publish()
                },
            )
            publish()
        }
    }

    /** Reads every download from the index; while one runs, again each second for its progress. */
    private fun publish() {
        val all = mutableMapOf<String, Download>()
        metas.clear()
        recordings.manager.downloadIndex.getDownloads().use { c ->
            while (c.moveToNext()) {
                val d = c.download
                val s =
                    when (d.state) {
                        Media3Download.STATE_COMPLETED -> Download.State.DONE
                        Media3Download.STATE_FAILED -> Download.State.FAILED
                        Media3Download.STATE_DOWNLOADING -> Download.State.DOWNLOADING
                        Media3Download.STATE_REMOVING -> null
                        else -> Download.State.QUEUED
                    } ?: continue
                // The index lags behind for running downloads; the manager knows their progress.
                val live = recordings.manager.currentDownloads.firstOrNull { it.request.id == d.request.id } ?: d
                val pct = live.percentDownloaded.takeIf { it >= 0 } ?: 0f
                all[d.request.id] = Download(d.request.id, s, if (s == Download.State.DONE) 1f else pct / PERCENT, live.bytesDownloaded)
                if (s == Download.State.DONE) metas[d.request.id] = String(d.request.data, Charsets.UTF_8)
            }
        }
        state.value = all
        main.removeCallbacks(poll)
        // Queued ones (waiting for a network) report through the listener once they start.
        if (all.values.any { it.state == Download.State.DOWNLOADING }) {
            main.postDelayed(poll, POLL_MS)
        }
    }

    private val poll = Runnable { publish() }

    override fun download(
        lectureId: String,
        url: String,
        title: String,
        meta: String,
    ) {
        main.post {
            state.value = state.value + (lectureId to Download(lectureId, Download.State.QUEUED))
            val item =
                MediaItem
                    .Builder()
                    .setUri(Uri.parse(url))
                    .setMimeType(MimeTypes.APPLICATION_M3U8)
                    .build()

            // The helper reads the playlist and picks one video quality plus audio, so a multi-quality playlist
            // is not saved several times over.
            @Suppress("DEPRECATION")
            val helper = DownloadHelper.forMediaItem(context, item, DefaultRenderersFactory(context), recordings.http)
            helper.prepare(
                object : DownloadHelper.Callback {
                    override fun onPrepared(
                        helper: DownloadHelper,
                        tracksInfoAvailable: Boolean,
                    ) {
                        val request = helper.getDownloadRequest(lectureId, meta.toByteArray(Charsets.UTF_8))
                        helper.release()
                        DownloadService.sendAddDownload(context, RecordingDownloadService::class.java, request, false)
                    }

                    override fun onPrepareError(
                        helper: DownloadHelper,
                        e: IOException,
                    ) {
                        helper.release()
                        state.value = state.value + (lectureId to Download(lectureId, Download.State.FAILED))
                    }
                },
            )
        }
    }

    override fun remove(lectureId: String) {
        metas.remove(lectureId)
        state.value = state.value - lectureId
        main.post { DownloadService.sendRemoveDownload(context, RecordingDownloadService::class.java, lectureId, false) }
    }

    override fun meta(lectureId: String): String? = metas[lectureId]

    private companion object {
        const val POLL_MS = 1_000L
        const val PERCENT = 100f
    }
}

/** Runs recording downloads in the foreground with a progress notification, so they finish with the app closed. */
@OptIn(UnstableApi::class)
class RecordingDownloadService : DownloadService(NOTIFICATION_ID, DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL) {
    private val notifications by lazy { DownloadNotificationHelper(this, CHANNEL) }

    override fun onCreate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Recordings being saved for offline"
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        super.onCreate()
    }

    override fun getDownloadManager(): DownloadManager = Recordings.get(this).manager

    // No scheduler: downloads that wait for a network resume when the app or the service next runs.
    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(
        downloads: MutableList<Media3Download>,
        notMetRequirements: Int,
    ): Notification =
        notifications.buildProgressNotification(
            this,
            android.R.drawable.stat_sys_download,
            packageManager.getLaunchIntentForPackage(packageName)?.let {
                android.app.PendingIntent.getActivity(this, 0, it, android.app.PendingIntent.FLAG_IMMUTABLE)
            },
            "Saving recordings for offline",
            downloads,
            notMetRequirements,
        )

    private companion object {
        const val NOTIFICATION_ID = 7301
        const val CHANNEL = "downloads"
    }
}
