
package com.example.visionassistant.voice

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID

class TtsManager(context: Context) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private var textToSpeech: TextToSpeech? = null
    private var isReady = false
    private var currentLanguage = "en-IN"

    private val mainHandler = Handler(Looper.getMainLooper())

    private var pendingText: String? = null
    private var pendingLanguage: String? = null
    private var pendingCallback: (() -> Unit)? = null

    init {
        textToSpeech = TextToSpeech(appContext, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isReady = true

            textToSpeech?.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {

                    override fun onStart(utteranceId: String?) {
                    }

                    override fun onDone(utteranceId: String?) {
                        val callback = pendingCallbacks.remove(utteranceId)
                        if (callback != null) {
                            mainHandler.post { callback.invoke() }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        pendingCallbacks.remove(utteranceId)
                    }

                    override fun onError(
                        utteranceId: String?,
                        errorCode: Int
                    ) {
                        pendingCallbacks.remove(utteranceId)
                    }
                }
            )

            val text = pendingText
            val language = pendingLanguage
            val callback = pendingCallback

            pendingText = null
            pendingLanguage = null
            pendingCallback = null

            if (!text.isNullOrBlank()) {
                speakInLanguage(text, language ?: currentLanguage, callback)
            } else {
                setLanguage(currentLanguage)
            }
        }
    }

    private val pendingCallbacks =
        mutableMapOf<String, () -> Unit>()

    fun setLanguage(languageCode: String) {
        currentLanguage = normalizeLanguage(languageCode)

        if (!isReady) return

        val locale = getLocale(currentLanguage)
        val result = textToSpeech?.setLanguage(locale)

        if (result == TextToSpeech.LANG_MISSING_DATA ||
            result == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            textToSpeech?.setLanguage(Locale.US)
        }
    }

    fun speak(text: String) {
        speakInLanguage(text, currentLanguage)
    }

    fun speakInLanguage(
        text: String,
        languageCode: String,
        onComplete: (() -> Unit)? = null
    ) {
        if (text.isBlank()) return

        currentLanguage = normalizeLanguage(languageCode)

        if (!isReady || textToSpeech == null) {
            pendingText = text
            pendingLanguage = currentLanguage
            pendingCallback = onComplete
            return
        }

        setLanguage(currentLanguage)

        val utteranceId = UUID.randomUUID().toString()

        if (onComplete != null) {
            pendingCallbacks[utteranceId] = onComplete
        }

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }

        textToSpeech?.speak(
            text,
            TextToSpeech.QUEUE_FLUSH,
            params,
            utteranceId
        )
    }

    fun stop() {
        pendingText = null
        pendingLanguage = null
        pendingCallback = null
        pendingCallbacks.clear()
        textToSpeech?.stop()
    }

    fun getCurrentLanguage(): String {
        return currentLanguage
    }

    fun isLanguageAvailable(languageCode: String): Boolean {
        if (!isReady) return false

        val locale = getLocale(normalizeLanguage(languageCode))

        return textToSpeech?.isLanguageAvailable(locale) in
                listOf(
                    TextToSpeech.LANG_AVAILABLE,
                    TextToSpeech.LANG_COUNTRY_AVAILABLE,
                    TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE
                )
    }

    fun shutdown() {
        stop()
        isReady = false
        textToSpeech?.shutdown()
        textToSpeech = null
    }

    private fun normalizeLanguage(code: String): String {
        return when (code.lowercase(Locale.ROOT)) {
            "ta", "ta-in" -> "ta-IN"
            "te", "te-in" -> "te-IN"
            "kn", "kn-in" -> "kn-IN"
            "hi", "hi-in" -> "hi-IN"
            "ml", "ml-in" -> "ml-IN"
            "en", "en-in" -> "en-IN"
            else -> code
        }
    }

    private fun getLocale(languageCode: String): Locale {
        return when (languageCode) {
            "ta-IN" -> Locale("ta", "IN")
            "te-IN" -> Locale("te", "IN")
            "kn-IN" -> Locale("kn", "IN")
            "hi-IN" -> Locale("hi", "IN")
            "ml-IN" -> Locale("ml", "IN")
            "en-IN" -> Locale("en", "IN")
            else -> Locale.forLanguageTag(languageCode)
        }
    }
}
