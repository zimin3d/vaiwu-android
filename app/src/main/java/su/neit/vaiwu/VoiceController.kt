package su.neit.vaiwu

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Manages Android speech-to-text recognition, optional remote `vaiwu-service`
 * TTS playback with graceful fallback to on-device Russian TTS, and runtime
 * audio/notification permissions.
 */
class VoiceController(
    private val activity: ComponentActivity,
    private val onText: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val remoteSynthesizer: ((text: String, voice: String, destFile: File) -> Boolean)? = null,
) {
    private var speechReady = false
    private lateinit var tts: TextToSpeech
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var remoteJob: Job? = null
    private var remotePlayer: MediaPlayer? = null
    private var remoteAudioFile: File? = null
    private val recognizer = if (SpeechRecognizer.isRecognitionAvailable(activity)) {
        SpeechRecognizer.createSpeechRecognizer(activity)
    } else {
        null
    }
    private val audioPermission = activity.registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) startRecognition() else onError(activity.getString(R.string.voice_need_microphone))
    }
    private val notificationPermission = activity.registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) onError(activity.getString(R.string.voice_need_notifications))
    }

    init {
        tts = TextToSpeech(activity) { status ->
            speechReady = status == TextToSpeech.SUCCESS
            if (speechReady) tts.language = Locale("ru")
        }
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle) {
                results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
                    ?: onError(activity.getString(R.string.voice_not_recognized))
            }
            override fun onError(error: Int) = onError(activity.getString(R.string.voice_recognition_failed))
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
    }

    /** Starts Russian speech recognition after verifying microphone permission. */
    fun listen() {
        if (recognizer == null) {
            onError(activity.getString(R.string.voice_unavailable))
            return
        }
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startRecognition()
        } else {
            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    /**
     * Speaks [text]. When [remoteSynthesizer] and [voiceSlug] are available,
     * attempts `vaiwu-service` `/v1/audio/speech` first and falls back smoothly
     * to on-device Android TTS on any failure.
     */
    fun speak(text: String, voiceSlug: String? = null) {
        val trimmed = text.trim().take(MaxTtsUtteranceChars)
        if (trimmed.isEmpty()) return
        stopRemotePlayback()

        val synthesizer = remoteSynthesizer
        val voice = voiceSlug?.trim().orEmpty()
        if (synthesizer == null || voice.isEmpty()) {
            speakLocal(trimmed)
            return
        }

        val audioFile = File(activity.cacheDir, "chat_tts_${System.nanoTime()}.ogg")
        remoteJob = scope.launch {
            val synthesized = withContext(Dispatchers.IO) {
                runCatching { synthesizer(trimmed, voice, audioFile) }.getOrDefault(false)
            }
            if (synthesized && audioFile.isFile && audioFile.length() > 0L) {
                if (!playRemoteFile(audioFile)) {
                    audioFile.delete()
                    speakLocal(trimmed)
                }
            } else {
                audioFile.delete()
                speakLocal(trimmed)
            }
        }
    }

    private fun speakLocal(text: String) {
        if (speechReady) tts.speak(text.take(MaxTtsUtteranceChars), TextToSpeech.QUEUE_FLUSH, null, "vaiwu-chat")
    }

    private fun playRemoteFile(file: File): Boolean {
        stopRemotePlayerOnly()
        val mp = MediaPlayer()
        return try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener { completed ->
                if (remotePlayer === completed) {
                    remotePlayer = null
                    remoteAudioFile?.delete()
                    remoteAudioFile = null
                }
                runCatching { completed.release() }
            }
            mp.setOnErrorListener { failed, _, _ ->
                if (remotePlayer === failed) {
                    remotePlayer = null
                    remoteAudioFile?.delete()
                    remoteAudioFile = null
                }
                runCatching { failed.release() }
                true
            }
            mp.prepare()
            remotePlayer = mp
            remoteAudioFile = file
            mp.start()
            true
        } catch (_: Exception) {
            runCatching { mp.release() }
            false
        }
    }

    private fun stopRemotePlayerOnly() {
        val current = remotePlayer
        remotePlayer = null
        if (current != null) {
            runCatching { if (current.isPlaying) current.stop() }
            runCatching { current.release() }
        }
        remoteAudioFile?.delete()
        remoteAudioFile = null
    }

    private fun stopRemotePlayback() {
        remoteJob?.cancel()
        remoteJob = null
        stopRemotePlayerOnly()
    }

    /** Prompts for `POST_NOTIFICATIONS` on Android 13+ (API 33+) so scheduled reminders can appear. */
    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** Releases the speech recognizer, remote player, and TTS engine when the host activity is destroyed. */
    fun close() {
        stopRemotePlayback()
        scope.cancel()
        recognizer?.destroy()
        tts.stop()
        tts.shutdown()
    }

    private fun startRecognition() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        recognizer?.startListening(intent)
    }

    private companion object {
        /** Android `TextToSpeech.getMaxSpeechInputLength()` safe ceiling (4,000 chars). */
        const val MaxTtsUtteranceChars = 4_000
    }
}
