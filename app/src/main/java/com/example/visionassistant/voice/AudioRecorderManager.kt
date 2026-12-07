
package com.example.visionassistant.voice

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class AudioRecorderManager {

    private var mediaRecorder: MediaRecorder? = null
    private var audioFile: File? = null
    private var silenceMonitor: ScheduledExecutorService? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var isRecording = false

    @Volatile
    private var speechDetected = false

    @Volatile
    private var lastSoundTime = 0L

    @Volatile
    private var recordingStartTime = 0L

    private val callbackTriggered = AtomicBoolean(false)

    companion object {
        private const val TAG = "AudioRecorderManager"

        private const val SPEECH_THRESHOLD = 250
        private const val SILENCE_DURATION = 1800L
        private const val STARTUP_DELAY = 700L
        private const val NO_SPEECH_TIMEOUT = 10000L
        private const val MAX_RECORDING_DURATION = 25000L
        private const val CHECK_INTERVAL = 200L
        private const val MIN_AUDIO_SIZE = 1024L
    }

    @Synchronized
    fun startRecording(
        context: Context,
        onSilenceDetected: (() -> Unit)? = null
    ) {
        if (isRecording || mediaRecorder != null) {
            Log.w(TAG, "Recording is already active")
            return
        }

        val file = File.createTempFile(
            "vision_audio_",
            ".m4a",
            context.cacheDir
        )

        var recorder: MediaRecorder? = null

        try {
            recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }

            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16000)
                setAudioChannels(1)
                setAudioEncodingBitRate(64000)
                setOutputFile(file.absolutePath)

                prepare()
                start()
            }

            mediaRecorder = recorder
            audioFile = file

            speechDetected = false
            callbackTriggered.set(false)

            recordingStartTime = SystemClock.elapsedRealtime()
            lastSoundTime = recordingStartTime

            isRecording = true

            Log.i(TAG, "Recording started: ${file.absolutePath}")

            if (onSilenceDetected != null) {
                startSilenceMonitoring(onSilenceDetected)
            }

        } catch (e: Exception) {
            Log.e(TAG, "Unable to start recording", e)

            isRecording = false

            try {
                recorder?.release()
            } catch (_: Exception) {
            }

            mediaRecorder = null
            audioFile = null
            file.delete()

            throw e
        }
    }

    private fun startSilenceMonitoring(
        onSilenceDetected: () -> Unit
    ) {
        silenceMonitor?.shutdownNow()

        val executor = Executors.newSingleThreadScheduledExecutor()
        silenceMonitor = executor

        executor.scheduleAtFixedRate({

            if (!isRecording || callbackTriggered.get()) {
                return@scheduleAtFixedRate
            }

            val currentTime = SystemClock.elapsedRealtime()
            val duration = currentTime - recordingStartTime

            try {
                val amplitude = synchronized(this) {
                    if (isRecording) {
                        mediaRecorder?.maxAmplitude ?: 0
                    } else {
                        0
                    }
                }

                if (duration < STARTUP_DELAY) {
                    return@scheduleAtFixedRate
                }

                if (amplitude >= SPEECH_THRESHOLD) {
                    speechDetected = true
                    lastSoundTime = currentTime
                }

                Log.d(
                    TAG,
                    "Amplitude=$amplitude, speech=$speechDetected, duration=${duration}ms"
                )

                val noSpeechTimeout =
                    !speechDetected &&
                            duration >= NO_SPEECH_TIMEOUT

                val silenceDetected =
                    speechDetected &&
                            currentTime - lastSoundTime >= SILENCE_DURATION

                val maximumDurationReached =
                    duration >= MAX_RECORDING_DURATION

                if (
                    noSpeechTimeout ||
                    silenceDetected ||
                    maximumDurationReached
                ) {
                    if (callbackTriggered.compareAndSet(false, true)) {

                        Log.i(
                            TAG,
                            "Recording finished. " +
                                    "Speech detected=$speechDetected"
                        )

                        executor.shutdownNow()

                        mainHandler.post {
                            onSilenceDetected()
                        }
                    }
                }

            } catch (e: Exception) {
                Log.e(TAG, "Error while monitoring microphone", e)

                if (
                    duration >= MAX_RECORDING_DURATION &&
                    callbackTriggered.compareAndSet(false, true)
                ) {
                    executor.shutdownNow()

                    mainHandler.post {
                        onSilenceDetected()
                    }
                }
            }

        }, 0, CHECK_INTERVAL, TimeUnit.MILLISECONDS)
    }

    @Synchronized
    fun stopRecording(): File? {
        isRecording = false

        silenceMonitor?.shutdownNow()
        silenceMonitor = null

        val recorder = mediaRecorder
        mediaRecorder = null

        if (recorder == null) {
            Log.w(TAG, "No active recorder to stop")
            return null
        }

        return try {
            recorder.stop()

            val completedFile = audioFile
            audioFile = null

            if (
                completedFile != null &&
                completedFile.exists() &&
                completedFile.length() >= MIN_AUDIO_SIZE
            ) {
                Log.i(
                    TAG,
                    "Recording saved: ${completedFile.length()} bytes"
                )
                completedFile
            } else {
                Log.w(TAG, "Recording file is empty or too small")
                completedFile?.delete()
                null
            }

        } catch (e: Exception) {
            Log.e(TAG, "Error stopping recording", e)

            audioFile?.delete()
            audioFile = null

            null

        } finally {
            try {
                recorder.release()
            } catch (_: Exception) {
            }

            Log.i(TAG, "Recorder released")
        }
    }

    @Synchronized
    fun release() {
        isRecording = false

        silenceMonitor?.shutdownNow()
        silenceMonitor = null

        val recorder = mediaRecorder
        mediaRecorder = null

        try {
            recorder?.stop()
        } catch (_: Exception) {
        }

        try {
            recorder?.release()
        } catch (_: Exception) {
        }

        audioFile?.delete()
        audioFile = null

        speechDetected = false
        callbackTriggered.set(false)

        Log.i(TAG, "Audio recorder released completely")
    }
}
