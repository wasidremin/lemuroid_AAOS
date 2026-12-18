package com.swordfish.lemuroid.app.platform

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent

/**
 * Phone, tablet and TV build: every hook does nothing, so this build behaves exactly like upstream
 * Lemuroid. The car build's twin, with the same signatures, is in src/car. Change both together.
 */
object PlatformHooks {
    /** Called from Application.onCreate in every process. */
    fun onApplicationCreate(app: Application) = Unit

    /** Called from the game activity's onResume. */
    fun onGameResumed(
        activity: Activity,
        audio: GameAudioControl,
    ) = Unit

    /** Called from the game activity's onStop. */
    fun onGameStopped(
        activity: Activity,
        audio: GameAudioControl,
    ) = Unit

    /** The car tools screen, or null where there is none. Settings shows its entry only when set. */
    fun carToolsIntent(context: Context): Intent? = null
}
