package com.myassistant.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.myassistant.intent.ActionDispatcher
import com.myassistant.intent.CommandResult
import com.myassistant.intent.IntentType
import com.myassistant.intent.RegexIntentMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed class SpeechUiState {
    data object Idle : SpeechUiState()
    data class Listening(val partialText: String = "", val rmsLevel: Float = 0.08f) : SpeechUiState()
    data class Processing(val transcribedText: String) : SpeechUiState()
    data class Completed(val result: CommandResult) : SpeechUiState()
    data class Error(val message: String) : SpeechUiState()
}

class SpeechManager(
    private val context: Context,
    private val matcher: RegexIntentMatcher,
    private val dispatcher: ActionDispatcher,
    private val ttsHelper: TextToSpeechHelper
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var speechRecognizer: SpeechRecognizer? = null

    private val _uiState = MutableStateFlow<SpeechUiState>(SpeechUiState.Idle)
    val uiState: StateFlow<SpeechUiState> = _uiState.asStateFlow()

    fun startListening() {
        runOnMain {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                _uiState.value = SpeechUiState.Error("Speech recognition is not available on this device.")
                return@runOnMain
            }

            ttsHelper.stop()
            destroyRecognizerInternal()

            val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            recognizer.setRecognitionListener(createRecognitionListener())
            speechRecognizer = recognizer

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN")
            }

            _uiState.value = SpeechUiState.Listening(partialText = "", rmsLevel = 0.08f)
            try {
                recognizer.startListening(intent)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to start SpeechRecognizer", t)
                _uiState.value = SpeechUiState.Error("Could not start microphone listener.")
                destroyRecognizerInternal()
            }
        }
    }

    fun stopListening() {
        runOnMain {
            try {
                speechRecognizer?.stopListening()
            } catch (t: Throwable) {
                Log.w(TAG, "stopListening failed", t)
            }
        }
    }

    fun executeTextCommand(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return

        runOnMain {
            destroyRecognizerInternal()
            ttsHelper.stop()
            processRecognizedText(trimmed)
        }
    }

    fun emitPermissionError(message: String) {
        _uiState.value = SpeechUiState.Error(message)
    }

    fun reset() {
        runOnMain {
            destroyRecognizerInternal()
            ttsHelper.stop()
            _uiState.value = SpeechUiState.Idle
        }
    }

    private fun processRecognizedText(text: String) {
        _uiState.value = SpeechUiState.Processing(text)
        scope.launch {
            val parsed = matcher.match(text)
            val result = dispatcher.dispatch(parsed, text)
            _uiState.value = SpeechUiState.Completed(result)

            // Strict rule: No spoken talkback on failure or UNKNOWN
            if (result.isSuccess && result.actionType != IntentType.UNKNOWN) {
                ttsHelper.speak(result.message)
            }
        }
    }

    private fun createRecognitionListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (_uiState.value !is SpeechUiState.Listening) {
                _uiState.value = SpeechUiState.Listening()
            }
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            val current = _uiState.value
            if (current is SpeechUiState.Listening) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1.0f)
                _uiState.value = current.copy(rmsLevel = normalized)
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
            val msg = mapSpeechError(error)
            Log.w(TAG, "SpeechRecognizer error=$error ($msg)")
            destroyRecognizerInternal()
            _uiState.value = SpeechUiState.Error(msg)
        }

        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull { it.isNotBlank() }?.trim()
            destroyRecognizerInternal()
            if (best.isNullOrEmpty()) {
                _uiState.value = SpeechUiState.Error("No speech detected. Please try again.")
            } else {
                processRecognizedText(best)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            val current = _uiState.value
            if (current is SpeechUiState.Listening) {
                _uiState.value = current.copy(partialText = partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun mapSpeechError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
        SpeechRecognizer.ERROR_CLIENT -> "Speech recognition cancelled."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Offline speech pack unavailable or network timeout."
        SpeechRecognizer.ERROR_NO_MATCH -> "Couldn't hear a clear command. Try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Try again."
        SpeechRecognizer.ERROR_SERVER -> "Speech service error."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard. Tap the mic to try again."
        else -> "Speech recognition error ($code)."
    }

    private fun destroyRecognizerInternal() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Throwable) {
        } finally {
            speechRecognizer = null
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        private const val TAG = "SpeechManager"
    }
}
