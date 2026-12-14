package com.juancavr6.regibot.workout

import com.juancavr6.regibot.R

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/** Explains what the app does with health data. Health Connect links to this screen. */
class PrivacyPolicyActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val padding = (16 * resources.displayMetrics.density).toInt()
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            addView(TextView(context).apply {
                setText(R.string.privacy_title)
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_HeadlineSmall)
                setPadding(0, 0, 0, padding)
            })
            addView(TextView(context).apply { setText(R.string.privacy_text) })
        }
        val root = ScrollView(this).apply { addView(content) }
        setContentView(root)
    }
}
