package com.swordfish.lemuroid.car.audio

import android.media.AudioManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFocusPolicyTest {
    @Test
    fun theGameGoesQuietWhenAnotherSourceTakesFocus() {
        assertTrue(AudioFocusPolicy.mutedAfter(AudioManager.AUDIOFOCUS_LOSS))
        assertTrue(AudioFocusPolicy.mutedAfter(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT))
    }

    @Test
    fun aDuckingPromptLeavesTheGamePlayingForTheCarToLower() {
        assertFalse(AudioFocusPolicy.mutedAfter(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK))
    }

    @Test
    fun regainingFocusBringsTheSoundBack() {
        assertFalse(AudioFocusPolicy.mutedAfter(AudioManager.AUDIOFOCUS_GAIN))
    }

    @Test
    fun aRefusedRequestStartsTheGameSilent() {
        assertTrue(AudioFocusPolicy.mutedAfterRequest(AudioManager.AUDIOFOCUS_REQUEST_FAILED))
        assertFalse(AudioFocusPolicy.mutedAfterRequest(AudioManager.AUDIOFOCUS_REQUEST_GRANTED))
    }
}
