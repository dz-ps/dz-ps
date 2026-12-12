@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.dzps.baixador.ui

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.dzps.baixador.download.DownloadItem
import com.dzps.baixador.download.DownloadWorker
import com.dzps.baixador.download.MediaSaver
import com.dzps.baixador.engine.EngineState
import com.dzps.baixador.engine.ErrorKind
import com.dzps.baixador.engine.MediaInfo
import com.dzps.baixador.engine.Mode
import com.dzps.baixador.engine.Platform
import com.dzps.baixador.engine.UrlUtils
import com.dzps.baixador.engine.YtDlpArgs
import com.dzps.baixador.engine.formatBytes
import com.dzps.baixador.engine.formatDuration
import com.dzps.baixador.engine.resolutionLabel
import com.dzps.baixador.history.HistoryEntry
import com.dzps.baixador.history.SavedFile

/** Ações que precisam da Activity (permissões, abrir outros apps, área de transferência). */
interface MainActions {
    fun pasteFromClipboard(): String?
    fun requestDownload()
    fun openFile(file: SavedFile)
    fun shareFile(file: SavedFile)
    fun deleteFiles(entry: HistoryEntry)
    fun openInstagramLogin()
    fun openSettings()
}

@Composable
fun MainScreen(vm: MainViewModel, actions: MainActions) {
    val state by vm.state.collectAsStateWithLifecycle()
    val engine by vm.engine.collectAsStateWithLifecycle()
    val active by vm.active.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<HistoryEntry?>(null) }

    LaunchedEffect(Unit) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Baixador", fontWeight = FontWeight.Bold)
                        Text(
                            "YouTube e Instagram → MP4 / MP3",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = actions::openSettings) { Icon(Icons.Default.Settings, "Configurações") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "engine") { EngineBanner(engine) }
            state.clipboardSuggestion?.let { link ->
                item(key = "clip") {
                    ClipboardCard(link, onFetch = vm::acceptClipboard, onDismiss = vm::dismissClipboard)
                }
            }
            item(key = "input") {
                UrlInputCard(
                    url = state.url,
                    loading = state.loadingInfo,
                    engineReady = engine.phase == EngineState.Phase.READY,
                    onUrlChange = vm::onUrlChange,
                    onPaste = {
                        val url = UrlUtils.extractUrl(actions.pasteFromClipboard())
                        if (url != null) {
                            vm.onUrlChange(url)
                            vm.fetchInfo()
                        } else vm.message("A área de transferência não tem nenhum link.")
                    },
                    onFetch = vm::fetchInfo,
                )
            }
            if (state.loadingInfo) item(key = "loading") { LoadingCard() }
            state.error?.let { error ->
                item(key = "error") {
                    ErrorCard(
                        message = error,
                        details = state.errorDetails,
                        kind = state.errorKind,
                        onRetry = vm::fetchInfo,
                        onLogin = actions::openInstagramLogin,
                        onUpdate = vm::updateEngine,
                        onDownloadAnyway = if (state.url.isNotBlank()) actions::requestDownload else null,
                    )
                }
            }
            state.info?.let { info ->
                item(key = "media") { MediaCard(info) }
                item(key = "options") {
                    OptionsCard(
                        state = state,
                        onMode = vm::setMode,
                        onResolution = vm::setResolution,
                        onKbps = vm::setAudioKbps,
                        onSectionEnabled = vm::setSectionEnabled,
                        onSectionStart = vm::setSectionStart,
                        onSectionEnd = vm::setSectionEnd,
                        onDownload = actions::requestDownload,
                    )
                }
            }
            if (active.isNotEmpty()) {
                item(key = "active-header") { SectionHeader("Baixando agora") }
                items(active, key = { "a-${it.id}" }) { item ->
                    ActiveRow(item, onCancel = { vm.cancelDownload(item.id) })
                }
            }
            if (history.isNotEmpty()) {
                item(key = "history-header") {
                    SectionHeader("Histórico") {
                        TextButton(onClick = { confirmClear = true }) { Text("Limpar") }
                    }
                }
                items(history, key = { "h-${it.id}" }) { entry ->
                    HistoryRow(
                        entry = entry,
                        onOpen = actions::openFile,
                        onShare = actions::shareFile,
                        onRedownload = { vm.redownload(entry) },
                        onReopen = { vm.reopen(entry) },
                        onRemove = { vm.removeFromHistory(entry) },
                        onDeleteFile = { confirmDelete = entry },
                        onLogin = actions::openInstagramLogin,
                        onUpdate = vm::updateEngine,
                    )
                }
            }
            if (active.isEmpty() && history.isEmpty() && state.info == null && !state.loadingInfo) {
                item(key = "howto") { HowToCard() }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Limpar histórico?") },
            text = { Text("Só a lista é apagada. Os arquivos continuam em Download/${MediaSaver.FOLDER}.") },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; vm.clearHistory() }) { Text("Limpar") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
        )
    }
    confirmDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Apagar arquivo?") },
            text = {
                Text(
                    if (entry.files.size > 1) "Os ${entry.files.size} arquivos desse download serão apagados do celular."
                    else "\"${entry.files.firstOrNull()?.name ?: entry.title}\" será apagado do celular."
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = null; actions.deleteFiles(entry) }) { Text("Apagar") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun SectionHeader(title: String, action: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        action()
    }
}

