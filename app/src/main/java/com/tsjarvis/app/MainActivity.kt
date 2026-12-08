package com.tsjarvis.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var output: TextView
    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 40, 28, 40)
            setBackgroundColor(0xFF07111F.toInt())
        }
        val title = TextView(this).apply {
            text = "TS JARVIS"
            textSize = 32f
            setTextColor(0xFF54C8FF.toInt())
            gravity = Gravity.CENTER
        }
        output = TextView(this).apply {
            text = "வணக்கம் Sir. நான் JARVIS."
            textSize = 20f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 32)
        }
        val speak = Button(this).apply {
            text = "பேச தொடங்கு"
            setOnClickListener { listen() }
        }
        layout.addView(title)
        layout.addView(output)
        layout.addView(speak)
        setContentView(layout)
    }

    private fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            reply("இந்த சாதனத்தில் speech recognition கிடைக்கவில்லை")
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10)
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ta-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "JARVIS கேட்கிறது")
        }
        try {
            startActivityForResult(intent, 11)
        } catch (_: Exception) {
            reply("குரல் சேவை இப்போது கிடைக்கவில்லை")
        }
    }

    @Deprecated("Legacy speech result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 11 && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            reply(answer(spoken))
        }
    }

    private fun answer(text: String): String {
        val q = text.lowercase(Locale.ROOT)
        return when {
            "வணக்கம்" in q || "hello" in q || "hi" in q -> "வணக்கம் Sir. எப்படி உதவ வேண்டும்?"
            "நேரம்" in q || "time" in q -> "இப்போது நேரம் ${SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())}"
            "தேதி" in q || "date" in q -> "இன்றைய தேதி ${SimpleDateFormat("dd MMMM yyyy", Locale.getDefault()).format(Date())}"
            "பெயர்" in q || "உன் பெயர்" in q -> "என் பெயர் JARVIS Sir."
            else -> "மன்னிக்கவும் Sir. இதற்கான பதில் இன்னும் எனக்கு தெரியாது."
        }
    }

    private fun reply(message: String) {
        output.text = message
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "tsjarvis")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts?.language = Locale("ta", "IN")
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
