package com.dzps.baixador.engine

/** Linha de progresso do yt-dlp, ex.: "[download]  45.2% of ~ 120.50MiB at 2.50MiB/s ETA 00:30". */
data class ProgressLine(
    val percent: Float,
    val totalBytes: Long?,
    val speedBytesPerSecond: Long?,
    val etaSeconds: Long?,
)

/** Lê a saída do yt-dlp. Puro Kotlin, testável na JVM. */
object OutputParser {

    private val PERCENT = Regex("""^\[download]\s+([\d.]+)%""")
    private val TOTAL = Regex("""\bof\s+~?\s*([\d.]+)\s*([KMGTP]?i?B)\b""")
    private val SPEED = Regex("""\bat\s+([\d.]+)\s*([KMGTP]?i?B)/s""")
    private val ETA = Regex("""\bETA\s+(\d+(?::\d+)+)""")
    private val DESTINATION = Regex("""^\[download] Destination:\s+(.+)$""")
    private val ID_SUFFIX = Regex("""^(.*) \[([^\]\s]+)]$""")
    private val FORMAT_SUFFIX = Regex("""\.f[\w-]+$""")

    fun parseProgress(line: String): ProgressLine? {
        val percent = PERCENT.find(line)?.groupValues?.get(1)?.toFloatOrNull() ?: return null
        val total = TOTAL.find(line)?.let { toBytes(it.groupValues[1], it.groupValues[2]) }
        val speed = SPEED.find(line)?.let { toBytes(it.groupValues[1], it.groupValues[2]) }
        val eta = ETA.find(line)?.groupValues?.get(1)?.let(::parseClock)
        return ProgressLine(percent, total, speed, eta)
    }

    fun toBytes(number: String, unit: String): Long? {
        val n = number.toDoubleOrNull() ?: return null
        val mult = when (unit) {
            "B" -> 1.0
            "KiB" -> 1024.0
            "MiB" -> 1024.0 * 1024
            "GiB" -> 1024.0 * 1024 * 1024
            "TiB" -> 1024.0 * 1024 * 1024 * 1024
            "KB" -> 1e3
            "MB" -> 1e6
            "GB" -> 1e9
            "TB" -> 1e12
            else -> return null
        }
        return (n * mult).toLong()
    }

    /** "01:02:03" → 3723; "02:03" → 123. */
    fun parseClock(text: String): Long? {
        val parts = text.split(":").map { it.toLongOrNull() ?: return null }
        return parts.fold(0L) { acc, p -> acc * 60 + p }
    }

    /** Caminho do arquivo em "[download] Destination: /pasta/Título [id].f137.mp4". */
    fun destination(line: String): String? = DESTINATION.find(line.trim())?.groupValues?.get(1)

    /**
     * Título e id a partir do nome do arquivo gerado com o modelo "%(title)s [%(id)s].%(ext)s".
     * Ex.: "/x/Meu vídeo [abc123].f137.mp4" → ("Meu vídeo", "abc123").
     */
    fun titleAndId(path: String): Pair<String, String?> {
        var name = path.substringAfterLast('/')
        name = name.substringBeforeLast('.', name)
        name = name.replace(FORMAT_SUFFIX, "")
        name = name.replace(Regex(""" \(trecho [^)]*\)$"""), "")
        val m = ID_SUFFIX.find(name) ?: return name.trim() to null
        return m.groupValues[1].trim() to m.groupValues[2]
    }
}

/** Formata bytes como "85 MB", "1,2 GB". */
fun Long.formatBytes(): String {
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = this.toDouble()
    var i = 0
    while (value >= 1000 && i < units.lastIndex) {
        value /= 1000
        i++
    }
    val text = if (value >= 10 || i <= 1) "%.0f".format(value) else "%.1f".format(value)
    return "${text.replace('.', ',')} ${units[i]}"
}

/** Tempo digitado pelo usuário: "90", "1:30", "1:02:03". */
object TimeInput {
    private val PATTERN = Regex("""^\d{1,6}(:\d{1,2}){0,2}$""")

    /** null = vazio; -1 = inválido. */
    fun parseSeconds(text: String): Long? {
        val t = text.trim().replace('.', ':').replace(',', ':')
        if (t.isEmpty()) return null
        if (!PATTERN.matches(t)) return -1
        val parts = t.split(":").map { it.toLong() }
        if (parts.size > 1 && parts.drop(1).any { it >= 60 }) return -1
        return parts.fold(0L) { acc, p -> acc * 60 + p }
    }

    /** 90 → "1m30s", 3723 → "1h02m03s", 45 → "45s" (usado em nomes de arquivo). */
    fun compactLabel(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> "%dh%02dm%02ds".format(h, m, s)
            m > 0 -> "%dm%02ds".format(m, s)
            else -> "${s}s"
        }
    }
}
