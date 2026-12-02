package su.neit.vaiwu

import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Manages assistant settings, chat history, local intent handling (alarms,
 * reminders, pomodoro, weather), LLM completions, and remote TTS synthesis.
 */
internal class AssistantDelegate(
    private val scope: CoroutineScope,
    private val pet: NativePet,
    private val assistantClient: AssistantClient,
    private val reminders: ReminderScheduler,
    private val settingsStore: SharedPreferences,
    private val secretStore: SecretStore,
    private val nextMessageId: () -> Long,
    private val currentSnapshot: () -> PetSnapshot?,
    private val activeSystemPrompt: () -> String?,
    private val phraseFor: (Int) -> String?,
    private val text: (Int, Array<out Any>) -> String,
    private val postSystemMessage: (String) -> Unit,
    private val playSfx: (Int?) -> Unit,
    private val onApiKeyChanged: (hasKey: Boolean, clearEtag: Boolean) -> Unit,
) {
    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _chatBusy = MutableStateFlow(false)
    val chatBusy: StateFlow<Boolean> = _chatBusy.asStateFlow()

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<AssistantSettings> = _settings.asStateFlow()

    fun setSpeechEnabled(enabled: Boolean) {
        settingsStore.edit().putBoolean("speech", enabled).apply()
        _settings.value = readSettings()
        playSfx(Sfx.Tap)
    }

    fun clearApiKey() {
        secretStore.writeApiKey("")
        _settings.value = readSettings()
        onApiKeyChanged(false, true)
        postSystemMessage(text(R.string.settings_api_cleared, emptyArray()))
        playSfx(Sfx.Tap)
    }

    fun saveSettings(apiKey: String, latitudeRaw: String, longitudeRaw: String): Boolean {
        val latitude = parseCoordinate(latitudeRaw)
        val longitude = parseCoordinate(longitudeRaw)
        if (latitude == null || longitude == null || !isValidCoordinates(latitude, longitude)) {
            postSystemMessage(text(R.string.settings_invalid_coordinates, emptyArray()))
            return false
        }
        val nextKey = resolveApiKeyUpdate(
            input = apiKey,
            clearRequested = false,
            existing = secretStore.readApiKey(),
        )
        if (apiKey.isNotBlank()) {
            if (!secretStore.writeApiKey(nextKey)) {
                postSystemMessage(text(R.string.settings_api_save_failed, emptyArray()))
                return false
            }
        }
        settingsStore.edit()
            .putString("latitude", latitude.toString())
            .putString("longitude", longitude.toString())
            .putBoolean("location_configured", true)
            .apply()
        _settings.value = readSettings()
        onApiKeyChanged(secretStore.hasApiKey(), false)
        postSystemMessage(text(R.string.settings_saved, emptyArray()))
        playSfx(Sfx.Tap)
        return true
    }

    fun clearChatHistory() {
        _chatMessages.value = emptyList()
    }

    fun synthesizeSpeech(text: String, voice: String, destFile: File): Boolean {
        val key = secretStore.readApiKey()
        if (key.isBlank()) return false
        return assistantClient.synthesizeSpeech(
            apiKey = key,
            text = text,
            voice = voice,
            destFile = destFile,
        )
    }

    fun submitChat(rawText: String) {
        val trimmed = rawText.trim().take(MaxChatInputChars)
        if (trimmed.isEmpty() || _chatBusy.value || currentSnapshot() == null) return
        _chatMessages.value = (_chatMessages.value + ChatMessage(trimmed, false, nextMessageId())).takeLast(MaxChatHistorySize)
        val intent = pet.parseIntent(trimmed)
        if (intent == null) {
            answerChat(phraseFor(PhraseContext.Talked) ?: text(R.string.pet_talked_fallback, emptyArray()))
            return
        }
        when (intent.kind) {
            AssistantKind.SetAlarm -> {
                val at = nextAlarmAt(intent.hour, intent.minute, System.currentTimeMillis())
                reminders.schedule(at, trimmed)
                answerChat(text(R.string.reminder_set, arrayOf(formatReminderTime(at))))
            }
            AssistantKind.Reminder -> {
                val at = System.currentTimeMillis() +
                    intent.afterMinutes.coerceIn(1, MaxReminderMinutes) * MsPerMinute
                reminders.schedule(at, trimmed)
                answerChat(text(R.string.reminder_heard, arrayOf(formatReminderTime(at))))
            }
            AssistantKind.Pomodoro -> {
                val at = System.currentTimeMillis() + PomodoroMinutes * MsPerMinute
                reminders.schedule(at, text(R.string.pomodoro_done, emptyArray()))
                answerChat(text(R.string.pomodoro_started, emptyArray()))
            }
            AssistantKind.Cancel -> {
                reminders.cancelAll()
                answerChat(text(R.string.reminders_cancelled, emptyArray()))
            }
            AssistantKind.MissingTime -> answerChat(text(R.string.time_missing, emptyArray()))
            AssistantKind.Joke -> answerChat(pet.joke())
            AssistantKind.Time -> answerChat(
                text(R.string.time_now, arrayOf(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date()))),
            )
            AssistantKind.Convert -> answerChat(intent.conversion)
            AssistantKind.Weather -> loadWeather()
            else -> loadChatAnswer()
        }
    }

    private fun loadWeather() {
        val currentSettings = _settings.value
        if (!currentSettings.locationConfigured) {
            answerChat(text(R.string.weather_need_settings, emptyArray()))
            return
        }
        _chatBusy.value = true
        scope.launch {
            val answer = try {
                withContext(Dispatchers.IO) {
                    assistantClient.weather(currentSettings.latitude, currentSettings.longitude)
                }
            } catch (_: Exception) {
                text(R.string.weather_failed, emptyArray())
            }
            _chatBusy.value = false
            answerChat(answer)
        }
    }

    private fun loadChatAnswer() {
        val key = secretStore.readApiKey()
        if (key.isBlank()) {
            answerChat(phraseFor(PhraseContext.Talked) ?: text(R.string.chat_idle, emptyArray()))
            return
        }
        val current = currentSnapshot() ?: return
        val extraPrompt = activeSystemPrompt()
        _chatBusy.value = true
        scope.launch {
            val answer = try {
                withContext(Dispatchers.IO) {
                    assistantClient.chat(
                        apiKey = key,
                        petName = current.petName,
                        characterName = current.characterName,
                        messages = _chatMessages.value,
                        extraSystemPrompt = extraPrompt,
                    )
                }
            } catch (_: Exception) {
                if (!isActive) return@launch
                phraseFor(PhraseContext.Talked)?.let { text(R.string.chat_offline, arrayOf(it)) }
                    ?: text(R.string.chat_offline_fallback, emptyArray())
            }
            _chatBusy.value = false
            answerChat(answer)
        }
    }

    private fun answerChat(message: String) {
        _chatMessages.value = (_chatMessages.value + ChatMessage(message, true, nextMessageId())).takeLast(MaxChatHistorySize)
        playSfx(Sfx.Talk)
    }

    private fun readSettings(): AssistantSettings = AssistantSettings(
        speechEnabled = settingsStore.getBoolean("speech", false),
        hasApiKey = secretStore.hasApiKey(),
        locationConfigured = settingsStore.getBoolean("location_configured", false),
        latitude = settingsStore.getString("latitude", "0")?.toDoubleOrNull() ?: 0.0,
        longitude = settingsStore.getString("longitude", "0")?.toDoubleOrNull() ?: 0.0,
    )

    private companion object {
        const val MsPerMinute = 60_000L
        const val MaxChatInputChars = 2_000
        const val MaxChatHistorySize = 50
        const val MaxReminderMinutes = 1_440
        const val PomodoroMinutes = 25
    }
}
