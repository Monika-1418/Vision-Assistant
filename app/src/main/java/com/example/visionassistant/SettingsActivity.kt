
package com.example.visionassistant

import android.os.Bundle
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    private val navy = 0xFF172747.toInt()
    private val blue = 0xFF2855C5.toInt()
    private val muted = 0xFF68758B.toInt()

    private lateinit var languageSpinner: Spinner
    private lateinit var speechSwitch: Switch

    private val languages = arrayOf(
        "Automatic",
        "English",
        "Telugu",
        "Kannada",
        "Tamil",
        "Hindi"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 28, 20, 20)
            setBackgroundColor(0xFFF4F7FC.toInt())
        }

        val title = TextView(this).apply {
            text = "Assistant Settings"
            textSize = 28f
            setTextColor(navy)
            setTypeface(null, Typeface.BOLD)
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "Personalize your Vision Assistant experience."
            textSize = 14f
            setTextColor(muted)
            setPadding(0, 8, 0, 24)
        }
        root.addView(subtitle)

        // Language card
        val languageCard = createCard()

        addHeading(languageCard, "LANGUAGE PREFERENCES")
        addDescription(
            languageCard,
            "Choose the language you want your assistant to understand and speak."
        )

        languageSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@SettingsActivity,
                android.R.layout.simple_spinner_dropdown_item,
                languages
            )
        }

        languageCard.addView(
            languageSpinner,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                55
            ).apply { topMargin = 12 }
        )

        root.addView(
            languageCard,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
        )

        // Voice card
        val voiceCard = createCard()

        addHeading(voiceCard, "VOICE RESPONSE")

        addDescription(
            voiceCard,
            "Enable spoken responses so the assistant can communicate with you through audio."
        )

        speechSwitch = Switch(this).apply {
            text = "Enable Voice Responses"
            textSize = 16f
            setTextColor(navy)
            isChecked = AppPreferences.isSpeechEnabled(this@SettingsActivity)
            showText = false
        }

        voiceCard.addView(
            speechSwitch,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                55
            ).apply { topMargin = 14 }
        )

        root.addView(
            voiceCard,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
        )

        // Accessibility information
        val accessibilityCard = createCard()

        addHeading(accessibilityCard, "ACCESSIBILITY")

        addDescription(
            accessibilityCard,
            "Vision Assistant is designed to support visually impaired individuals through voice interaction, camera-based assistance and multilingual responses."
        )

        root.addView(
            accessibilityCard,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 24 }
        )

        // Save button
        val saveButton = Button(this).apply {
            text = "Save Settings"
            textSize = 16f
            setTextColor(-1)
            setTypeface(null, Typeface.BOLD)
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(blue)

            setOnClickListener {
                AppPreferences.saveLanguage(
                    this@SettingsActivity,
                    languageSpinner.selectedItem.toString()
                )

                AppPreferences.saveSpeechEnabled(
                    this@SettingsActivity,
                    speechSwitch.isChecked
                )

                Toast.makeText(
                    this@SettingsActivity,
                    "Settings saved successfully",
                    Toast.LENGTH_SHORT
                ).show()

                finish()
            }
        }

        root.addView(
            saveButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                58
            )
        )

        val backButton = Button(this).apply {
            text = "Back to Home"
            textSize = 15f
            setOnClickListener { finish() }
        }

        root.addView(
            backButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                52
            ).apply { topMargin = 10 }
        )

        setContentView(root)

        loadSavedSettings()
    }

    private fun createCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 20, 18, 20)
            background = GradientDrawable().apply {
                setColor(-1)
                cornerRadius = 28f
                setStroke(1, 0xFFE1E8F2.toInt())
            }
        }
    }

    private fun addHeading(parent: LinearLayout, text: String) {
        val heading = TextView(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(blue)
            setTypeface(null, Typeface.BOLD)
            letterSpacing = 0.06f
        }
        parent.addView(heading)
    }

    private fun addDescription(parent: LinearLayout, text: String) {
        val description = TextView(this).apply {
            this.text = text
            textSize = 14f
            setTextColor(muted)
            setPadding(0, 10, 0, 4)
        }
        parent.addView(description)
    }

    private fun loadSavedSettings() {
        val savedLanguage = AppPreferences.getLanguage(this)
        val position = languages.indexOf(savedLanguage)

        languageSpinner.setSelection(
            if (position >= 0) position else 0
        )

        speechSwitch.isChecked =
            AppPreferences.isSpeechEnabled(this)
    }
}
