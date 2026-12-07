
package com.example.visionassistant.voice

class MultilingualResponseManager {

    fun getResponse(
        response: AssistantResponse,
        languageCode: String
    ): String {

        val language = languageCode.lowercase()

        return when {
            language.startsWith("ta") -> tamilResponse(response)
            language.startsWith("te") -> teluguResponse(response)
            language.startsWith("kn") -> kannadaResponse(response)
            language.startsWith("hi") -> hindiResponse(response)
            else -> englishResponse(response)
        }
    }

    private fun englishResponse(response: AssistantResponse): String {
        return when (response) {
            AssistantResponse.CAMERA_PERMISSION ->
                "Camera permission is required."

            AssistantResponse.MICROPHONE_PERMISSION ->
                "Microphone permission is required."

            AssistantResponse.STOPPED ->
                "Stopped."

            AssistantResponse.CAMERA_OPENING ->
                "Opening camera."

            AssistantResponse.IMAGE_OPENING ->
                "Opening image selection."

            AssistantResponse.HELP ->
                "I can help you identify objects, describe scenes, and read text."

            AssistantResponse.UNKNOWN_COMMAND ->
                "Sorry, I did not understand that command. Please try again."
        }
    }

    private fun tamilResponse(response: AssistantResponse): String {
        return when (response) {
            AssistantResponse.CAMERA_PERMISSION ->
                "கேமரா அனுமதி தேவை."

            AssistantResponse.MICROPHONE_PERMISSION ->
                "மைக்ரோஃபோன் அனுமதி தேவை."

            AssistantResponse.STOPPED ->
                "நிறுத்தப்பட்டது."

            AssistantResponse.CAMERA_OPENING ->
                "கேமரா திறக்கப்படுகிறது."

            AssistantResponse.IMAGE_OPENING ->
                "படத்தைத் தேர்ந்தெடுக்கவும்."

            AssistantResponse.HELP ->
                "பொருட்களை அடையாளம் காணவும், காட்சிகளை விவரிக்கவும், உரையைப் படிக்கவும் என்னால் உதவ முடியும்."

            AssistantResponse.UNKNOWN_COMMAND ->
                "மன்னிக்கவும், உங்கள் கட்டளை புரியவில்லை. மீண்டும் முயற்சிக்கவும்."
        }
    }

    private fun teluguResponse(response: AssistantResponse): String {
        return when (response) {
            AssistantResponse.CAMERA_PERMISSION ->
                "కెమెరా అనుమతి అవసరం."

            AssistantResponse.MICROPHONE_PERMISSION ->
                "మైక్రోఫోన్ అనుమతి అవసరం."

            AssistantResponse.STOPPED ->
                "ఆపివేయబడింది."

            AssistantResponse.CAMERA_OPENING ->
                "కెమెరా తెరవబడుతోంది."

            AssistantResponse.IMAGE_OPENING ->
                "చిత్రాన్ని ఎంచుకోండి."

            AssistantResponse.HELP ->
                "వస్తువులను గుర్తించడానికి, దృశ్యాలను వివరించడానికి మరియు వచనాన్ని చదవడానికి నేను సహాయం చేయగలను."

            AssistantResponse.UNKNOWN_COMMAND ->
                "క్షమించండి, మీ ఆదేశం అర్థం కాలేదు. మళ్లీ ప్రయత్నించండి."
        }
    }

    private fun kannadaResponse(response: AssistantResponse): String {
        return when (response) {
            AssistantResponse.CAMERA_PERMISSION ->
                "ಕ್ಯಾಮೆರಾ ಅನುಮತಿ ಅಗತ್ಯವಿದೆ."

            AssistantResponse.MICROPHONE_PERMISSION ->
                "ಮೈಕ್ರೊಫೋನ್ ಅನುಮತಿ ಅಗತ್ಯವಿದೆ."

            AssistantResponse.STOPPED ->
                "ನಿಲ್ಲಿಸಲಾಗಿದೆ."

            AssistantResponse.CAMERA_OPENING ->
                "ಕ್ಯಾಮೆರಾ ತೆರೆಯಲಾಗುತ್ತಿದೆ."

            AssistantResponse.IMAGE_OPENING ->
                "ಚಿತ್ರವನ್ನು ಆಯ್ಕೆಮಾಡಿ."

            AssistantResponse.HELP ->
                "ವಸ್ತುಗಳನ್ನು ಗುರುತಿಸಲು, ದೃಶ್ಯಗಳನ್ನು ವಿವರಿಸಲು ಮತ್ತು ಪಠ್ಯವನ್ನು ಓದಲು ನಾನು ಸಹಾಯ ಮಾಡಬಲ್ಲೆ."

            AssistantResponse.UNKNOWN_COMMAND ->
                "ಕ್ಷಮಿಸಿ, ನಿಮ್ಮ ಆಜ್ಞೆ ಅರ್ಥವಾಗಲಿಲ್ಲ. ದಯವಿಟ್ಟು ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ."
        }
    }

    private fun hindiResponse(response: AssistantResponse): String {
        return when (response) {
            AssistantResponse.CAMERA_PERMISSION ->
                "कैमरा अनुमति आवश्यक है।"

            AssistantResponse.MICROPHONE_PERMISSION ->
                "माइक्रोफ़ोन अनुमति आवश्यक है।"

            AssistantResponse.STOPPED ->
                "रोक दिया गया है।"

            AssistantResponse.CAMERA_OPENING ->
                "कैमरा खोला जा रहा है।"

            AssistantResponse.IMAGE_OPENING ->
                "कृपया एक तस्वीर चुनें।"

            AssistantResponse.HELP ->
                "मैं वस्तुओं की पहचान करने, दृश्यों का वर्णन करने और टेक्स्ट पढ़ने में मदद कर सकता हूँ।"

            AssistantResponse.UNKNOWN_COMMAND ->
                "क्षमा करें, आपका आदेश समझ नहीं आया। कृपया फिर से प्रयास करें।"
        }
    }
}
