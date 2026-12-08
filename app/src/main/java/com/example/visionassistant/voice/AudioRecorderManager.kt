
package com.example.visionassistant.voice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.konovalov.vad.silero.VadSilero
import com.konovalov.vad.silero.config.FrameSize
import com.konovalov.vad.silero.config.Mode
import com.konovalov.vad.silero.config.SampleRate
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean

class AudioRecorderManager {

    companion object {
        private const val TAG = "AudioRecorderManager"

        private const val SAMPLE_RATE = 16000
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT

        // Silero VAD: 512 samples at 16 kHz.
        private const val FRAME_SAMPLES = 512
        private const val FRAME_BYTES = FRAME_SAMPLES * 2

        // Stop after 1.8 seconds of silence.
        private const val SILENCE_TIMEOUT_MS = 1800L

        // Stop if the user doesn't speak within 15 seconds.
        private const val NO_SPEECH_TIMEOUT_MS = 15000L

        // Maximum recording duration.
        private const val MAX_RECORDING_DURATION_MS = 30000L

        private const val MIN_AUDIO_BYTES = 2048L
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var isRecording = false

    @Volatile
    private var audioRecord: AudioRecord? = null

    private var recordingThread: Thread? = null
    private var vad: VadSilero? = null

    private var rawAudioFile: File? = null
    private var audioFile: File? = null

    private var recordingStartTime = 0L
    private var lastSpeechTime = 0L

    private var speechDetected = false

    private val callbackTriggered = AtomicBoolean(false)
    private val stopLock = Any()

    fun startRecording(
        context: Context,
        onSilenceDetected: () -> Unit
    ) {
        synchronized(stopLock) {

            if (isRecording) {
                Log.w(TAG, "Recording is already running")
                return
            }

            val appContext = context.applicationContext

            callbackTriggered.set(false)
            speechDetected = false
            recordingStartTime = SystemClock.elapsedRealtime()
            lastSpeechTime = 0L

            try {
                Log.i(TAG, "Initializing Silero VAD")

                val detector = VadSilero(
                    context = appContext,
                    sampleRate = SampleRate.SAMPLE_RATE_16K,
                    frameSize = FrameSize.FRAME_SIZE_512,
                    mode = Mode.NORMAL,
                    speechDurationMs = 100,
                    silenceDurationMs = 0
                )

                vad = detector

                val minimumBufferSize = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT
                )

                if (minimumBufferSize <= 0) {
                    throw IllegalStateException(
                        "Unable to determine microphone buffer size"
                    )
                }

                val bufferSize = maxOf(
                    minimumBufferSize * 2,
                    FRAME_BYTES * 4
                )

                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT,
                    bufferSize
                )

                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    recorder.release()
                    throw IllegalStateException(
                        "Microphone initialization failed"
                    )
                }

                val outputName =
                    "vision_audio_${System.currentTimeMillis()}"

                rawAudioFile = File(
                    appContext.cacheDir,
                    "$outputName.pcm"
                )

                audioFile = File(
                    appContext.cacheDir,
                    "$outputName.wav"
                )

                recorder.startRecording()

                if (recorder.recordingState !=
                    AudioRecord.RECORDSTATE_RECORDING
                ) {
                    recorder.release()
                    throw IllegalStateException(
                        "Microphone did not start recording"
                    )
                }

                audioRecord = recorder
                isRecording = true

                recordingStartTime = SystemClock.elapsedRealtime()

                recordingThread = Thread {
                    recordAudio(
                        recorder,
                        detector,
                        rawAudioFile!!,
                        onSilenceDetected
                    )
                }.apply {
                    name = "VisionAssistantAudioRecorder"
                    start()
                }

                Log.i(TAG, "Recording started with Silero VAD")

            } catch (error: Exception) {

                Log.e(TAG, "Unable to start recording", error)

                isRecording = false

                try {
                    audioRecord?.stop()
                } catch (_: Exception) {
                }

                try {
                    audioRecord?.release()
                } catch (_: Exception) {
                }

                audioRecord = null

                try {
                    vad?.close()
                } catch (_: Exception) {
                }

                vad = null

                rawAudioFile?.delete()
                rawAudioFile = null

                audioFile?.delete()
                audioFile = null

                throw error
            }
        }
    }

    private fun recordAudio(
        recorder: AudioRecord,
        detector: VadSilero,
        rawFile: File,
        onSilenceDetected: () -> Unit
    ) {
        var output: OutputStream? = null

        val frame = ByteArray(FRAME_BYTES)
        var frameFilled = 0

        try {
            output = BufferedOutputStream(
                FileOutputStream(rawFile)
            )

            Log.i(TAG, "Silero monitoring started")

            while (isRecording) {

                val bytesRead = recorder.read(
                    frame,
                    frameFilled,
                    FRAME_BYTES - frameFilled,
                    AudioRecord.READ_BLOCKING
                )

                if (!isRecording) {
                    break
                }

                if (bytesRead < 0) {
                    Log.e(TAG, "AudioRecord read error: $bytesRead")

                    if (isRecording) {
                        triggerCallback(onSilenceDetected)
                    }

                    break
                }

                if (bytesRead == 0) {
                    continue
                }

                frameFilled += bytesRead

                if (frameFilled == FRAME_BYTES) {

                    // Save the original audio.
                    output.write(frame)

                    val now = SystemClock.elapsedRealtime()

                    // Detect whether this frame contains speech.
                    val speech = detector.isSpeech(frame)

                    if (speech) {
                        if (!speechDetected) {
                            Log.i(TAG, "Human speech detected")
                        }

                        speechDetected = true
                        lastSpeechTime = now
                    }

                    val recordingDuration =
                        now - recordingStartTime

                    val silenceDuration =
                        if (speechDetected) {
                            now - lastSpeechTime
                        } else {
                            0L
                        }

                    Log.d(
                        TAG,
                        "Speech=$speech, " +
                                "silence=${silenceDuration}ms, " +
                                "duration=${recordingDuration}ms"
                    )

                    val finishedSpeaking =
                        speechDetected &&
                                silenceDuration >= SILENCE_TIMEOUT_MS

                    val noSpeechTimeout =
                        !speechDetected &&
                                recordingDuration >= NO_SPEECH_TIMEOUT_MS

                    val maximumDurationReached =
                        recordingDuration >=
                                MAX_RECORDING_DURATION_MS

                    if (
                        finishedSpeaking ||
                        noSpeechTimeout ||
                        maximumDurationReached
                    ) {
                        val reason = when {
                            finishedSpeaking -> "Speech finished"
                            noSpeechTimeout -> "No speech timeout"
                            else -> "Maximum recording duration"
                        }

                        Log.i(
                            TAG,
                            "Automatic recording stop: $reason"
                        )

                        triggerCallback(onSilenceDetected)
                        break
                    }

                    frameFilled = 0
                }
            }

        } catch (error: Exception) {

            if (isRecording) {
                Log.e(TAG, "Audio recording error", error)
                triggerCallback(onSilenceDetected)
            }

        } finally {

            try {
                output?.flush()
                output?.close()
            } catch (error: Exception) {
                Log.e(TAG, "Audio file close error", error)
            }

            try {
                detector.close()
            } catch (error: Exception) {
                Log.e(TAG, "VAD close error", error)
            }

            Log.i(TAG, "Audio recording worker finished")
        }
    }

    private fun triggerCallback(callback: () -> Unit) {
        if (callbackTriggered.compareAndSet(false, true)) {
            mainHandler.post {
                callback()
            }
        }
    }

    fun stopRecording(): File? {

        synchronized(stopLock) {

            isRecording = false

            val recorder = audioRecord
            audioRecord = null

            try {
                if (
                    recorder != null &&
                    recorder.recordingState ==
                    AudioRecord.RECORDSTATE_RECORDING
                ) {
                    recorder.stop()
                }
            } catch (error: Exception) {
                Log.w(TAG, "Recorder stop warning", error)
            }

            // Wait for the worker to finish writing the PCM file.
            val worker = recordingThread

            try {
                if (
                    worker != null &&
                    worker !== Thread.currentThread()
                ) {
                    worker.join(4000)
                }
            } catch (error: InterruptedException) {
                Thread.currentThread().interrupt()
            }

            if (worker?.isAlive == true) {
                Log.e(TAG, "Recording worker did not finish in time")

                try {
                    recorder?.release()
                } catch (_: Exception) {
                }

                return null
            }

            try {
                recorder?.release()
            } catch (error: Exception) {
                Log.w(TAG, "Recorder release warning", error)
            }

            audioRecord = null
            recordingThread = null

            val rawFile = rawAudioFile
            val wavFile = audioFile

            rawAudioFile = null

            if (
                rawFile == null ||
                wavFile == null ||
                !rawFile.exists() ||
                rawFile.length() < MIN_AUDIO_BYTES
            ) {
                Log.e(TAG, "Recording is empty or too short")

                rawFile?.delete()
                wavFile?.delete()

                vad = null
                return null
            }

            return try {

                writeWavFile(rawFile, wavFile)

                rawFile.delete()

                if (!wavFile.exists() || wavFile.length() <= 44) {
                    wavFile.delete()
                    return null
                }

                Log.i(
                    TAG,
                    "WAV recording ready: ${wavFile.length()} bytes"
                )

                vad = null

                wavFile

            } catch (error: Exception) {

                Log.e(TAG, "WAV creation failed", error)

                rawFile.delete()
                wavFile.delete()

                vad = null

                null
            }
        }
    }

    private fun writeWavFile(
        rawFile: File,
        wavFile: File
    ) {
        val dataLength = rawFile.length()

        FileOutputStream(wavFile).use { output ->

            output.write("RIFF".toByteArray(Charsets.US_ASCII))
            writeIntLE(output, (36 + dataLength).toInt())

            output.write("WAVE".toByteArray(Charsets.US_ASCII))

            output.write("fmt ".toByteArray(Charsets.US_ASCII))
            writeIntLE(output, 16)
            writeShortLE(output, 1)
            writeShortLE(output, 1)
            writeIntLE(output, SAMPLE_RATE)

            val byteRate = SAMPLE_RATE * 1 * 16 / 8

            writeIntLE(output, byteRate)
            writeShortLE(output, 2)
            writeShortLE(output, 16)

            output.write("data".toByteArray(Charsets.US_ASCII))
            writeIntLE(output, dataLength.toInt())

            FileInputStream(rawFile).use { input ->
                input.copyTo(output)
            }
        }
    }

    private fun writeIntLE(
        output: OutputStream,
        value: Int
    ) {
        output.write(value and 0xFF)
        output.write((value shr 8) and 0xFF)
        output.write((value shr 16) and 0xFF)
        output.write((value shr 24) and 0xFF)
    }

    private fun writeShortLE(
        output: OutputStream,
        value: Int
    ) {
        output.write(value and 0xFF)
        output.write((value shr 8) and 0xFF)
    }

    fun release() {
        stopRecording()?.delete()

        synchronized(stopLock) {

            isRecording = false

            try {
                audioRecord?.release()
            } catch (_: Exception) {
            }

            audioRecord = null

            try {
                vad?.close()
            } catch (_: Exception) {
            }

            vad = null

            rawAudioFile?.delete()
            rawAudioFile = null

            audioFile?.delete()
            audioFile = null

            recordingThread = null

            Log.i(TAG, "AudioRecorderManager released")
        }
    }
}
