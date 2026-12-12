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
import com.dzps.baixador.engine.ErrorKind
import com.dzps.baixador.engine.ErrorMessages
import com.dzps.baixador.engine.Mode
import com.dzps.baixador.engine.OutputParser
import com.dzps.baixador.engine.Platform
import com.dzps.baixador.engine.UrlUtils
import com.dzps.baixador.engine.YtDlpArgs
import com.dzps.baixador.engine.YtDlpEngine
import com.dzps.baixador.engine.formatBytes
import com.dzps.baixador.history.HistoryEntry
import com.dzps.baixador.history.HistoryStore
import com.dzps.baixador.history.SavedFile
import kotlinx.coroutines.CancellationException
import java.io.File

/**
 * Faz um download em segundo plano (continua mesmo se o app for fechado), mostrando o
 * progresso numa notificação. No final copia o(s) arquivo(s) para Download/Baixador e
 * registra o resultado no histórico.
 */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "DownloadWorker"

        const val KEY_URL = "url"
        const val KEY_MODE = "mode"
        const val KEY_RESOLUTION = "resolution"
        const val KEY_KBPS = "kbps"
        const val KEY_H264 = "h264"
        const val KEY_SECTION_START = "section_start"
        const val KEY_SECTION_END = "section_end"
        const val KEY_TITLE = "title"
        const val KEY_TITLE_PLACEHOLDER = "title_placeholder"
        const val KEY_QUALITY_LABEL = "quality_label"
        const val KEY_THUMB = "thumb"

        const val KEY_PROGRESS = "progress"
        const val KEY_ETA = "eta"
        const val KEY_SPEED = "speed"
        const val KEY_TOTAL = "total"
        const val KEY_STAGE = "stage"
        const val KEY_ITEM = "item"
        const val KEY_ITEMS = "items"
        const val KEY_FOUND_TITLE = "found_title"
        const val KEY_FOUND_THUMB = "found_thumb"

        private val VIDEO_EXTS = setOf("mp4", "webm", "mkv", "mov", "m4v")
        private val AUDIO_EXTS = setOf("mp3")
        private val ITEM_REGEX = Regex("""Downloading item (\d+) of (\d+)""")

        fun inputData(
            o: DownloadOptions,
            title: String,
            qualityLabel: String,
            thumbnail: String?,
            titleIsPlaceholder: Boolean = false,
        ): Data = workDataOf(
            KEY_URL to o.url,
            KEY_MODE to o.mode.name,
            KEY_RESOLUTION to (o.maxResolution ?: -1),
            KEY_KBPS to o.audioKbps,
            KEY_H264 to o.preferH264,
            KEY_SECTION_START to (o.sectionStart ?: -1L),
            KEY_SECTION_END to (o.sectionEnd ?: -1L),
            KEY_TITLE to title,
            KEY_TITLE_PLACEHOLDER to titleIsPlaceholder,
            KEY_QUALITY_LABEL to qualityLabel,
            KEY_THUMB to thumbnail,
        )
    }

    enum class Stage(val label: String) {
        STARTING("Preparando…"),
        DOWNLOADING_VIDEO("Baixando vídeo"),
        DOWNLOADING_AUDIO("Baixando áudio"),
        DOWNLOADING("Baixando"),
        DOWNLOADING_SECTION("Baixando o trecho…"),
        MERGING("Juntando vídeo e áudio…"),
        CONVERTING("Convertendo para MP3…"),
        FINISHING("Finalizando…"),
        SAVING("Salvando em Download/${MediaSaver.FOLDER}…"),
    }

    private val notificationId = id.hashCode()
    private val cancelIntent by lazy { WorkManager.getInstance(applicationContext).createCancelPendingIntent(id) }

    @Volatile private var title: String = inputData.getString(KEY_TITLE) ?: "Download"
    @Volatile private var thumbnail: String? = inputData.getString(KEY_THUMB)

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = Notifications.progress(applicationContext, title, Stage.STARTING.label, null, cancelIntent)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    override suspend fun doWork(): Result {
        val url = inputData.getString(KEY_URL) ?: return Result.failure()
        val mode = runCatching { Mode.valueOf(inputData.getString(KEY_MODE)!!) }.getOrDefault(Mode.VIDEO)
        val options = DownloadOptions(
            url = url,
            mode = mode,
            maxResolution = inputData.getInt(KEY_RESOLUTION, -1).takeIf { it > 0 },
            audioKbps = inputData.getInt(KEY_KBPS, 320),
            preferH264 = inputData.getBoolean(KEY_H264, true),
            sectionStart = inputData.getLong(KEY_SECTION_START, -1).takeIf { it >= 0 },
            sectionEnd = inputData.getLong(KEY_SECTION_END, -1).takeIf { it >= 0 },
        )
        val titleIsPlaceholder = inputData.getBoolean(KEY_TITLE_PLACEHOLDER, false)
        val qualityLabel = inputData.getString(KEY_QUALITY_LABEL) ?: ""

        try {
            setForeground(getForegroundInfo())
        } catch (e: Exception) {
            // Android 12+ pode negar serviço em primeiro plano se o app estiver em segundo
            // plano. O download continua mesmo assim, só sem a notificação fixa.
            Log.w(TAG, "Sem serviço em primeiro plano", e)
        }
        val tracker = ProgressTracker(options, titleIsPlaceholder)
        setProgress(tracker.data(Stage.STARTING, -1f))

        val workDir = File(applicationContext.cacheDir, "downloads/$id")
        workDir.deleteRecursively()
        workDir.mkdirs()

        fun historyEntry(success: Boolean) = HistoryEntry(
            id = id.toString(),
            url = url,
            title = title,
            mode = mode,
            qualityLabel = qualityLabel,
            thumbnail = thumbnail,
            finishedAt = System.currentTimeMillis(),
            success = success,
            resolution = options.maxResolution,
            audioKbps = options.audioKbps,
            preferH264 = options.preferH264,
            sectionStart = options.sectionStart,
            sectionEnd = options.sectionEnd,
        )

        return try {
            YtDlpEngine.awaitReady()
            val args = YtDlpArgs.downloadArgs(
                options, workDir.absolutePath, CookieStore.cookiesFor(applicationContext, url)
            )
            val request = YtDlpEngine.newRequest(applicationContext, url, args)
            YtDlpEngine.execute(request, id.toString()) { _, eta, line -> tracker.onLine(eta, line) }

            setProgress(tracker.data(Stage.SAVING, -1f))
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
            if (titleIsPlaceholder && title == inputData.getString(KEY_TITLE)) {
                // Não vimos o título na saída do yt-dlp: usa o nome do arquivo.
                title = OutputParser.titleAndId(files.first().name).first.ifBlank { title }
            }

            HistoryStore.add(
                applicationContext,
                historyEntry(success = true).copy(
                    files = saved.map { SavedFile(it.uri?.toString(), it.displayName, it.mimeType) }
                ),
            )
            val first = saved.first()
            val doneTitle = if (saved.size > 1) "$title (${saved.size} arquivos)" else first.displayName
            Notifications.showDone(applicationContext, notificationId + 1, doneTitle, first.uri, first.mimeType)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val (message, raw, kind) = when (e) {
                is EngineException -> Triple(e.message ?: "Erro", e.raw, e.kind)
                else -> ErrorMessages.classify(e.message).let { Triple(it.message, e.stackTraceToString(), it.kind) }
            }
            Log.w(TAG, "Download falhou: $raw", e)
            HistoryStore.add(
                applicationContext,
                historyEntry(success = false).copy(
                    error = message,
                    errorDetails = raw?.takeLast(4000),
                    errorKind = kind.takeIf { it != ErrorKind.OTHER },
                ),
            )
            Notifications.showFailed(applicationContext, notificationId + 1, title, message)
            Result.failure()
        } finally {
            workDir.deleteRecursively()
            // Garante que a notificação "em andamento" não fique presa depois do fim.
            NotificationManagerCompat.from(applicationContext).cancel(notificationId)
        }
    }

    private fun updateNotification(text: String, percent: Int?) {
        if (!Notifications.canPost(applicationContext)) return
        val n = Notifications.progress(applicationContext, title, text, percent, cancelIntent)
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(applicationContext).notify(notificationId, n)
    }

    /** Interpreta a saída do yt-dlp para saber em que etapa estamos. Roda na thread do processo. */
    private inner class ProgressTracker(
        private val options: DownloadOptions,
        private val titleIsPlaceholder: Boolean,
    ) {
        private var item = 0
        private var items = 0
        private var part = 0
        private var stage = Stage.STARTING
        private var percent = -1f
        private var eta = -1L
        private var speed = -1L
        private var total = -1L
        private var lastEmit = 0L
        private var foundTitle: String? = null

        fun data(stage: Stage, progress: Float) = workDataOf(
            KEY_PROGRESS to progress,
            KEY_ETA to eta,
            KEY_SPEED to speed,
            KEY_TOTAL to total,
            KEY_STAGE to stage.name,
            KEY_ITEM to item,
            KEY_ITEMS to items,
            KEY_FOUND_TITLE to foundTitle,
            KEY_FOUND_THUMB to thumbnail,
        )

        fun onLine(libEta: Long, line: String) {
            val previous = stage
            ITEM_REGEX.find(line)?.let { m ->
                item = m.groupValues[1].toInt()
                items = m.groupValues[2].toInt()
                part = 0
            }
            OutputParser.destination(line)?.let { path ->
                part++
                percent = 0f
                speed = -1
                total = -1
                stage = when {
                    options.hasSection -> Stage.DOWNLOADING_SECTION
                    options.mode == Mode.AUDIO -> Stage.DOWNLOADING
                    part <= 1 -> Stage.DOWNLOADING_VIDEO
                    else -> Stage.DOWNLOADING_AUDIO
                }
                if (titleIsPlaceholder && foundTitle == null) discoverTitle(path)
            }
            when {
                line.startsWith("[Merger]") || line.startsWith("[VideoRemuxer]") ||
                    line.startsWith("[VideoConvertor]") -> stage = Stage.MERGING
                line.startsWith("[ExtractAudio]") -> stage = Stage.CONVERTING
                line.startsWith("[EmbedThumbnail]") || line.startsWith("[Metadata]") ||
                    line.startsWith("[ThumbnailsConvertor]") || line.startsWith("[FixupM3u8]") ||
                    line.startsWith("[FixupM4a]") || line.startsWith("[ModifyChapters]") -> stage = Stage.FINISHING
                stage == Stage.STARTING && line.startsWith("[download]") -> stage = Stage.DOWNLOADING
            }
            OutputParser.parseProgress(line)?.let { p ->
                percent = p.percent
                p.totalBytes?.let { total = it }
                speed = p.speedBytesPerSecond ?: -1
                eta = p.etaSeconds ?: libEta
            }

            val now = SystemClock.elapsedRealtime()
            if (stage == previous && now - lastEmit < 500) return
            lastEmit = now

            val measurable = stage in setOf(Stage.DOWNLOADING, Stage.DOWNLOADING_VIDEO, Stage.DOWNLOADING_AUDIO)
            val pct = if (measurable && percent >= 0f) percent else -1f
            setProgressAsync(data(stage, pct))

            val prefix = if (items > 1) "[$item/$items] " else ""
            val details = buildList {
                if (pct >= 0f) add("${pct.toInt()}%")
                if (measurable && speed > 0) add("${speed.formatBytes()}/s")
                if (measurable && total > 0) add("de ${total.formatBytes()}")
            }.joinToString(" · ")
            val text = prefix + stage.label + if (details.isNotEmpty()) " · $details" else ""
            updateNotification(text, if (pct >= 0f) pct.toInt().coerceIn(0, 100) else null)
        }

        private fun discoverTitle(path: String) {
            val (t, videoId) = OutputParser.titleAndId(path)
            if (t.isNotBlank()) {
                foundTitle = t
                title = t
            }
            if (thumbnail == null && videoId != null &&
                UrlUtils.platformOf(options.url) == Platform.YOUTUBE
            ) {
                thumbnail = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
            }
        }
    }
}
