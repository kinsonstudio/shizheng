package studio.kinson.framepick.engine

import studio.kinson.framepick.tr
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import studio.kinson.framepick.MainActivity
import studio.kinson.framepick.R
import studio.kinson.framepick.data.*
import java.io.File

class DownloadService : Service() {
    private val workers = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var queue: Job? = null
    private val notices by lazy { getSystemService(NotificationManager::class.java) }
    private var lastNotice = 0L

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        notices.createNotificationChannel(NotificationChannel(CHANNEL, tr(R.string.channel_name), NotificationManager.IMPORTANCE_LOW).apply {
            description = tr(R.string.channel_desc)
            setShowBadge(false)
        })
    }
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == CANCEL) {
            intent.getStringExtra("id")?.let(Store::cancel)
            if (queue?.isActive != true) stopSelf()
            return START_NOT_STICKY
        }
        val current = Store.tasks.value.lastOrNull { it.active }
        if (queue?.isActive == true) return START_NOT_STICKY
        try {
            startForeground(ACTIVE, notification(current), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (_: Exception) {
            interruptAll()
            stopSelf()
            return START_NOT_STICKY
        }
        queue = workers.launch {
            try {
                withContext(Dispatchers.IO) { cleanInterrupted(this@DownloadService) }
                while (isActive) {
                    val task = Store.next() ?: break
                    runOne(task)
                }
            } finally {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun runOne(original: Task) = withContext(Dispatchers.IO) {
        val id = original.id
        val dir = File(cacheDir, "transfer/$id")
        val power = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FramePick:Download")
        try {
            power.acquire(2L * 60 * 60 * 1000)
            if (!original.localEdit && !original.localImport && !online(this@DownloadService)) throw TransferError("offline")
            if (!original.localEdit && !original.localImport && Store.options.value.wifiOnly && !isWifi(this@DownloadService)) throw TransferError("wifi")
            Store.update(id) { it.copy(stage=Stage.PREPARE) }?.let { showProgress(it, true) }
            val result = Engine.run(this@DownloadService, original, dir, onUpdate = { showProgress(it) })
                ?: throw TransferError("runtime")
            ensureActive()
            if (result.needsRepair) {
                val target = Store.pendingFile(id)
                if (!result.file.renameTo(target)) throw TransferError("storage")
                val staged = Store.update(id) {
                    it.copy(stage = Stage.REVIEW, size = target.length(), rate = 0, percent = 0,
                        width = result.width, height = result.height, duration = result.duration,
                        audio = result.audio, inputUri = Store.REVIEW_INPUT, regions = "", method = "fill")
                }
                if (staged?.stage != Stage.REVIEW) target.delete()
                return@withContext
            }
            val publishing = Store.update(id) { it.copy(stage=Stage.PUBLISH, percent=98, rate=0) }
                ?: return@withContext
            if (publishing.stage != Stage.PUBLISH) return@withContext
            showProgress(publishing, true)
            val saved = publish(this@DownloadService, publishing, result)
            Store.update(id) {
                it.copy(stage=Stage.SAVED, percent=100, size=saved.size, total=saved.size, width=result.width,
                    height=result.height, duration=result.duration, audio=result.audio, uri=saved.uri.toString(), name=saved.name,
                    photos=saved.photos,caption=result.caption,count=saved.photos.size,outcome=result.outcome,
                    inputUri=if (it.inputUri == Store.REVIEW_INPUT) "" else it.inputUri)
            }
            if (original.inputUri == Store.REVIEW_INPUT) Store.pendingFile(id).delete()
        } catch (cancel: CancellationException) {
            Store.update(id) { it.copy(stage=Stage.FAILED, error="interrupted", rate=0) }
            throw cancel
        } catch (ex: Exception) {
            val reason = (ex as? TransferError)?.code ?: when {
                ex.message?.contains("ENOSPC") == true -> "storage"
                Store.get(id)?.stage == Stage.PUBLISH -> "save"
                else -> "runtime"
            }
            Store.update(id) { it.copy(stage=Stage.FAILED, error=reason, rate=0) }
        } finally {
            if (power.isHeld) power.release()
            dir.deleteRecursively()
            val task = Store.get(id)
            if (task != null && task.stage in setOf(Stage.SAVED, Stage.FAILED, Stage.REVIEW)) {
                runCatching { notices.notify(FINISHED, notification(task)) }
            }
        }
    }

    private fun showProgress(task: Task, force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastNotice < 850) return
        lastNotice = now
        runCatching { notices.notify(ACTIVE, notification(task)) }
    }

    private fun notification(task: Task?): Notification {
        val open = PendingIntent.getActivity(this, 10, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .setAction(OPEN_DOWNLOADS), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val ongoing = task?.active != false
        return NotificationCompat.Builder(this, CHANNEL)
            .setContentIntent(open).setSmallIcon(R.drawable.ic_download)
            .setColor(0xFF4F5AFF.toInt()).setOnlyAlertOnce(true)
            .setContentTitle(when (task?.stage) {
                Stage.SAVED -> if (task.isAlbum) tr(R.string.photos_saved, task.photos.size) else tr(R.string.video_saved, task.folder.title)
                Stage.REVIEW -> tr(R.string.select_first)
                Stage.FAILED -> if (task.localEdit) tr(R.string.process_failed) else tr(R.string.download_failed, task.origin)
                else -> task?.label ?: tr(R.string.app_name)
            })
            .setContentText(when (task?.stage) {
                Stage.SAVED -> task.label
                Stage.REVIEW -> task.statusLine
                Stage.FAILED -> task.failure
                Stage.SCAN -> tr(R.string.scan_progress, task.percent)
                Stage.REPAIR -> tr(R.string.process_progress, task.percent)
                Stage.TRANSFER -> "${task.percent}%  ·  ${task.statusLine}"
                else -> task?.stage?.title ?: tr(R.string.prepare_download)
            })
            .setOngoing(ongoing).setAutoCancel(!ongoing).setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .apply {
                if (ongoing) {
                    val pct = task?.percent ?: 0
                    setProgress(100, pct, pct == 0)
                    if (task != null && task.stage != Stage.PUBLISH) {
                        val cancel = PendingIntent.getService(this@DownloadService, task.id.hashCode(),
                            Intent(this@DownloadService, DownloadService::class.java)
                                .setAction(CANCEL).putExtra("id", task.id),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                        addAction(R.drawable.ic_download, tr(R.string.cancel_download), cancel)
                    }
                }
            }.build()
    }
    private fun interruptAll() {
        Store.tasks.value.filter { it.active }.forEach { t ->
            Store.update(t.id) { it.copy(stage=Stage.FAILED, rate=0, error="interrupted") }
        }
    }
    override fun onTimeout(startId: Int, fgsType: Int) {
        interruptAll()
        workers.cancel()
        stopSelf()
    }
    override fun onDestroy() {
        workers.cancel()
        super.onDestroy()
    }

    companion object {
        const val OPEN_DOWNLOADS = "studio.kinson.framepick.DOWNLOADS"
        private const val CANCEL = "studio.kinson.framepick.CANCEL"
        private const val CHANNEL = "video_downloads"
        private const val ACTIVE = 73
        private const val FINISHED = 74
        fun start(context: Context, task: Task): Boolean {
            if (!Store.add(task)) return false
            try {
                ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
            } catch (_: Exception) {
                Store.update(task.id) { it.copy(stage = Stage.FAILED, error = "interrupted") }
            }
            return true
        }
    }
}
