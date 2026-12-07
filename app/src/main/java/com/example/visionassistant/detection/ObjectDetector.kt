
package com.example.visionassistant.detection

import android.content.Context
import android.graphics.Bitmap
import com.example.visionassistant.model.DetectionResult
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class ObjectDetector(context: Context) : Closeable {

    companion object {
        private const val MODEL_NAME = "yolo11n.tflite"
        private const val INPUT_SIZE = 640
        private const val NUM_CLASSES = 22
        private const val NUM_PREDICTIONS = 8400

        private const val CONFIDENCE_THRESHOLD = 0.25f
        private const val IOU_THRESHOLD = 0.45f
        private const val MAX_DETECTIONS = 100

        // Class order must match the Roboflow dataset YAML.
        private val CLASS_NAMES = listOf(
            "bench",
            "bicycle",
            "bus",
            "bus_stop",
            "cane",
            "car",
            "curb",
            "dog",
            "fire_hydrant",
            "motorcycle",
            "person",
            "pole",
            "spherical_roadblock",
            "stairs",
            "stop_sign",
            "street_light",
            "traffic_light",
            "train",
            "tree",
            "truck",
            "warning_column",
            "waste_container"
        )
    }

    private val interpreter: Interpreter

    init {
        require(CLASS_NAMES.size == NUM_CLASSES) {
            "Model class count does not match class names."
        }

        val modelBytes = context.applicationContext.assets
            .open(MODEL_NAME)
            .use { it.readBytes() }

        val modelBuffer = ByteBuffer
            .allocateDirect(modelBytes.size)
            .order(ByteOrder.nativeOrder())

        modelBuffer.put(modelBytes)
        modelBuffer.rewind()

        val options = Interpreter.Options().apply {
            setNumThreads(4)
        }

        interpreter = Interpreter(modelBuffer, options)

        val inputShape = interpreter.getInputTensor(0).shape()
        val outputShape = interpreter.getOutputTensor(0).shape()

        require(inputShape.contentEquals(intArrayOf(1, 3, 640, 640))) {
            "Unexpected model input shape: ${inputShape.contentToString()}"
        }

        require(outputShape.contentEquals(
            intArrayOf(1, NUM_CLASSES + 4, NUM_PREDICTIONS)
        )) {
            "Unexpected model output shape: ${outputShape.contentToString()}"
        }
    }

    @Synchronized
    fun detect(bitmap: Bitmap): List<DetectionResult> {

        require(!bitmap.isRecycled) {
            "Input bitmap has already been recycled."
        }

        val inputBuffer = preprocessImage(bitmap)

        // Custom YOLO11 output: [1, 26, 8400]
        val output = Array(1) {
            Array(NUM_CLASSES + 4) {
                FloatArray(NUM_PREDICTIONS)
            }
        }

        interpreter.run(inputBuffer, output)

        return processOutput(
            output,
            bitmap.width,
            bitmap.height
        )
    }

    // Convert image into RGB float32 CHW format.
    private fun preprocessImage(bitmap: Bitmap): ByteBuffer {

        val resizedBitmap = Bitmap.createScaledBitmap(
            bitmap,
            INPUT_SIZE,
            INPUT_SIZE,
            true
        )

        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)

        resizedBitmap.getPixels(
            pixels,
            0,
            INPUT_SIZE,
            0,
            0,
            INPUT_SIZE,
            INPUT_SIZE
        )

        val inputBuffer = ByteBuffer.allocateDirect(
            1 * 3 * INPUT_SIZE * INPUT_SIZE * 4
        ).order(ByteOrder.nativeOrder())

        // Model input: [1, 3, 640, 640], RGB, normalized 0–1.
        for (channel in 0 until 3) {
            for (pixel in pixels) {

                val value = when (channel) {
                    0 -> (pixel shr 16) and 0xFF
                    1 -> (pixel shr 8) and 0xFF
                    else -> pixel and 0xFF
                }

                inputBuffer.putFloat(value / 255.0f)
            }
        }

        inputBuffer.rewind()

        if (resizedBitmap !== bitmap) {
            resizedBitmap.recycle()
        }

        return inputBuffer
    }

    // Decode the custom YOLO11 output.
    private fun processOutput(
        output: Array<Array<FloatArray>>,
        imageWidth: Int,
        imageHeight: Int
    ): List<DetectionResult> {

        val candidates = mutableListOf<DetectionResult>()

        for (i in 0 until NUM_PREDICTIONS) {

            var bestClass = -1
            var bestConfidence = 0f

            for (classIndex in 0 until NUM_CLASSES) {

                val confidence = output[0][classIndex + 4][i]

                if (confidence > bestConfidence) {
                    bestConfidence = confidence
                    bestClass = classIndex
                }
            }

            if (bestConfidence < CONFIDENCE_THRESHOLD || bestClass < 0) {
                continue
            }

            // YOLO output: center X, center Y, width, height.
            val centerX = output[0][0][i]
            val centerY = output[0][1][i]
            val boxWidth = output[0][2][i]
            val boxHeight = output[0][3][i]

            // Handle normalized or 640-pixel model coordinates.
            val normalizedCoordinates =
                maxOf(
                    abs(centerX),
                    abs(centerY),
                    abs(boxWidth),
                    abs(boxHeight)
                ) <= 1.5f

            val scaleX = if (normalizedCoordinates) {
                imageWidth.toFloat()
            } else {
                imageWidth.toFloat() / INPUT_SIZE
            }

            val scaleY = if (normalizedCoordinates) {
                imageHeight.toFloat()
            } else {
                imageHeight.toFloat() / INPUT_SIZE
            }

            val left = (centerX - boxWidth / 2f) * scaleX
            val top = (centerY - boxHeight / 2f) * scaleY
            val right = (centerX + boxWidth / 2f) * scaleX
            val bottom = (centerY + boxHeight / 2f) * scaleY

            val finalLeft = left.coerceIn(0f, imageWidth.toFloat())
            val finalTop = top.coerceIn(0f, imageHeight.toFloat())
            val finalRight = right.coerceIn(0f, imageWidth.toFloat())
            val finalBottom = bottom.coerceIn(0f, imageHeight.toFloat())

            if (finalRight <= finalLeft || finalBottom <= finalTop) {
                continue
            }

            candidates.add(
                DetectionResult(
                    label = CLASS_NAMES[bestClass],
                    confidence = bestConfidence,
                    left = finalLeft,
                    top = finalTop,
                    right = finalRight,
                    bottom = finalBottom
                )
            )
        }

        return applyNms(candidates)
    }

    // Remove duplicate detections using Non-Maximum Suppression.
    private fun applyNms(
        detections: List<DetectionResult>
    ): List<DetectionResult> {

        val sorted = detections.sortedByDescending {
            it.confidence
        }

        val selected = mutableListOf<DetectionResult>()

        for (candidate in sorted) {

            var shouldKeep = true

            for (existing in selected) {

                if (candidate.label == existing.label) {

                    val iou = calculateIoU(candidate, existing)

                    if (iou > IOU_THRESHOLD) {
                        shouldKeep = false
                        break
                    }
                }
            }

            if (shouldKeep) {
                selected.add(candidate)
            }

            if (selected.size >= MAX_DETECTIONS) {
                break
            }
        }

        return selected
    }

    // Calculate Intersection over Union.
    private fun calculateIoU(
        first: DetectionResult,
        second: DetectionResult
    ): Float {

        val intersectionLeft = maxOf(first.left, second.left)
        val intersectionTop = maxOf(first.top, second.top)
        val intersectionRight = minOf(first.right, second.right)
        val intersectionBottom = minOf(first.bottom, second.bottom)

        val intersectionWidth = maxOf(
            0f,
            intersectionRight - intersectionLeft
        )

        val intersectionHeight = maxOf(
            0f,
            intersectionBottom - intersectionTop
        )

        val intersectionArea = intersectionWidth * intersectionHeight

        val firstArea =
            (first.right - first.left) *
                    (first.bottom - first.top)

        val secondArea =
            (second.right - second.left) *
                    (second.bottom - second.top)

        val unionArea = firstArea + secondArea - intersectionArea

        return if (unionArea > 0f) {
            intersectionArea / unionArea
        } else {
            0f
        }
    }

    override fun close() {
        interpreter.close()
    }
}