@Composable
private fun EngineBanner(engine: EngineState) {
    val (text, showProgress, isError) = when {
        engine.phase == EngineState.Phase.INITIALIZING ->
            Triple("Preparando o motor de download… (só demora na primeira vez)", true, false)
        engine.phase == EngineState.Phase.FAILED ->
            Triple("Falha ao iniciar o motor: ${engine.error}", false, true)
        engine.updating -> Triple("Atualizando o yt-dlp…", true, false)
        else -> return
    }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isError) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            if (showProgress) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ClipboardCard(link: String, onFetch: () -> Unit, onDismiss: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.ContentPaste, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Link copiado: ${UrlUtils.platformOf(link).label}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    link.removePrefix("https://").removePrefix("www."),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            TextButton(onClick = onFetch) { Text("Buscar") }
            IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Ignorar") }
        }
    }
}

@Composable
private fun UrlInputCard(
    url: String,
    loading: Boolean,
    engineReady: Boolean,
    onUrlChange: (String) -> Unit,
    onPaste: () -> Unit,
    onFetch: () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = url,
                onValueChange = onUrlChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Link do YouTube ou Instagram") },
                placeholder = { Text("https://youtu.be/… ou https://instagram.com/reel/…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onFetch() }),
                trailingIcon = {
                    if (url.isNotEmpty()) {
                        IconButton(onClick = { onUrlChange("") }) { Icon(Icons.Default.Clear, "Limpar") }
                    }
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onPaste, modifier = Modifier.weight(1f)) {
                    Icon(AppIcons.ContentPaste, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Colar")
                }
                Button(
                    onClick = onFetch,
                    enabled = url.isNotBlank() && !loading && engineReady,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(AppIcons.Search, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Buscar")
                }
            }
        }
    }
}

@Composable
private fun LoadingCard() {
    Card {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
            Spacer(Modifier.width(16.dp))
            Text("Buscando informações do vídeo…")
        }
    }
}

