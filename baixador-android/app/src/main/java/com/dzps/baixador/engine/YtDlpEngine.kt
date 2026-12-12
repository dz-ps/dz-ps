package com.dzps.baixador.engine

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class EngineState(
    val phase: Phase = Phase.INITIALIZING,
    val error: String? = null,
    val version: String? = null,
    val updating: Boolean = false,
) {
    enum class Phase { INITIALIZING, READY, FAILED }
}

sealed interface UpdateResult {
    data class Updated(val version: String?) : UpdateResult
    data class AlreadyUpToDate(val version: String?) : UpdateResult
    data object Busy : UpdateResult
    data class Failed(val message: String) : UpdateResult
}

class EngineException(
    message: String,
    val raw: String? = null,
    val kind: ErrorKind = ErrorKind.OTHER,
) : Exception(message)

/**
 * Envolve o yt-dlp (rodando num Python embutido) e o ffmpeg.
 *
 * - A inicialização descompacta o Python na primeira execução (alguns segundos), por isso
 *   é feita em segundo plano e todo mundo espera por [awaitReady].
 * - Atualizar o yt-dlp troca o arquivo do programa; para não fazer isso no meio de um
 *   download, os downloads seguram um "read lock" e a atualização precisa do "write lock".
 */
object YtDlpEngine {

    private const val TAG = "YtDlpEngine"
    private const val PREFS = "engine"
    private const val KEY_LAST_UPDATE_CHECK = "last_update_check"
    private const val AUTO_UPDATE_INTERVAL_MS = 24L * 60 * 60 * 1000

    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private val lock = ReentrantReadWriteLock()
    @Volatile private var started = false

    fun start(context: Context, scope: CoroutineScope) {
        if (started) return
        started = true
        val app = context.applicationContext
        scope.launch(Dispatchers.IO) {
            try {
                YoutubeDL.init(app)
                FFmpeg.init(app)
                _state.update { it.copy(phase = EngineState.Phase.READY, error = null) }
            } catch (t: Throwable) {
                Log.e(TAG, "Falha ao iniciar o yt-dlp", t)
                _state.update {
                    it.copy(phase = EngineState.Phase.FAILED, error = t.message ?: t.toString())
                }
                return@launch
            }
            refreshVersion(app)
            if (Settings.autoUpdate(app)) maybeAutoUpdate(app)
        }
    }

    suspend fun awaitReady() {
        val s = state.first { it.phase != EngineState.Phase.INITIALIZING }
        if (s.phase == EngineState.Phase.FAILED) {
            throw EngineException("Não foi possível iniciar o motor de download: ${s.error}")
        }
    }

    private fun cacheDir(context: Context) =
        File(context.cacheDir, "yt-dlp-cache").apply { mkdirs() }

    fun newRequest(context: Context, url: String, args: List<String>): YoutubeDLRequest =
        YoutubeDLRequest(url)
            .addOption("--cache-dir", cacheDir(context).absolutePath)
            .addCommands(args)

    suspend fun fetchInfo(context: Context, url: String): MediaInfo {
        awaitReady()
        val request = newRequest(context, url, YtDlpArgs.infoArgs(CookieStore.cookiesFor(context, url)))
        val response = execute(request, "info-" + UUID.randomUUID(), null)
        return try {
            MediaInfoParser.parse(response.out, url)
        } catch (e: Exception) {
            throw EngineException("Não consegui ler as informações desse link.", response.err)
        }
    }

    /**
     * Roda o yt-dlp numa thread própria. Se a corrotina for cancelada (usuário tocou em
     * Cancelar), o processo é encerrado na hora.
     */
    suspend fun execute(
        request: YoutubeDLRequest,
        processId: String,
        onProgress: ((progress: Float, etaSeconds: Long, line: String) -> Unit)?,
    ): YoutubeDLResponse = suspendCancellableCoroutine { cont ->
        val worker = thread(name = "yt-dlp-$processId", isDaemon = true) {
            val result = runCatching {
                lock.readLock().withLock {
                    YoutubeDL.execute(request, processId, onProgress)
                }
            }
            result.fold(
                onSuccess = { cont.resume(it) },
                onFailure = { e ->
                    val mapped = when (e) {
                        is YoutubeDLException -> ErrorMessages.classify(e.message).let { f ->
                            EngineException(f.message, e.message, f.kind)
                        }
                        is YoutubeDL.CanceledException -> kotlinx.coroutines.CancellationException("Cancelado")
                        else -> e
                    }
                    cont.resumeWithException(mapped)
                },
            )
        }
        cont.invokeOnCancellation {
            YoutubeDL.destroyProcessById(processId)
            worker.interrupt()
        }
    }

    suspend fun update(context: Context): UpdateResult = withContext(Dispatchers.IO) {
        awaitReady()
        val app = context.applicationContext
        if (!lock.writeLock().tryLock()) return@withContext UpdateResult.Busy
        _state.update { it.copy(updating = true) }
        try {
            val channel = if (Settings.nightly(app)) YoutubeDL.UpdateChannel.NIGHTLY
            else YoutubeDL.UpdateChannel.STABLE
            val status = YoutubeDL.updateYoutubeDL(app, channel)
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit { putLong(KEY_LAST_UPDATE_CHECK, System.currentTimeMillis()) }
            val version = YoutubeDL.version(app) ?: YoutubeDL.versionName(app)
            _state.update { it.copy(version = version ?: it.version) }
            if (status == YoutubeDL.UpdateStatus.DONE) UpdateResult.Updated(version)
            else UpdateResult.AlreadyUpToDate(version ?: _state.value.version)
        } catch (t: Throwable) {
            Log.w(TAG, "Falha ao atualizar o yt-dlp", t)
            UpdateResult.Failed(t.message ?: t.toString())
        } finally {
            lock.writeLock().unlock()
            _state.update { it.copy(updating = false) }
        }
    }

    private suspend fun maybeAutoUpdate(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)
        if (System.currentTimeMillis() - last < AUTO_UPDATE_INTERVAL_MS) return
        when (val r = update(context)) {
            is UpdateResult.Updated -> Log.i(TAG, "yt-dlp atualizado para ${r.version}")
            else -> Log.i(TAG, "Atualização automática: $r")
        }
    }

    private suspend fun refreshVersion(context: Context) {
        val saved = YoutubeDL.version(context) ?: YoutubeDL.versionName(context)
        if (saved != null) {
            _state.update { it.copy(version = saved) }
            return
        }
        // Versão que veio embutida no app: pergunta ao próprio yt-dlp.
        runCatching {
            val req = YoutubeDLRequest(emptyList<String>()).addOption("--version")
            execute(req, "version-" + UUID.randomUUID(), null).out.trim().lines().lastOrNull()
        }.getOrNull()?.takeIf { it.isNotBlank() }?.let { v ->
            _state.update { it.copy(version = v) }
        }
    }
}
