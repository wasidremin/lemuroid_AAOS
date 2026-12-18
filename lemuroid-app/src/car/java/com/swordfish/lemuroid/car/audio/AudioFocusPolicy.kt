package com.swordfish.lemuroid.car.audio

import android.media.AudioManager

/** Pure: what the game's sound does when the car's audio focus changes. Unit-tested (src/testCar). */
object AudioFocusPolicy {
    /**
     * Pure: whether the game should be silent after focus change [change] (an
     * `AudioManager.AUDIOFOCUS_*` value).
     *
     * - A loss, permanent or transient (radio picked, a call, a non-ducking prompt): silent.
     *   Google's car rules want a parked game's audio to stop when something else takes over.
     * - A duck (navigation prompt that ducks): keep playing; the car lowers us itself.
     * - A gain: play.
     */
    fun mutedAfter(change: Int): Boolean =
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> true
            else -> false
        }

    /** Pure: whether the game starts silent after asking for focus and getting [requestResult]. */
    fun mutedAfterRequest(requestResult: Int): Boolean = requestResult != AudioManager.AUDIOFOCUS_REQUEST_GRANTED
}
