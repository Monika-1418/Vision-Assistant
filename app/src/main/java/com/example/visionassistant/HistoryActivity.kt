
package com.example.visionassistant

import android.app.AlertDialog
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HistoryActivity : AppCompatActivity() {

    private lateinit var historyContainer: LinearLayout

    private val navy = 0xFF172747.toInt()
    private val blue = 0xFF2855C5.toInt()
    private val muted = 0xFF68758B.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFFF4F7FC.toInt())
            setPadding(20, 24, 20, 16)
        }

        val title = TextView(this).apply {
            text = "Voice History"
            textSize = 28f
            setTextColor(navy)
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "Review your previous conversations with the assistant."
            textSize = 14f
            setTextColor(muted)
            setPadding(0, 8, 0, 20)
        }
        root.addView(subtitle)

        val clearButton = Button(this).apply {
            text = "Clear All History"
            setTextColor(-1)
            backgroundTintList =
                android.content.res.ColorStateList.valueOf(0xFFB42318.toInt())
            setOnClickListener { confirmClearHistory() }
        }
        root.addView(
            clearButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                52
            ).apply { bottomMargin = 16 }
        )

        val scrollView = ScrollView(this)

        historyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        scrollView.addView(historyContainer)
        root.addView(
            scrollView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val backButton = Button(this).apply {
            text = "Back to Home"
            setOnClickListener { finish() }
        }
        root.addView(
            backButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                52
            ).apply { topMargin = 12 }
        )

        setContentView(root)
        showHistory()
    }

    private fun showHistory() {
        historyContainer.removeAllViews()

        val entries = AppPreferences.getHistory(this)

        if (entries.isEmpty()) {
            val empty = TextView(this).apply {
                text = "No voice history yet.\n\nYour conversations will appear here after you use the Voice Assistant."
                textSize = 16f
                setTextColor(muted)
                gravity = Gravity.CENTER
                setPadding(24, 70, 24, 70)
            }
            historyContainer.addView(empty)
            return
        }

        val dateFormat =
            SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())

        entries.forEachIndexed { index, entry ->

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(18, 18, 18, 18)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(-1)
                    cornerRadius = 24f
                    setStroke(1, 0xFFE1E8F2.toInt())
                }
            }

            val heading = TextView(this).apply {
                text = "Conversation ${index + 1}"
                textSize = 17f
                setTextColor(blue)
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            card.addView(heading)

            addHistoryText(card, "YOUR COMMAND", entry.command, navy)
            addHistoryText(card, "ASSISTANT RESPONSE", entry.response, muted)
            addHistoryText(
                card,
                "LANGUAGE",
                entry.language,
                muted
            )

            val date = TextView(this).apply {
                text = dateFormat.format(Date(entry.timestamp))
                textSize = 12f
                setTextColor(muted)
                setPadding(0, 12, 0, 0)
            }
            card.addView(date)

            historyContainer.addView(
                card,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 14 }
            )
        }
    }

    private fun addHistoryText(
        parent: LinearLayout,
        label: String,
        value: String,
        color: Int
    ) {
        val heading = TextView(this).apply {
            text = label
            textSize = 11f
            setTextColor(blue)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, 16, 0, 5)
        }
        parent.addView(heading)

        val content = TextView(this).apply {
            text = value.ifBlank { "Not available" }
            textSize = 15f
            setTextColor(color)
        }
        parent.addView(content)
    }

    private fun confirmClearHistory() {
        AlertDialog.Builder(this)
            .setTitle("Clear History?")
            .setMessage("Are you sure you want to delete all voice history?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Clear") { _, _ ->
                AppPreferences.clearHistory(this)
                showHistory()
            }
            .show()
    }
}
