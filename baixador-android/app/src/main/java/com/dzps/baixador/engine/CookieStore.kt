package com.dzps.baixador.engine

import android.content.Context
import android.webkit.CookieManager
import java.io.File

/**
 * Guarda os cookies do Instagram (depois que o usuário entra na conta pela tela de login)
 * num arquivo no formato que o yt-dlp entende. Fica só no armazenamento privado do app.
 */
object CookieStore {

    private const val FILE_NAME = "instagram_cookies.txt"
    const val INSTAGRAM_URL = "https://www.instagram.com"

    fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun isInstagramLoggedIn(context: Context): Boolean = file(context).let {
        it.exists() && it.readText().contains("\tsessionid\t")
    }

    /** Caminho do arquivo de cookies para usar com esse link, ou null. */
    fun cookiesFor(context: Context, url: String): String? {
        if (UrlUtils.platformOf(url) != Platform.INSTAGRAM) return null
        val f = file(context)
        return if (f.exists() && f.length() > 0) f.absolutePath else null
    }

    /** Lê os cookies da WebView e salva. Retorna true se encontrou uma sessão logada. */
    fun saveFromWebView(context: Context): Boolean {
        val manager = CookieManager.getInstance()
        manager.flush()
        val raw = manager.getCookie(INSTAGRAM_URL) ?: return false
        val content = toNetscape(raw, ".instagram.com", System.currentTimeMillis() / 1000)
        if (!content.contains("\tsessionid\t")) return false
        file(context).writeText(content)
        return true
    }

    fun logout(context: Context) {
        file(context).delete()
        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
        }
    }

    /**
     * Converte "a=1; b=2" (formato do CookieManager) para o formato Netscape/cookies.txt.
     */
    fun toNetscape(cookieHeader: String, domain: String, nowEpochSeconds: Long): String {
        val expiry = nowEpochSeconds + 365L * 24 * 3600
        val sb = StringBuilder("# Netscape HTTP Cookie File\n")
        cookieHeader.split(";")
            .map { it.trim() }
            .filter { it.contains("=") }
            .forEach { pair ->
                val name = pair.substringBefore("=").trim()
                val value = pair.substringAfter("=").trim()
                if (name.isNotEmpty()) {
                    sb.append(domain).append("\tTRUE\t/\tTRUE\t")
                        .append(expiry).append('\t')
                        .append(name).append('\t')
                        .append(value).append('\n')
                }
            }
        return sb.toString()
    }
}
