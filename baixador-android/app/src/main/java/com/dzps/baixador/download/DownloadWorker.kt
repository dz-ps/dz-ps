package com.dzps.baixador.download

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.dzps.baixador.engine.CookieStore
import com.dzps.baixador.engine.DownloadOptions
import com.dzps.baixador.engine.EngineException
import com.dzps.baixador.engine.ErrorMessages
import com.dzps.baixador.engine.Mode
import com.dzps.baixador.engine.YtDlpArgs
import com.dzps.baixador.engine.YtDlpEngine
import kotlinx.coroutines.CancellationException
import java.io.File

/**
 * Faz um download em segundo plano (continua mesmo se o app for fechado), mostrando o
 * progresso numa notificação. No final copia o(s) arquivo(s) para Download/Baixador.
 */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "DownloadWorker"

        const val KEY_URL = "url"
        const val KEY_MODE = "mode"
        const val KEY_RESOLUTION = "resolution"
        const val KEY_KBPS = "kbps"
        const val KEY_H264 = "h264"
        const val KEY_TITLE = "title"

        const val KEY_PROGRESS = "progress"
        const val KEY_ETA = "eta"
        const val KEY_STAGE = "stage"
        const val KEY_ITEM = "item"
        const val KEY_ITEMS = "items"

        const val KEY_URIS = "uris"
        const val KEY_NAMES = "names"
        const val KEY_MIMES = "mimes"
        const val KEY_ERROR = "error"
        const val KEY_ERROR_RAW = "error_raw"

        private val VIDEO_EXTS = setOf("mp4", "webm", "mkv", "mov", "m4v")
        private val AUDIO_EXTS = setOf("mp3")
        private val ITEM_REGEX = Regex("""Downloading item (\d+) of (\d+)""")

        fun inputData(o: DownloadOptions, title: String): Data = workDataOf(
            KEY_URL to o.url,
            KEY_MODE to o.mode.name,
            KEY_RESOLUTION to (o.maxResolution ?: -1),
            KEY_KBPS to o.audioKbps,
            KEY_H264 to o.preferH264,
            KEY_TITLE to title,
        )
    }

    enum class Stage(val label: String) {
        STARTING("Preparando…"),
        DOWNLOADING_VIDEO("Baixando vídeo"),
        DOWNLOADING_AUDIO("Baixando áudio"),
        DOWNLOADING("Baixando"),
        MERGING("Juntando vídeo e áudio…"),
        CONVERTING("Convertendo para MP3…"),
        FINISHING("Finalizando…"),
        SAVING("Salvando em Download/${MediaSaver.FOLDER}…"),
    }

    private val notificationId = id.hashCode()
    private val title get() = inputData.getString(KEY_TITLE) ?: "Download"

    override suspend fun getForegroundInfo(): ForegroundInfo =
        foregroundInfo(Stage.STARTING.label, null)

    private fun foregroundInfo(text: String, percent: Int?): ForegroundInfo {
        val notification = Notifications.progress(
            applicationContext, title, text, percent,
            WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    override suspend fun doWork(): Result {
        val url = inputData.getString(KEY_URL) ?: return Result.failure(errorData("Link vazio", null))
        val mode = runCatching { Mode.valueOf(inputData.getString(KEY_MODE)!!) }.getOrDefault(Mode.VIDEO)
        val options = DownloadOptions(
            url = url,
            mode = mode,
            maxResolution = inputData.getInt(KEY_RESOLUTION, -1).takeIf { it > 0 },
            audioKbps = inputData.getInt(KEY_KBPS, 320),
            preferH264 = inputData.getBoolean(KEY_H264, true),
        )

        try {
            setForeground(getForegroundInfo())
        } catch (e: Exception) {
            // Android 12+ pode negar serviço em primeiro plano se o app estiver em segundo
            // plano. O download continua mesmo assim, só sem a notificação fixa.
            Log.w(TAG, "Sem serviço em primeiro plano", e)
        }
        setProgress(progressData(0f, -1, Stage.STARTING, 0, 0))

        val workDir = File(applicationContext.cacheDir, "downloads/$id")
        workDir.deleteRecursively()
        workDir.mkdirs()

        return try {
            YtDlpEngine.awaitReady()
            val args = YtDlpArgs.downloadArgs(
                options, workDir.absolutePath, CookieStore.cookiesFor(applicationContext, url)
            )
            val request = YtDlpEngine.newRequest(applicationContext, url, args)
            val tracker = ProgressTracker(mode)
            YtDlpEngine.execute(request, id.toString()) { progress, eta, line ->
                tracker.onLine(progress, eta, line)
            }

            setProgress(progressData(100f, 0, Stage.SAVING, tracker.item, tracker.items))
            updateNotification(Stage.SAVING.label, null)

            val wanted = if (mode == Mode.AUDIO) AUDIO_EXTS else VIDEO_EXTS
            val files = workDir.walkTopDown()
                .filter { it.isFile && it.extension.lowercase() in wanted }
                .sortedBy { it.name }
                .toList()
            if (files.isEmpty()) {
                throw EngineException("O download terminou mas nenhum arquivo foi gerado.")
            }
            val saved = files.map { MediaSaver.save(applicationContext, it) }

            val first = saved.first()
            val doneTitle = if (saved.size > 1) "$title (${saved.size} arquivos)" else first.displayName
            Notifications.showDone(applicationContext, notificationId + 1, doneTitle, first.uri, first.mimeType)

            Result.success(
                workDataOf(
                    KEY_URIS to saved.map { it.uri?.toString() ?: "" }.toTypedArray(),
                    KEY_NAMES to saved.map { it.displayName }.toTypedArray(),
                    KEY_MIMES to saved.map { it.mimeType }.toTypedArray(),
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: EngineException) {
            Log.w(TAG, "Download falhou: ${e.raw}", e)
            Notifications.showFailed(applicationContext, notificationId + 1, title, e.message ?: "")
            Result.failure(errorData(e.message, e.raw))
        } catch (e: Exception) {
            Log.e(TAG, "Download falhou", e)
            val msg = ErrorMessages.friendly(e.message)
            Notifications.showFailed(applicationContext, notificationId + 1, title, msg)
            Result.failure(errorData(msg, e.stackTraceToString()))
        } finally {
            workDir.deleteRecursively()
            // Garante que a notificação "em andamento" não fique presa depois do fim.
            NotificationManagerCompat.from(applicationContext).cancel(notificationId)
        }
    }

    private fun errorData(message: String?, raw: String?) = workDataOf(
        KEY_ERROR to (message ?: "Erro desconhecido"),
        KEY_ERROR_RAW to raw?.takeLast(4000),
    )

    private fun progressData(progress: Float, eta: Long, stage: Stage, item: Int, items: Int) = workDataOf(
        KEY_PROGRESS to progress,
        KEY_ETA to eta,
        KEY_STAGE to stage.name,
        KEY_ITEM to item,
        KEY_ITEMS to items,
    )

    private fun updateNotification(text: String, percent: Int?) {
        if (!Notifications.canPost(applicationContext)) return
        val n = Notifications.progress(
            applicationContext, title, text, percent,
            WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
        )
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(applicationContext).notify(notificationId, n)
    }

    /** Interpreta a saída do yt-dlp para saber em que etapa estamos. Roda na thread do processo. */
    private inner class ProgressTracker(private val mode: Mode) {
        var item = 0
        var items = 0
        private var part = 0
        private var stage = Stage.STARTING
        private var lastProgress = 0f
        private var lastEmit = 0L

        fun onLine(progress: Float, eta: Long, line: String) {
            val previous = stage
            ITEM_REGEX.find(line)?.let { m ->
                item = m.groupValues[1].toInt()
                items = m.groupValues[2].toInt()
                part = 0
            }
            when {
                line.startsWith("[download] Destination:") -> {
                    part++
                    lastProgress = 0f
                    stage = when {
                        mode == Mode.AUDIO -> Stage.DOWNLOADING
                        part <= 1 -> Stage.DOWNLOADING_VIDEO
                        else -> Stage.DOWNLOADING_AUDIO
                    }
                }
                line.startsWith("[Merger]") || line.startsWith("[VideoRemuxer]") ||
                    line.startsWith("[VideoConvertor]") -> stage = Stage.MERGING
                line.startsWith("[ExtractAudio]") -> stage = Stage.CONVERTING
                line.startsWith("[EmbedThumbnail]") || line.startsWith("[Metadata]") ||
                    line.startsWith("[ThumbnailsConvertor]") || line.startsWith("[FixupM3u8]") ||
                    line.startsWith("[FixupM4a]") -> stage = Stage.FINISHING
                stage == Stage.STARTING && line.startsWith("[download]") -> stage = Stage.DOWNLOADING
            }
            // A biblioteca repete o último percentual em toda linha; só confiamos nas linhas de progresso.
            if (progress >= 0f && line.startsWith("[download]") && line.contains('%')) lastProgress = progress

            val now = SystemClock.elapsedRealtime()
            if (stage == previous && now - lastEmit < 500) return
            lastEmit = now

            val downloading = stage in setOf(
                Stage.DOWNLOADING, Stage.DOWNLOADING_VIDEO, Stage.DOWNLOADING_AUDIO
            )
            val percent = if (downloading) lastProgress.toInt().coerceIn(0, 100) else null
            setProgressAsync(progressData(if (downloading) lastProgress else -1f, eta, stage, item, items))
            val prefix = if (items > 1) "[$item/$items] " else ""
            val text = if (percent != null) "$prefix${stage.label} · $percent%" else prefix + stage.label
            updateNotification(text, percent)
        }
    }
}
