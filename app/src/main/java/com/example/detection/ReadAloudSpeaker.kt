package com.example.detection

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Locale
import java.util.UUID

class ReadAloudSpeaker(
    context: Context,
    private val onStatusChanged: (speaking: Boolean) -> Unit,
) {
    private var tts: TextToSpeech? = null
    private var initialized = false
    private var pendingText: String? = null
    private var pendingLocale: Locale? = null

    init {
        runCatching {
            tts = TextToSpeech(context.applicationContext) { status ->
                initialized = (status == TextToSpeech.SUCCESS)
                if (initialized) {
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            onStatusChanged(true)
                        }

                        override fun onDone(utteranceId: String?) {
                            onStatusChanged(false)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            onStatusChanged(false)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            onStatusChanged(false)
                        }
                    })
                    val queued = pendingText
                    val queuedLoc = pendingLocale
                    if (queued != null && queuedLoc != null) {
                        pendingText = null
                        pendingLocale = null
                        speak(queued, queuedLoc)
                    }
                }
            }
        }
    }

    fun isVoiceInstalled(locale: Locale): Boolean {
        val engine = tts ?: return false
        if (!initialized) return true
        val status = engine.isLanguageAvailable(locale)
        return status != TextToSpeech.LANG_MISSING_DATA && status != TextToSpeech.LANG_NOT_SUPPORTED
    }

    fun speak(text: String, locale: Locale): Boolean {
        val engine = tts ?: return false
        if (!initialized) {
            pendingText = text
            pendingLocale = locale
            return true
        }
        val langResult = engine.setLanguage(locale)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            onStatusChanged(false)
            return false
        }
        engine.setSpeechRate(0.95f)
        val utteranceId = UUID.randomUUID().toString()
        val res = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (res == TextToSpeech.SUCCESS) {
            onStatusChanged(true)
            return true
        }
        onStatusChanged(false)
        return false
    }

    fun stop() {
        runCatching { tts?.stop() }
        onStatusChanged(false)
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        initialized = false
        onStatusChanged(false)
    }
}

@Composable
fun rememberReadAloudSpeaker(): Pair<ReadAloudSpeaker, Boolean> {
    val context = LocalContext.current
    var isSpeaking by remember { mutableStateOf(false) }
    val speaker = remember(context) {
        ReadAloudSpeaker(context) { speaking ->
            isSpeaking = speaking
        }
    }
    DisposableEffect(speaker) {
        onDispose { speaker.shutdown() }
    }
    return speaker to isSpeaking
}
