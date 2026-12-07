
package com.example.visionassistant.network

import android.graphics.Bitmap
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream

object VisionAiRepository {

    suspend fun analyzeImage(bitmap: Bitmap): String {

        // Convert bitmap into JPEG bytes
        val outputStream = ByteArrayOutputStream()

        bitmap.compress(
            Bitmap.CompressFormat.JPEG,
            85,
            outputStream
        )

        val imageBytes = outputStream.toByteArray()

        // Prepare image for multipart upload
        val requestBody = imageBytes.toRequestBody(
            "image/jpeg".toMediaType()
        )

        val imagePart = MultipartBody.Part.createFormData(
            "file",
            "vision_image.jpg",
            requestBody
        )

        // Send image to FastAPI backend
        val response = RetrofitClient.api.analyzeImage(imagePart)

        if (response.isSuccessful) {
            return response.body()?.description
                ?: throw Exception("Empty AI response")
        } else {
            throw Exception(
                "Image analysis failed: HTTP ${response.code()}"
            )
        }
    }
}
