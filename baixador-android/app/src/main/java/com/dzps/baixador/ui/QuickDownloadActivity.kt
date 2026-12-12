package com.dzps.baixador.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.dzps.baixador.download.Downloads
import com.dzps.baixador.download.MediaSaver
import com.dzps.baixador.engine.DownloadOptions
import com.dzps.baixador.engine.Mode
import com.dzps.baixador.engine.Platform
import com.dzps.baixador.engine.Settings
import com.dzps.baixador.engine.UrlUtils
import com.dzps.baixador.ui.theme.BaixadorTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * Atalhos "Baixar MP4" e "Baixar MP3" do menu Compartilhar: começa o download na hora,
 * com as qualidades padrão, mostra um aviso rápido e some.
 */
class QuickDownloadActivity : ComponentActivity() {

    private var message by mutableStateOf("Iniciando download…")
    private var detail by mutableStateOf("")
    private var mode = Mode.VIDEO
    private var url: String? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { start() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        mode = if (intent.component?.className?.endsWith("ShareMp3") == true) Mode.AUDIO else Mode.VIDEO
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
        url = UrlUtils.extractUrl(text)

        setContent {
            BaixadorTheme {
                QuickSheet(
                    title = message,
                    detail = detail,
                    mode = mode,
                    onOpenApp = {
                        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }

        if (savedInstanceState != null) return
        if (url == null) {
            message = "Não encontrei nenhum link"
            detail = "Compartilhe um vídeo ou post do YouTube ou Instagram."
            return
        }
        // Android 9 ou anterior precisa de permissão de armazenamento: o app principal cuida disso.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            !granted(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        ) {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .setAction(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, url)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            finish()
            return
        }
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= 33 &&
            !granted(Manifest.permission.POST_NOTIFICATIONS) &&
            !prefs.getBoolean("asked_notifications", false)
        ) {
            prefs.edit { putBoolean("asked_notifications", true) }
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            start()
        }
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun start() {
        val link = url ?: return
        val resolution = Settings.defaultResolution(this)
        val kbps = Settings.audioKbps(this)
        val options = DownloadOptions(
            url = link,
            mode = mode,
            maxResolution = resolution,
            audioKbps = kbps,
            preferH264 = Settings.preferH264(this),
        )
        val quality = when (mode) {
            Mode.VIDEO -> resolution?.let { "até ${it}p" } ?: "Melhor qualidade"
            Mode.AUDIO -> "$kbps kbps"
        }
        val placeholder = when (UrlUtils.platformOf(link)) {
            Platform.YOUTUBE -> "Vídeo do YouTube"
            Platform.INSTAGRAM -> "Post do Instagram"
            Platform.OTHER -> UrlUtils.host(link) ?: "Download"
        }
        val id = Downloads.enqueue(this, options, placeholder, quality, null, titleIsPlaceholder = true)
        message = "Baixando ${mode.ext.uppercase()} · $quality"
        detail = "Acompanhe pela notificação. O arquivo vai para Download/${MediaSaver.FOLDER}."
        Settings.setMode(this, mode)
        finishWhenRunning(id)
    }

    /**
     * Fica visível até o download começar de fato: assim o Android permite que ele rode como
     * serviço em primeiro plano (com notificação), mesmo depois que esta tela fechar.
     */
    private fun finishWhenRunning(id: UUID) {
        lifecycleScope.launch {
            withTimeoutOrNull(8_000) {
                WorkManager.getInstance(this@QuickDownloadActivity)
                    .getWorkInfoByIdFlow(id)
                    .first { it == null || it.state != WorkInfo.State.ENQUEUED }
            }
            delay(1_200)
            finish()
        }
    }
}

@androidx.compose.runtime.Composable
private fun QuickSheet(
    title: String,
    detail: String,
    mode: Mode,
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val noRipple = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x66000000))
            .clickable(interactionSource = noRipple, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(16.dp)
                .clickable(interactionSource = noRipple, indication = null) { },
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (mode == Mode.AUDIO) AppIcons.MusicNote else AppIcons.Movie,
                            null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                if (detail.isNotEmpty()) {
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onOpenApp) { Text("Abrir o Baixador") }
                    TextButton(onClick = onDismiss) { Text("OK") }
                }
            }
        }
    }
}
