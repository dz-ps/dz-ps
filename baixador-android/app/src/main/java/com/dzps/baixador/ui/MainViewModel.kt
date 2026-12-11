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
import com.dzps.baixador.engine.ErrorMessages
import com.dzps.baixador.engine.MediaInfo
import com.dzps.baixador.engine.Mode
import com.dzps.baixador.engine.Settings
import com.dzps.baixador.engine.UpdateResult
import com.dzps.baixador.engine.UrlUtils
import com.dzps.baixador.engine.YtDlpEngine
import com.dzps.baixador.engine.resolutionLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class MainUiState(
    val url: String = "",
    val loadingInfo: Boolean = false,
    val info: MediaInfo? = null,
    val error: String? = null,
    val errorDetails: String? = null,
    val mode: Mode = Mode.VIDEO,
    /** null = melhor disponível */
    val resolution: Int? = null,
    val audioKbps: Int = 320,
    val preferH264: Boolean = true,
    val autoUpdate: Boolean = true,
    val instagramLoggedIn: Boolean = false,
) {
    val resolutionOptions: List<Int> get() = info?.resolutions?.take(7).orEmpty()

    val qualityLabel: String
        get() = when (mode) {
            Mode.VIDEO -> resolution?.let { "${it}p" } ?: "Melhor qualidade"
            Mode.AUDIO -> "$audioKbps kbps"
        }
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val context get() = getApplication<Application>()

    private val _state = MutableStateFlow(
        MainUiState(
            mode = Settings.mode(app),
            audioKbps = Settings.audioKbps(app),
            preferH264 = Settings.preferH264(app),
            autoUpdate = Settings.autoUpdate(app),
            instagramLoggedIn = CookieStore.isInstagramLoggedIn(app),
        )
    )
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    val engine: StateFlow<EngineState> = YtDlpEngine.state

    val downloads: StateFlow<List<DownloadItem>> = Downloads.observe(app)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var fetchJob: Job? = null

    fun onUrlChange(value: String) {
        _state.update {
            if (value.trim() == it.url.trim()) it.copy(url = value)
            else it.copy(url = value, info = null, error = null, errorDetails = null)
        }
    }

    /** Link recebido pelo botão "Compartilhar" de outro app. */
    fun onSharedText(text: String?) {
        val url = UrlUtils.extractUrl(text) ?: run {
            _messages.tryEmit("Não encontrei nenhum link no que foi compartilhado.")
            return
        }
        _state.update { it.copy(url = url, info = null, error = null) }
        fetchInfo()
    }

    fun fetchInfo() {
        val url = UrlUtils.extractUrl(_state.value.url)
        if (url == null || !UrlUtils.isValidHttpUrl(url)) {
            _state.update { it.copy(error = "Cole um link válido (começando com https://).", info = null) }
            return
        }
        fetchJob?.cancel()
        _state.update {
            it.copy(url = url, loadingInfo = true, error = null, errorDetails = null, info = null, resolution = null)
        }
        fetchJob = viewModelScope.launch {
            try {
                val info = YtDlpEngine.fetchInfo(context, url)
                _state.update {
                    it.copy(
                        loadingInfo = false,
                        info = info,
                        // Padrão: até 1080p (arquivo menor e abre em qualquer aparelho).
                        // Quem quiser 4K/2K toca em "Melhor".
                        resolution = info.resolutions.firstOrNull()
                            ?.takeIf { max -> max > 1080 }
                            ?.let { info.resolutions.firstOrNull { r -> r <= 1080 } },
                        // Post só com áudio (ou sem vídeo detectado) → já sugere MP3
                        mode = if (!info.hasVideo && info.resolutions.isEmpty()) Mode.AUDIO else it.mode,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: EngineException) {
                _state.update { it.copy(loadingInfo = false, error = e.message, errorDetails = e.raw) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(loadingInfo = false, error = ErrorMessages.friendly(e.message), errorDetails = e.message)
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

    fun setPreferH264(value: Boolean) {
        Settings.setPreferH264(context, value)
        _state.update { it.copy(preferH264 = value) }
    }

    fun setAutoUpdate(value: Boolean) {
        Settings.setAutoUpdate(context, value)
        _state.update { it.copy(autoUpdate = value) }
    }

    fun startDownload() {
        val s = _state.value
        val url = s.info?.url ?: UrlUtils.extractUrl(s.url)
        if (url == null || !UrlUtils.isValidHttpUrl(url)) {
            _state.update { it.copy(error = "Cole um link válido primeiro.") }
            return
        }
        val options = DownloadOptions(
            url = url,
            mode = s.mode,
            maxResolution = s.resolution,
            audioKbps = s.audioKbps,
            preferH264 = s.preferH264,
        )
        val title = s.info?.title ?: UrlUtils.host(url) ?: url
        Downloads.enqueue(context, options, title, s.qualityLabel, s.info?.thumbnail)
        _messages.tryEmit("Download iniciado: ${s.mode.ext.uppercase()} · ${s.qualityLabel}")
    }

    fun cancelDownload(id: UUID) = Downloads.cancel(context, id)

    fun clearFinished() = Downloads.clearFinished(context)

    fun retry(item: DownloadItem) {
        val url = item.url ?: return
        _state.update { it.copy(url = url, mode = item.mode) }
        fetchInfo()
    }

    fun updateEngine() {
        viewModelScope.launch {
            _messages.tryEmit("Procurando atualização do yt-dlp…")
            val msg = when (val r = YtDlpEngine.update(context)) {
                is UpdateResult.Updated -> "yt-dlp atualizado para ${r.version ?: "a última versão"} ✓"
                is UpdateResult.AlreadyUpToDate -> "O yt-dlp já está na última versão${r.version?.let { " ($it)" } ?: ""}."
                UpdateResult.Busy -> "Espere os downloads em andamento terminarem para atualizar."
                is UpdateResult.Failed -> "Não consegui atualizar: ${ErrorMessages.friendly(r.message)}"
            }
            _messages.tryEmit(msg)
        }
    }

    fun refreshInstagramLogin() {
        val logged = CookieStore.isInstagramLoggedIn(context)
        _state.update { it.copy(instagramLoggedIn = logged) }
    }

    fun logoutInstagram() {
        CookieStore.logout(context)
        refreshInstagramLogin()
        _messages.tryEmit("Você saiu do Instagram neste app.")
    }

    fun message(text: String) {
        _messages.tryEmit(text)
    }
}

fun MainUiState.downloadButtonLabel(): String = when (mode) {
    Mode.VIDEO -> "Baixar MP4 · " + (resolution?.resolutionLabel() ?: "melhor qualidade")
    Mode.AUDIO -> "Baixar MP3 · $audioKbps kbps"
}
