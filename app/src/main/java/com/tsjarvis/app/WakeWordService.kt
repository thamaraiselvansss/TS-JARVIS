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
import android.os.PowerManager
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
    private var recognitionRequestPending = false
    private var recognitionWatchdog: Runnable? = null
    private var waitingForCommand = false
    private var destroyed = false
    private val speechCallbacks = HashMap<String, () -> Unit>()
    private val speechWatchdogs = HashMap<String, Runnable>()
    private var recoveryScheduled = false
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private var utteranceSequence = 0L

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

        acquireCpuWakeLock()
        if (speechRecognizer == null) createSpeechRecognizer()
        if (tts == null) tts = TextToSpeech(this, this)
        return START_NOT_STICKY
    }

    private fun acquireCpuWakeLock() {
        if (cpuWakeLock?.isHeld == true) return
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        cpuWakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "TSJARVIS:WakeWordService"
        ).apply {
            setReferenceCounted(false)
            acquire()
        }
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

    private fun buildNotification(status: String = "Say “Hello JARVIS” or “JARVIS” to wake your assistant."): Notification {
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
            .setContentText(status)
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopService)
            .build()
    }

    private fun updateStatus(status: String) {
        if (destroyed) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(status))
    }

    private fun recognitionErrorName(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "audio"
        SpeechRecognizer.ERROR_CLIENT -> "client"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "permission"
        SpeechRecognizer.ERROR_NETWORK -> "network"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "network timeout"
        SpeechRecognizer.ERROR_NO_MATCH -> "no speech match"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "recognizer busy"
        SpeechRecognizer.ERROR_SERVER -> "speech server"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "speech timeout"
        else -> "error " + error
    }

    private fun clearRecognitionWatchdog() {
        recognitionWatchdog?.let { mainHandler.removeCallbacks(it) }
        recognitionWatchdog = null
    }

    private fun createSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            stopSelf()
            return
        }

        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    recognitionRequestPending = false
                    listening = true
                    updateStatus("Microphone ready. Say “Hello JARVIS” or “JARVIS”.")
                }

                override fun onBeginningOfSpeech() {
                    updateStatus("Voice detected. Processing your speech…")
                }
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    updateStatus("Speech received. Recognizing…")
                }

                override fun onError(error: Int) {
                    listening = false
                    recognitionRequestPending = false
                    clearRecognitionWatchdog()
                    updateStatus("Speech " + recognitionErrorName(error) + ". Restarting microphone…")
                    if (!destroyed) recoverRecognition()
                }

                override fun onResults(results: Bundle?) {
                    listening = false
                    recognitionRequestPending = false
                    clearRecognitionWatchdog()
                    val matches = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        .orEmpty()
                    updateStatus("Speech processed. Checking wake phrase…")
                    if (waitingForCommand) {
                        handleRecognizedSpeech(matches.firstOrNull().orEmpty())
                    } else {
                        val wakeMatch = matches.firstOrNull { isWakePhrase(it) }
                        if (wakeMatch != null) {
                            handleRecognizedSpeech(wakeMatch)
                        } else {
                            updateStatus("Didn't detect “JARVIS”. Try saying “JARVIS” clearly.")
                            mainHandler.postDelayed({ startListening() }, 700)
                        }
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }
    }

    private fun startListening() {
        if (destroyed || listening || recognitionRequestPending || !ttsReady || recoveryScheduled) return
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
            if (Build.VERSION.SDK_INT >= 34) {
                putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                putStringArrayListExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES,
                    arrayListOf("en-IN", "ta-IN")
                )
            } else {
                val preferredTag = if (Locale.getDefault().language == "ta") "ta-IN" else "en-IN"
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, preferredTag)
            }
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Hello JARVIS")
        }
        try {
            listening = false
            recognitionRequestPending = true
            updateStatus("Starting microphone…")
            recognizer.startListening(intent)
            val watchdog = Runnable {
                if (!destroyed && (recognitionRequestPending || listening)) {
                    listening = false
                    recognitionRequestPending = false
                    updateStatus("Microphone timed out. Restarting speech recognition…")
                    recoverRecognition()
                }
            }
            recognitionWatchdog = watchdog
            mainHandler.postDelayed(watchdog, 20000)
        } catch (_: Exception) {
            listening = false
            recognitionRequestPending = false
            clearRecognitionWatchdog()
            updateStatus("Could not start microphone. Retrying…")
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
        if (destroyed || recoveryScheduled) return
        recoveryScheduled = true
        listening = false
        recognitionRequestPending = false
        clearRecognitionWatchdog()
        speechRecognizer?.cancel()
        speechRecognizer?.destroy()
        speechRecognizer = null
        mainHandler.postDelayed({
            recoveryScheduled = false
            if (!destroyed) {
                createSpeechRecognizer()
                if (ttsReady && speechRecognizer != null) startListening()
            }
        }, 1200)
    }

    private fun askJarvis(message: String) {
        updateStatus("Command received. Connecting to JARVIS AI…")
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
                mainHandler.post {
                    updateStatus("AI response received. JARVIS is speaking…")
                    speak(answer) { startListening() }
                }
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
        val engine = tts
        if (!ttsReady || engine == null) return

        updateStatus("JARVIS is speaking…")
        configureSpeechLanguage(message)
        val utteranceId = "tsjarvis-${++utteranceSequence}"
        if (onDone != null) speechCallbacks[utteranceId] = onDone

        val watchdog = Runnable { finishSpeech(utteranceId) }
        speechWatchdogs[utteranceId] = watchdog
        mainHandler.postDelayed(watchdog, 25000)

        val result = engine.speak(message, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.ERROR) {
            mainHandler.post { finishSpeech(utteranceId) }
        }
    }

    private fun configureSpeechLanguage(message: String) {
        val engine = tts ?: return
        val replyLocale = if (containsTamilScript(message)) Locale("ta", "IN") else Locale("en", "IN")
        val languageStatus = engine.setLanguage(replyLocale)
        if (languageStatus < TextToSpeech.LANG_AVAILABLE) {
            val fallback = if (replyLocale.language == "en") Locale.US else Locale.getDefault()
            engine.setLanguage(fallback)
        }
    }

    private fun containsTamilScript(text: String): Boolean =
        Regex("[\\u0B80-\\u0BFF]").containsMatchIn(text)

    private fun finishSpeech(utteranceId: String?) {
        if (utteranceId == null) return
        speechWatchdogs.remove(utteranceId)?.let { mainHandler.removeCallbacks(it) }
        val callback = speechCallbacks.remove(utteranceId)
        if (!destroyed) callback?.invoke()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            // Each response selects Tamil or English immediately before it is spoken.
            tts?.language = Locale.getDefault()
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    mainHandler.post { finishSpeech(utteranceId) }
                }

                override fun onError(utteranceId: String?) {
                    mainHandler.post { finishSpeech(utteranceId) }
                }

                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    mainHandler.post {
                        if (interrupted) {
                            speechWatchdogs.remove(utteranceId)?.let { mainHandler.removeCallbacks(it) }
                            speechCallbacks.remove(utteranceId)
                        } else {
                            finishSpeech(utteranceId)
                        }
                    }
                }
            })
            if (speechRecognizer != null) {
                speak("ஹேண்ட்ஸ் ஃப்ரீ மோடு செயல்படுகிறது. Hello JARVIS என்று சொல்லுங்கள்.") {
                    startListening()
                }
            } else {
                stopSelf()
            }
        } else {
            stopSelf()
        }
    }

    override fun onDestroy() {
        destroyed = true
        mainHandler.removeCallbacksAndMessages(null)
        recognitionWatchdog = null
        recognitionRequestPending = false
        speechWatchdogs.clear()
        speechCallbacks.clear()
        speechRecognizer?.cancel()
        speechRecognizer?.destroy()
        speechRecognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        networkExecutor.shutdownNow()
        cpuWakeLock?.let { lock ->
            if (lock.isHeld) lock.release()
        }
        cpuWakeLock = null
        @Suppress("DEPRECATION")
        stopForeground(true)
        super.onDestroy()
    }
}
