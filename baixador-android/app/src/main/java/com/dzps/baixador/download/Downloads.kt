package com.dzps.baixador.download

import android.content.Context
import android.net.Uri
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

data class DownloadItem(
    val id: UUID,
    val url: String?,
    val title: String,
    val mode: Mode,
    val qualityLabel: String,
    val thumbnail: String?,
    val createdAt: Long,
    val status: Status,
    /** 0..100, ou null quando não dá para medir (juntando, convertendo…). */
    val progress: Float?,
    val etaSeconds: Long,
    val stage: DownloadWorker.Stage?,
    val item: Int,
    val items: Int,
    val files: List<SavedFile>,
    val error: String?,
    val errorDetails: String?,
) {
    enum class Status { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

    data class SavedFile(val uri: Uri?, val name: String, val mimeType: String)

    val isActive get() = status == Status.QUEUED || status == Status.RUNNING
}

/** Fila de downloads (WorkManager). As infos de exibição vão nas tags do trabalho. */
object Downloads {
    private const val TAG_ALL = "baixador-download"
    private const val P_TITLE = "title:"
    private const val P_MODE = "mode:"
    private const val P_QUALITY = "quality:"
    private const val P_THUMB = "thumb:"
    private const val P_TIME = "time:"
    private const val P_URL = "url:"

    fun enqueue(
        context: Context,
        options: DownloadOptions,
        title: String,
        qualityLabel: String,
        thumbnail: String?,
    ): UUID {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(DownloadWorker.inputData(options, title))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(TAG_ALL)
            .addTag(P_TITLE + title.take(300))
            .addTag(P_MODE + options.mode.name)
            .addTag(P_QUALITY + qualityLabel)
            .addTag(P_TIME + System.currentTimeMillis())
            .apply { if (options.url.length < 2000) addTag(P_URL + options.url) }
            .apply { if (thumbnail != null && thumbnail.length < 2000) addTag(P_THUMB + thumbnail) }
            .build()
        WorkManager.getInstance(context).enqueue(request)
        return request.id
    }

    fun cancel(context: Context, id: UUID) {
        WorkManager.getInstance(context).cancelWorkById(id)
    }

    /** Remove da lista os downloads que já terminaram (os arquivos continuam salvos). */
    fun clearFinished(context: Context) {
        WorkManager.getInstance(context).pruneWork()
    }

    fun observe(context: Context): Flow<List<DownloadItem>> =
        WorkManager.getInstance(context).getWorkInfosByTagFlow(TAG_ALL).map { infos ->
            infos.map { it.toItem() }.sortedByDescending { it.createdAt }
        }

    private fun WorkInfo.tag(prefix: String): String? =
        tags.firstOrNull { it.startsWith(prefix) }?.removePrefix(prefix)

    private fun WorkInfo.toItem(): DownloadItem {
        val status = when (state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> DownloadItem.Status.QUEUED
            WorkInfo.State.RUNNING -> DownloadItem.Status.RUNNING
            WorkInfo.State.SUCCEEDED -> DownloadItem.Status.DONE
            WorkInfo.State.FAILED -> DownloadItem.Status.FAILED
            WorkInfo.State.CANCELLED -> DownloadItem.Status.CANCELLED
        }
        val p = progress
        val rawProgress = p.getFloat(DownloadWorker.KEY_PROGRESS, -1f)
        val stage = p.getString(DownloadWorker.KEY_STAGE)
            ?.let { s -> runCatching { DownloadWorker.Stage.valueOf(s) }.getOrNull() }

        val uris = outputData.getStringArray(DownloadWorker.KEY_URIS).orEmpty()
        val names = outputData.getStringArray(DownloadWorker.KEY_NAMES).orEmpty()
        val mimes = outputData.getStringArray(DownloadWorker.KEY_MIMES).orEmpty()
        val files = names.indices.map { i ->
            DownloadItem.SavedFile(
                uri = uris.getOrNull(i)?.takeIf { it.isNotEmpty() }?.let(Uri::parse),
                name = names[i],
                mimeType = mimes.getOrNull(i) ?: "*/*",
            )
        }

        return DownloadItem(
            id = id,
            url = tag(P_URL),
            title = tag(P_TITLE) ?: "Download",
            mode = tag(P_MODE)?.let { runCatching { Mode.valueOf(it) }.getOrNull() } ?: Mode.VIDEO,
            qualityLabel = tag(P_QUALITY) ?: "",
            thumbnail = tag(P_THUMB),
            createdAt = tag(P_TIME)?.toLongOrNull() ?: 0L,
            status = status,
            progress = rawProgress.takeIf { it >= 0f },
            etaSeconds = p.getLong(DownloadWorker.KEY_ETA, -1),
            stage = stage,
            item = p.getInt(DownloadWorker.KEY_ITEM, 0),
            items = p.getInt(DownloadWorker.KEY_ITEMS, 0),
            files = files,
            error = outputData.getString(DownloadWorker.KEY_ERROR),
            errorDetails = outputData.getString(DownloadWorker.KEY_ERROR_RAW),
        )
    }
}
