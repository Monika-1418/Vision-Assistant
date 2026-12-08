
package com.example.visionassistant.api

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

// ============================================================
// AUDIO TRANSCRIPTION
// ============================================================

data class TranscriptionResponse(
    val status: String,
    val recognized_text: String,
    val detected_language: String
)

// ============================================================
// VOICE COMMANDS
// ============================================================

data class CommandRequest(
    val recognized_text: String,
    val detected_language: String?
)

data class CommandResponse(
    val status: String,
    val action: String,
    val reply: String
)

// ============================================================
// YOLO OBJECT DETECTION
// ============================================================

data class BoundingBox(
    val x1: Int,
    val y1: Int,
    val x2: Int,
    val y2: Int
)

data class DetectedObject(
    val name: String,
    val confidence: Double,
    val position: String,
    val bounding_box: BoundingBox
)

data class DetectionResponse(
    val status: String,
    val total_objects: Int,
    val image_width: Int,
    val image_height: Int,
    val position_reference: String,
    val objects: List<DetectedObject>,
    val spoken_description: String,
    val distance_estimate: Any?,
    val distance_note: String
)

// ============================================================
// GROQ SCENE ANALYSIS
// ============================================================

data class SceneObject(
    val name: String,
    val position: String,
    val visual_evidence: String,
    val potential_obstacle: Boolean,
    val confidence: String
)

data class SceneAnalysisResponse(
    val status: String,
    val image_width: Int,
    val image_height: Int,
    val position_reference: String,
    val scene_summary: String,
    val scene_objects: List<SceneObject>,
    val yolo_objects: List<DetectedObject>,
    val total_yolo_objects: Int,
    val total_scene_objects: Int,
    val caution: String,
    val spoken_description: String,
    val distance_estimate: Any?,
    val safety_note: String,
    val language: String? = null
)

// ============================================================
// API INTERFACE
// ============================================================

interface VisionAssistantApi {

    // AUDIO TRANSCRIPTION

    @Multipart
    @POST("transcribe-audio")
    suspend fun transcribeAudio(
        @Part file: MultipartBody.Part
    ): Response<TranscriptionResponse>


    // VOICE COMMAND INTERPRETATION

    @POST("interpret-command")
    suspend fun interpretCommand(
        @Body request: CommandRequest
    ): Response<CommandResponse>


    // YOLO OBJECT DETECTION

    @Multipart
    @POST("detect-objects")
    suspend fun detectObjects(
        @Part file: MultipartBody.Part
    ): Response<DetectionResponse>


    // MULTILINGUAL YOLO + GROQ SCENE ANALYSIS

    @Multipart
    @POST("analyze-scene")
    suspend fun analyzeScene(
        @Part file: MultipartBody.Part,
        @Part("language") language: RequestBody
    ): Response<SceneAnalysisResponse>
}
