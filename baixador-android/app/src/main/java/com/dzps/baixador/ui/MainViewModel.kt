package com.dzps.baixador.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dzps.baixador.download.DownloadItem
import com.dzps.baixador.download.Downloads
import com.dzps.baixador.engine.CookieStore
import com.dzps.baixador.engine.DownloadOptions
import com.dzps.baixador.engine.EngineException
import com.dzps.baixador.engine.EngineState
import com.dzps.baixador.engine.ErrorKind
import com.dzps.baixador.engine.ErrorMessages
import com.dzps.baixador.engine.MediaInfo
import com.dzps.baixador.engine.Mode
import com.dzps.baixador.engine.Settings
import com.dzps.baixador.engine.SizeEstimator
import com.dzps.baixador.engine.TimeInput
import com.dzps.baixador.engine.UpdateResult
import com.dzps.baixador.engine.UrlUtils
import com.dzps.baixador.engine.YtDlpEngine
import com.dzps.baixador.engine.formatBytes
import com.dzps.baixador.engine.formatDuration
import com.dzps.baixador.engine.pickResolution
import com.dzps.baixador.engine.resolutionLabel
import com.dzps.baixador.history.HistoryEntry
import com.dzps.baixador.history.HistoryStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class SectionInput(
    val enabled: Boolean = false,
    val startText: String = "",
    val endText: String = "",
) {
    /** Segundos de início/fim, ou um erro de validação para mostrar. */
    fun parse(durationSeconds: Long?): Triple<Long?, Long?, String?> {
        if (!enabled) return Triple(null, null, null)
        val start = TimeInput.parseSeconds(startText)
        val end = TimeInput.parseSeconds(endText)
        return when {
            start == -1L -> Triple(null, null, "Início inválido. Use 1:30 ou 90.")
            end == -1L -> Triple(null, null, "Fim inválido. Use 2:45 ou 165.")
            start == null && end == null -> Triple(null, null, "Preencha o início e/ou o fim do trecho.")
            start != null && end != null && end <= start -> Triple(null, null, "O fim precisa ser depois do início.")
            durationSeconds != null && start != null && start >= durationSeconds ->
                Triple(null, null, "O início passa do fim do vídeo (${durationSeconds.formatDuration()}).")
            else -> Triple(
                start?.takeIf { it > 0 },
                end?.takeIf { durationSeconds == null || it < durationSeconds },
                null,
            )
        }
    }
}

