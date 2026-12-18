package com.swordfish.lemuroid.app.platform

/**
 * What a platform may do to a running game's sound. The car build silences the game while another
 * source (radio, a call, navigation that does not duck) holds audio focus, and restores the user's
 * own audio choice when focus comes back. See [PlatformHooks].
 */
interface GameAudioControl {
    /** Silences ([muted] true) or restores the game's sound, leaving the user's audio switch alone. */
    fun setFocusMuted(muted: Boolean)
}
