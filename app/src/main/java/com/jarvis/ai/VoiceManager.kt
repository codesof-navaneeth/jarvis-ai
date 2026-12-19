package com.jarvis.ai

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

class VoiceManager(
    private val context: Context,
    private val onPartial: (String) -> Unit,
    private val onFinal: (String) -> Unit,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onError: (String) -> Unit
) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null
    private var isListening = false

    init {
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@OnInitListener
                val voices = engine.voices.orEmpty().filter { !it.isNetworkConnectionRequired || true }
                val preferred = voices
                    .filter { it.locale.language == "en" && !it.features.contains("notInstalled") }
                    .sortedWith(
                        compareByDescending<android.speech.tts.Voice> { it.quality }
                            .thenByDescending { it.locale.country == "GB" }
                            .thenByDescending { it.locale.country == "US" }
                            .thenByDescending { it.isNetworkConnectionRequired }
                    )
                    .firstOrNull()

                if (preferred != null) {
                    engine.voice = preferred
                } else {
                    val res = engine.setLanguage(Locale.UK)
                    if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.setLanguage(Locale.US)
                    }
                }
                engine.setPitch(0.95f)
                engine.setSpeechRate(1.02f)
                ttsReady = true
            }
        }
        tts = try {
            TextToSpeech(context, listener, "com.google.android.tts")
        } catch (_: Exception) {
            TextToSpeech(context, listener)
        }
    }

    fun startListening() {
        stopSpeaking()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Speech recognition service not available on this device.")
            return
        }

        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListening = true
                        onListeningChanged(true)
                    }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        isListening = false
                        onListeningChanged(false)
                    }
                    override fun onError(error: Int) {
                        isListening = false
                        onListeningChanged(false)
                        if (error != SpeechRecognizer.ERROR_NO_MATCH &&
                            error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT &&
                            error != SpeechRecognizer.ERROR_CLIENT
                        ) {
                            onError("Mic error ($error)")
                        }
                    }
                    override fun onResults(results: Bundle?) {
                        isListening = false
                        onListeningChanged(false)
                        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.trim().orEmpty()
                        if (text.isNotEmpty()) onFinal(text)
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.trim().orEmpty()
                        if (text.isNotEmpty()) onPartial(text)
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        recognizer?.startListening(intent)
    }

    fun stopListening() {
        isListening = false
        onListeningChanged(false)
        recognizer?.stopListening()
    }

    fun speak(rawText: String) {
        if (!ttsReady) return
        val cleaned = rawText
            .replace(Regex("```[\\s\\S]*?```"), "Code block omitted.")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
            .replace(Regex("\\*([^*]+)\\*"), "$1")
            .replace(Regex("^#{1,6}\\s+", RegexOption.MULTILINE), "")
            .replace(Regex("\\[([^\\]]+)\\]\\([^)]+\\)"), "$1")
            .replace(Regex("[|_~]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (cleaned.isNotEmpty()) {
            tts?.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, "jarvis_tts")
        }
    }

    fun stopSpeaking() {
        tts?.stop()
    }

    fun destroy() {
        try { recognizer?.destroy() } catch (_: Exception) {}
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        recognizer = null
        tts = null
    }
}
