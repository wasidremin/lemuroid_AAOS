package com.swordfish.lemuroid.car.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import com.swordfish.lemuroid.app.platform.GameAudioControl

/**
 * Holds audio focus for a running game, as `USAGE_GAME`, so the radio or another media app stops
 * instead of playing on top of the game, and so the game goes quiet when something else takes over.
 *
 * Why: upstream Lemuroid requests no focus, and LibretroDroid opens its Oboe stream with default
 * attributes; on a car head unit the game and the radio would then mix. The decisions are in
 * [AudioFocusPolicy]. Not yet verified on the car (docs/car/TASKS.md, C7).
 */
class CarAudioFocus(context: Context) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private var request: AudioFocusRequest? = null

    /** Asks for focus and applies the answer to [audio]; call from the game's onResume. */
    fun acquire(audio: GameAudioControl) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        release(audio)
        val attributes =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        val newRequest =
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener { change -> audio.setFocusMuted(AudioFocusPolicy.mutedAfter(change)) }
                .build()
        request = newRequest
        val result = audioManager.requestAudioFocus(newRequest)
        audio.setFocusMuted(AudioFocusPolicy.mutedAfterRequest(result))
    }

    /** Gives focus back and restores the user's own audio setting; call from the game's onStop. */
    fun release(audio: GameAudioControl) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        request?.let { audioManager.abandonAudioFocusRequest(it) }
        request = null
        audio.setFocusMuted(false)
    }
}
