package com.example.voice

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID
import kotlin.math.sqrt

class AmharicTtsManager(
    context: Context,
    private val onSpeakingStateChanged: (Boolean) -> Unit
) {
    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private var pendingSpeech: String? = null
    private var speechRate: Float = 1.0f
    private val mainHandler = Handler(Looper.getMainLooper())

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isInitialized = true
                val amharicLocale = Locale.forLanguageTag("am-ET")
                val result = tts?.setLanguage(amharicLocale)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.language = Locale.getDefault()
                }
                tts?.setSpeechRate(speechRate)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { onSpeakingStateChanged(true) }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post { onSpeakingStateChanged(false) }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post { onSpeakingStateChanged(false) }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainHandler.post { onSpeakingStateChanged(false) }
                    }
                })
                pendingSpeech?.let {
                    pendingSpeech = null
                    speak(it)
                }
            }
        }
    }

    fun setSpeechRate(rate: Float) {
        speechRate = rate.coerceIn(0.6f, 1.8f)
        tts?.setSpeechRate(speechRate)
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        if (!isInitialized) {
            pendingSpeech = text
            return
        }
        tts?.setSpeechRate(speechRate)
        val utteranceId = UUID.randomUUID().toString()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stop() {
        tts?.stop()
        onSpeakingStateChanged(false)
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
    }
}

class AmharicSpeechRecognizerManager(
    private val context: Context,
    private val onListeningStateChanged: (Boolean) -> Unit,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onErrorMessage: (String) -> Unit
) {
    private var speechRecognizer: SpeechRecognizer? = null
    private var isCurrentlyListening = false

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening() {
        if (!isAvailable()) {
            onListeningStateChanged(false)
            onErrorMessage("በዚህ መሳሪያ ላይ የድምጽ ማወቂያ (Speech Recognition) አገልግሎት አልተገኘም። ከታች በጽሑፍ መጻፍ ይችላሉ።")
            return
        }

        stopListeningInternal()

        val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isCurrentlyListening = true
                onListeningStateChanged(true)
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {}

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                isCurrentlyListening = false
                onListeningStateChanged(false)
            }

            override fun onError(error: Int) {
                isCurrentlyListening = false
                onListeningStateChanged(false)
                onErrorMessage(mapSpeechError(error))
            }

            override fun onResults(results: Bundle?) {
                isCurrentlyListening = false
                onListeningStateChanged(false)
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = matches?.firstOrNull()?.trim().orEmpty()
                if (spoken.isNotEmpty()) {
                    onFinalResult(spoken)
                } else {
                    onErrorMessage("ምንም ድምጽ አልተሰማም። እባክዎን እንደገና ይሞክሩ።")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    onPartialResult(partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "am-ET")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "am-ET")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }

        isCurrentlyListening = true
        onListeningStateChanged(true)
        recognizer.startListening(intent)
    }

    fun stopListening() {
        stopListeningInternal()
        onListeningStateChanged(false)
    }

    private fun stopListeningInternal() {
        isCurrentlyListening = false
        speechRecognizer?.let {
            try {
                it.stopListening()
                it.cancel()
                it.destroy()
            } catch (_: Exception) {
            }
        }
        speechRecognizer = null
    }

    fun destroy() {
        stopListeningInternal()
    }

    private fun mapSpeechError(error: Int): String {
        return when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "የማይክሮፎን ድምጽ መቅዳት አልተቻለም።"
            SpeechRecognizer.ERROR_CLIENT -> "የድምጽ ማወቂያው ተቋርጧል።"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "የማይክሮፎን ፍቃድ ያስፈልጋል።"
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "የኢንተርኔት ግንኙነት ችግር አጋጥሟል።"
            SpeechRecognizer.ERROR_NO_MATCH -> "ትዕዛዙን መረዳት አልቻልኩም። እባክዎን እንደገና ይናገሩ።"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "የድምጽ ማወቂያው ስራ ላይ ነው። ትንሽ ቆይተው ይሞክሩ።"
            SpeechRecognizer.ERROR_SERVER -> "የድምጽ አገልግሎት ሰርቨር ችግር አጋጥሟል።"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "ድምጽ አልተሰማም። እባክዎን እንደገና ይሞክሩ።"
            else -> "የድምጽ ማወቂያ ስህተት አጋጥሟል።"
        }
    }
}

class ShakeDetector(
    context: Context,
    private val onShakeDetected: () -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var shakeTimestampMs: Long = 0L
    private var shakeCount: Int = 0
    private var lastTriggerMs: Long = 0L
    private var isRegistered = false

    fun start() {
        if (isRegistered || accelerometer == null) return
        sensorManager?.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI)
        isRegistered = true
    }

    fun stop() {
        if (!isRegistered) return
        sensorManager?.unregisterListener(this)
        isRegistered = false
        shakeCount = 0
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val values = event?.values ?: return
        val gX = values[0] / SensorManager.GRAVITY_EARTH
        val gY = values[1] / SensorManager.GRAVITY_EARTH
        val gZ = values[2] / SensorManager.GRAVITY_EARTH

        val gForce = sqrt(gX * gX + gY * gY + gZ * gZ)
        if (gForce > SHAKE_THRESHOLD_GRAVITY) {
            val now = System.currentTimeMillis()
            if (now - lastTriggerMs < TRIGGER_COOLDOWN_MS) return

            if (shakeTimestampMs + SHAKE_WINDOW_MS < now) {
                shakeCount = 0
            }
            shakeTimestampMs = now
            shakeCount++

            if (shakeCount >= REQUIRED_SHAKE_COUNT) {
                shakeCount = 0
                lastTriggerMs = now
                onShakeDetected()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    companion object {
        private const val SHAKE_THRESHOLD_GRAVITY = 2.4f
        private const val SHAKE_WINDOW_MS = 600L
        private const val TRIGGER_COOLDOWN_MS = 1800L
        private const val REQUIRED_SHAKE_COUNT = 2
    }
}
