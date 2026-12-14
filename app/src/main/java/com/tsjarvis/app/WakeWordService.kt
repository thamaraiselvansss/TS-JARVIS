package com.tsjarvis.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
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

class WakeWordService : Service(), RecognitionListener, TextToSpeech.OnInitListener {
    companion object {
        const val ACTION_START = "com.tsjarvis.app.action.START_WAKE_WORD"
        const val ACTION_STOP = "com.tsjarvis.app.action.STOP_WAKE_WORD"
        private const val CHANNEL_ID = "ts_jarvis_wake_word"
        private const val NOTIFICATION_ID = 4201
        private const val WORKER_URL = "https://ts-jarvis-api.thamaraiselvansss92.workers.dev/chat"
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val networkExecutor = Executors.newSingleThreadExecutor()
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var isProcessing = false
    private var isTtsReady = false
    private var isStopping = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        textToSpeech = TextToSpeech(this, this)
        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                mainHandler.postDelayed({ startListeningCycle() }, 450)
            }
            @Deprecated("Deprecated by Android")
            override fun onError(utteranceId: String?) {
                mainHandler.postDelayed({ startListeningCycle() }, 700)
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                mainHandler.postDelayed({ startListeningCycle() }, 700)
            }
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopWakeWordService()
            return START_NOT_STICKY
        }

        isStopping = false
        val notification = buildNotification("Listening for “Hello JARVIS”")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        startListeningCycle()
        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "TS JARVIS background listening",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows when TS JARVIS is listening for its wake phrase."
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(status: String): Notification {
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
            .setContentTitle("TS JARVIS")
            .setContentText(status)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopService)
            .build()
    }

    private fun updateNotification(status: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(status))
    }

    private fun startListeningCycle() {
        if (isStopping || isProcessing) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            updateNotification("Speech recognition is unavailable")
            mainHandler.postDelayed({ startListeningCycle() }, 3000)
            return
        }
        try {
            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).also {
                    it.setRecognitionListener(this)
                }
            }
            val listenIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ta-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ta-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            }
            updateNotification("Listening for “Hello JARVIS”")
            speechRecognizer?.startListening(listenIntent)
        } catch (_: Exception) {
            resetRecognizer()
            mainHandler.postDelayed({ startListeningCycle() }, 1200)
        }
    }

    private fun resetRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    override fun onReadyForSpeech(params: Bundle?) {
        updateNotification("Listening for “Hello JARVIS”")
    }

    override fun onBeginningOfSpeech() {
        updateNotification("Hearing speech…")
    }

    override fun onRmsChanged(rmsdB: Float) = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() {
        updateNotification("Processing voice…")
    }

    override fun onError(error: Int) {
        if (!isStopping && !isProcessing) {
            resetRecognizer()
            mainHandler.postDelayed({ startListeningCycle() }, 900)
        }
    }

    override fun onResults(results: Bundle?) {
        if (isStopping || isProcessing) return
        val transcript = results
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        handleTranscript(transcript)
    }

    override fun onPartialResults(partialResults: Bundle?) = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit

    private fun handleTranscript(transcript: String) {
        if (transcript.isBlank()) {
            mainHandler.postDelayed({ startListeningCycle() }, 300)
            return
        }
        val normalized = transcript.lowercase(Locale.ROOT)
        val wakePhrases = listOf("hello jarvis", "ஹலோ ஜார்விஸ்", "ஹலோ ஜார்வஸ்", "ஹே ஜார்விஸ்")
        val matchedPhrase = wakePhrases.firstOrNull { normalized.contains(it) }
        if (matchedPhrase == null) {
            mainHandler.postDelayed({ startListeningCycle() }, 250)
            return
        }

        val question = transcript.substring(
            normalized.indexOf(matchedPhrase) + matchedPhrase.length
        ).trim().trimStart(',', '.', '!', '?', ' ', '-')

        if (question.isNotBlank()) {
            askJarvis(question)
        } else {
            speakAndResume("சொல்லுங்கள் Sir.")
        }
    }

    private fun speakAndResume(message: String) {
        if (isStopping) return
        updateNotification("JARVIS is responding")
        if (isTtsReady && textToSpeech != null) {
            textToSpeech?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jarvis_prompt")
        } else {
            mainHandler.postDelayed({ startListeningCycle() }, 1200)
        }
    }

    private fun askJarvis(message: String) {
        isProcessing = true
        updateNotification("JARVIS is thinking…")
        networkExecutor.execute {
            var connection: HttpURLConnection? = null
            val response = try {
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
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val json = JSONObject(body)
                if (status !in 200..299) {
                    "மன்னிக்கவும் Sir. Server பிழை: ${json.optString("error", status.toString())}"
                } else {
                    json.optString("reply").trim().ifBlank { "மன்னிக்கவும் Sir. பதில் கிடைக்கவில்லை." }
                }
            } catch (error: Exception) {
                "மன்னிக்கவும் Sir. இணைய இணைப்பில் சிக்கல் ஏற்பட்டுள்ளது."
            } finally {
                connection?.disconnect()
            }
            mainHandler.post {
                isProcessing = false
                speakAndResume(response)
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = textToSpeech?.setLanguage(Locale("ta", "IN"))
            isTtsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                result != TextToSpeech.LANG_NOT_SUPPORTED
        }
    }

    private fun stopWakeWordService() {
        isStopping = true
        mainHandler.removeCallbacksAndMessages(null)
        resetRecognizer()
        textToSpeech?.stop()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        isStopping = true
        mainHandler.removeCallbacksAndMessages(null)
        resetRecognizer()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        networkExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
