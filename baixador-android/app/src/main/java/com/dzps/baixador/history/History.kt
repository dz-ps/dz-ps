package com.dzps.baixador.history

import android.content.Context
import android.util.Log
import com.dzps.baixador.engine.DownloadOptions
import com.dzps.baixador.engine.ErrorKind
import com.dzps.baixador.engine.Mode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SavedFile(val uri: String?, val name: String, val mimeType: String)

/** Um download que terminou (com sucesso ou erro). Guardado em JSON no armazenamento do app. */
data class HistoryEntry(
    val id: String,
    val url: String,
    val title: String,
    val mode: Mode,
    val qualityLabel: String,
    val thumbnail: String?,
    val finishedAt: Long,
    val success: Boolean,
    val files: List<SavedFile> = emptyList(),
    val error: String? = null,
    val errorDetails: String? = null,
    val errorKind: ErrorKind? = null,
    val resolution: Int? = null,
    val audioKbps: Int = 320,
    val preferH264: Boolean = true,
    val sectionStart: Long? = null,
    val sectionEnd: Long? = null,
) {
    fun toOptions() = DownloadOptions(
        url = url,
        mode = mode,
        maxResolution = resolution,
        audioKbps = audioKbps,
        preferH264 = preferH264,
        sectionStart = sectionStart,
        sectionEnd = sectionEnd,
    )
}

object HistoryJson {

    fun encode(entries: List<HistoryEntry>): String = JSONArray().apply {
        entries.forEach { put(toJson(it)) }
    }.toString()

    fun decode(text: String): List<HistoryEntry> {
        val arr = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { runCatching { fromJson(it) }.getOrNull() }
        }
    }

    private fun toJson(e: HistoryEntry) = JSONObject().apply {
        put("id", e.id)
        put("url", e.url)
        put("title", e.title)
        put("mode", e.mode.name)
        put("quality", e.qualityLabel)
        e.thumbnail?.let { put("thumb", it) }
        put("at", e.finishedAt)
        put("ok", e.success)
        put("files", JSONArray().apply {
            e.files.forEach { f ->
                put(JSONObject().apply {
                    f.uri?.let { put("uri", it) }
                    put("name", f.name)
                    put("mime", f.mimeType)
                })
            }
        })
        e.error?.let { put("error", it) }
        e.errorDetails?.let { put("details", it) }
        e.errorKind?.let { put("kind", it.name) }
        e.resolution?.let { put("res", it) }
        put("kbps", e.audioKbps)
        put("h264", e.preferH264)
        e.sectionStart?.let { put("from", it) }
        e.sectionEnd?.let { put("to", it) }
    }

    private fun JSONObject.str(key: String): String? =
        if (has(key) && !isNull(key)) getString(key) else null

    private fun JSONObject.long(key: String): Long? = if (has(key) && !isNull(key)) getLong(key) else null

    private fun fromJson(o: JSONObject): HistoryEntry {
        val files = o.optJSONArray("files")
        return HistoryEntry(
            id = o.getString("id"),
            url = o.getString("url"),
            title = o.getString("title"),
            mode = runCatching { Mode.valueOf(o.getString("mode")) }.getOrDefault(Mode.VIDEO),
            qualityLabel = o.optString("quality"),
            thumbnail = o.str("thumb"),
            finishedAt = o.optLong("at"),
            success = o.optBoolean("ok"),
            files = if (files == null) emptyList() else (0 until files.length()).map { i ->
                val f = files.getJSONObject(i)
                SavedFile(f.str("uri"), f.getString("name"), f.optString("mime", "*/*"))
            },
            error = o.str("error"),
            errorDetails = o.str("details"),
            errorKind = o.str("kind")?.let { k -> runCatching { ErrorKind.valueOf(k) }.getOrNull() },
            resolution = o.long("res")?.toInt(),
            audioKbps = o.optInt("kbps", 320),
            preferH264 = o.optBoolean("h264", true),
            sectionStart = o.long("from"),
            sectionEnd = o.long("to"),
        )
    }
}

/** Histórico de downloads, persistido em arquivo e observável pela tela. */
object HistoryStore {
    private const val TAG = "HistoryStore"
    private const val FILE = "history.json"
    private const val MAX_ENTRIES = 500

    private val _entries = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val entries: StateFlow<List<HistoryEntry>> = _entries.asStateFlow()

    private val mutex = Mutex()
    @Volatile private var loaded = false

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    suspend fun load(context: Context) = mutex.withLock { loadLocked(context) }

    private suspend fun loadLocked(context: Context) {
        if (loaded) return
        val list = withContext(Dispatchers.IO) {
            runCatching { file(context).takeIf { it.exists() }?.readText() }.getOrNull()
        }?.let(HistoryJson::decode).orEmpty()
        _entries.value = list.sortedByDescending { it.finishedAt }
        loaded = true
    }

    private suspend fun update(context: Context, change: (List<HistoryEntry>) -> List<HistoryEntry>) =
        mutex.withLock {
            loadLocked(context)
            val updated = change(_entries.value).sortedByDescending { it.finishedAt }.take(MAX_ENTRIES)
            _entries.value = updated
            withContext(Dispatchers.IO) {
                runCatching {
                    val f = file(context)
                    val tmp = File(f.parentFile, "$FILE.tmp")
                    tmp.writeText(HistoryJson.encode(updated))
                    if (!tmp.renameTo(f)) {
                        f.writeText(HistoryJson.encode(updated))
                        tmp.delete()
                    }
                }.onFailure { Log.w(TAG, "Falha ao salvar histórico", it) }
            }
        }

    suspend fun add(context: Context, entry: HistoryEntry) =
        update(context) { list -> listOf(entry) + list.filterNot { it.id == entry.id } }

    suspend fun remove(context: Context, id: String) =
        update(context) { list -> list.filterNot { it.id == id } }

    suspend fun clear(context: Context) = update(context) { emptyList() }
}
