package com.example.core.cooking

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import java.util.Locale

sealed interface VoiceRecognizerEvent {
  data object Ready : VoiceRecognizerEvent
  data object Listening : VoiceRecognizerEvent
  data class PartialResult(val text: String) : VoiceRecognizerEvent
  data class FinalResult(val transcript: String) : VoiceRecognizerEvent
  data class Error(val message: String, val isUnavailableOnDevice: Boolean = false) : VoiceRecognizerEvent
}

/**
 * Explicit opt-in wrapper around Android SpeechRecognizer.
 * Never activates automatically or retains background mic streams outside user-triggered sessions.
 */
class CookingVoiceRecognizerHelper(
  private val context: Context,
) {
  private var speechRecognizer: SpeechRecognizer? = null

  fun isMicrophonePermissionGranted(): Boolean =
    ContextCompat.checkSelfPermission(
      context,
      android.Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED

  fun isSpeechRecognitionAvailable(): Boolean =
    runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

  fun startListening(
    languageCode: String = "en",
    onEvent: (VoiceRecognizerEvent) -> Unit,
  ) {
    if (!isMicrophonePermissionGranted()) {
      onEvent(VoiceRecognizerEvent.Error("Microphone permission required for voice commands."))
      return
    }
    if (!isSpeechRecognitionAvailable()) {
      onEvent(
        VoiceRecognizerEvent.Error(
          message = "On-device speech recognition service is unavailable on this device. You can type voice commands below instead.",
          isUnavailableOnDevice = true,
        ),
      )
      return
    }

    stopListening()
    runCatching {
      val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
      speechRecognizer = recognizer
      recognizer.setRecognitionListener(
        object : RecognitionListener {
          override fun onReadyForSpeech(params: Bundle?) {
            onEvent(VoiceRecognizerEvent.Ready)
          }

          override fun onBeginningOfSpeech() {
            onEvent(VoiceRecognizerEvent.Listening)
          }

          override fun onRmsChanged(rmsdB: Float) = Unit
          override fun onBufferReceived(buffer: ByteArray?) = Unit
          override fun onEndOfSpeech() = Unit

          override fun onError(error: Int) {
            val msg = when (error) {
              SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
              SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission not granted."
              SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                "Speech recognition network unavailable; use typed command input offline."
              SpeechRecognizer.ERROR_NO_MATCH -> "Could not recognize speech. Try speaking clearly or type a command."
              SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard."
              else -> "Speech recognizer stopped (code $error)."
            }
            onEvent(VoiceRecognizerEvent.Error(msg, isUnavailableOnDevice = error == SpeechRecognizer.ERROR_CLIENT))
          }

          override fun onResults(results: Bundle?) {
            val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (best.isBlank()) {
              onEvent(VoiceRecognizerEvent.Error("No spoken words detected."))
            } else {
              onEvent(VoiceRecognizerEvent.FinalResult(best))
            }
          }

          override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!partial.isNullOrBlank()) {
              onEvent(VoiceRecognizerEvent.PartialResult(partial))
            }
          }

          override fun onEvent(eventType: Int, params: Bundle?) = Unit
        },
      )

      val localeTag = when (languageCode.lowercase()) {
        "es" -> "es-ES"
        "fr" -> "fr-FR"
        "de" -> "de-DE"
        "hi" -> "hi-IN"
        else -> Locale.getDefault().toLanguageTag()
      }

      val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
      }
      recognizer.startListening(intent)
      onEvent(VoiceRecognizerEvent.Listening)
    }.onFailure { err ->
      onEvent(
        VoiceRecognizerEvent.Error(
          message = err.message ?: "Unable to start speech recognizer; typed command input remains available.",
          isUnavailableOnDevice = true,
        ),
      )
    }
  }

  fun stopListening() {
    runCatching {
      speechRecognizer?.stopListening()
      speechRecognizer?.destroy()
    }
    speechRecognizer = null
  }
}
