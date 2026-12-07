
package com.example.visionassistant.voice

import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.nl.translate.TranslateLanguage

class TranslationManager {

    private var translator: Translator? = null

    private fun getLanguageCode(languageCode: String): String? {
        return when (languageCode.lowercase().substringBefore("-")) {
            "en" -> TranslateLanguage.ENGLISH
            "ta" -> TranslateLanguage.TAMIL
            "te" -> TranslateLanguage.TELUGU
            "kn" -> TranslateLanguage.KANNADA
            "ml" -> "ml"
            "hi" -> TranslateLanguage.HINDI
            else -> null
        }
    }

    fun translateText(
        text: String,
        sourceLanguage: String,
        targetLanguage: String,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {

        if (text.isBlank()) {
            onError("Text is empty.")
            return
        }

        val source = getLanguageCode(sourceLanguage)
        val target = getLanguageCode(targetLanguage)

        if (source == null || target == null) {
            onError("Selected language is not supported.")
            return
        }

        if (source == target) {
            onSuccess(text)
            return
        }

        val supportedLanguages =
            TranslateLanguage.getAllLanguages()

        if (!supportedLanguages.contains(source) ||
            !supportedLanguages.contains(target)
        ) {
            onError(
                "ML Kit does not support this language pair."
            )
            return
        }

        translator?.close()
        translator = null

        try {
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(source)
                .setTargetLanguage(target)
                .build()

            val currentTranslator =
                Translation.getClient(options)

            translator = currentTranslator

            currentTranslator.downloadModelIfNeeded()
                .addOnSuccessListener {
                    currentTranslator.translate(text)
                        .addOnSuccessListener { translatedText ->
                            if (translator === currentTranslator) {
                                onSuccess(translatedText)
                            }
                        }
                        .addOnFailureListener { exception ->
                            onError(
                                exception.localizedMessage
                                    ?: "Translation failed."
                            )
                        }
                }
                .addOnFailureListener { exception ->
                    onError(
                        exception.localizedMessage
                            ?: "Language model download failed."
                    )
                }

        } catch (exception: Exception) {
            onError(
                exception.localizedMessage
                    ?: "Unable to start translation."
            )
        }
    }

    fun close() {
        translator?.close()
        translator = null
    }
}
