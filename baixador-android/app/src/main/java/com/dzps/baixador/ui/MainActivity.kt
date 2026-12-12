package com.dzps.baixador.ui

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.dzps.baixador.engine.Platform
import com.dzps.baixador.engine.Settings
import com.dzps.baixador.engine.UrlUtils
import com.dzps.baixador.history.HistoryEntry
import com.dzps.baixador.history.SavedFile
import com.dzps.baixador.ui.theme.BaixadorTheme

class MainActivity : ComponentActivity(), MainActions {

    private val vm: MainViewModel by viewModels()

    /** Download cujo arquivo o usuário pediu para apagar, aguardando a confirmação do Android. */
    private var pendingDelete: HistoryEntry? = null
    private var lastClipText: String? = null

    private val storagePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) requestDownload()
        else vm.message("Sem permissão de armazenamento não dá para salvar em Download.")
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Com ou sem permissão, o download segue; só não aparece a notificação.
        vm.startDownload()
    }

    private val instagramLogin = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.refreshInstagramLogin()
        if (it.resultCode == RESULT_OK) vm.message("Instagram conectado ✓ Tente de novo.")
    }

    private val deleteConfirmation = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        val entry = pendingDelete
        pendingDelete = null
        if (it.resultCode != RESULT_OK || entry == null) return@registerForActivityResult
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            vm.onFileDeleted(entry) // No Android 11+ o próprio sistema já apagou.
        } else {
            deleteFiles(entry) // Android 10: agora temos permissão, tenta de novo.
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            BaixadorTheme {
                MainScreen(vm, this)
            }
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.reloadSettings()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // O Android só deixa ler a área de transferência com o app em foco.
        if (hasFocus) checkClipboard()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
            lastClipText = UrlUtils.extractUrl(text)
            vm.onSharedText(text)
            // Evita reprocessar o mesmo link ao girar a tela
            setIntent(Intent(this, MainActivity::class.java))
        }
    }

    /** Sugere o link do YouTube/Instagram copiado, uma vez por cópia. */
    private fun checkClipboard() {
        if (!Settings.detectClipboard(this)) return
        val cm = getSystemService(ClipboardManager::class.java) ?: return
        val description = runCatching { cm.primaryClipDescription }.getOrNull() ?: return
        if (!description.hasMimeType("text/*")) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val stamp = description.timestamp
            if (stamp == Settings.lastClipStamp(this)) return
            Settings.setLastClipStamp(this, stamp)
        }
        val text = runCatching { cm.primaryClip?.getItemAt(0)?.text?.toString() }.getOrNull() ?: return
        val url = UrlUtils.extractUrl(text) ?: return
        if (url == lastClipText) return
        lastClipText = url
        if (UrlUtils.platformOf(url) == Platform.OTHER) return
        vm.onClipboardLink(url)
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    override fun requestDownload() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            !granted(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        ) {
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= 33 &&
            !granted(Manifest.permission.POST_NOTIFICATIONS) &&
            !prefs.getBoolean("asked_notifications", false)
        ) {
            prefs.edit { putBoolean("asked_notifications", true) }
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        vm.startDownload()
    }

    override fun pasteFromClipboard(): String? {
        val cm = getSystemService(ClipboardManager::class.java) ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(this)?.toString()?.also { lastClipText = UrlUtils.extractUrl(it) }
    }

    override fun openFile(file: SavedFile) {
        val uri = file.uri?.let(Uri::parse) ?: return
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, file.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            vm.message("Nenhum app para abrir esse arquivo.")
        } catch (e: SecurityException) {
            vm.message("O arquivo não está mais disponível.")
        }
    }

    override fun shareFile(file: SavedFile) {
        val uri = file.uri?.let(Uri::parse) ?: return
        val send = Intent(Intent.ACTION_SEND)
            .setType(file.mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(file.name, uri)
        try {
            startActivity(Intent.createChooser(send, file.name))
        } catch (e: Exception) {
            vm.message("Não foi possível compartilhar esse arquivo.")
        }
    }

    override fun deleteFiles(entry: HistoryEntry) {
        val uris = entry.files.mapNotNull { it.uri?.let(Uri::parse) }
        if (uris.isEmpty()) {
            vm.removeFromHistory(entry)
            return
        }
        try {
            uris.forEach { contentResolver.delete(it, null, null) }
            vm.onFileDeleted(entry)
        } catch (e: SecurityException) {
            // O arquivo não é mais "do app" (ex.: o app foi reinstalado): o Android pede confirmação.
            val sender = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                    MediaStore.createDeleteRequest(contentResolver, uris).intentSender
                Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException ->
                    e.userAction.actionIntent.intentSender
                else -> null
            }
            if (sender != null) {
                pendingDelete = entry
                deleteConfirmation.launch(IntentSenderRequest.Builder(sender).build())
            } else {
                vm.message("Não foi possível apagar. Apague pelo gerenciador de arquivos (Download/Baixador).")
            }
        } catch (e: Exception) {
            vm.message("Não foi possível apagar o arquivo.")
        }
    }

    override fun openInstagramLogin() {
        instagramLogin.launch(Intent(this, InstagramLoginActivity::class.java))
    }

    override fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }
}
