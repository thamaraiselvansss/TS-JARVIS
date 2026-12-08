package com.tsjarvis.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    companion object {
        // Set this to your deployed Cloudflare Worker URL ending in /chat.
        private const val AI_ENDPOINT = "https://YOUR-WORKER-NAME.YOUR-SUBDOMAIN.workers.dev/chat"
        private const val MAX_HISTORY_MESSAGES = 10
    }

    private lateinit var output: TextView
    private lateinit var speakButton: Button
    private var tts: TextToSpeech? = null
    private val network = Executors.newSingleThreadExecutor()
    private val conversation = JSONArray()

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
            text = "வணக்கம் Sir. நான் JARVIS. என்ன உதவி வேண்டும்?"
            textSize = 20f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 32)
        }
        speakButton = Button(this).apply {
            text = "பேச தொடங்கு"
            setOnClickListener { listen() }
        }
        layout.addView(title)
        layout.addView(output)
        layout.addView(speakButton)
        setContentView(layout)
    }

    private fun listen() {
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) {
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
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ta-IN")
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
        if (requestCode == 11) {
            if (resultCode == RESULT_OK) {
                val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
                if (spoken.isNotBlank()) askJarvis(spoken)
                else reply("உங்கள் குரல் எனக்குக் கேட்கவில்லை Sir. மீண்டும் முயற்சிக்கவும்.")
            } else {
                reply("குரல் உள்ளீடு ரத்து செய்யப்பட்டது. மீண்டும் முயற்சிக்கவும் Sir.")
            }
        }
    }

    @Deprecated("Legacy permission callback")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 10) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) listen()
            else reply("JARVIS கேட்க microphone permission தேவை Sir.")
        }
    }

    private fun askJarvis(message: String) {
        if (AI_ENDPOINT.contains("YOUR-WORKER-NAME")) {
            reply("AI சேவை இன்னும் அமைக்கப்படவில்லை Sir. Backend அமைப்பு முடிந்ததும் நான் பதிலளிப்பேன்.")
            return
        }
        output.text = "கேட்கிறேன் Sir…"
        speakButton.isEnabled = false
        network.execute {
            try {
                val request = JSONObject().put("message", message).put("history", conversation)
                val connection = (URL(AI_ENDPOINT).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20000
                    readTimeout = 45000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                connection.outputStream.use { it.write(request.toString().toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val responseBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                connection.disconnect()
                if (status !in 200..299) {
                    val detail = try { JSONObject(responseBody).optString("error") } catch (_: Exception) { "" }
                    throw IllegalStateException(detail.ifBlank { "AI server error ($status)" })
                }
                val answer = JSONObject(responseBody).optString("reply").trim()
                if (answer.isBlank()) throw IllegalStateException("AI returned an empty reply")
                conversation.put(JSONObject().put("role", "user").put("content", message))
                conversation.put(JSONObject().put("role", "assistant").put("content", answer))
                while (conversation.length() > MAX_HISTORY_MESSAGES) conversation.remove(0)
                runOnUiThread { reply(answer) }
            } catch (e: Exception) {
                val reason = e.message?.take(140).orEmpty()
                runOnUiThread { reply("மன்னிக்கவும் Sir. AI சேவையை அணுக முடியவில்லை. $reason") }
            } finally {
                runOnUiThread { speakButton.isEnabled = true }
            }
        }
    }

    private fun reply(message: String) {
        output.text = message
        val tamil = message.any { it in '\u0B80'..'\u0BFF' }
        tts?.language = if (tamil) Locale("ta", "IN") else Locale("en", "IN")
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "tsjarvis")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts?.language = Locale("ta", "IN")
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        network.shutdownNow()
        super.onDestroy()
    }
}
