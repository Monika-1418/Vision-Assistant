package com.example.visionassistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.example.visionassistant.api.VisionAssistantRepository
import com.example.visionassistant.camera.CameraActivity
import com.example.visionassistant.detection.DetectionActivity
import com.example.visionassistant.databinding.ActivityMainBinding
import com.example.visionassistant.voice.AudioRecorderManager
import com.example.visionassistant.voice.AssistantResponse
import com.example.visionassistant.voice.MultilingualResponseManager
import com.example.visionassistant.voice.TtsManager
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var ttsManager: TtsManager

    private val responseManager = MultilingualResponseManager()
    private val audioRecorderManager = AudioRecorderManager()
    private val voiceAssistantRepository = VisionAssistantRepository()

    private var isListening = false
    private var isProcessing = false

    private var currentLanguage = "en-IN"
    private var preferredSpeechLanguage: String? = null

    private var hasStartedInitialAssistant = false
    private var autoListenEnabled = true
    private var requestingInitialPermission = false

    private var pendingResumeListening = false
    private var resumeRequestPending = false

    private val cameraPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                binding.txtStatus.text = "Camera permission granted."
                openLiveCamera()
            } else {
                binding.txtStatus.text = "Camera permission denied."
                speakAndThen(
                    responseManager.getResponse(
                        AssistantResponse.CAMERA_PERMISSION,
                        currentLanguage
                    )
                ) {
                    resumeListening()
                }
            }
        }

    private val microphonePermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                if (requestingInitialPermission) {
                    requestingInitialPermission = false
                    startInitialAssistant()
                } else {
                    autoListenEnabled = true
                    pendingResumeListening = false
                    resumeListening()
                }
            } else {
                requestingInitialPermission = false
                binding.txtStatus.text = "Microphone permission denied."
                binding.txtVoiceStatus.text =
                    "Please allow microphone permission to use voice commands."
                speakResponse(AssistantResponse.MICROPHONE_PERMISSION)
            }
        }

    // ------------------------------------------------
    // ACTIVITY CREATION
    // ------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val systemBars =
                insets.getInsets(WindowInsetsCompat.Type.systemBars())

            view.setPadding(
                systemBars.left,
                systemBars.top,
                systemBars.right,
                systemBars.bottom
            )

            insets
        }

        ttsManager = TtsManager(this)

        setupLanguageSelector()

        binding.txtStatus.text = "Preparing Vision Assistant..."
        binding.txtVoiceStatus.text = "Starting voice assistant..."

        binding.btnCapture.setOnClickListener {
            pauseListeningForNavigation()
            openImageDetection()
        }

        binding.btnLiveDetection.setOnClickListener {
            pauseListeningForNavigation()
            checkCameraPermission()
        }

        binding.btnVoice.setOnClickListener {
            enableVoiceAssistant()
        }

        binding.btnStartListening.setOnClickListener {
            enableVoiceAssistant()
        }

        binding.btnStopListening.setOnClickListener {
            stopVoiceAssistantManually()
        }

        binding.btnHistory.setOnClickListener {
            pauseListeningForNavigation()
            startActivity(Intent(this, HistoryActivity::class.java))
        }

        binding.btnSettings.setOnClickListener {
            pauseListeningForNavigation()
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        updateVoiceControls(false)
        requestInitialMicrophonePermission()
    }

    // ------------------------------------------------
    // ACTIVITY LIFECYCLE
    // ------------------------------------------------

    override fun onResume() {
        super.onResume()

        if (!::binding.isInitialized) return

        applySavedSettings()

        if (pendingResumeListening && autoListenEnabled) {
            resumeListeningAfterNavigation()
        }
    }

    private fun resumeListeningAfterNavigation() {
        if (!pendingResumeListening) return
        if (!autoListenEnabled) return
        if (isFinishing || isDestroyed) return
        if (isListening || isProcessing) return
        if (resumeRequestPending) return

        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingResumeListening = false
            return
        }

        resumeRequestPending = true

        binding.txtStatus.text = "Ready to listen."
        binding.txtVoiceStatus.text = "Welcome back. You can speak now."

        binding.root.postDelayed({
            resumeRequestPending = false

            if (
                isFinishing ||
                isDestroyed ||
                !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                !autoListenEnabled ||
                !pendingResumeListening ||
                isListening ||
                isProcessing
            ) {
                return@postDelayed
            }

            pendingResumeListening = false
            startBackendAudioRecording()
        }, 700)
    }

    // ------------------------------------------------
    // INITIAL VOICE ACTIVATION
    // ------------------------------------------------

    private fun requestInitialMicrophonePermission() {
        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            startInitialAssistant()
        } else {
            requestingInitialPermission = true
            microphonePermissionLauncher.launch(
                Manifest.permission.RECORD_AUDIO
            )
        }
    }

    private fun startInitialAssistant() {
        if (hasStartedInitialAssistant) return

        hasStartedInitialAssistant = true
        autoListenEnabled = true

        val message =
            "Welcome to Vision Assistant. I am ready to help you. Please tell me what you need."

        binding.txtStatus.text = "Vision Assistant is ready."
        binding.txtVoiceStatus.text = message

        speakAndThen(message) {
            resumeListening()
        }
    }

    // ------------------------------------------------
    // LANGUAGE SETTINGS
    // ------------------------------------------------

    private fun applySavedSettings() {
        val savedLanguage = AppPreferences.getLanguage(this)

        val position = when (savedLanguage) {
            "English" -> 1
            "Telugu" -> 2
            "Kannada" -> 3
            "Tamil" -> 4
            "Hindi" -> 5
            else -> 0
        }

        if (binding.spinnerLanguage.selectedItemPosition != position) {
            binding.spinnerLanguage.setSelection(position)
        }

        preferredSpeechLanguage = when (savedLanguage) {
            "English" -> "en-IN"
            "Telugu" -> "te-IN"
            "Kannada" -> "kn-IN"
            "Tamil" -> "ta-IN"
            "Hindi" -> "hi-IN"
            else -> null
        }

        currentLanguage = preferredSpeechLanguage ?: "en-IN"
    }

    private fun setupLanguageSelector() {
        binding.spinnerLanguage.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {

                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    val selectedLanguage = when (position) {
                        1 -> "English"
                        2 -> "Telugu"
                        3 -> "Kannada"
                        4 -> "Tamil"
                        5 -> "Hindi"
                        else -> "Automatic"
                    }

                    AppPreferences.saveLanguage(
                        this@MainActivity,
                        selectedLanguage
                    )

                    preferredSpeechLanguage = when (position) {
                        1 -> "en-IN"
                        2 -> "te-IN"
                        3 -> "kn-IN"
                        4 -> "ta-IN"
                        5 -> "hi-IN"
                        else -> null
                    }

                    currentLanguage =
                        preferredSpeechLanguage ?: "en-IN"

                    binding.txtVoiceStatus.text =
                        "$selectedLanguage selected."
                }

                override fun onNothingSelected(parent: AdapterView<*>?) {
                    preferredSpeechLanguage = null
                    currentLanguage = "en-IN"
                }
            }
    }

    // ------------------------------------------------
    // TEXT TO SPEECH
    // ------------------------------------------------

    private fun speak(message: String) {
        if (message.isBlank()) return

        if (AppPreferences.isSpeechEnabled(this)) {
            ttsManager.speakInLanguage(message, currentLanguage)
        }
    }

    private fun speakAndThen(
        message: String,
        onComplete: () -> Unit
    ) {
        if (
            message.isBlank() ||
            !AppPreferences.isSpeechEnabled(this)
        ) {
            onComplete()
            return
        }

        ttsManager.speakInLanguage(
            message,
            currentLanguage,
            onComplete
        )
    }

    private fun speakResponse(response: AssistantResponse) {
        val message =
            responseManager.getResponse(response, currentLanguage)

        binding.txtVoiceStatus.text = message
        speak(message)
    }

    // ------------------------------------------------
    // COMMAND CLEANING AND RECOGNITION
    // ------------------------------------------------

    private fun normalizeCommand(command: String): String {
        return command
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun removeCommandTerminator(command: String): String {
        return command
            .trim()
            .replace(
                Regex("(?i)[,\\s]+stop[.!?,\\s]*$"),
                ""
            )
            .trim()
    }

    private fun detectLocalCommand(command: String): String? {
        val text = normalizeCommand(command)

        val stopPhrases = listOf(
            "stop listening",
            "stop voice assistant",
            "turn off voice assistant",
            "stop assistant"
        )

        if (stopPhrases.any { text.contains(it) }) {
            return "STOP"
        }

        val cameraPhrases = listOf(
            "describe my surroundings",
            "describe surroundings",
            "check my surroundings",
            "check surroundings",
            "check the surroundings",
            "look around",
            "look around me",
            "what is around me",
            "what's around me",
            "what is in front of me",
            "what do you see",
            "tell me what you see",
            "describe the scene",
            "scan my surroundings",
            "scan surroundings",
            "open live camera",
            "open camera",
            "start camera",
            "navigate to live camera",
            "surroundings"
        )

        if (cameraPhrases.any { text.contains(it) }) {
            return "OPEN_CAMERA"
        }

        val imagePhrases = listOf(
            "detect objects",
            "object detection",
            "analyze image",
            "analyse image",
            "scan image",
            "open image detection",
            "detect this image"
        )

        if (imagePhrases.any { text.contains(it) }) {
            return "OPEN_IMAGE"
        }

        val helpPhrases = listOf(
            "help",
            "what can you do",
            "how to use this app"
        )

        if (helpPhrases.any { text == it || text.contains(it) }) {
            return "HELP"
        }

        return null
    }

    // ------------------------------------------------
    // NAVIGATION
    // ------------------------------------------------

    private fun openImageDetection() {
        pendingResumeListening = true
        startActivity(Intent(this, DetectionActivity::class.java))
    }

    private fun openLiveCamera() {
        pendingResumeListening = true

        val intent = Intent(this, CameraActivity::class.java)
        intent.putExtra("speech_language", currentLanguage)

        startActivity(intent)
    }

    private fun pauseListeningForNavigation() {
        resumeRequestPending = false

        if (isListening) {
            audioRecorderManager.stopRecording()?.delete()
            isListening = false
            updateVoiceControls(false)
        }

        pendingResumeListening = true
    }

    // ------------------------------------------------
    // CAMERA PERMISSION
    // ------------------------------------------------

    private fun checkCameraPermission() {
        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            openLiveCamera()
        } else {
            cameraPermissionLauncher.launch(
                Manifest.permission.CAMERA
            )
        }
    }

    // ------------------------------------------------
    // MANUAL VOICE ACTIVATION
    // ------------------------------------------------

    private fun enableVoiceAssistant() {
        autoListenEnabled = true
        pendingResumeListening = false
        resumeRequestPending = false

        if (isListening || isProcessing) return

        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            resumeListening()
        } else {
            requestingInitialPermission = false
            microphonePermissionLauncher.launch(
                Manifest.permission.RECORD_AUDIO
            )
        }
    }

    // ------------------------------------------------
    // MANUAL STOP - FIXED
    // ------------------------------------------------

    private fun stopVoiceAssistantManually() {
        android.util.Log.d(
            "VOICE_DEBUG",
            "Manual Stop Listening button pressed"
        )

        autoListenEnabled = false
        pendingResumeListening = false
        resumeRequestPending = false

        if (isListening && !isProcessing) {
            binding.txtVoiceStatus.text =
                "Processing your voice command..."

            binding.txtStatus.text = "Transcribing audio..."

            android.util.Log.d(
                "VOICE_DEBUG",
                "Submitting recorded audio for transcription"
            )

            stopBackendAudioRecording()
        } else {
            android.util.Log.d(
                "VOICE_DEBUG",
                "No active recording to process"
            )

            if (!isProcessing) {
                audioRecorderManager.stopRecording()?.delete()
            }

            updateVoiceControls(false)

            binding.txtStatus.text = "Voice assistant stopped."
            binding.txtVoiceStatus.text = "Voice assistant stopped."

            if (!isProcessing) {
                speak("Voice assistant stopped.")
            }
        }
    }

    // ------------------------------------------------
    // AUTOMATIC LISTENING
    // ------------------------------------------------

    private fun resumeListening() {
        if (!autoListenEnabled) return
        if (isListening || isProcessing) return

        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            pendingResumeListening = true
            return
        }

        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        pendingResumeListening = false
        startBackendAudioRecording()
    }

    // ------------------------------------------------
    // START RECORDING
    // ------------------------------------------------

    private fun startBackendAudioRecording() {
        if (isListening || isProcessing || !autoListenEnabled) return

        if (
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        try {
            android.util.Log.d(
                "VOICE_DEBUG",
                "Starting audio recording"
            )

            audioRecorderManager.startRecording(this) {
                android.util.Log.d(
                    "VOICE_DEBUG",
                    "Recorder callback received"
                )

                runOnUiThread {
                    android.util.Log.d(
                        "VOICE_DEBUG",
                        "Recorder callback on UI thread. isListening=$isListening, isProcessing=$isProcessing"
                    )

                    if (isListening && !isProcessing) {
                        stopBackendAudioRecording()
                    }
                }
            }

            isListening = true

            binding.txtVoiceStatus.text =
                "Listening. Speak your command and press Stop Listening when finished."

            binding.txtRecognizedCommand.text =
                "Waiting for your voice..."

            binding.txtStatus.text = "Microphone active"

            updateVoiceControls(true)

        } catch (e: Exception) {
            android.util.Log.e(
                "VOICE_DEBUG",
                "Unable to start recording",
                e
            )

            isListening = false

            binding.txtVoiceStatus.text =
                "Unable to start microphone recording."

            binding.txtStatus.text =
                e.message ?: "Recording error"

            updateVoiceControls(false)
        }
    }

    // ------------------------------------------------
    // STOP RECORDING AND PROCESS COMMAND
    // ------------------------------------------------

    private fun stopBackendAudioRecording() {
        android.util.Log.d(
            "VOICE_DEBUG",
            "1. stopBackendAudioRecording entered"
        )

        if (!isListening || isProcessing) {
            android.util.Log.e(
                "VOICE_DEBUG",
                "RETURNED: isListening=$isListening, isProcessing=$isProcessing"
            )
            return
        }

        isListening = false
        isProcessing = true

        android.util.Log.d(
            "VOICE_DEBUG",
            "2. Calling stopRecording"
        )

        val audioFile = audioRecorderManager.stopRecording()

        android.util.Log.d(
            "VOICE_DEBUG",
            "3. Audio file=${audioFile?.absolutePath}, exists=${audioFile?.exists()}, size=${audioFile?.length()}"
        )

        updateVoiceControls(false)

        if (audioFile == null || !audioFile.exists()) {
            android.util.Log.e(
                "VOICE_DEBUG",
                "4. Audio file is NULL or missing"
            )

            binding.txtVoiceStatus.text =
                "Recording was too short. Please speak again."

            binding.txtStatus.text = "No valid audio file."

            isProcessing = false

            if (autoListenEnabled) {
                resumeListening()
            }

            return
        }

        binding.txtVoiceStatus.text =
            "Processing your voice command..."

        binding.txtStatus.text = "Transcribing audio..."

        android.util.Log.d(
            "VOICE_DEBUG",
            "5. Starting coroutine"
        )

        lifecycleScope.launch {
            var responseToSpeak: String? = null
            var actionAfterSpeech: (() -> Unit)? = null

            try {
                android.util.Log.d(
                    "VOICE_DEBUG",
                    "6. ABOUT TO CALL BACKEND TRANSCRIPTION"
                )

                val transcription =
                    voiceAssistantRepository.transcribeAudio(audioFile)

                android.util.Log.d(
                    "VOICE_DEBUG",
                    "7. BACKEND RESPONSE: ${transcription.recognized_text}"
                )

                val recognizedText =
                    transcription.recognized_text.trim()

                val detectedLanguage =
                    transcription.detected_language

                binding.txtRecognizedCommand.text =
                    recognizedText.ifBlank { "No speech recognized." }

                if (recognizedText.isBlank()) {
                    responseToSpeak =
                        "I could not hear your command. Please speak again."

                    actionAfterSpeech = {
                        resumeListening()
                    }

                } else {
                    currentLanguage =
                        preferredSpeechLanguage
                            ?: normalizeLanguage(detectedLanguage)

                    val commandText =
                        removeCommandTerminator(recognizedText)

                    if (commandText.isBlank()) {
                        responseToSpeak =
                            "I heard Stop, but I did not receive a command. Please try again."

                        actionAfterSpeech = {
                            resumeListening()
                        }

                    } else {
                        binding.txtStatus.text =
                            "Recognized: $recognizedText"

                        val localAction =
                            detectLocalCommand(commandText)

                        val action: String
                        val reply: String

                        if (localAction != null) {
                            action = localAction

                            reply = when (action) {
                                "OPEN_CAMERA" ->
                                    "Checking your surroundings. Opening the live camera."

                                "OPEN_IMAGE" ->
                                    "Opening image detection."

                                "STOP" ->
                                    "Voice assistant stopped."

                                "HELP" ->
                                    "You can ask me to describe your surroundings, check what is in front of you, or read text."

                                else ->
                                    "Command recognized."
                            }

                        } else {
                            binding.txtVoiceStatus.text =
                                "Understanding your command..."

                            val result =
                                voiceAssistantRepository.interpretCommand(
                                    commandText,
                                    detectedLanguage
                                )

                            action = result.action
                            reply = result.reply
                        }

                        AppPreferences.saveHistory(
                            context = this@MainActivity,
                            command = recognizedText,
                            response = reply.ifBlank { action },
                            language = getLanguageName(currentLanguage)
                        )

                        when (action) {
                            "OPEN_CAMERA" -> {
                                binding.txtStatus.text =
                                    "Opening live camera..."

                                responseToSpeak =
                                    reply.ifBlank {
                                        "Opening live camera."
                                    }

                                actionAfterSpeech = {
                                    checkCameraPermission()
                                }
                            }

                            "OPEN_IMAGE" -> {
                                responseToSpeak =
                                    reply.ifBlank {
                                        "Opening image detection."
                                    }

                                actionAfterSpeech = {
                                    openImageDetection()
                                }
                            }

                            "HELP" -> {
                                responseToSpeak =
                                    reply.ifBlank {
                                        responseManager.getResponse(
                                            AssistantResponse.HELP,
                                            currentLanguage
                                        )
                                    }

                                actionAfterSpeech = {
                                    resumeListening()
                                }
                            }

                            "STOP" -> {
                                autoListenEnabled = false
                                pendingResumeListening = false
                                resumeRequestPending = false

                                responseToSpeak =
                                    reply.ifBlank {
                                        "Voice assistant stopped."
                                    }

                                actionAfterSpeech = {
                                    // Do not restart listening.
                                }
                            }

                            "UNKNOWN" -> {
                                responseToSpeak =
                                    reply.ifBlank {
                                        responseManager.getResponse(
                                            AssistantResponse.UNKNOWN_COMMAND,
                                            currentLanguage
                                        )
                                    }

                                actionAfterSpeech = {
                                    resumeListening()
                                }
                            }

                            else -> {
                                responseToSpeak =
                                    reply.ifBlank {
                                        "I received your command."
                                    }

                                actionAfterSpeech = {
                                    resumeListening()
                                }
                            }
                        }
                    }
                }

            } catch (e: Exception) {
                android.util.Log.e(
                    "VOICE_DEBUG",
                    "BACKEND OR PROCESSING ERROR",
                    e
                )

                binding.txtVoiceStatus.text =
                    "Command processing failed."

                binding.txtStatus.text =
                    e.message ?: "Backend connection error"

                responseToSpeak =
                    "Sorry, I could not process that. Please try again."

                actionAfterSpeech = {
                    resumeListening()
                }

            } finally {
                android.util.Log.d(
                    "VOICE_DEBUG",
                    "8. Cleaning up audio recording"
                )

                audioFile.delete()

                isProcessing = false
                updateVoiceControls(false)
            }

            val message = responseToSpeak

            if (!message.isNullOrBlank()) {
                binding.txtVoiceStatus.text = message

                speakAndThen(message) {
                    actionAfterSpeech?.invoke()
                }
            } else {
                resumeListening()
            }
        }
    }

    // ------------------------------------------------
    // LANGUAGE HELPERS
    // ------------------------------------------------

    private fun normalizeLanguage(language: String?): String {
        return when (
            language?.lowercase()?.substringBefore("-")?.trim()
        ) {
            "ta", "tamil" -> "ta-IN"
            "te", "telugu" -> "te-IN"
            "kn", "kannada" -> "kn-IN"
            "hi", "hindi" -> "hi-IN"
            "en", "english" -> "en-IN"
            else -> "en-IN"
        }
    }

    private fun getLanguageName(language: String): String {
        return when (language) {
            "ta-IN" -> "Tamil"
            "te-IN" -> "Telugu"
            "kn-IN" -> "Kannada"
            "hi-IN" -> "Hindi"
            else -> "English"
        }
    }

    // ------------------------------------------------
    // UPDATE VOICE CONTROLS
    // ------------------------------------------------

    private fun updateVoiceControls(listening: Boolean) {
        binding.btnStartListening.isEnabled =
            !listening && !isProcessing

        binding.btnStopListening.isEnabled =
            listening || isProcessing

        binding.btnVoice.isEnabled =
            !listening && !isProcessing

        if (listening) {
            binding.txtVoiceStatus.text =
                "Listening. Speak your command."
        }
    }

    // ------------------------------------------------
    // CLEANUP
    // ------------------------------------------------

    override fun onDestroy() {
        resumeRequestPending = false
        pendingResumeListening = false

        if (isListening) {
            audioRecorderManager.stopRecording()?.delete()
            isListening = false
        }

        audioRecorderManager.release()

        if (::ttsManager.isInitialized) {
            ttsManager.shutdown()
        }

        super.onDestroy()
    }
}