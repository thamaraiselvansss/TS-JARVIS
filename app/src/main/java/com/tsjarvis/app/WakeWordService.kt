package com.tsjarvis.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

class WakeWordService : Service(), TextToSpeech.OnInitListener {
    companion object {
        const val ACTION_START = "com.tsjarvis.app.action.START_WAKE_LISTENING"
        const val ACTION_STOP = "com.tsjarvis.app.action.STOP_WAKE_LISTENING"
        private const val CHANNEL_ID = "ts_jarvis_wake_channel"
        private const val NOTIFICATION_ID = 2401
        private const val WORKER_URL = "https://ts-jarvis-api.thamaraiselvansss92.workers.dev/chat"
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val networkExecutor = Executors.newSingleThreadExecutor()
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var listening = false
    private var waitingForCommand = false
    private var destroyed = false
    private var afterSpeech: (() -> Unit)? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return START_NOT_STICKY
        }

        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (speechRecognizer == null) createSpeechRecognizer()
        if (tts == null) tts = TextToSpeech(this, this)
        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "TS JARVIS hands-free listening",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows when TS JARVIS is listening for its wake phrase."
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopService = PendingIntent.getService(
            this,
            2,
            Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("TS JARVIS is listening")
            .setContentText("Say “Hello JARVIS” to wake your assistant.")
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopService)
            .build()
    }

    private fun createSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            speak("இந்த சாதனத்தில் குரல் அறிதல் சேவை கிடைக்கவில்லை.") { stopSelf() }
            return
        }

        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    listening = true
                }

                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    listening = false
                }

                override fun onError(error: Int) {
                    listening = false
                    if (!destroyed) recoverRecognition()
                }

                override fun onResults(results: Bundle?) {
                    listening = false
                    val spoken = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    handleRecognizedSpeech(spoken)
                }

                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }
        if (ttsReady) {
            speak("ஹேண்ட்ஸ் ஃப்ரீ மோடு செயல்படுகிறது. Hello JARVIS என்று சொல்லுங்கள்.") {
                startListening()
            }
        }
    }

    private fun startListening() {
        if (destroyed || listening || !ttsReady) return
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return
        }
        val recognizer = speechRecognizer ?: run {
            createSpeechRecognizer()
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ta-IN")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Hello JARVIS")
        }
        try {
            listening = true
            recognizer.startListening(intent)
        } catch (_: Exception) {
            listening = false
            recoverRecognition()
        }
    }

    private fun handleRecognizedSpeech(spokenText: String) {
        if (destroyed) return
        val spoken = spokenText.trim()
        if (waitingForCommand) {
            waitingForCommand = false
            if (spoken.isEmpty()) {
                speak("மன்னிக்கவும் Sir. மீண்டும் சொல்லுங்கள்.") { startListening() }
            } else {
                askJarvis(spoken)
            }
            return
        }

        if (isWakePhrase(spoken)) {
            waitingForCommand = true
            speak("Yes Sir? சொல்லுங்கள்.") { startListening() }
        } else {
            mainHandler.postDelayed({ startListening() }, 500)
        }
    }

    private fun isWakePhrase(text: String): Boolean {
        val normalized = text.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val hasName = normalized.contains("jarvis") ||
            normalized.contains("ஜார்விஸ்") ||
            normalized.contains("ஜார்வஸ்")
        val hasGreeting = normalized.contains("hello") ||
            normalized.contains("ஹலோ") ||
            normalized.contains("ஹலோ") ||
            normalized.contains("ஹாய்") ||
            normalized.contains("hey") ||
            normalized.contains("ஹேய்")
        return hasName && (hasGreeting || normalized == "jarvis" ||
            normalized == "ஜார்விஸ்" || normalized == "ஜார்வஸ்")
    }

    private fun recoverRecognition() {
        if (destroyed) return
        listening = false
        speechRecognizer?.cancel()
        speechRecognizer?.destroy()
        speechRecognizer = null
        mainHandler.postDelayed({
            if (!destroyed) {
                createSpeechRecognizer()
                if (ttsReady && speechRecognizer != null) startListening()
            }
        }, 1200)
    }

    private fun askJarvis(message: String) {
        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(WORKER_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 30000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                }
                val payload = JSONObject().put("message", message).toString()
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val json = JSONObject(responseText)
                if (status !in 200..299) {
                    throw Exception(json.optString("error", "Server error ($status)"))
                }
                val answer = json.optString("reply").trim()
                if (answer.isEmpty()) throw Exception("AI பதில் கிடைக்கவில்லை")
                mainHandler.post { speak(answer) { startListening() } }
            } catch (error: Exception) {
                val messageToSpeak = "JARVIS இணைப்பு சிக்கல்: ${error.message ?: "மீண்டும் முயற்சிக்கவும்"}"
                mainHandler.post { speak(messageToSpeak) { startListening() } }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun speak(message: String, onDone: (() -> Unit)? = null) {
        if (destroyed) return
        if (!ttsReady || tts == null) {
            afterSpeech = onDone
            return
        }
        afterSpeech = onDone
        val result = tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "tsjarvis-${System.currentTimeMillis()}")
        if (result == TextToSpeech.ERROR) {
            val callback = afterSpeech
            afterSpeech = null
            mainHandler.postDelayed({ callback?.invoke() }, 500)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            tts?.language = Locale("ta", "IN")
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    val callback = afterSpeech
                    afterSpeech = null
                    mainHandler.post { callback?.invoke() }
                }

                @Deprecated("Deprecated by Android")
                override fun onError(utteranceId: String?) {
                    val callback = afterSpeech
                    afterSpeech = null
                    mainHandler.post { callback?.invoke() }
                }
            })
            if (speechRecognizer != null) {
                speak("ஹேண்ட்ஸ் ஃப்ரீ மோடு செயல்படுகிறது. Hello JARVIS என்று சொல்லுங்கள்.") {
                    startListening()
                }
            }
        }
    }

    override fun onDestroy() {
        destroyed = true
        mainHandler.removeCallbacksAndMessages(null)
        speechRecognizer?.cancel()
        speechRecognizer?.destroy()
        speechRecognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        networkExecutor.shutdownNow()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
