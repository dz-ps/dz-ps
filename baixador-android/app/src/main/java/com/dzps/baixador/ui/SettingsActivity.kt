@file:OptIn(ExperimentalMaterial3Api::class)

package com.dzps.baixador.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dzps.baixador.BuildConfig
import com.dzps.baixador.engine.CookieStore
import com.dzps.baixador.engine.EngineState
import com.dzps.baixador.engine.ErrorMessages
import com.dzps.baixador.engine.Settings
import com.dzps.baixador.engine.UpdateResult
import com.dzps.baixador.engine.YtDlpArgs
import com.dzps.baixador.engine.YtDlpEngine
import com.dzps.baixador.engine.resolutionChoiceLabel
import com.dzps.baixador.ui.theme.BaixadorTheme
import kotlinx.coroutines.launch

class SettingsActivity : ComponentActivity() {

    private var instagramLoggedIn by mutableStateOf(false)

    private val instagramLogin = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        instagramLoggedIn = CookieStore.isInstagramLoggedIn(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        instagramLoggedIn = CookieStore.isInstagramLoggedIn(this)
        setContent {
            BaixadorTheme {
                SettingsScreen(
                    instagramLoggedIn = instagramLoggedIn,
                    onInstagram = {
                        if (instagramLoggedIn) {
                            CookieStore.logout(this)
                            instagramLoggedIn = false
                        } else {
                            instagramLogin.launch(Intent(this, InstagramLoginActivity::class.java))
                        }
                    },
                    onBack = { finish() },
                )
            }
        }
    }
}

@Composable
private fun SettingsScreen(instagramLoggedIn: Boolean, onInstagram: () -> Unit, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val engine by YtDlpEngine.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var resolution by remember { mutableStateOf(Settings.defaultResolution(context)) }
    var kbps by remember { mutableStateOf(Settings.audioKbps(context)) }
    var h264 by remember { mutableStateOf(Settings.preferH264(context)) }
    var clipboard by remember { mutableStateOf(Settings.detectClipboard(context)) }
    var autoUpdate by remember { mutableStateOf(Settings.autoUpdate(context)) }
    var nightly by remember { mutableStateOf(Settings.nightly(context)) }
    var dialog by remember { mutableStateOf<String?>(null) }

    fun runUpdate() {
        scope.launch {
            snackbar.showSnackbar("Procurando atualização do yt-dlp…")
            val msg = when (val r = YtDlpEngine.update(context)) {
                is UpdateResult.Updated -> "yt-dlp atualizado para ${r.version ?: "a última versão"} ✓"
                is UpdateResult.AlreadyUpToDate -> "O yt-dlp já está na última versão."
                UpdateResult.Busy -> "Espere os downloads em andamento terminarem para atualizar."
                is UpdateResult.Failed -> "Não consegui atualizar: ${ErrorMessages.friendly(r.message)}"
            }
            snackbar.showSnackbar(msg)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Configurações") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            Section("Downloads")
            ClickRow(
                title = "Qualidade padrão do vídeo",
                subtitle = resolutionChoiceLabel(resolution),
                onClick = { dialog = "res" },
            )
            ClickRow(
                title = "Qualidade padrão do MP3",
                subtitle = "$kbps kbps",
                onClick = { dialog = "kbps" },
            )
            SwitchRow(
                title = "Preferir H.264",
                subtitle = "O vídeo abre em qualquer galeria, player e no WhatsApp. Desligue para priorizar " +
                    "VP9/AV1 (um pouco mais nítido, mas nem todo aparelho reproduz).",
                checked = h264,
                onChange = { h264 = it; Settings.setPreferH264(context, it) },
            )
            Hint(
                "As qualidades padrão valem para os atalhos \"Baixar MP4\" e \"Baixar MP3\" do menu " +
                    "Compartilhar, que baixam direto sem abrir o app."
            )

            Section("Facilidades")
            SwitchRow(
                title = "Detectar link copiado",
                subtitle = "Ao abrir o app, sugere baixar o link do YouTube/Instagram que você copiou.",
                checked = clipboard,
                onChange = { clipboard = it; Settings.setDetectClipboard(context, it) },
            )

            Section("Instagram")
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Conta do Instagram")
                    Text(
                        if (instagramLoggedIn) "Conectada ✓" else "Não conectada. Necessária para alguns posts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (instagramLoggedIn) OutlinedButton(onClick = onInstagram) { Text("Sair") }
                else FilledTonalButton(onClick = onInstagram) { Text("Entrar") }
            }

            Section("Motor de download (yt-dlp)")
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Versão")
                    Text(
                        when {
                            engine.updating -> "Atualizando…"
                            engine.phase == EngineState.Phase.INITIALIZING -> "Preparando…"
                            else -> engine.version ?: "—"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(
                    onClick = { runUpdate() },
                    enabled = engine.phase == EngineState.Phase.READY && !engine.updating,
                ) { Text("Atualizar agora") }
            }
            SwitchRow(
                title = "Atualizar automaticamente",
                subtitle = "Verifica uma vez por dia. Mantém o YouTube funcionando quando ele muda.",
                checked = autoUpdate,
                onChange = { autoUpdate = it; Settings.setAutoUpdate(context, it) },
            )
            SwitchRow(
                title = "Usar versão nightly",
                subtitle = "Recebe correções no mesmo dia em que o YouTube/Instagram mudam. Pode ser um " +
                    "pouco menos estável.",
                checked = nightly,
                onChange = {
                    nightly = it
                    Settings.setNightly(context, it)
                    runUpdate()
                },
            )

            Section("Sobre")
            Text(
                "Baixador ${BuildConfig.VERSION_NAME}\n\n" +
                    "Baixa vídeos (MP4) e áudios (MP3) do YouTube, Instagram e de centenas de outros sites, " +
                    "usando yt-dlp e ffmpeg no próprio celular.\n\n" +
                    "Use apenas para conteúdo que você tem direito de baixar (seus vídeos, conteúdo livre ou " +
                    "com permissão do autor) e respeite os termos de cada plataforma.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }

    when (dialog) {
        "res" -> ChoiceDialog(
            title = "Qualidade padrão do vídeo",
            options = YtDlpArgs.VIDEO_DEFAULTS.map { if (it == 0) null else it },
            selected = resolution,
            label = ::resolutionChoiceLabel,
            onSelect = { resolution = it; Settings.setDefaultResolution(context, it); dialog = null },
            onDismiss = { dialog = null },
        )
        "kbps" -> ChoiceDialog(
            title = "Qualidade padrão do MP3",
            options = YtDlpArgs.AUDIO_BITRATES,
            selected = kbps,
            label = { "$it kbps" + if (it == 320) " (máxima)" else "" },
            onSelect = { kbps = it; Settings.setAudioKbps(context, it); dialog = null },
            onDismiss = { dialog = null },
        )
    }
}

@Composable
private fun Section(title: String) {
    HorizontalDivider(Modifier.padding(top = 8.dp))
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

@Composable
private fun ClickRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(title)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                options.forEach { option ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = option == selected, onClick = { onSelect(option) })
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(label(option))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } },
    )
}
