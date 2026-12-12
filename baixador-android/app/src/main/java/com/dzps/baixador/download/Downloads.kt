package com.dzps.baixador.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.dzps.baixador.engine.DownloadOptions
import com.dzps.baixador.engine.Mode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/** Um download na fila ou em andamento. Os que terminaram vão para o histórico. */
data class DownloadItem(
    val id: UUID,
    val title: String,
    val mode: Mode,
    val qualityLabel: String,
    val thumbnail: String?,
    val createdAt: Long,
    val running: Boolean,
    /** 0..100, ou null quando não dá para medir (juntando, convertendo, trecho…). */
    val progress: Float?,
    val etaSeconds: Long,
    val speedBytesPerSecond: Long?,
    val totalBytes: Long?,
    val stage: DownloadWorker.Stage?,
    val item: Int,
    val items: Int,
)

/** Fila de downloads (WorkManager). As infos de exibição vão nas tags do trabalho. */
object Downloads {
    private const val TAG_ALL = "baixador-download"
    private const val P_TITLE = "title:"
    private const val P_MODE = "mode:"
    private const val P_QUALITY = "quality:"
    private const val P_THUMB = "thumb:"
    private const val P_TIME = "time:"

    fun enqueue(
        context: Context,
        options: DownloadOptions,
        title: String,
        qualityLabel: String,
        thumbnail: String?,
        titleIsPlaceholder: Boolean = false,
    ): UUID {
        val thumb = thumbnail?.takeIf { it.length < 2000 }
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(DownloadWorker.inputData(options, title, qualityLabel, thumb, titleIsPlaceholder))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(TAG_ALL)
            .addTag(P_TITLE + title.take(300))
            .addTag(P_MODE + options.mode.name)
            .addTag(P_QUALITY + qualityLabel)
            .addTag(P_TIME + System.currentTimeMillis())
            .apply { if (thumb != null) addTag(P_THUMB + thumb) }
            .build()
        WorkManager.getInstance(context).enqueue(request)
        return request.id
    }

    fun cancel(context: Context, id: UUID) {
        WorkManager.getInstance(context).cancelWorkById(id)
    }

    /** Apaga do banco do WorkManager os trabalhos já terminados (o histórico fica em outro lugar). */
    fun prune(context: Context) {
        WorkManager.getInstance(context).pruneWork()
    }

    fun observeActive(context: Context): Flow<List<DownloadItem>> =
        WorkManager.getInstance(context).getWorkInfosByTagFlow(TAG_ALL).map { infos ->
            infos.filter { !it.state.isFinished }
                .map { it.toItem() }
                .sortedByDescending { it.createdAt }
        }

    private fun WorkInfo.tag(prefix: String): String? =
        tags.firstOrNull { it.startsWith(prefix) }?.removePrefix(prefix)

    private fun WorkInfo.toItem(): DownloadItem {
        val p = progress
        val stage = p.getString(DownloadWorker.KEY_STAGE)
            ?.let { s -> runCatching { DownloadWorker.Stage.valueOf(s) }.getOrNull() }
        return DownloadItem(
            id = id,
            title = p.getString(DownloadWorker.KEY_FOUND_TITLE) ?: tag(P_TITLE) ?: "Download",
            mode = tag(P_MODE)?.let { runCatching { Mode.valueOf(it) }.getOrNull() } ?: Mode.VIDEO,
            qualityLabel = tag(P_QUALITY) ?: "",
            thumbnail = p.getString(DownloadWorker.KEY_FOUND_THUMB) ?: tag(P_THUMB),
            createdAt = tag(P_TIME)?.toLongOrNull() ?: 0L,
            running = state == WorkInfo.State.RUNNING,
            progress = p.getFloat(DownloadWorker.KEY_PROGRESS, -1f).takeIf { it >= 0f },
            etaSeconds = p.getLong(DownloadWorker.KEY_ETA, -1),
            speedBytesPerSecond = p.getLong(DownloadWorker.KEY_SPEED, -1).takeIf { it > 0 },
            totalBytes = p.getLong(DownloadWorker.KEY_TOTAL, -1).takeIf { it > 0 },
            stage = stage,
            item = p.getInt(DownloadWorker.KEY_ITEM, 0),
            items = p.getInt(DownloadWorker.KEY_ITEMS, 0),
        )
    }
}
