package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.ClockFormatMode

class AssistantPreferencesManager(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    fun getSpeechRate(): Float {
        return prefs.getFloat(KEY_SPEECH_RATE, DEFAULT_SPEECH_RATE).coerceIn(0.6f, 1.8f)
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.6f, 1.8f)
        prefs.edit().putFloat(KEY_SPEECH_RATE, clamped).apply()
    }

    fun isShakeToWakeEnabled(): Boolean {
        return prefs.getBoolean(KEY_SHAKE_TO_WAKE, DEFAULT_SHAKE_TO_WAKE)
    }

    fun setShakeToWakeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHAKE_TO_WAKE, enabled).apply()
    }

    fun getClockFormatMode(): ClockFormatMode {
        val raw = prefs.getString(KEY_CLOCK_FORMAT, ClockFormatMode.ETHIOPIAN_12H.code)
        return ClockFormatMode.fromCode(raw)
    }

    fun setClockFormatMode(mode: ClockFormatMode) {
        prefs.edit().putString(KEY_CLOCK_FORMAT, mode.code).apply()
    }

    fun isBackgroundServiceEnabled(): Boolean {
        return prefs.getBoolean(KEY_BACKGROUND_SERVICE, false)
    }

    fun setBackgroundServiceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BACKGROUND_SERVICE, enabled).apply()
    }

    companion object {
        private const val PREFS_NAME = "voice_assistant_prefs"
        private const val KEY_SPEECH_RATE = "pref_speech_rate"
        private const val KEY_SHAKE_TO_WAKE = "pref_shake_to_wake"
        private const val KEY_CLOCK_FORMAT = "pref_clock_format"
        private const val KEY_BACKGROUND_SERVICE = "pref_background_service"

        const val DEFAULT_SPEECH_RATE = 1.0f
        const val DEFAULT_SHAKE_TO_WAKE = true
    }
}