data class MainUiState(
    val url: String = "",
    val loadingInfo: Boolean = false,
    val info: MediaInfo? = null,
    val error: String? = null,
    val errorDetails: String? = null,
    val errorKind: ErrorKind? = null,
    val mode: Mode = Mode.VIDEO,
    /** null = melhor disponível */
    val resolution: Int? = null,
    val audioKbps: Int = 320,
    val preferH264: Boolean = true,
    val defaultResolution: Int? = 1080,
    val instagramLoggedIn: Boolean = false,
    val section: SectionInput = SectionInput(),
    /** Link do YouTube/Instagram encontrado na área de transferência. */
    val clipboardSuggestion: String? = null,
) {
    val resolutionOptions: List<Int> get() = info?.resolutions?.take(7).orEmpty()

    val sectionParsed get() = section.parse(info?.durationSeconds)

    val qualityLabel: String
        get() = buildString {
            append(
                when (mode) {
                    Mode.VIDEO -> resolution?.let { "${it}p" } ?: "Melhor qualidade"
                    Mode.AUDIO -> "$audioKbps kbps"
                }
            )
            val (s, e, err) = sectionParsed
            if (section.enabled && err == null) {
                append(" · trecho ")
                append(s?.formatDuration() ?: "início")
                append("–")
                append(e?.formatDuration() ?: "fim")
            }
        }

    /** Tamanho estimado para uma resolução (null = melhor). */
    fun estimateVideo(res: Int?): Long? {
        val i = info ?: return null
        val (s, e, _) = sectionParsed
        return SizeEstimator.forSection(
            SizeEstimator.video(i, res, preferH264), i.durationSeconds, s, e,
        )
    }

    fun estimateAudio(kbps: Int): Long? {
        val i = info ?: return null
        val (s, e, _) = sectionParsed
        return SizeEstimator.forSection(SizeEstimator.mp3(i.durationSeconds, kbps), i.durationSeconds, s, e)
    }

    val estimatedSize: Long?
        get() = if (info?.itemCount != 1) null else when (mode) {
            Mode.VIDEO -> estimateVideo(resolution)
            Mode.AUDIO -> estimateAudio(audioKbps)
        }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val context get() = getApplication<Application>()

    private val _state = MutableStateFlow(
        MainUiState(
            mode = Settings.mode(app),
            audioKbps = Settings.audioKbps(app),
            preferH264 = Settings.preferH264(app),
            defaultResolution = Settings.defaultResolution(app),
            instagramLoggedIn = CookieStore.isInstagramLoggedIn(app),
        )
    )
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    val engine: StateFlow<EngineState> = YtDlpEngine.state

    val history: StateFlow<List<HistoryEntry>> = HistoryStore.entries

    /** Downloads em andamento (os que já estão no histórico saem da lista). */
    val active: StateFlow<List<DownloadItem>> =
        combine(Downloads.observeActive(app), HistoryStore.entries) { running, done ->
            val doneIds = done.mapTo(HashSet()) { it.id }
            running.filterNot { it.id.toString() in doneIds }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var fetchJob: Job? = null

    init {
        viewModelScope.launch { HistoryStore.load(app) }
    }

    /** Recarrega o que pode ter mudado na tela de Configurações. */
    fun reloadSettings() {
        _state.update {
            it.copy(
                preferH264 = Settings.preferH264(context),
                audioKbps = Settings.audioKbps(context),
                defaultResolution = Settings.defaultResolution(context),
                instagramLoggedIn = CookieStore.isInstagramLoggedIn(context),
            )
        }
    }

    fun onUrlChange(value: String) {
        _state.update {
            if (value.trim() == it.url.trim()) it.copy(url = value)
            else it.copy(url = value, info = null, error = null, errorDetails = null, errorKind = null)
        }
    }

    /** Link recebido pelo botão "Compartilhar" de outro app. */
    fun onSharedText(text: String?) {
        val url = UrlUtils.extractUrl(text) ?: run {
            _messages.tryEmit("Não encontrei nenhum link no que foi compartilhado.")
            return
        }
        _state.update { it.copy(url = url, info = null, error = null, clipboardSuggestion = null) }
        fetchInfo()
    }

    fun onClipboardLink(url: String) {
        val s = _state.value
        if (url == s.url.trim() || url == s.info?.url) return
        _state.update { it.copy(clipboardSuggestion = url) }
    }

    fun acceptClipboard() {
        val url = _state.value.clipboardSuggestion ?: return
        _state.update { it.copy(url = url, clipboardSuggestion = null, info = null, error = null) }
        fetchInfo()
    }

    fun dismissClipboard() = _state.update { it.copy(clipboardSuggestion = null) }

    fun fetchInfo() {
        val url = UrlUtils.extractUrl(_state.value.url)
        if (url == null || !UrlUtils.isValidHttpUrl(url)) {
            _state.update { it.copy(error = "Cole um link válido (começando com https://).", info = null, errorKind = null) }
            return
        }
        fetchJob?.cancel()
        _state.update {
            it.copy(
                url = url, loadingInfo = true, error = null, errorDetails = null, errorKind = null,
                info = null, resolution = null, section = SectionInput(),
                clipboardSuggestion = it.clipboardSuggestion?.takeIf { s -> s != url },
            )
        }
        fetchJob = viewModelScope.launch {
            try {
                val info = YtDlpEngine.fetchInfo(context, url)
                _state.update {
                    it.copy(
                        loadingInfo = false,
                        info = info,
                        resolution = pickResolution(info.resolutions, it.defaultResolution),
                        // Post só com áudio (ou sem vídeo detectado) → já sugere MP3
                        mode = if (!info.hasVideo && info.resolutions.isEmpty()) Mode.AUDIO else it.mode,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: EngineException) {
                _state.update {
                    it.copy(loadingInfo = false, error = e.message, errorDetails = e.raw, errorKind = e.kind)
                }
            } catch (e: Exception) {
                val f = ErrorMessages.classify(e.message)
                _state.update {
                    it.copy(loadingInfo = false, error = f.message, errorDetails = e.message, errorKind = f.kind)
                }
            }
        }
    }

    fun setMode(mode: Mode) {
        Settings.setMode(context, mode)
        _state.update { it.copy(mode = mode) }
    }

    fun setResolution(resolution: Int?) = _state.update { it.copy(resolution = resolution) }

    fun setAudioKbps(kbps: Int) {
        Settings.setAudioKbps(context, kbps)
        _state.update { it.copy(audioKbps = kbps) }
    }

    fun setSectionEnabled(enabled: Boolean) =
        _state.update { it.copy(section = it.section.copy(enabled = enabled)) }

    fun setSectionStart(text: String) = _state.update { it.copy(section = it.section.copy(startText = text)) }

    fun setSectionEnd(text: String) = _state.update { it.copy(section = it.section.copy(endText = text)) }

    fun startDownload() {
        val s = _state.value
        val url = s.info?.url ?: UrlUtils.extractUrl(s.url)
        if (url == null || !UrlUtils.isValidHttpUrl(url)) {
            _state.update { it.copy(error = "Cole um link válido primeiro.", errorKind = null) }
            return
        }
        val (start, end, sectionError) = s.sectionParsed
        if (sectionError != null) {
            _messages.tryEmit(sectionError)
            return
        }
        val options = DownloadOptions(
            url = url,
            mode = s.mode,
            maxResolution = s.resolution,
            audioKbps = s.audioKbps,
            preferH264 = s.preferH264,
            sectionStart = start,
            sectionEnd = end,
        )
        val title = s.info?.title ?: UrlUtils.host(url) ?: url
        Downloads.enqueue(
            context, options, title, s.qualityLabel, s.info?.thumbnail,
            titleIsPlaceholder = s.info == null,
        )
        _messages.tryEmit("Download iniciado: ${s.mode.ext.uppercase()} · ${s.qualityLabel}")
    }

    fun cancelDownload(id: UUID) = Downloads.cancel(context, id)

    /** Baixa de novo com exatamente as mesmas opções. */
    fun redownload(entry: HistoryEntry) {
        Downloads.enqueue(
            context, entry.toOptions(), entry.title, entry.qualityLabel, entry.thumbnail,
        )
        _messages.tryEmit("Baixando de novo: ${entry.mode.ext.uppercase()} · ${entry.qualityLabel}")
    }

    /** Coloca o link de volta no campo para escolher outra qualidade/formato. */
    fun reopen(entry: HistoryEntry) {
        _state.update { it.copy(url = entry.url, mode = entry.mode) }
        fetchInfo()
    }

    fun removeFromHistory(entry: HistoryEntry) {
        viewModelScope.launch { HistoryStore.remove(context, entry.id) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            HistoryStore.clear(context)
            _messages.tryEmit("Histórico limpo. Os arquivos continuam em Download/Baixador.")
        }
    }

    fun onFileDeleted(entry: HistoryEntry) {
        viewModelScope.launch { HistoryStore.remove(context, entry.id) }
        _messages.tryEmit("Arquivo apagado.")
    }

    fun updateEngine() {
        viewModelScope.launch {
            _messages.tryEmit("Procurando atualização do yt-dlp…")
            val msg = when (val r = YtDlpEngine.update(context)) {
                is UpdateResult.Updated -> "yt-dlp atualizado para ${r.version ?: "a última versão"} ✓ Tente de novo."
                is UpdateResult.AlreadyUpToDate -> "O yt-dlp já está na última versão${r.version?.let { " ($it)" } ?: ""}."
                UpdateResult.Busy -> "Espere os downloads em andamento terminarem para atualizar."
                is UpdateResult.Failed -> "Não consegui atualizar: ${ErrorMessages.friendly(r.message)}"
            }
            _messages.tryEmit(msg)
        }
    }

    fun refreshInstagramLogin() {
        _state.update { it.copy(instagramLoggedIn = CookieStore.isInstagramLoggedIn(context)) }
    }

    fun message(text: String) {
        _messages.tryEmit(text)
    }
}

fun MainUiState.downloadButtonLabel(): String {
    val base = when (mode) {
        Mode.VIDEO -> "Baixar MP4 · " + (resolution?.resolutionLabel() ?: "melhor qualidade")
        Mode.AUDIO -> "Baixar MP3 · $audioKbps kbps"
    }
    return base + (estimatedSize?.let { " · ~${it.formatBytes()}" } ?: "")
}
