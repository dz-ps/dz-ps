package com.dzps.baixador.engine

enum class Mode(val ext: String, val label: String) {
    VIDEO("mp4", "Vídeo MP4"),
    AUDIO("mp3", "Áudio MP3");
}

/**
 * O que baixar.
 * @param maxResolution menor lado do vídeo (1080 = 1080p, vale também para vídeos verticais);
 *   null = a melhor disponível.
 * @param audioKbps taxa de bits do MP3.
 * @param preferH264 entre vídeos da mesma resolução, prefere H.264, que abre em qualquer
 *   aparelho, galeria e WhatsApp. Resoluções sem H.264 (ex.: 4K no YouTube) vêm em VP9/AV1.
 */
data class DownloadOptions(
    val url: String,
    val mode: Mode,
    val maxResolution: Int? = null,
    val audioKbps: Int = 320,
    val preferH264: Boolean = true,
)

/** Monta os argumentos de linha de comando do yt-dlp. Puro Kotlin, testável na JVM. */
object YtDlpArgs {

    const val OUTPUT_TEMPLATE = "%(title).150B [%(id)s].%(ext)s"

    /** Corta a capa do MP3 em quadrado (fica bonita no player de música). */
    const val SQUARE_COVER_PPA =
        "ThumbnailsConvertor+FFmpeg_o:-c:v mjpeg -qmin 1 -qscale:v 1 " +
            "-vf crop=\"'if(gt(ih,iw),iw,ih)':'if(gt(iw,ih),ih,iw)'\""

    val AUDIO_BITRATES = listOf(320, 256, 192, 128)

    fun infoArgs(cookiesFile: String?): List<String> = buildList {
        add("--dump-single-json")
        add("--flat-playlist")
        add("--no-playlist")
        add("--no-warnings")
        cookiesFile?.let { add("--cookies"); add(it) }
    }

    fun formatSort(maxResolution: Int?, preferH264: Boolean): String = buildList {
        add(if (maxResolution != null) "res:$maxResolution" else "res")
        if (preferH264) {
            add("vcodec:h264")
            add("acodec:aac")
        }
    }.joinToString(",")

    fun downloadArgs(options: DownloadOptions, outputDir: String, cookiesFile: String?): List<String> =
        buildList {
            add("--newline")
            add("--no-playlist")
            add("--no-mtime")
            add("--no-overwrites")
            add("--concurrent-fragments"); add("4")
            add("--retries"); add("10")
            add("--fragment-retries"); add("10")
            add("--paths"); add(outputDir)
            add("-o"); add(OUTPUT_TEMPLATE)
            add("--embed-metadata")
            cookiesFile?.let { add("--cookies"); add(it) }

            when (options.mode) {
                Mode.VIDEO -> {
                    // Melhor vídeo + melhor áudio, juntos num MP4. Se não houver
                    // streams separados (comum no Instagram), pega o arquivo único.
                    add("-f"); add("bv*+ba/b")
                    add("-S"); add(formatSort(options.maxResolution, options.preferH264))
                    add("--merge-output-format"); add("mp4")
                    add("--remux-video"); add("mp4")
                }
                Mode.AUDIO -> {
                    add("-f"); add("ba/b")
                    add("--extract-audio")
                    add("--audio-format"); add("mp3")
                    add("--audio-quality"); add("${options.audioKbps}K")
                    add("--embed-thumbnail")
                    add("--convert-thumbnails"); add("jpg")
                    add("--ppa"); add(SQUARE_COVER_PPA)
                }
            }
        }
}
