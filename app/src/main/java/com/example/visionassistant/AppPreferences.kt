
package com.example.visionassistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class HistoryEntry(
    val command: String,
    val response: String,
    val language: String,
    val timestamp: Long
)

object AppPreferences {

    private const val PREFS = "vision_assistant_preferences"
    private const val HISTORY = "voice_history"
    private const val LANGUAGE = "selected_language"
    private const val SPEECH_ENABLED = "speech_enabled"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun saveHistory(
        context: Context,
        command: String,
        response: String,
        language: String
    ) {
        val entries = getHistory(context)
        val updated = JSONArray()

        updated.put(
            JSONObject().apply {
                put("command", command)
                put("response", response)
                put("language", language)
                put("timestamp", System.currentTimeMillis())
            }
        )

        entries.forEach {
            updated.put(
                JSONObject().apply {
                    put("command", it.command)
                    put("response", it.response)
                    put("language", it.language)
                    put("timestamp", it.timestamp)
                }
            )
        }

        prefs(context).edit()
            .putString(HISTORY, updated.toString())
            .apply()
    }

    fun getHistory(context: Context): List<HistoryEntry> {
        val json = prefs(context).getString(HISTORY, "[]") ?: "[]"
        val result = mutableListOf<HistoryEntry>()

        try {
            val array = JSONArray(json)

            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)

                result.add(
                    HistoryEntry(
                        command = item.optString("command"),
                        response = item.optString("response"),
                        language = item.optString("language"),
                        timestamp = item.optLong("timestamp")
                    )
                )
            }
        } catch (_: Exception) {
            // Return entries read successfully, if any.
        }

        return result
    }

    fun clearHistory(context: Context) {
        prefs(context).edit().remove(HISTORY).apply()
    }

    fun saveLanguage(context: Context, language: String) {
        prefs(context).edit().putString(LANGUAGE, language).apply()
    }

    fun getLanguage(context: Context): String {
        return prefs(context).getString(LANGUAGE, "Automatic") ?: "Automatic"
    }

    fun saveSpeechEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(SPEECH_ENABLED, enabled).apply()
    }

    fun isSpeechEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(SPEECH_ENABLED, true)
    }
}
