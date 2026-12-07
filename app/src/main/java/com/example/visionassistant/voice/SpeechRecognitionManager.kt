
package com.example.visionassistant.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

class SpeechRecognitionManager(
    context: Context,
    private val onResult: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onListening: (Boolean) -> Unit,
    private val onLanguageDetected: (String) -> Unit = {}
) {
    private val appContext = context.applicationContext

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    private var detectedLanguage = "en-IN"

    private val supportedLanguages = arrayListOf(
        "en-IN",
        "ta-IN",
        "te-IN",
        "kn-IN",
        "hi-IN"
    )

    fun startListening(preferredLanguage: String? = null) {
        if (isListening) return

        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            onError(
                "Speech recognition is unavailable. Check your phone's speech service."
            )
            return
        }

        try {
            if (speechRecognizer == null) {
                speechRecognizer =
                    SpeechRecognizer.createSpeechRecognizer(appContext)

                speechRecognizer?.setRecognitionListener(
                    object : RecognitionListener {

                        override fun onReadyForSpeech(params: Bundle?) {
                            isListening = true
                            onListening(true)
                            Log.d("VisionAssistant", "Speech recognition ready")
                        }

                        override fun onBeginningOfSpeech() {
                            Log.d("VisionAssistant", "Speech detected")
                        }

                        override fun onRmsChanged(rmsdB: Float) {}

                        override fun onBufferReceived(buffer: ByteArray?) {}

                        override fun onEndOfSpeech() {
                            isListening = false
                            onListening(false)
                        }

                        override fun onError(error: Int) {
                            isListening = false
                            onListening(false)

                            Log.e(
                                "VisionAssistant",
                                "Speech error code: $error"
                            )

                            onError(getErrorMessage(error))
                        }

                        override fun onResults(results: Bundle?) {
                            isListening = false
                            onListening(false)

                            val matches = results?.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION
                            )

                            val spokenText = matches?.firstOrNull()

                            Log.d(
                                "VisionAssistant",
                                "Recognized speech: $matches"
                            )

                            if (!spokenText.isNullOrBlank()) {
                                onResult(spokenText)
                            } else {
                                onError(
                                    "No words recognized. Please try again."
                                )
                            }
                        }

                        override fun onPartialResults(
                            partialResults: Bundle?
                        ) {
                            Log.d(
                                "VisionAssistant",
                                "Partial results: ${
                                    partialResults?.getStringArrayList(
                                        SpeechRecognizer.RESULTS_RECOGNITION
                                    )
                                }"
                            )
                        }

                        override fun onEvent(
                            eventType: Int,
                            params: Bundle?
                        ) {}

                        // Bundle must NOT be nullable here.
                        override fun onLanguageDetection(results: Bundle) {
                            if (Build.VERSION.SDK_INT >= 34) {
                                val language = results.getString(
                                    SpeechRecognizer.DETECTED_LANGUAGE
                                )

                                if (!language.isNullOrBlank()) {
                                    detectedLanguage = language
                                    Log.d(
                                        "VisionAssistant",
                                        "Detected language: $language"
                                    )
                                    onLanguageDetected(language)
                                }
                            }
                        }
                    }
                )
            }

            val recognitionIntent = Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH
            ).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )

                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak clearly")

                if (preferredLanguage != null) {
                    // Manual language selection
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE,
                        preferredLanguage
                    )

                    detectedLanguage = preferredLanguage
                    onLanguageDetected(preferredLanguage)

                    Log.d(
                        "VisionAssistant",
                        "Manual language: $preferredLanguage"
                    )

                } else if (Build.VERSION.SDK_INT >= 34) {
                    // Automatic language detection
                    putExtra(
                        RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION,
                        true
                    )

                    putStringArrayListExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES,
                        ArrayList(supportedLanguages)
                    )

                    // Automatic language switching
                    putExtra(
                        RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH,
                        RecognizerIntent.LANGUAGE_SWITCH_BALANCED
                    )

                    putStringArrayListExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES,
                        ArrayList(supportedLanguages)
                    )

                    detectedLanguage = ""

                    Log.d(
                        "VisionAssistant",
                        "Automatic multilingual detection enabled"
                    )

                } else {
                    // Older Android versions use device default language
                    detectedLanguage = "en-IN"

                    Log.d(
                        "VisionAssistant",
                        "Automatic detection unavailable on this Android version"
                    )
                }
            }

            Log.d(
                "VisionAssistant",
                "Starting recognition: ${
                    preferredLanguage ?: "Automatic"
                }"
            )

            speechRecognizer?.startListening(recognitionIntent)

        } catch (e: Exception) {
            isListening = false
            onListening(false)

            Log.e(
                "VisionAssistant",
                "Recognition startup failed",
                e
            )

            onError("Unable to start speech recognition: ${e.message}")
        }
    }

    fun getDetectedLanguage(): String = detectedLanguage

    fun stopListening() {
        speechRecognizer?.cancel()
        isListening = false
        onListening(false)
    }

    fun destroy() {
        isListening = false
        speechRecognizer?.cancel()
        speechRecognizer?.destroy()
        speechRecognizer = null
        onListening(false)
    }

    private fun getErrorMessage(error: Int): String {
        return when (error) {
            SpeechRecognizer.ERROR_AUDIO ->
                "Audio recording error. Check your microphone."

            SpeechRecognizer.ERROR_CLIENT ->
                "Speech recognition client error. Try again."

            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                "Microphone permission is required."

            SpeechRecognizer.ERROR_NETWORK ->
                "Network error. Check your internet connection."

            SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                "Network timeout. Please try again."

            SpeechRecognizer.ERROR_NO_MATCH ->
                "No words recognized. Speak clearly and try again."

            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                "Speech service is busy. Wait and try again."

            SpeechRecognizer.ERROR_SERVER ->
                "Speech service server error."

            SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                "No speech heard. Speak after tapping the microphone."

            else ->
                "Speech recognition failed. Error code: $error"
        }
    }
}
