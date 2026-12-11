package com.dzps.baixador.engine

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** Preferências simples do usuário. */
object Settings {
    private const val NAME = "settings"
    private const val KEY_AUTO_UPDATE = "auto_update"
    private const val KEY_PREFER_H264 = "prefer_h264"
    private const val KEY_MODE = "mode"
    private const val KEY_AUDIO_KBPS = "audio_kbps"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun autoUpdate(context: Context) = prefs(context).getBoolean(KEY_AUTO_UPDATE, true)
    fun setAutoUpdate(context: Context, value: Boolean) =
        prefs(context).edit { putBoolean(KEY_AUTO_UPDATE, value) }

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
}
