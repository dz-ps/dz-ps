package com.dzps.baixador.engine

import java.net.URI

enum class Platform(val label: String) {
    YOUTUBE("YouTube"),
    INSTAGRAM("Instagram"),
    OTHER("Link");
}

object UrlUtils {

    private val URL_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    /**
     * Pega o primeiro link de um texto. Os apps costumam compartilhar coisas como
     * "Olha esse vídeo! https://youtu.be/abc" — aqui sobra só o link.
     */
    fun extractUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = URL_REGEX.find(text) ?: return null
        return match.value.trimEnd('.', ',', ')', ']', '!', '?', ';', ':')
    }

    fun host(url: String): String? = runCatching {
        URI(url).host?.lowercase()?.removePrefix("www.")?.removePrefix("m.")
    }.getOrNull()

    fun platformOf(url: String): Platform {
        val h = host(url) ?: return Platform.OTHER
        return when {
            h == "youtu.be" || h == "youtube.com" || h.endsWith(".youtube.com") ||
                h == "youtube-nocookie.com" -> Platform.YOUTUBE
            h == "instagram.com" || h.endsWith(".instagram.com") || h == "instagr.am" ->
                Platform.INSTAGRAM
            else -> Platform.OTHER
        }
    }

    fun isValidHttpUrl(text: String): Boolean = runCatching {
        val uri = URI(text.trim())
        (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()
    }.getOrDefault(false)
}
