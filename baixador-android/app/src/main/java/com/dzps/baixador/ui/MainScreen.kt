@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.dzps.baixador.ui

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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import com.dzps.baixador.BuildConfig
import com.dzps.baixador.download.DownloadItem
import com.dzps.baixador.download.DownloadWorker
import com.dzps.baixador.download.MediaSaver
import com.dzps.baixador.engine.EngineState
import com.dzps.baixador.engine.MediaInfo
import com.dzps.baixador.engine.Mode
import com.dzps.baixador.engine.Platform
import com.dzps.baixador.engine.UrlUtils
import com.dzps.baixador.engine.YtDlpArgs
import com.dzps.baixador.engine.formatDuration
import com.dzps.baixador.engine.resolutionLabel

/** Ações que precisam da Activity (permissões, abrir outros apps, área de transferência). */
interface MainActions {
    fun pasteFromClipboard(): String?
    fun requestDownload()
    fun openFile(file: DownloadItem.SavedFile)
    fun shareFile(file: DownloadItem.SavedFile)
    fun openInstagramLogin()
}

@Composable
fun MainScreen(vm: MainViewModel, actions: MainActions) {
    val state by vm.state.collectAsStateWithLifecycle()
    val engine by vm.engine.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showAbout by rememberSaveable { mutableStateOf(false) }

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
                    OverflowMenu(
                        state = state,
                        engine = engine,
                        onUpdate = vm::updateEngine,
                        onInstagram = {
                            if (state.instagramLoggedIn) vm.logoutInstagram() else actions.openInstagramLogin()
                        },
                        onPreferH264 = vm::setPreferH264,
                        onAutoUpdate = vm::setAutoUpdate,
                        onAbout = { showAbout = true },
                    )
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
            item { EngineBanner(engine) }
            item {
                UrlInputCard(
                    url = state.url,
                    loading = state.loadingInfo,
                    engineReady = engine.phase == EngineState.Phase.READY,
                    onUrlChange = vm::onUrlChange,
                    onPaste = {
                        val text = actions.pasteFromClipboard()
                        val url = UrlUtils.extractUrl(text)
                        if (url != null) {
                            vm.onUrlChange(url)
                            vm.fetchInfo()
                        } else vm.message("A área de transferência não tem nenhum link.")
                    },
                    onFetch = vm::fetchInfo,
                )
            }
            if (state.loadingInfo) item { LoadingCard() }
            state.error?.let { error ->
                item {
                    ErrorCard(
                        message = error,
                        details = state.errorDetails,
                        onRetry = vm::fetchInfo,
                        onDownloadAnyway = if (state.url.isNotBlank()) actions::requestDownload else null,
                    )
                }
            }
            state.info?.let { info ->
                item { MediaCard(info) }
                item {
                    OptionsCard(
                        state = state,
                        onMode = vm::setMode,
                        onResolution = vm::setResolution,
                        onKbps = vm::setAudioKbps,
                        onDownload = actions::requestDownload,
                    )
                }
            }
            if (downloads.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Downloads",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        if (downloads.any { !it.isActive }) {
                            TextButton(onClick = vm::clearFinished) { Text("Limpar concluídos") }
                        }
                    }
                }
                items(downloads, key = { it.id }) { item ->
                    DownloadRow(
                        item = item,
                        onCancel = { vm.cancelDownload(item.id) },
                        onOpen = actions::openFile,
                        onShare = actions::shareFile,
                        onRetry = { vm.retry(item) },
                    )
                }
            } else if (state.info == null && !state.loadingInfo) {
                item { HowToCard() }
            }
        }
    }

    if (showAbout) AboutDialog(engine.version) { showAbout = false }
}

