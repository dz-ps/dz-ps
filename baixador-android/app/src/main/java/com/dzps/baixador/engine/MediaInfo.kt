package com.dzps.baixador.engine

import org.json.JSONArray
import org.json.JSONObject

data class MediaInfo(
    val url: String,
    val title: String,
    val uploader: String?,
    val thumbnail: String?,
    val durationSeconds: Long?,
    val extractor: String,
    /** Quantos itens: 1 para vídeo comum, N para carrossel do Instagram ou playlist. */
    val itemCount: Int,
    /** Resoluções disponíveis (menor lado, ex.: 2160, 1080, 720), da maior para a menor. */
    val resolutions: List<Int>,
    val hasVideo: Boolean,
    val isLive: Boolean,
)

object MediaInfoParser {

    /**
     * O yt-dlp imprime o JSON numa linha só, mas às vezes escreve avisos antes.
     * Tenta: texto inteiro → última linha que é um objeto JSON → do primeiro "{" até o fim.
     */
    fun parse(stdout: String, originalUrl: String): MediaInfo {
        val lines = stdout.lines()
        val firstBrace = lines.indexOfFirst { it.trimStart().startsWith("{") }
        val candidates = sequence {
            yield(stdout.trim())
            lines.asReversed()
                .map { it.trim() }
                .firstOrNull { it.startsWith("{") && it.endsWith("}") }
                ?.let { yield(it) }
            if (firstBrace >= 0) yield(lines.drop(firstBrace).joinToString("\n"))
        }
        val root = candidates
            .mapNotNull { text -> runCatching { JSONObject(text) }.getOrNull() }
            .firstOrNull { it.has("id") || it.has("title") || it.has("entries") }
            ?: throw IllegalArgumentException("Resposta vazia do yt-dlp")
        return parse(root, originalUrl)
    }

    fun parse(root: JSONObject, originalUrl: String): MediaInfo {
        val entries = root.optJSONArray("entries")?.objects().orEmpty()
        val isPlaylist = root.optString("_type") == "playlist"
        val first = entries.firstOrNull()

        val allFormats = buildList {
            addAll(root.optJSONArray("formats")?.objects().orEmpty())
            entries.forEach { addAll(it.optJSONArray("formats")?.objects().orEmpty()) }
        }
        val videoFormats = allFormats.filter { isVideo(it) }

        val resolutions = videoFormats
            .mapNotNull { resolutionOf(it) }
            .plus(listOfNotNull(resolutionOf(root)))
            .filter { it in 100..10000 }
            .distinct()
            .sortedDescending()

        val title = root.str("title") ?: first?.str("title") ?: root.str("id") ?: "Sem título"
        val thumbnail = root.str("thumbnail") ?: bestThumbnail(root)
            ?: first?.str("thumbnail") ?: first?.let { bestThumbnail(it) }

        val vcodecRoot = root.str("vcodec")
        val hasVideo = videoFormats.isNotEmpty() ||
            (vcodecRoot != null && vcodecRoot != "none") ||
            (isPlaylist && entries.isNotEmpty() && allFormats.isEmpty()) ||
            (allFormats.isEmpty() && root.optString("ext") in setOf("mp4", "webm", "mkv", "mov"))

        return MediaInfo(
            url = root.str("webpage_url") ?: originalUrl,
            title = title,
            uploader = root.str("uploader") ?: root.str("channel") ?: first?.str("uploader")
                ?: first?.str("channel"),
            thumbnail = thumbnail,
            durationSeconds = (root.optDouble("duration").takeIf { !it.isNaN() }
                ?: first?.optDouble("duration")?.takeIf { !it.isNaN() })?.toLong(),
            extractor = root.str("extractor_key") ?: root.str("extractor") ?: "",
            itemCount = if (isPlaylist) maxOf(entries.size, root.optInt("playlist_count", 0), 1) else 1,
            resolutions = resolutions,
            hasVideo = hasVideo,
            isLive = root.optBoolean("is_live", false),
        )
    }

    private fun isVideo(f: JSONObject): Boolean {
        val vcodec = f.str("vcodec")
        if (vcodec == "none") return false
        // Storyboards (miniaturas da barra de progresso) não são vídeo
        if (f.optString("format_note").contains("storyboard", ignoreCase = true)) return false
        if (f.optString("ext") == "mhtml") return false
        return vcodec != null || f.optInt("height", 0) > 0
    }

    /** "Resolução" no sentido do yt-dlp: o menor lado (um Short 1080x1920 é 1080p). */
    private fun resolutionOf(f: JSONObject): Int? {
        val w = f.optInt("width", 0)
        val h = f.optInt("height", 0)
        return when {
            w > 0 && h > 0 -> minOf(w, h)
            h > 0 -> h
            else -> null
        }
    }

    private fun bestThumbnail(obj: JSONObject): String? {
        val thumbs = obj.optJSONArray("thumbnails")?.objects().orEmpty()
        return thumbs
            .filter { it.str("url") != null }
            .maxByOrNull { it.optInt("preference", 0) * 100000 + it.optInt("width", 0) }
            ?.str("url")
    }

    private fun JSONObject.str(key: String): String? =
        if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotBlank() } else null

    private fun JSONArray.objects(): List<JSONObject> =
        (0 until length()).mapNotNull { optJSONObject(it) }
}

fun Int.resolutionLabel(): String = when {
    this >= 4320 -> "${this}p (8K)"
    this >= 2160 -> "${this}p (4K)"
    this >= 1440 -> "${this}p (2K)"
    this >= 1080 -> "${this}p (Full HD)"
    this >= 720 -> "${this}p (HD)"
    else -> "${this}p"
}

fun Long.formatDuration(): String {
    val h = this / 3600
    val m = (this % 3600) / 60
    val s = this % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
