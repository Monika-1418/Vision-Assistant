
package com.example.visionassistant.voice

import java.text.Normalizer
import java.util.Locale

enum class VoiceCommand {
    OPEN_CAMERA,
    OPEN_IMAGE,
    HELP,
    STOP,
    UNKNOWN
}

class MultilingualCommandManager {

    private val cameraCommands = listOf(
        "open camera",
        "start camera",
        "camera",
        "live camera",
        "open live camera",
        "live detection",
        "start live detection",
        "open live detection",
        "life detection",
        "light detection",
        "live object detection",
        "open live object detection",
        "start live object detection",
        "detect objects live",
        "start detection",
        "கேமராவை திறக்கவும்",
        "கேமரா திற",
        "కెమెరాను తెరవండి",
        "కెమెరా తెరువు",
        "ಕ್ಯಾಮೆರಾ ತೆರೆಯಿರಿ",
        "ಕ್ಯಾಮೆರಾ ತೆರೆ",
        "कैमरा खोलो",
        "कैमरा खोलिए"
    )

    private val imageCommands = listOf(
        "open image",
        "choose image",
        "select image",
        "capture image",
        "take image",
        "take picture",
        "capture picture",
        "open gallery",
        "select photo",
        "detect objects",
        "object detection",
        "படத்தை திறக்கவும்",
        "படத்தை தேர்வு செய்யவும்",
        "చిత్రాన్ని తెరవండి",
        "చిత్రాన్ని ఎంచుకోండి",
        "ಚಿತ್ರವನ್ನು ತೆರೆಯಿರಿ",
        "ಚಿತ್ರವನ್ನು ಆಯ್ಕೆಮಾಡಿ",
        "फोटो खोलो",
        "तस्वीर चुनो"
    )

    private val helpCommands = listOf(
        "help",
        "what can you do",
        "what can you see",
        "show help",
        "tell me your features",
        "உதவி",
        "உதவி செய்யுங்கள்",
        "సహాయం",
        "సహాయం చేయండి",
        "ಸಹಾಯ",
        "ಸಹಾಯ ಮಾಡಿ",
        "मदद",
        "मदद करो"
    )

    private val stopCommands = listOf(
        "stop",
        "stop listening",
        "cancel",
        "stop camera",
        "நிறுத்து",
        "நிறுத்தவும்",
        "கேட்பதை நிறுத்து",
        "ఆపండి",
        "ఆపు",
        "వినడం ఆపండి",
        "ನಿಲ್ಲಿಸಿ",
        "ನಿಲ್ಲಿಸು",
        "ಕೇಳುವುದನ್ನು ನಿಲ್ಲಿಸಿ",
        "रुको",
        "बंद करो",
        "सुनना बंद करो"
    )

    private val greetingCommands = listOf(
        "hello",
        "hi",
        "hey",
        "hello assistant",
        "hi assistant",
        "good morning",
        "good afternoon",
        "good evening",
        "வணக்கம்",
        "నమస్కారం",
        "నమస్కారము",
        "ನಮಸ್ಕಾರ",
        "ನಮಸ್ಕಾರಗಳು",
        "नमस्ते",
        "नमस्कार"
    )

    fun identifyCommand(input: String): VoiceCommand {
        val command = normalize(input)

        if (command.isBlank()) {
            return VoiceCommand.UNKNOWN
        }

        return when {
            command == "live detection" ->
                VoiceCommand.OPEN_CAMERA

            matchesCommand(command, stopCommands) ->
                VoiceCommand.STOP

            matchesCommand(command, cameraCommands) ->
                VoiceCommand.OPEN_CAMERA

            matchesCommand(command, imageCommands) ->
                VoiceCommand.OPEN_IMAGE

            matchesCommand(command, helpCommands) ->
                VoiceCommand.HELP

            matchesCommand(command, greetingCommands) ->
                VoiceCommand.HELP

            else ->
                VoiceCommand.UNKNOWN
        }
    }

    private fun normalize(text: String): String {
        return Normalizer.normalize(text, Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
            .replace(Regex("[.!?,।؛:]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun matchesCommand(
        input: String,
        commands: List<String>
    ): Boolean {
        return commands.any { phrase ->
            val normalizedPhrase = normalize(phrase)

            input == normalizedPhrase ||
                    input.startsWith("$normalizedPhrase ") ||
                    input.endsWith(" $normalizedPhrase") ||
                    input.contains(" $normalizedPhrase ")
        }
    }
}
