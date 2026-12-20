package com.readinghisword.app.ui.study.word

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.io.File
import java.text.Normalizer
import java.util.Locale

/**
 * Pronunciations as on the site (study/app.js playLemma/speakWord, Dick, Dec 4, 2026): the recorded lemma from the
 * `audio` pack when it's on the device; otherwise the device's own text-to-speech, with a Hebrew or Greek voice when
 * the device has one (modern pronunciation), else an English voice reading the transliteration as a rough guide.
 * Each word plays once, then again after a 1.5-second pause. Everything stays on the device.
 */
class Pronouncer(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pending: (() -> Unit)? = null

    /** The recorded [file] if there is one, else the device voice for [text] (or [translit]). [hebrew]: Hebrew word. */
    fun play(file: File?, text: String, translit: String, hebrew: Boolean) {
        stop()
        if (file != null) {
            try {
                var plays = 0
                val p = MediaPlayer()
                player = p
                p.setDataSource(file.absolutePath)
                p.setOnCompletionListener {
                    if (++plays < 2 && player === p) handler.postDelayed({ if (player === p) runCatching { p.seekTo(0); p.start() } }, 1500)
                }
                p.setOnErrorListener { _, _, _ -> speak(text, translit, hebrew); true }
                p.setOnPreparedListener { it.start() }
                p.prepareAsync()
                return
            } catch (_: Exception) {
                player?.release()
                player = null
            }
        }
        speak(text, translit, hebrew)
    }

    fun speak(text: String, translit: String, hebrew: Boolean) {
        val engine = tts
        if (engine == null) {
            pending = { speak(text, translit, hebrew) }
            tts = TextToSpeech(context.applicationContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) pending?.invoke()
                pending = null
            }
            return
        }
        if (!ttsReady) {
            pending = { speak(text, translit, hebrew) }
            return
        }
        val native = if (hebrew) listOf(Locale.forLanguageTag("he"), Locale.forLanguageTag("iw")) else listOf(Locale.forLanguageTag("el"))
        val loc = native.firstOrNull { runCatching { engine.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false) }
        val say = if (loc != null) {
            engine.language = loc
            engine.setSpeechRate(0.75f)
            speakable(text, hebrew)
        } else {
            if (translit.isBlank()) return
            engine.language = Locale.US
            engine.setSpeechRate(0.7f)
            translit.replace(Regex("['ʼʽ’]"), "").replace('.', '-').lowercase()
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                if (utteranceId == "first") handler.postDelayed({ tts?.speak(say, TextToSpeech.QUEUE_FLUSH, null, "again") }, 1500)
            }
        })
        engine.speak(say, TextToSpeech.QUEUE_FLUSH, null, "first")
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        tts?.stop()
    }

    fun release() {
        stop()
        tts?.shutdown()
        tts = null
    }

    companion object {
        /** The site's speakable(): Hebrew without cantillation, sof pasuq and maqaf; polytonic Greek made monotonic. */
        fun speakable(text: String, hebrew: Boolean): String {
            val t = Normalizer.normalize(text, Normalizer.Form.NFD)
            val out = if (hebrew) t.replace(Regex("[\u0591-\u05AF\u05BD\u05C0\u05C3\u05C6]"), "").replace('\u05BE', ' ')
            else t.replace(Regex("[\u0313\u0314\u0342\u0345\u0306\u0304]"), "").replace('\u0300', '\u0301')
            return Normalizer.normalize(out, Normalizer.Form.NFC)
        }
    }
}

@Composable
fun rememberPronouncer(): Pronouncer {
    val context = LocalContext.current
    val p = remember { Pronouncer(context) }
    DisposableEffect(p) { onDispose { p.release() } }
    return p
}
