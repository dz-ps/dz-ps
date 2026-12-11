@file:OptIn(ExperimentalMaterial3Api::class)

package com.dzps.baixador.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.dzps.baixador.engine.CookieStore
import com.dzps.baixador.ui.theme.BaixadorTheme

/**
 * Abre a página oficial de login do Instagram. Depois que o usuário entra, o app guarda
 * os cookies da sessão (só no celular) para o yt-dlp conseguir baixar posts que exigem login.
 * A senha é digitada direto no site do Instagram; o app nunca a vê nem guarda.
 */
class InstagramLoginActivity : ComponentActivity() {

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            BaixadorTheme {
                var loading by remember { mutableStateOf(true) }
                var webView by remember { mutableStateOf<WebView?>(null) }

                BackHandler {
                    val wv = webView
                    if (wv != null && wv.canGoBack()) wv.goBack() else finish()
                }

                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("Entrar no Instagram") },
                            navigationIcon = {
                                IconButton(onClick = { finish() }) { Icon(Icons.Default.Close, "Fechar") }
                            },
                            actions = { TextButton(onClick = { tryFinishLogin(manual = true) }) { Text("Concluir") } },
                        )
                    },
                ) { padding ->
                    Column(Modifier.padding(padding)) {
                        Text(
                            "Entre normalmente na sua conta. Você digita a senha no site do próprio Instagram; " +
                                "o app só guarda o cookie de sessão, neste celular, para baixar posts que exigem login.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    CookieManager.getInstance().setAcceptCookie(true)
                                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                    webViewClient = object : WebViewClient() {
                                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                            loading = true
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            loading = false
                                            // Saiu da tela de login e já tem sessão? Então terminou.
                                            if (url != null && !url.contains("/accounts/login")) {
                                                tryFinishLogin(manual = false)
                                            }
                                        }
                                    }
                                    loadUrl("${CookieStore.INSTAGRAM_URL}/accounts/login/")
                                    webView = this
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    private fun tryFinishLogin(manual: Boolean) {
        if (isFinishing) return
        if (CookieStore.saveFromWebView(this)) {
            setResult(RESULT_OK)
            finish()
        } else if (manual) {
            Toast.makeText(this, "Ainda não detectei o login. Entre na sua conta primeiro.", Toast.LENGTH_LONG).show()
        }
    }
}
