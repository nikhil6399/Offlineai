package com.example.core

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Suppresses Android's transient SpeechRecognizer activation/deactivation chimes
 * ("ding", "boop", clicks) ONLY when the fallback system SpeechRecognizer is used
 * (the primary Vosk single-stream AudioRecord engine produces zero system sounds).
 * Includes a guaranteed watchdog unmute so user streams are never left muted.
 */
class SystemBeepSuppressor(context: Context) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private val isSuppressed = AtomicBoolean(false)
    private val mutedStreams = mutableListOf<Int>()

    private val safetyUnmuteRunnable = Runnable { restore() }

    fun suppressForActivation(isTtsSpeaking: Boolean, maxHoldMs: Long = 650L) {
        val am = audioManager ?: return
        if (!isSuppressed.compareAndSet(false, true)) {
            handler.removeCallbacks(safetyUnmuteRunnable)
            handler.postDelayed(safetyUnmuteRunnable, maxHoldMs)
            return
        }

        synchronized(mutedStreams) {
            mutedStreams.clear()
            val candidates = if (isTtsSpeaking) {
                listOf(AudioManager.STREAM_SYSTEM)
            } else {
                listOf(AudioManager.STREAM_SYSTEM, AudioManager.STREAM_NOTIFICATION)
            }
            for (stream in candidates) {
                runCatching {
                    val alreadyMuted = am.isStreamMute(stream)
                    if (!alreadyMuted && am.getStreamVolume(stream) > 0) {
                        am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, 0)
                        mutedStreams.add(stream)
                    }
                }
            }
        }
        handler.removeCallbacks(safetyUnmuteRunnable)
        handler.postDelayed(safetyUnmuteRunnable, maxHoldMs)
    }

    fun restore() {
        handler.removeCallbacks(safetyUnmuteRunnable)
        if (!isSuppressed.compareAndSet(true, false)) return
        val am = audioManager ?: return
        synchronized(mutedStreams) {
            for (stream in mutedStreams) {
                runCatching {
                    am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
                }
            }
            mutedStreams.clear()
        }
    }
}