@Composable
private fun ErrorCard(
    message: String,
    details: String?,
    kind: ErrorKind?,
    onRetry: () -> Unit,
    onLogin: () -> Unit,
    onUpdate: () -> Unit,
    onDownloadAnyway: (() -> Unit)?,
) {
    var showDetails by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                Spacer(Modifier.width(12.dp))
                Text(message, color = MaterialTheme.colorScheme.onErrorContainer)
            }
            AnimatedVisibility(showDetails && !details.isNullOrBlank()) {
                Text(
                    details.orEmpty().takeLast(1500),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErrorActionButton(kind, onLogin, onUpdate)
                TextButton(onClick = onRetry) { Text("Tentar de novo") }
                if (!details.isNullOrBlank()) {
                    TextButton(onClick = { showDetails = !showDetails }) {
                        Text(if (showDetails) "Ocultar detalhes" else "Detalhes")
                    }
                }
                if (onDownloadAnyway != null && kind != ErrorKind.INSTAGRAM_LOGIN) {
                    TextButton(onClick = onDownloadAnyway) { Text("Baixar mesmo assim") }
                }
            }
        }
    }
}

/** Botão da ação que resolve o erro, quando existe uma. */
@Composable
private fun ErrorActionButton(kind: ErrorKind?, onLogin: () -> Unit, onUpdate: () -> Unit) {
    when (kind) {
        ErrorKind.INSTAGRAM_LOGIN -> FilledTonalButton(onClick = onLogin) { Text("Entrar no Instagram") }
        ErrorKind.YOUTUBE_BLOCKED -> FilledTonalButton(onClick = onUpdate) { Text("Atualizar yt-dlp") }
        else -> Unit
    }
}