@Composable
private fun OverflowMenu(
    state: MainUiState,
    engine: EngineState,
    onUpdate: () -> Unit,
    onInstagram: () -> Unit,
    onPreferH264: (Boolean) -> Unit,
    onAutoUpdate: (Boolean) -> Unit,
    onAbout: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, "Menu") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text("Atualizar yt-dlp")
                        Text(
                            engine.version?.let { "Versão atual: $it" } ?: "Corrige quando o YouTube muda",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                leadingIcon = { Icon(Icons.Default.Refresh, null) },
                enabled = engine.phase == EngineState.Phase.READY && !engine.updating,
                onClick = { open = false; onUpdate() },
            )
            DropdownMenuItem(
                text = {
                    Column {
                        Text(if (state.instagramLoggedIn) "Sair do Instagram" else "Entrar no Instagram")
                        Text(
                            if (state.instagramLoggedIn) "Conectado ✓" else "Para posts que exigem login",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                leadingIcon = {
                    Icon(if (state.instagramLoggedIn) Icons.Default.CheckCircle else Icons.Default.Person, null)
                },
                onClick = { open = false; onInstagram() },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = {
                    Column {
                        Text("Preferir H.264")
                        Text(
                            "Vídeos que abrem em qualquer lugar",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                trailingIcon = { Checkbox(checked = state.preferH264, onCheckedChange = null) },
                onClick = { onPreferH264(!state.preferH264) },
            )
            DropdownMenuItem(
                text = { Text("Atualizar yt-dlp sozinho") },
                trailingIcon = { Checkbox(checked = state.autoUpdate, onCheckedChange = null) },
                onClick = { onAutoUpdate(!state.autoUpdate) },
            )
            HorizontalDivider()
            DropdownMenuItem(text = { Text("Sobre") }, onClick = { open = false; onAbout() })
        }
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
private fun ErrorCard(message: String, details: String?, onRetry: () -> Unit, onDownloadAnyway: (() -> Unit)?) {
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
                TextButton(onClick = onRetry) { Text("Tentar de novo") }
                if (!details.isNullOrBlank()) {
                    TextButton(onClick = { showDetails = !showDetails }) {
                        Text(if (showDetails) "Ocultar detalhes" else "Detalhes")
                    }
                }
                if (onDownloadAnyway != null) {
                    TextButton(onClick = onDownloadAnyway) { Text("Baixar mesmo assim") }
                }
            }
        }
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

@Composable
private fun OptionsCard(
    state: MainUiState,
    onMode: (Mode) -> Unit,
    onResolution: (Int?) -> Unit,
    onKbps: (Int) -> Unit,
    onDownload: () -> Unit,
) {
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
                                Text(state.resolutionOptions.firstOrNull()?.let { "Melhor (${it}p)" } ?: "Melhor")
                            },
                        )
                        state.resolutionOptions.forEach { res ->
                            FilterChip(
                                selected = state.resolution == res,
                                onClick = { onResolution(res) },
                                label = { Text(res.resolutionLabel()) },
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
                                label = { Text("$kbps kbps") },
                            )
                        }
                    }
                    Hint("MP3 com capa do vídeo e título/artista preenchidos. 320 kbps = nenhuma perda perceptível na conversão.")
                }
            }

            Button(
                onClick = onDownload,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Icon(AppIcons.Download, null)
                Spacer(Modifier.width(8.dp))
                Text(state.downloadButtonLabel(), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun DownloadRow(
    item: DownloadItem,
    onCancel: () -> Unit,
    onOpen: (DownloadItem.SavedFile) -> Unit,
    onShare: (DownloadItem.SavedFile) -> Unit,
    onRetry: () -> Unit,
) {
    Card {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                    Icon(if (item.mode == Mode.AUDIO) AppIcons.MusicNote else AppIcons.Movie, null)
                    if (item.thumbnail != null) {
                        AsyncImage(
                            model = item.thumbnail,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        statusText(item),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.status == DownloadItem.Status.FAILED) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.isActive) {
                    IconButton(onClick = onCancel) { Icon(Icons.Default.Close, "Cancelar") }
                }
            }
            if (item.isActive) {
                Spacer(Modifier.height(8.dp))
                val p = item.progress
                if (item.status == DownloadItem.Status.RUNNING && p != null) {
                    LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            when (item.status) {
                DownloadItem.Status.DONE -> item.files.firstOrNull()?.let { file ->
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
                DownloadItem.Status.FAILED, DownloadItem.Status.CANCELLED -> if (item.url != null) {
                    TextButton(onClick = onRetry, modifier = Modifier.padding(top = 4.dp)) { Text("Tentar de novo") }
                }
                else -> Unit
            }
        }
    }
}

private fun statusText(item: DownloadItem): String {
    val kind = "${item.mode.ext.uppercase()} · ${item.qualityLabel}"
    return when (item.status) {
        DownloadItem.Status.QUEUED -> "$kind · Na fila (aguardando internet)…"
        DownloadItem.Status.RUNNING -> {
            val stage = item.stage ?: DownloadWorker.Stage.STARTING
            val prefix = if (item.items > 1) "[${item.item}/${item.items}] " else ""
            val pct = item.progress?.let { " · ${it.toInt()}%" } ?: ""
            val eta = if (item.progress != null && item.etaSeconds > 0) " · faltam ${item.etaSeconds.formatDuration()}" else ""
            "$prefix${stage.label}$pct$eta"
        }
        DownloadItem.Status.DONE -> {
            val n = item.files.size
            if (n > 1) "$kind · $n arquivos em Download/${MediaSaver.FOLDER}"
            else "$kind · Salvo em Download/${MediaSaver.FOLDER}"
        }
        DownloadItem.Status.FAILED -> item.error ?: "Falhou"
        DownloadItem.Status.CANCELLED -> "Cancelado"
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
            Hint("Alguns posts do Instagram só baixam com login: menu ⋮ → Entrar no Instagram.")
        }
    }
}

@Composable
private fun AboutDialog(version: String?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        title = { Text("Baixador ${BuildConfig.VERSION_NAME}") },
        text = {
            Text(
                "Baixa vídeos (MP4) e áudios (MP3) do YouTube, Instagram e de centenas de outros sites.\n\n" +
                    "Motor: yt-dlp ${version ?: ""} + ffmpeg, rodando no próprio celular.\n\n" +
                    "Use apenas para conteúdo que você tem direito de baixar (seus vídeos, conteúdo " +
                    "livre ou com permissão do autor) e respeite os termos de cada plataforma."
            )
        },
    )
}
