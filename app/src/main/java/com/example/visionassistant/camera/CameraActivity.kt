package com.example.visionassistant.camera
import android.os.SystemClock
import com.example.visionassistant.api.VisionAssistantRepository
import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.MotionEvent
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.visionassistant.databinding.ActivityCameraBinding
import com.example.visionassistant.detection.ObjectDetector
import com.example.visionassistant.voice.TtsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class CameraActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCameraBinding

    private var cameraProvider: ProcessCameraProvider? = null
    private var imageCapture: ImageCapture? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var camera: Camera? = null
    private var objectDetector: ObjectDetector? = null
    // Backend scene analysis
    private val visionRepository by lazy {
        VisionAssistantRepository()
    }

    // Reuse the app's existing multilingual text-to-speech manager.
    private lateinit var ttsManager: TtsManager
    private var speechLanguageCode = "en-IN"
    private var lastSpokenDescription = ""

    @Volatile
    private var cloudAnalysisInProgress = false

    private var lastCloudAnalysisTime = 0L

    private val cloudAnalysisInterval = 5_000L
    private lateinit var analysisExecutor: ExecutorService

    private var cameraSelector =
        CameraSelector.DEFAULT_BACK_CAMERA

    private var flashEnabled = false
    private var currentZoom = 1.0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityCameraBinding.inflate(layoutInflater)
        setContentView(binding.root)

        analysisExecutor = Executors.newSingleThreadExecutor()

        ttsManager = TtsManager(applicationContext)

        // An optional language can be passed by the calling screen.
        // English (India) is used when no language is supplied.
        speechLanguageCode = intent.getStringExtra("speech_language")
            ?.takeIf { it.isNotBlank() }
            ?: "en-IN"

        binding.txtCameraStatus.text = "Loading YOLO11 model..."

        binding.btnCloseCamera.setOnClickListener {
            finish()
        }

        binding.btnTakePhoto.setOnClickListener {
            takePhoto()
        }

        binding.btnSwitchCamera.setOnClickListener {
            switchCamera()
        }

        binding.btnFlash.setOnClickListener {
            toggleFlash()
        }

        binding.btnZoomIn.setOnClickListener {
            changeZoom(1.2f)
        }

        binding.btnZoomOut.setOnClickListener {
            changeZoom(1.0f / 1.2f)
        }

        binding.btnZoomReset.setOnClickListener {
            setZoom(1.0f)
        }

        binding.cameraPreview.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                focusAtPoint(event.x, event.y)
            }
            true
        }

        loadObjectDetector()
    }

    // Reconnect camera when this activity becomes visible again.
    override fun onStart() {
        super.onStart()

        if (objectDetector != null &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        }
    }

    // Release camera resources whenever this screen is stopped.
    override fun onStop() {
        releaseCameraResources()
        super.onStop()
    }

    private fun releaseCameraResources() {
        try {
            camera?.cameraControl?.enableTorch(false)
            imageAnalysis?.clearAnalyzer()
            cameraProvider?.unbindAll()
        } catch (exception: Exception) {
            exception.printStackTrace()
        }

        camera = null
        imageCapture = null
        imageAnalysis = null
    }

    // Load YOLO11 model in the background.
    private fun loadObjectDetector() {
        lifecycleScope.launch {
            try {
                objectDetector = withContext(Dispatchers.IO) {
                    ObjectDetector(applicationContext)
                }

                binding.txtCameraStatus.text =
                    "YOLO11 loaded. Starting live detection..."

                if (
                    ContextCompat.checkSelfPermission(
                        this@CameraActivity,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                ) {
                    startCamera()
                } else {
                    binding.txtCameraStatus.text =
                        "Camera permission is not available."
                }

            } catch (exception: Exception) {
                binding.txtCameraStatus.text =
                    "YOLO11 loading failed: ${exception.message}"
            }
        }
    }

    // Start CameraX with preview, capture and live analysis.
    private fun startCamera() {

        if (isFinishing || isDestroyed) return

        binding.txtCameraStatus.text = "Starting camera..."

        val cameraProviderFuture =
            ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({

            try {
                if (isFinishing || isDestroyed) return@addListener

                cameraProvider = cameraProviderFuture.get()

                val preview = Preview.Builder().build()

                val previewView: PreviewView = binding.cameraPreview

                preview.setSurfaceProvider(previewView.surfaceProvider)

                imageCapture = ImageCapture.Builder()
                    .setCaptureMode(
                        ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                    )
                    .build()

                imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(
                        ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                    )
                    .build()

                imageAnalysis?.setAnalyzer(analysisExecutor) { image ->
                    analyzeImage(image)
                }

                cameraProvider?.unbindAll()

                camera = cameraProvider?.bindToLifecycle(
                    this,
                    cameraSelector,
                    preview,
                    imageCapture,
                    imageAnalysis
                )

                flashEnabled = false
                currentZoom = 1.0f

                binding.btnFlash.text = "Flash OFF"
                binding.btnZoomReset.text = "1.0x"

                binding.txtCameraStatus.text =
                    if (cameraSelector == CameraSelector.DEFAULT_BACK_CAMERA) {
                        "Rear camera: Live YOLO11 detection"
                    } else {
                        "Front camera: Live YOLO11 detection"
                    }

                updateFlashButton()

            } catch (exception: Exception) {
                binding.txtCameraStatus.text =
                    "Unable to start camera: ${exception.message}"
            }

        }, ContextCompat.getMainExecutor(this))
    }

    // Process each live camera frame.
    private fun analyzeImage(imageProxy: ImageProxy) {

        var bitmap: Bitmap? = null

        try {
            val detector = objectDetector ?: return

            bitmap = imageProxyToBitmap(imageProxy) ?: return

            // Mirror the front camera image.
            if (cameraSelector == CameraSelector.DEFAULT_FRONT_CAMERA) {

                val matrix = Matrix().apply {
                    preScale(-1f, 1f)
                }

                val mirroredBitmap = Bitmap.createBitmap(
                    bitmap,
                    0,
                    0,
                    bitmap.width,
                    bitmap.height,
                    matrix,
                    true
                )

                bitmap.recycle()
                bitmap = mirroredBitmap
            }

            // Start cloud analysis immediately without waiting for YOLO.
            maybeAnalyzeScene(bitmap)

// Continue local YOLO detection independently.
            val results = detector.detect(bitmap)
            val finalBitmapWidth = bitmap.width
            val finalBitmapHeight = bitmap.height

            runOnUiThread {
                if (!isFinishing && !isDestroyed) {

                    binding.liveDetectionOverlay.setResults(
                        results,
                        finalBitmapWidth,
                        finalBitmapHeight
                    )

                    binding.txtCameraStatus.text =
                        "Live detection: ${results.size} objects found"
                }
            }

        } catch (exception: Exception) {

            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    binding.txtCameraStatus.text =
                        "Detection error: ${exception.message}"
                }
            }

        } finally {
            bitmap?.recycle()
            imageProxy.close()
        }
    }

    // Convert CameraX YUV frame into an RGB Bitmap.
    private fun imageProxyToBitmap(imageProxy: ImageProxy): Bitmap? {
        return try {
            if (imageProxy.format != ImageFormat.YUV_420_888) {
                return null
            }

            val width = imageProxy.width
            val height = imageProxy.height

            val yPlane = imageProxy.planes[0]
            val uPlane = imageProxy.planes[1]
            val vPlane = imageProxy.planes[2]

            val yBuffer = yPlane.buffer
            val uBuffer = uPlane.buffer
            val vBuffer = vPlane.buffer

            val yStart = yBuffer.position()
            val uStart = uBuffer.position()
            val vStart = vBuffer.position()

            val ySize = width * height
            val uvSize = width * height / 4
            val nv21 = ByteArray(ySize + uvSize * 2)

            // Copy the Y (luminance) channel, respecting row and pixel strides.
            var outputIndex = 0
            for (row in 0 until height) {
                for (col in 0 until width) {
                    val inputIndex =
                        yStart + row * yPlane.rowStride + col * yPlane.pixelStride
                    nv21[outputIndex++] = yBuffer.get(inputIndex)
                }
            }

            // Interleave V and U channels in NV21 order.
            val chromaWidth = width / 2
            val chromaHeight = height / 2

            for (row in 0 until chromaHeight) {
                for (col in 0 until chromaWidth) {
                    val uIndex =
                        uStart + row * uPlane.rowStride + col * uPlane.pixelStride
                    val vIndex =
                        vStart + row * vPlane.rowStride + col * vPlane.pixelStride

                    nv21[outputIndex++] = vBuffer.get(vIndex)
                    nv21[outputIndex++] = uBuffer.get(uIndex)
                }
            }

            val yuvImage = YuvImage(
                nv21,
                ImageFormat.NV21,
                width,
                height,
                null
            )

            val outputStream = ByteArrayOutputStream()
            val converted = yuvImage.compressToJpeg(
                Rect(0, 0, width, height),
                85,
                outputStream
            )

            if (!converted) {
                return null
            }

            val jpegBytes = outputStream.toByteArray()
            val decodedBitmap = BitmapFactory.decodeByteArray(
                jpegBytes,
                0,
                jpegBytes.size
            ) ?: return null

            val rotationDegrees = imageProxy.imageInfo.rotationDegrees
            if (rotationDegrees == 0) {
                decodedBitmap
            } else {
                val matrix = Matrix().apply {
                    postRotate(rotationDegrees.toFloat())
                }

                Bitmap.createBitmap(
                    decodedBitmap,
                    0,
                    0,
                    decodedBitmap.width,
                    decodedBitmap.height,
                    matrix,
                    true
                ).also {
                    if (it !== decodedBitmap) {
                        decodedBitmap.recycle()
                    }
                }
            }
        } catch (exception: Exception) {
            exception.printStackTrace()
            null
        }
    }

    // Send an occasional camera frame to the backend for broader scene analysis.
    // Local YOLO detection continues independently and does not wait for this request.
    private fun maybeAnalyzeScene(bitmap: Bitmap) {
        if (cameraSelector != CameraSelector.DEFAULT_BACK_CAMERA) return
        if (isFinishing || isDestroyed || cloudAnalysisInProgress) return

        val currentTime = SystemClock.elapsedRealtime()
        if (currentTime - lastCloudAnalysisTime < cloudAnalysisInterval) return

        val imageCopy = try {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } catch (exception: Exception) {
            exception.printStackTrace()
            return
        } ?: return

        cloudAnalysisInProgress = true
        lastCloudAnalysisTime = currentTime

        lifecycleScope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    visionRepository.analyzeScene(imageCopy, speechLanguageCode)
                }

                if (!isFinishing && !isDestroyed) {
                    val description = response.spoken_description
                        .ifBlank { response.scene_summary }
                        .replace('\n', ' ')
                        .take(180)

                    binding.txtCameraStatus.text =
                        "YOLO: ${response.total_yolo_objects} objects | AI Scene: $description"

                    // Speak only new descriptions to avoid repeating the same message.
                    if (description.isNotBlank() && description != lastSpokenDescription) {
                        lastSpokenDescription = description
                        speakSceneDescription(description)
                    }
                }
            } catch (exception: Exception) {
                if (!isFinishing && !isDestroyed) {
                    binding.txtCameraStatus.text =
                        "Cloud analysis unavailable. Local YOLO detection is continuing."
                }
                exception.printStackTrace()
            } finally {
                if (!imageCopy.isRecycled) {
                    imageCopy.recycle()
                }
                cloudAnalysisInProgress = false
            }
        }
    }

    // Speak the AI-generated scene description in the selected TTS language.
    private fun speakSceneDescription(description: String) {
        if (!::ttsManager.isInitialized || description.isBlank()) return

        val normalized = description.lowercase(Locale.ROOT)
        val containsExplicitWarning = listOf(
            "obstacle",
            "blocking your path",
            "blocking the path",
            "vehicle ahead",
            "approaching vehicle",
            "stairs ahead",
            "steps ahead",
            "crossing",
            "danger",
            "caution",
            "warning"
        ).any { normalized.contains(it) }

        val message = if (containsExplicitWarning) {
            "Caution. $description"
        } else {
            description
        }

        ttsManager.speakInLanguage(
            message,
            speechLanguageCode
        )
    }

    // Switch between front and rear cameras.
    private fun switchCamera() {

        cameraSelector =
            if (cameraSelector == CameraSelector.DEFAULT_BACK_CAMERA) {
                CameraSelector.DEFAULT_FRONT_CAMERA
            } else {
                CameraSelector.DEFAULT_BACK_CAMERA
            }

        binding.liveDetectionOverlay.clearResults()
        lastSpokenDescription = ""
        if (::ttsManager.isInitialized) {
            ttsManager.stop()
        }
        startCamera()
    }

    // Flash ON/OFF.
    private fun toggleFlash() {

        val currentCamera = camera

        if (currentCamera == null) {
            binding.txtCameraStatus.text = "Camera is not ready."
            return
        }

        if (!currentCamera.cameraInfo.hasFlashUnit()) {
            flashEnabled = false
            currentCamera.cameraControl.enableTorch(false)

            binding.btnFlash.text = "Flash OFF"
            binding.txtCameraStatus.text =
                "Flash is not available on this camera."
            return
        }

        flashEnabled = !flashEnabled

        currentCamera.cameraControl.enableTorch(flashEnabled)

        updateFlashButton()
    }

    private fun updateFlashButton() {
        binding.btnFlash.text =
            if (flashEnabled) "Flash ON" else "Flash OFF"
    }

    // Increase or decrease zoom.
    private fun changeZoom(multiplier: Float) {

        val currentCamera = camera

        if (currentCamera == null) {
            binding.txtCameraStatus.text = "Camera is not ready."
            return
        }

        val zoomState = currentCamera.cameraInfo.zoomState.value

        if (zoomState == null) {
            binding.txtCameraStatus.text = "Zoom is not available."
            return
        }

        val newZoom = currentZoom * multiplier

        val limitedZoom = newZoom.coerceIn(
            zoomState.minZoomRatio,
            zoomState.maxZoomRatio
        )

        setZoom(limitedZoom)
    }

    // Set camera zoom ratio.
    private fun setZoom(zoomRatio: Float) {

        val currentCamera = camera

        if (currentCamera == null) {
            binding.txtCameraStatus.text = "Camera is not ready."
            return
        }

        val zoomState = currentCamera.cameraInfo.zoomState.value

        if (zoomState == null) {
            binding.txtCameraStatus.text = "Zoom is not available."
            return
        }

        currentZoom = zoomRatio.coerceIn(
            zoomState.minZoomRatio,
            zoomState.maxZoomRatio
        )

        currentCamera.cameraControl.setZoomRatio(currentZoom)

        binding.btnZoomReset.text =
            String.format(Locale.US, "%.1fx", currentZoom)

        binding.txtCameraStatus.text =
            "Camera zoom: ${String.format(Locale.US, "%.1f", currentZoom)}x"
    }

    // Tap-to-focus.
    private fun focusAtPoint(x: Float, y: Float) {

        val currentCamera = camera

        if (currentCamera == null) {
            binding.txtCameraStatus.text = "Camera is not ready."
            return
        }

        try {
            val point = binding.cameraPreview
                .meteringPointFactory
                .createPoint(x, y)

            val action = FocusMeteringAction.Builder(point)
                .setAutoCancelDuration(3, TimeUnit.SECONDS)
                .build()

            binding.txtCameraStatus.text =
                "Focusing on selected area..."

            currentCamera.cameraControl.startFocusAndMetering(action)
                .addListener(
                    {
                        if (!isFinishing && !isDestroyed) {
                            binding.txtCameraStatus.text =
                                "Focus operation completed."
                        }
                    },
                    ContextCompat.getMainExecutor(this)
                )

        } catch (exception: Exception) {
            binding.txtCameraStatus.text =
                "Unable to focus: ${exception.message}"
        }
    }

    // Capture and save photo.
    private fun takePhoto() {

        val capture = imageCapture

        if (capture == null) {
            binding.txtCameraStatus.text =
                "Camera is not ready yet."
            return
        }

        binding.txtCameraStatus.text = "Capturing photo..."

        val fileName = SimpleDateFormat(
            "yyyyMMdd_HHmmss",
            Locale.US
        ).format(System.currentTimeMillis())

        val contentValues = ContentValues().apply {

            put(
                MediaStore.MediaColumns.DISPLAY_NAME,
                "VisionAssistant_$fileName.jpg"
            )

            put(
                MediaStore.MediaColumns.MIME_TYPE,
                "image/jpeg"
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/VisionAssistant"
                )
            }
        }

        val outputOptions = ImageCapture.OutputFileOptions.Builder(
            contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            contentValues
        ).build()

        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {

                override fun onImageSaved(
                    outputFileResults: ImageCapture.OutputFileResults
                ) {
                    binding.txtCameraStatus.text =
                        "Photo captured and saved successfully!"
                }

                override fun onError(exception: ImageCaptureException) {
                    binding.txtCameraStatus.text =
                        "Photo capture failed: ${exception.message}"
                }
            }
        )
    }

    override fun onDestroy() {

        releaseCameraResources()

        analysisExecutor.shutdown()

        try {
            if (!analysisExecutor.awaitTermination(
                    2,
                    TimeUnit.SECONDS
                )
            ) {
                analysisExecutor.shutdownNow()
            }
        } catch (exception: InterruptedException) {
            analysisExecutor.shutdownNow()
            Thread.currentThread().interrupt()
        }

        objectDetector?.close()
        objectDetector = null

        if (::ttsManager.isInitialized) {
            ttsManager.stop()
            ttsManager.shutdown()
        }

        cameraProvider = null

        super.onDestroy()
    }
}
