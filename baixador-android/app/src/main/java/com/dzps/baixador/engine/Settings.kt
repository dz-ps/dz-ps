package com.dzps.baixador.engine

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** Preferências simples do usuário. */
object Settings {
    private const val NAME = "settings"
    private const val KEY_AUTO_UPDATE = "auto_update"
    private const val KEY_NIGHTLY = "nightly"
    private const val KEY_PREFER_H264 = "prefer_h264"
    private const val KEY_MODE = "mode"
    private const val KEY_AUDIO_KBPS = "audio_kbps"
    private const val KEY_DEFAULT_RESOLUTION = "default_resolution"
    private const val KEY_DETECT_CLIPBOARD = "detect_clipboard"
    private const val KEY_LAST_CLIP_STAMP = "last_clip_stamp"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun autoUpdate(context: Context) = prefs(context).getBoolean(KEY_AUTO_UPDATE, true)
    fun setAutoUpdate(context: Context, value: Boolean) =
        prefs(context).edit { putBoolean(KEY_AUTO_UPDATE, value) }

    /** Usa o canal "nightly" do yt-dlp (correções mais rápidas). */
    fun nightly(context: Context) = prefs(context).getBoolean(KEY_NIGHTLY, false)
    fun setNightly(context: Context, value: Boolean) =
        prefs(context).edit { putBoolean(KEY_NIGHTLY, value) }

    fun preferH264(context: Context) = prefs(context).getBoolean(KEY_PREFER_H264, true)
    fun setPreferH264(context: Context, value: Boolean) =
        prefs(context).edit { putBoolean(KEY_PREFER_H264, value) }

    fun mode(context: Context): Mode =
        runCatching { Mode.valueOf(prefs(context).getString(KEY_MODE, Mode.VIDEO.name)!!) }
            .getOrDefault(Mode.VIDEO)
    fun setMode(context: Context, value: Mode) =
        prefs(context).edit { putString(KEY_MODE, value.name) }

    fun audioKbps(context: Context) = prefs(context).getInt(KEY_AUDIO_KBPS, 320)
    fun setAudioKbps(context: Context, value: Int) =
        prefs(context).edit { putInt(KEY_AUDIO_KBPS, value) }

    /** Resolução máxima padrão do vídeo; null = melhor disponível. Padrão: 1080p. */
    fun defaultResolution(context: Context): Int? =
        prefs(context).getInt(KEY_DEFAULT_RESOLUTION, 1080).takeIf { it > 0 }
    fun setDefaultResolution(context: Context, value: Int?) =
        prefs(context).edit { putInt(KEY_DEFAULT_RESOLUTION, value ?: 0) }

    fun detectClipboard(context: Context) = prefs(context).getBoolean(KEY_DETECT_CLIPBOARD, true)
    fun setDetectClipboard(context: Context, value: Boolean) =
        prefs(context).edit { putBoolean(KEY_DETECT_CLIPBOARD, value) }

    fun lastClipStamp(context: Context) = prefs(context).getLong(KEY_LAST_CLIP_STAMP, 0L)
    fun setLastClipStamp(context: Context, value: Long) =
        prefs(context).edit { putLong(KEY_LAST_CLIP_STAMP, value) }
}

/** Escolhe a resolução a pré-selecionar: a maior disponível que não passa do padrão. */
fun pickResolution(available: List<Int>, preferred: Int?): Int? {
    if (preferred == null) return null
    val max = available.maxOrNull() ?: return null
    if (max <= preferred) return null // "Melhor" já respeita o padrão
    return available.filter { it <= preferred }.maxOrNull() ?: available.minOrNull()
}

fun resolutionChoiceLabel(res: Int?): String = when (res) {
    null -> "Melhor disponível"
    1080 -> "Até 1080p (recomendado)"
    else -> "Até ${res}p"
}
