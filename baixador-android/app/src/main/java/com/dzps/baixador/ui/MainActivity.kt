package com.dzps.baixador.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.dzps.baixador.download.DownloadItem
import com.dzps.baixador.ui.theme.BaixadorTheme

class MainActivity : ComponentActivity(), MainActions {

    private val vm: MainViewModel by viewModels()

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
        if (it.resultCode == RESULT_OK) vm.message("Instagram conectado ✓")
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            vm.onSharedText(intent.getStringExtra(Intent.EXTRA_TEXT) ?: intent.getStringExtra(Intent.EXTRA_SUBJECT))
            // Evita reprocessar o mesmo link ao girar a tela
            setIntent(Intent(this, MainActivity::class.java))
        }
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
        return clip.getItemAt(0).coerceToText(this)?.toString()
    }

    override fun openFile(file: DownloadItem.SavedFile) {
        val uri = file.uri ?: return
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

    override fun shareFile(file: DownloadItem.SavedFile) {
        val uri = file.uri ?: return
        val send = Intent(Intent.ACTION_SEND)
            .setType(file.mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, file.name))
    }

    override fun openInstagramLogin() {
        instagramLogin.launch(Intent(this, InstagramLoginActivity::class.java))
    }
}
