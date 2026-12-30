package dev.kuro.app.service

import android.content.Context
import android.media.AudioManager
import android.util.Log

/**
 * Mutes and unmutes media sound. Android has no way for one app to mute another app alone, so
 * this mutes the whole media stream (music, videos, games) while an ad plays.
 */
class Sound(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)

    /** Muted by anyone, or turned all the way down. */
    val isMuted: Boolean
        get() = audio.isStreamMute(STREAM) || audio.getStreamVolume(STREAM) == 0

    fun mute(): Boolean = adjust(AudioManager.ADJUST_MUTE)

    fun unmute(): Boolean = adjust(AudioManager.ADJUST_UNMUTE)

    private fun adjust(direction: Int): Boolean = try {
        audio.adjustStreamVolume(STREAM, direction, 0) // 0: no volume panel
        true
    } catch (e: SecurityException) {
        // Some devices refuse volume changes in certain Do Not Disturb modes.
        Log.w(TAG, "Volume change refused: ${e.message}")
        false
    }

    private companion object {
        const val TAG = "Kuro"
        const val STREAM = AudioManager.STREAM_MUSIC
    }
}
