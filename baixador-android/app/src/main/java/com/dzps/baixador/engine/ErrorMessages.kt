package com.dzps.baixador.engine

/** Tipo de erro, para a tela oferecer a ação certa (ex.: botão "Entrar no Instagram"). */
enum class ErrorKind { NETWORK, YOUTUBE_BLOCKED, INSTAGRAM_LOGIN, OTHER }

data class FriendlyError(val message: String, val kind: ErrorKind)

/** Traduz os erros do yt-dlp para mensagens que dá para entender. */
object ErrorMessages {

    private data class Rule(
        val needles: List<String>,
        val message: String,
        val kind: ErrorKind = ErrorKind.OTHER,
    )

    private val rules = listOf(
        Rule(
            listOf("unable to resolve host", "failed to resolve", "name resolution",
                "network is unreachable", "no address associated", "connection refused",
                "timed out", "connection reset"),
            "Sem conexão com a internet (ou ela caiu no meio). Verifique e tente de novo.",
            ErrorKind.NETWORK,
        ),
        Rule(
            listOf("there is no video in this post", "no video formats found",
                "no video in this"),
            "Esse post não tem vídeo — parece ser só foto."
        ),
        Rule(
            listOf("confirm you're not a bot", "confirm you’re not a bot", "not a bot"),
            "O YouTube limitou os pedidos temporariamente. Atualize o yt-dlp e tente de novo em alguns " +
                "minutos (trocar entre Wi-Fi e dados móveis também costuma resolver).",
            ErrorKind.YOUTUBE_BLOCKED,
        ),
        Rule(
            listOf("http error 429", "too many requests"),
            "O site bloqueou temporariamente por excesso de pedidos. Espere alguns minutos e tente de novo."
        ),
        Rule(
            listOf("confirm your age", "age-restricted", "age restricted", "inappropriate for some users"),
            "Vídeo com restrição de idade: o YouTube exige login para ele."
        ),
        Rule(
            listOf("login required", "rate-limit reached", "rate limit reached",
                "requested content is not available", "log in to", "login_required",
                "empty media response", "you need to log in", "locked behind the login"),
            "O Instagram pediu login para esse conteúdo. Entre na sua conta e tente de novo.",
            ErrorKind.INSTAGRAM_LOGIN,
        ),
        Rule(listOf("private video", "this video is private", "private account", "is private"),
            "Esse conteúdo é privado."),
        Rule(listOf("members-only", "members only", "join this channel"),
            "Vídeo exclusivo para membros do canal."),
        Rule(listOf("live event will begin", "premieres in", "this live event"),
            "Essa live/estreia ainda não começou."),
        Rule(listOf("not available in your country", "geo restricted", "geo-restricted"),
            "Esse vídeo não está disponível no seu país."),
        Rule(listOf("video unavailable", "this video has been removed", "404: not found",
            "http error 404", "page not found", "media not found"),
            "Vídeo indisponível ou removido."),
        Rule(listOf("unsupported url", "is not a valid url"),
            "Esse link não é suportado. Copie o link do vídeo/post (botão Compartilhar → Copiar link)."),
        Rule(listOf("requested format is not available"),
            "Essa qualidade não está disponível para esse vídeo. Escolha outra."),
        Rule(listOf("no space left", "enospc"),
            "Sem espaço no armazenamento do celular."),
    )

    private const val GENERIC = "Algo deu errado. Tente de novo."

    fun classify(raw: String?): FriendlyError {
        if (raw.isNullOrBlank()) return FriendlyError(GENERIC, ErrorKind.OTHER)
        val lower = raw.lowercase()
        rules.firstOrNull { rule -> rule.needles.any { lower.contains(it) } }
            ?.let { return FriendlyError(it.message, it.kind) }
        return FriendlyError(lastErrorLine(raw) ?: GENERIC, ErrorKind.OTHER)
    }

    fun friendly(raw: String?): String = classify(raw).message

    /** A última linha "ERROR: ..." do yt-dlp, sem o prefixo. */
    fun lastErrorLine(raw: String): String? = raw.lineSequence()
        .map { it.trim() }
        .lastOrNull { it.startsWith("ERROR:") }
        ?.removePrefix("ERROR:")
        ?.trim()
        ?.replace(Regex("""^\[[^\]]+]\s*"""), "")
        ?.replace(Regex("""^[\w-]{6,}:\s*"""), "")
        ?.trim()
        ?.take(300)
        ?.takeIf { it.isNotBlank() }
}