@Composable
private fun MediaCard(info: MediaInfo) {
    val platform = UrlUtils.platformOf(info.url)
    Card {
        Column {
            Box {
                if (info.thumbnail != null) {
                    AsyncImage(
                        model = info.thumbnail,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) { Icon(AppIcons.Movie, null, Modifier.size(48.dp)) }
                }
                Badge(
                    text = platform.label.takeIf { platform != Platform.OTHER } ?: info.extractor,
                    color = when (platform) {
                        Platform.YOUTUBE -> Color(0xFFFF0000)
                        Platform.INSTAGRAM -> Color(0xFFC13584)
                        Platform.OTHER -> Color(0xFF455A64)
                    },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                )
                info.durationSeconds?.takeIf { it > 0 }?.let {
                    Badge(
                        text = it.formatDuration(),
                        color = Color(0xCC000000),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp),
                    )
                }
            }
            Column(Modifier.padding(16.dp)) {
                Text(
                    info.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = listOfNotNull(
                    info.uploader,
                    if (info.itemCount > 1) "${info.itemCount} itens" else null,
                    if (info.isLive) "AO VIVO" else null,
                ).joinToString(" · ")
                if (subtitle.isNotEmpty()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Badge(text: String, color: Color, modifier: Modifier = Modifier) {
    Surface(color = color, shape = RoundedCornerShape(6.dp), modifier = modifier) {
        Text(
            text,
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

private fun withSize(label: String, bytes: Long?): String =
    if (bytes == null) label else "$label · ${bytes.formatBytes()}"

@Composable
private fun OptionsCard(
    state: MainUiState,
    onMode: (Mode) -> Unit,
    onResolution: (Int?) -> Unit,
    onKbps: (Int) -> Unit,
    onSectionEnabled: (Boolean) -> Unit,
    onSectionStart: (String) -> Unit,
    onSectionEnd: (String) -> Unit,
    onDownload: () -> Unit,
) {
    val single = state.info?.itemCount == 1
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Mode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = state.mode == mode,
                        onClick = { onMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index, Mode.entries.size),
                        icon = {
                            Icon(
                                if (mode == Mode.VIDEO) AppIcons.Movie else AppIcons.MusicNote,
                                null,
                                Modifier.size(18.dp),
                            )
                        },
                    ) { Text(mode.label) }
                }
            }

            Text("Qualidade", style = MaterialTheme.typography.labelLarge)
            when (state.mode) {
                Mode.VIDEO -> {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = state.resolution == null,
                            onClick = { onResolution(null) },
                            label = {
                                val best = state.resolutionOptions.firstOrNull()?.let { "Melhor (${it}p)" } ?: "Melhor"
                                Text(withSize(best, if (single) state.estimateVideo(null) else null))
                            },
                        )
                        state.resolutionOptions.forEach { res ->
                            FilterChip(
                                selected = state.resolution == res,
                                onClick = { onResolution(res) },
                                label = {
                                    Text(withSize(res.resolutionLabel(), if (single) state.estimateVideo(res) else null))
                                },
                            )
                        }
                    }
                    val top = state.resolution ?: state.resolutionOptions.firstOrNull()
                    if (top != null && top > 1080 && UrlUtils.platformOf(state.info?.url ?: "") == Platform.YOUTUBE) {
                        Hint(
                            "Acima de 1080p o YouTube só oferece VP9/AV1: os arquivos são grandes e " +
                                "aparelhos antigos podem não reproduzir. Escolha 1080p para máxima compatibilidade."
                        )
                    }
                }
                Mode.AUDIO -> {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        YtDlpArgs.AUDIO_BITRATES.forEach { kbps ->
                            FilterChip(
                                selected = state.audioKbps == kbps,
                                onClick = { onKbps(kbps) },
                                label = { Text(withSize("$kbps kbps", if (single) state.estimateAudio(kbps) else null)) },
                            )
                        }
                    }
                    Hint("MP3 com capa do vídeo e título/artista preenchidos. 320 kbps = nenhuma perda perceptível na conversão.")
                }
            }

            if (single && state.info?.isLive != true) {
                SectionEditor(state, onSectionEnabled, onSectionStart, onSectionEnd)
            }

            Button(
                onClick = onDownload,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                Icon(AppIcons.Download, null)
                Spacer(Modifier.width(8.dp))
                Text(state.downloadButtonLabel(), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SectionEditor(
    state: MainUiState,
    onEnabled: (Boolean) -> Unit,
    onStart: (String) -> Unit,
    onEnd: (String) -> Unit,
) {
    val section = state.section
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Baixar só um trecho", style = MaterialTheme.typography.labelLarge)
                Text(
                    "Ex.: o refrão de uma música ou um momento do vídeo",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = section.enabled, onCheckedChange = onEnabled)
        }
        AnimatedVisibility(section.enabled) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = section.startText,
                        onValueChange = onStart,
                        modifier = Modifier.weight(1f),
                        label = { Text("Início") },
                        placeholder = { Text("0:00") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    OutlinedTextField(
                        value = section.endText,
                        onValueChange = onEnd,
                        modifier = Modifier.weight(1f),
                        label = { Text("Fim") },
                        placeholder = { Text(state.info?.durationSeconds?.formatDuration() ?: "fim") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                val error = state.sectionParsed.third
                val anyText = section.startText.isNotBlank() || section.endText.isNotBlank()
                when {
                    error != null && anyText -> Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    state.mode == Mode.VIDEO -> Hint("Use minutos:segundos (1:30). No vídeo, o corte pode começar 1–2 segundos antes, no quadro-chave mais próximo.")
                    else -> Hint("Use minutos:segundos (1:30). Deixe o fim vazio para ir até o final.")
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Thumb(thumbnail: String?, mode: Mode) {
    Box(
        Modifier
            .size(width = 72.dp, height = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                Brush.linearGradient(
                    listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.secondaryContainer)
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (mode == Mode.AUDIO) AppIcons.MusicNote else AppIcons.Movie, null)
        if (thumbnail != null) {
            AsyncImage(
                model = thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
private fun ActiveRow(item: DownloadItem, onCancel: () -> Unit) {
    Card {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Thumb(item.thumbnail, item.mode)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        activeStatus(item),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                    )
                }
                IconButton(onClick = onCancel) { Icon(Icons.Default.Close, "Cancelar") }
            }
            Spacer(Modifier.height(8.dp))
            val p = item.progress
            if (item.running && p != null) {
                LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}

private fun activeStatus(item: DownloadItem): String {
    if (!item.running) return "${item.mode.ext.uppercase()} · ${item.qualityLabel} · Na fila (aguardando internet)…"
    val stage = item.stage ?: DownloadWorker.Stage.STARTING
    val prefix = if (item.items > 1) "[${item.item}/${item.items}] " else ""
    val parts = buildList {
        add(prefix + stage.label)
        item.progress?.let { add("${it.toInt()}%") }
        if (item.progress != null) {
            item.speedBytesPerSecond?.let { add("${it.formatBytes()}/s") }
        }
    }
    val second = buildList {
        val total = item.totalBytes
        if (item.progress != null && total != null) {
            add("${(total * item.progress / 100).toLong().formatBytes()} de ${total.formatBytes()}")
        }
        if (item.progress != null && item.etaSeconds > 0) add("faltam ${item.etaSeconds.formatDuration()}")
    }
    return parts.joinToString(" · ") + if (second.isNotEmpty()) "\n" + second.joinToString(" · ") else ""
}

@Composable
private fun HistoryRow(
    entry: HistoryEntry,
    onOpen: (SavedFile) -> Unit,
    onShare: (SavedFile) -> Unit,
    onRedownload: () -> Unit,
    onReopen: () -> Unit,
    onRemove: () -> Unit,
    onDeleteFile: () -> Unit,
    onLogin: () -> Unit,
    onUpdate: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Card {
        Column(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 8.dp, end = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Thumb(entry.thumbnail, entry.mode)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    val whenText = DateUtils.getRelativeTimeSpanString(
                        entry.finishedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
                    )
                    Text(
                        if (entry.success) {
                            val files = if (entry.files.size > 1) " · ${entry.files.size} arquivos" else ""
                            "${entry.mode.ext.uppercase()} · ${entry.qualityLabel}$files · $whenText"
                        } else {
                            "${entry.error ?: "Falhou"} · $whenText"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (entry.success) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.error,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Mais opções") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Baixar de novo") },
                            leadingIcon = { Icon(Icons.Default.Refresh, null) },
                            onClick = { menu = false; onRedownload() },
                        )
                        DropdownMenuItem(
                            text = { Text("Escolher outra qualidade") },
                            leadingIcon = { Icon(AppIcons.Search, null) },
                            onClick = { menu = false; onReopen() },
                        )
                        DropdownMenuItem(
                            text = { Text("Remover da lista") },
                            leadingIcon = { Icon(Icons.Default.Clear, null) },
                            onClick = { menu = false; onRemove() },
                        )
                        if (entry.success && entry.files.any { it.uri != null }) {
                            DropdownMenuItem(
                                text = { Text("Apagar arquivo", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Default.Close, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { menu = false; onDeleteFile() },
                            )
                        }
                    }
                }
            }
            if (entry.success) {
                entry.files.firstOrNull()?.let { file ->
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { onOpen(file) }, enabled = file.uri != null) {
                            Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Abrir")
                        }
                        OutlinedButton(onClick = { onShare(file) }, enabled = file.uri != null) {
                            Icon(Icons.Default.Share, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Compartilhar")
                        }
                    }
                }
            } else {
                FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErrorActionButton(entry.errorKind, onLogin, onUpdate)
                    TextButton(onClick = onRedownload) { Text("Tentar de novo") }
                }
            }
        }
    }
}

@Composable
private fun HowToCard() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Como usar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("1. No YouTube ou Instagram, toque em Compartilhar → Baixador.\n   (ou copie o link e toque em Colar aqui)")
            Text("2. Escolha Vídeo MP4 ou Áudio MP3 e a qualidade.")
            Text("3. Toque em Baixar. Os arquivos ficam em Download/${MediaSaver.FOLDER} e aparecem na galeria e no player de música.")
            Text(
                "Dica: no menu Compartilhar também aparecem \"Baixar MP4\" e \"Baixar MP3\", que começam o " +
                    "download na hora, sem abrir o app."
            )
            Hint("Alguns posts do Instagram só baixam com login: ⚙ Configurações → Instagram.")
        }
    }
}
