
package com.example.visionassistant.network

import okhttp3.MultipartBody
import retrofit2.Response
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

interface VisionApiService {

    @Multipart
    @POST("analyze-image")
    suspend fun analyzeImage(
        @Part file: MultipartBody.Part
    ): Response<AnalyzeResponse>
}
