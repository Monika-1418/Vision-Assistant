
package com.example.visionassistant.ocr

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.io.FileOutputStream

class MultilingualOcrManager(context: Context) {

    private val appContext = context.applicationContext

    private val tessDataDirectory =
        File(appContext.filesDir, "tesseract")

    private val tessDataFolder =
        File(tessDataDirectory, "tessdata")

    companion object {
        val supportedLanguages = linkedMapOf(
            "English" to "eng",
            "Tamil" to "tam",
            "Telugu" to "tel",
            "Kannada" to "kan",
            "Malayalam" to "mal",
            "Hindi" to "hin"
        )
    }

    private fun copyLanguageFiles() {

        if (!tessDataFolder.exists()) {
            tessDataFolder.mkdirs()
        }

        val files = appContext.assets.list("tessdata")
            ?: throw IllegalStateException(
                "Tessdata folder not found in assets."
            )

        for (fileName in files) {

            if (!fileName.endsWith(".traineddata")) {
                continue
            }

            val destination = File(tessDataFolder, fileName)

            if (!destination.exists() || destination.length() == 0L) {

                appContext.assets.open(
                    "tessdata/$fileName"
                ).use { input ->

                    FileOutputStream(destination).use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
    }

    fun recognizeText(
        bitmap: Bitmap,
        languageCode: String
    ): String {

        require(
            supportedLanguages.values.contains(languageCode)
        ) {
            "Unsupported OCR language: $languageCode"
        }

        copyLanguageFiles()

        val languageFile =
            File(tessDataFolder, "$languageCode.traineddata")

        if (!languageFile.exists() || languageFile.length() == 0L) {
            throw IllegalStateException(
                "Language data missing: $languageCode.traineddata"
            )
        }

        val tessBaseAPI = TessBaseAPI()

        try {

            val initialized = tessBaseAPI.init(
                tessDataDirectory.absolutePath,
                languageCode
            )

            if (!initialized) {
                throw IllegalStateException(
                    "Unable to initialize OCR for $languageCode"
                )
            }

            tessBaseAPI.setImage(bitmap)

            return tessBaseAPI.getUTF8Text()
                ?.trim()
                .orEmpty()
                .ifEmpty {
                    "No text found in this image."
                }

        } finally {
            tessBaseAPI.recycle()
        }
    }
}
