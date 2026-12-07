
package com.example.visionassistant.detection

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.visionassistant.databinding.ActivityDetectionBinding
import com.example.visionassistant.ocr.MultilingualOcrManager
import com.example.visionassistant.voice.TtsManager
import com.example.visionassistant.voice.TranslationManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class DetectionActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDetectionBinding

    private var selectedBitmap: Bitmap? = null
    private var objectDetector: ObjectDetector? = null

    private lateinit var multilingualOcrManager: MultilingualOcrManager
    private lateinit var ttsManager: TtsManager
    private lateinit var translationManager: TranslationManager

    private var recognizedText = ""
    private var recognizedOcrLanguage = "eng"

    private val imagePicker =
        registerForActivityResult(
            ActivityResultContracts.GetContent()
        ) { uri: Uri? ->
            if (uri != null) {
                loadSelectedImage(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityDetectionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        multilingualOcrManager =
            MultilingualOcrManager(this)

        ttsManager = TtsManager(this)
        translationManager = TranslationManager()

        binding.txtDetectionStatus.text =
            "Loading YOLO11 model..."

        binding.btnChooseImage.setOnClickListener {
            imagePicker.launch("image/*")
        }

        binding.btnRunDetection.setOnClickListener {
            runObjectDetection()
        }

        // Select OCR language before recognition
        binding.btnRunOcr.setOnClickListener {
            showOcrLanguageDialog()
        }

        binding.btnReadText.setOnClickListener {
            readRecognizedText()
        }

        binding.btnRunDetection.isEnabled = false
        binding.btnRunOcr.isEnabled = false
        binding.btnReadText.isEnabled = false
        binding.btnChooseImage.isEnabled = false

        loadObjectDetector()
    }

    // -----------------------------------------
    // LOAD YOLO11 MODEL
    // -----------------------------------------

    private fun loadObjectDetector() {

        lifecycleScope.launch {

            try {

                val detector = withContext(Dispatchers.IO) {
                    ObjectDetector(applicationContext)
                }

                if (isFinishing || isDestroyed) {
                    detector.close()
                    return@launch
                }

                objectDetector = detector

                binding.txtDetectionStatus.text =
                    "YOLO11 model loaded. Choose an image."

                binding.btnChooseImage.isEnabled = true

            } catch (exception: Exception) {

                binding.txtDetectionStatus.text =
                    "Model loading failed: ${exception.message}"
            }
        }
    }

    // -----------------------------------------
    // SELECT IMAGE
    // -----------------------------------------

    private fun loadSelectedImage(uri: Uri) {

        binding.txtDetectionStatus.text = "Loading image..."

        binding.btnRunDetection.isEnabled = false
        binding.btnRunOcr.isEnabled = false
        binding.btnReadText.isEnabled = false
        binding.btnChooseImage.isEnabled = false

        binding.detectionOverlay.clearResults()

        recognizedText = ""
        recognizedOcrLanguage = "eng"

        binding.txtOcrResults.text =
            "Recognized text will appear here."

        lifecycleScope.launch {

            try {

                val bitmap = withContext(Dispatchers.IO) {

                    contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                }

                if (bitmap == null) {

                    binding.txtDetectionStatus.text =
                        "Unable to load selected image."

                    return@launch
                }

                if (isFinishing || isDestroyed) {
                    bitmap.recycle()
                    return@launch
                }

                selectedBitmap?.recycle()
                selectedBitmap = bitmap

                binding.imgSelected.setImageBitmap(bitmap)

                binding.detectionOverlay.setResults(
                    emptyList(),
                    bitmap.width,
                    bitmap.height
                )

                binding.txtDetectionStatus.text =
                    "Image loaded. Ready for detection and OCR."

                binding.txtDetectionResults.text =
                    "Click Run YOLO11 Detection."

                binding.btnRunDetection.isEnabled =
                    objectDetector != null

                binding.btnRunOcr.isEnabled = true

                binding.btnChooseImage.isEnabled = true

            } catch (exception: Exception) {

                binding.txtDetectionStatus.text =
                    "Image loading failed: ${exception.message}"

                binding.btnChooseImage.isEnabled = true
            }
        }
    }

    // -----------------------------------------
    // YOLO11 OBJECT DETECTION
    // -----------------------------------------

    private fun runObjectDetection() {

        val bitmap = selectedBitmap
        val detector = objectDetector

        if (bitmap == null || detector == null) {

            binding.txtDetectionStatus.text =
                "Please select an image and load the model."

            return
        }

        binding.btnRunDetection.isEnabled = false
        binding.btnChooseImage.isEnabled = false

        binding.detectionOverlay.clearResults()

        binding.txtDetectionStatus.text =
            "Detecting objects..."

        lifecycleScope.launch {

            try {

                val results = withContext(Dispatchers.Default) {
                    detector.detect(bitmap)
                }

                if (isFinishing || isDestroyed) {
                    return@launch
                }

                binding.detectionOverlay.setResults(
                    results,
                    bitmap.width,
                    bitmap.height
                )

                if (results.isEmpty()) {

                    binding.txtDetectionResults.text =
                        "No objects detected."

                    binding.txtDetectionStatus.text =
                        "Detection completed."

                } else {

                    val resultText = buildString {

                        append("Objects detected: ${results.size}\n\n")

                        results.forEachIndexed { index, result ->

                            val confidence = String.format(
                                Locale.US,
                                "%.1f",
                                result.confidence * 100
                            )

                            append("${index + 1}. ${result.label}\n")
                            append("Confidence: $confidence%\n\n")
                        }
                    }

                    binding.txtDetectionResults.text = resultText

                    binding.txtDetectionStatus.text =
                        "Detection completed successfully!"
                }

            } catch (exception: Exception) {

                if (!isFinishing && !isDestroyed) {

                    binding.txtDetectionStatus.text =
                        "Detection failed: ${exception.message}"
                }

            } finally {

                if (!isFinishing && !isDestroyed) {

                    binding.btnChooseImage.isEnabled = true

                    binding.btnRunDetection.isEnabled =
                        selectedBitmap != null && objectDetector != null
                }
            }
        }
    }

    // -----------------------------------------
    // SIX-LANGUAGE OCR SELECTION
    // -----------------------------------------

    private fun showOcrLanguageDialog() {

        val languages = arrayOf(
            "English",
            "Tamil",
            "Telugu",
            "Kannada",
            "Malayalam",
            "Hindi"
        )

        val languageCodes = arrayOf(
            "eng",
            "tam",
            "tel",
            "kan",
            "mal",
            "hin"
        )

        AlertDialog.Builder(this)
            .setTitle("Select OCR Language")
            .setMessage("Choose the language written in your image.")
            .setItems(languages) { _, position ->

                runMultilingualOcr(
                    languageCodes[position],
                    languages[position]
                )
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // -----------------------------------------
    // MULTILINGUAL TESSERACT OCR
    // -----------------------------------------

    private fun runMultilingualOcr(
        languageCode: String,
        languageName: String
    ) {

        val bitmap = selectedBitmap

        if (bitmap == null) {

            binding.txtDetectionStatus.text =
                "Please choose an image first."

            return
        }

        binding.btnRunOcr.isEnabled = false
        binding.btnReadText.isEnabled = false
        binding.btnChooseImage.isEnabled = false

        binding.txtDetectionStatus.text =
            "Recognizing $languageName text..."

        binding.txtOcrResults.text =
            "Please wait. OCR is processing..."

        lifecycleScope.launch {

            try {

                val result = withContext(Dispatchers.IO) {

                    multilingualOcrManager.recognizeText(
                        bitmap,
                        languageCode
                    )
                }

                if (isFinishing || isDestroyed) {
                    return@launch
                }

                recognizedText =
                    if (result == "No text found in this image.") {
                        ""
                    } else {
                        result
                    }

                recognizedOcrLanguage = languageCode

                binding.txtOcrResults.text = result

                binding.txtDetectionStatus.text =
                    if (recognizedText.isNotBlank()) {
                        "$languageName OCR completed successfully!"
                    } else {
                        "No readable text found."
                    }

                binding.btnReadText.isEnabled =
                    recognizedText.isNotBlank()

            } catch (exception: Exception) {

                if (!isFinishing && !isDestroyed) {

                    binding.txtOcrResults.text =
                        "OCR failed: ${exception.message}"

                    binding.txtDetectionStatus.text =
                        "OCR failed. Check language data files."
                }

            } finally {

                if (!isFinishing && !isDestroyed) {

                    binding.btnRunOcr.isEnabled = true
                    binding.btnChooseImage.isEnabled = true
                }
            }
        }
    }

    // -----------------------------------------
    // READ OR TRANSLATE RECOGNIZED TEXT
    // -----------------------------------------

    private fun readRecognizedText() {

        if (recognizedText.isBlank()) {

            binding.txtDetectionStatus.text =
                "No recognized text available to read."

            return
        }

        val languages = arrayOf(
            "English",
            "Tamil",
            "Telugu",
            "Kannada",
            "Malayalam",
            "Hindi"
        )

        val languageCodes = arrayOf(
            "en",
            "ta",
            "te",
            "kn",
            "ml",
            "hi"
        )

        val ttsCodes = arrayOf(
            "en-IN",
            "ta-IN",
            "te-IN",
            "kn-IN",
            "ml-IN",
            "hi-IN"
        )

        val sourceLanguage = when (recognizedOcrLanguage) {
            "eng" -> "en"
            "tam" -> "ta"
            "tel" -> "te"
            "kan" -> "kn"
            "mal" -> "ml"
            "hin" -> "hi"
            else -> "en"
        }

        AlertDialog.Builder(this)
            .setTitle("Translate and Read")
            .setMessage("Choose the language for speech output.")
            .setItems(languages) { _, position ->

                val targetLanguage = languageCodes[position]

                if (sourceLanguage == targetLanguage) {

                    ttsManager.speakInLanguage(
                        recognizedText,
                        ttsCodes[position]
                    )

                    binding.txtDetectionStatus.text =
                        "Reading ${languages[position]} text."

                } else {

                    translateAndSpeak(
                        targetLanguage,
                        ttsCodes[position]
                    )
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // -----------------------------------------
    // TRANSLATION
    // -----------------------------------------

    private fun translateAndSpeak(
        targetLanguage: String,
        ttsLanguage: String
    ) {

        binding.txtDetectionStatus.text =
            "Downloading language model and translating..."

        binding.btnReadText.isEnabled = false

        val sourceLanguage = when (recognizedOcrLanguage) {
            "eng" -> "en"
            "tam" -> "ta"
            "tel" -> "te"
            "kan" -> "kn"
            "mal" -> "ml"
            "hin" -> "hi"
            else -> "en"
        }

        translationManager.translateText(
            text = recognizedText,
            sourceLanguage = sourceLanguage,
            targetLanguage = targetLanguage,

            onSuccess = { translatedText ->

                runOnUiThread {

                    if (isFinishing || isDestroyed) {
                        return@runOnUiThread
                    }

                    binding.txtOcrResults.text =
                        "Translated text:\n\n$translatedText"

                    ttsManager.speakInLanguage(
                        translatedText,
                        ttsLanguage
                    )

                    binding.txtDetectionStatus.text =
                        "Translation completed. Reading aloud."

                    binding.btnReadText.isEnabled = true
                }
            },

            onError = { errorMessage ->

                runOnUiThread {

                    if (isFinishing || isDestroyed) {
                        return@runOnUiThread
                    }

                    binding.txtDetectionStatus.text =
                        "Translation failed: $errorMessage"

                    binding.btnReadText.isEnabled = true
                }
            }
        )
    }

    // -----------------------------------------
    // CLEANUP
    // -----------------------------------------

    override fun onDestroy() {

        if (::ttsManager.isInitialized) {
            ttsManager.shutdown()
        }

        if (::translationManager.isInitialized) {
            translationManager.close()
        }

        objectDetector?.close()
        objectDetector = null

        binding.imgSelected.setImageDrawable(null)

        selectedBitmap?.recycle()
        selectedBitmap = null

        super.onDestroy()
    }
}
