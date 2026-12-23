package za.co.itinnovate.willempadgids.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.util.Locale

class WillemAudioPlayer(
    context: Context,
    private val onStateChanged: (playing: Boolean, paused: Boolean, offlineTts: Boolean) -> Unit,
    private val onPlaybackFinished: () -> Unit,
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mediaPlayer: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var pausedByWazeFocus = false
    private var isPausedManual = false

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val speechAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale.forLanguageTag("af-ZA"))
                ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
                if (!ttsReady) {
                    tts?.setLanguage(Locale.forLanguageTag("nl-NL"))
                    ttsReady = true
                }
                tts?.setAudioAttributes(speechAttrs)
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                mainHandler.post { onStateChanged(true, false, true) }
            }

            override fun onDone(utteranceId: String?) {
                mainHandler.post {
                    abandonAudioFocus()
                    onStateChanged(false, false, false)
                    onPlaybackFinished()
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post {
                    abandonAudioFocus()
                    onStateChanged(false, false, false)
                    onPlaybackFinished()
                }
            }
        })
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            // Waze or navigation prompt interrupted -> pause cleanly!
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                val mp = mediaPlayer
                if (mp != null && mp.isPlaying) {
                    mp.pause()
                    pausedByWazeFocus = true
                    onStateChanged(false, true, false)
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                val mp = mediaPlayer
                if (pausedByWazeFocus && !isPausedManual && mp != null) {
                    pausedByWazeFocus = false
                    mp.start()
                    onStateChanged(true, false, false)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                stop()
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(speechAttrs)
            .setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener(focusListener, mainHandler)
            .build()
        focusRequest = req
        return audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    fun playMp3OrFallback(mp3File: File?, fallbackText: String, voiceRate: Float = 1.0f) {
        mainHandler.post {
            stopInternal(notifyFinish = false)
            requestAudioFocus()
            isPausedManual = false
            pausedByWazeFocus = false

            if (mp3File != null && mp3File.exists() && mp3File.length() > 256L) {
                try {
                    val mp = MediaPlayer().apply {
                        setAudioAttributes(speechAttrs)
                        setDataSource(mp3File.absolutePath)
                        setOnPreparedListener { player ->
                            player.start()
                            onStateChanged(true, false, false)
                        }
                        setOnCompletionListener {
                            abandonAudioFocus()
                            onStateChanged(false, false, false)
                            onPlaybackFinished()
                        }
                        setOnErrorListener { _, _, _ ->
                            speakOfflineTts(fallbackText, voiceRate)
                            true
                        }
                        prepareAsync()
                    }
                    mediaPlayer = mp
                    return@post
                } catch (_: Exception) {
                    // Fall through to offline Android TTS
                }
            }
            speakOfflineTts(fallbackText, voiceRate)
        }
    }

    private fun speakOfflineTts(text: String, voiceRate: Float) {
        if (ttsReady && text.isNotBlank()) {
            tts?.setSpeechRate(voiceRate.coerceIn(0.75f, 1.35f))
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "willem_${System.currentTimeMillis()}")
            onStateChanged(true, false, true)
        } else {
            abandonAudioFocus()
            onStateChanged(false, false, false)
            onPlaybackFinished()
        }
    }

    fun togglePauseResume() {
        mainHandler.post {
            val mp = mediaPlayer ?: return@post
            if (mp.isPlaying) {
                mp.pause()
                isPausedManual = true
                onStateChanged(false, true, false)
            } else {
                requestAudioFocus()
                isPausedManual = false
                pausedByWazeFocus = false
                mp.start()
                onStateChanged(true, false, false)
            }
        }
    }

    fun stop() {
        mainHandler.post { stopInternal(notifyFinish = false) }
    }

    private fun stopInternal(notifyFinish: Boolean) {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        pausedByWazeFocus = false
        isPausedManual = false
        abandonAudioFocus()
        onStateChanged(false, false, false)
        if (notifyFinish) onPlaybackFinished()
    }

    fun release() {
        stop()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }
}
