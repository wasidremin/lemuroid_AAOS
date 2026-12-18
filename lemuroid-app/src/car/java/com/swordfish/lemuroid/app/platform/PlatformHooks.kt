package com.swordfish.lemuroid.app.platform

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import com.swordfish.lemuroid.car.CarSystems
import com.swordfish.lemuroid.car.audio.CarAudioFocus
import com.swordfish.lemuroid.car.diag.CarEventLog
import com.swordfish.lemuroid.car.fit.ScreenFitInstaller
import com.swordfish.lemuroid.car.tools.CarToolsActivity
import com.swordfish.lemuroid.lib.library.GameSystem

/**
 * Car build (Android Automotive OS). Same signatures as the phone build's no-op twin in src/phone;
 * change both together. Everything car-specific hangs off these four calls.
 */
object PlatformHooks {
    private var audioFocus: CarAudioFocus? = null

    /** Called from Application.onCreate in every process, before any library scan or activity. */
    fun onApplicationCreate(app: Application) {
        CarEventLog.install(app)
        GameSystem.restrictTo(CarSystems.ENABLED)
        ScreenFitInstaller.install(app)
    }

    /** Called from the game activity's onResume. */
    fun onGameResumed(
        activity: Activity,
        audio: GameAudioControl,
    ) {
        val focus = audioFocus ?: CarAudioFocus(activity.applicationContext).also { audioFocus = it }
        focus.acquire(audio)
    }

    /**
     * Called from the game activity's onStop. Focus is kept through a pause: the in-game menu is a
     * translucent activity that only pauses the game, and releasing there would let the radio
     * start for the moment the menu is open. Emulation, and so game audio, already stops on pause.
     */
    fun onGameStopped(
        activity: Activity,
        audio: GameAudioControl,
    ) {
        audioFocus?.release(audio)
    }

    /** The car tools screen (diagnostics, screen fit), linked from Settings. */
    fun carToolsIntent(context: Context): Intent? = Intent(context, CarToolsActivity::class.java)
}
