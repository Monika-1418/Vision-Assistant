
package com.example.visionassistant.api

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody

class VisionAssistantRepository {

    // AUDIO TRANSCRIPTION
    suspend fun transcribeAudio(audioFile: File): TranscriptionResponse {
        val requestBody = audioFile.asRequestBody(
            "audio/mp4".toMediaType()
        )

        val audioPart = MultipartBody.Part.createFormData(
            "file",
            audioFile.name,
            requestBody
        )

        val response = ApiClient.api.transcribeAudio(audioPart)

        if (!response.isSuccessful) {
            throw IOException(
                "Transcription failed: ${response.code()} " +
                        (response.errorBody()?.string() ?: "")
            )
        }

        return response.body()
            ?: throw IOException("Empty transcription response")
    }

    // VOICE COMMAND INTERPRETATION
    suspend fun interpretCommand(
        text: String,
        language: String?
    ): CommandResponse {
        val request = CommandRequest(
            recognized_text = text,
            detected_language = language
        )

        val response = ApiClient.api.interpretCommand(request)

        if (!response.isSuccessful) {
            throw IOException(
                "Command failed: ${response.code()} " +
                        (response.errorBody()?.string() ?: "")
            )
        }

        return response.body()
            ?: throw IOException("Empty command response")
    }

    // COMBINED YOLO + GROQ SCENE ANALYSIS
    suspend fun analyzeScene(bitmap: Bitmap): SceneAnalysisResponse {

        // Compress camera image to JPEG
        val outputStream = ByteArrayOutputStream()

        val compressed = bitmap.compress(
            Bitmap.CompressFormat.JPEG,
            80,
            outputStream
        )

        if (!compressed) {
            throw IOException("Could not compress camera image")
        }

        val imageBytes = outputStream.toByteArray()

        if (imageBytes.isEmpty()) {
            throw IOException("Camera image is empty")
        }

        // Prepare multipart image request
        val requestBody = imageBytes.toRequestBody(
            "image/jpeg".toMediaType()
        )

        val imagePart = MultipartBody.Part.createFormData(
            "file",
            "scene.jpg",
            requestBody
        )

        // Send image to FastAPI
        val response = ApiClient.api.analyzeScene(imagePart)

        if (!response.isSuccessful) {
            throw IOException(
                "Scene analysis failed: ${response.code()} " +
                        (response.errorBody()?.string() ?: "")
            )
        }

        return response.body()
            ?: throw IOException("Empty scene analysis response")
    }
}
