package com.swordfish.lemuroid.car.fit

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.View
import com.swordfish.lemuroid.R

/**
 * Marks an activity that must see the whole window, unpadded: the screen-fit editor (it traces the
 * glass) and the diagnostics screen (it reports raw geometry).
 */
interface FullWindowActivity

/**
 * Keeps every activity of the car build inside the traced glass by padding its content view
 * (`android.R.id.content`). One place for the library, the game, its menu and settings, so no
 * Compose screen needs to know about the car. With no calibration it pads nothing.
 */
object ScreenFitInstaller {
    fun install(app: Application) {
        app.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) {
                    if (activity !is FullWindowActivity) attach(activity)
                }

                override fun onActivityCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?,
                ) = Unit

                override fun onActivityStarted(activity: Activity) = Unit

                override fun onActivityPaused(activity: Activity) = Unit

                override fun onActivityStopped(activity: Activity) = Unit

                override fun onActivitySaveInstanceState(
                    activity: Activity,
                    outState: Bundle,
                ) = Unit

                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
    }

    /** Hooks the content view's layout once, and re-applies now (a new calibration may be saved). */
    private fun attach(activity: Activity) {
        val content = activity.findViewById<View>(android.R.id.content) ?: return
        if (content.getTag(R.id.car_screen_fit_listener) == null) {
            val listener =
                View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ -> view.post { apply(activity, view) } }
            content.addOnLayoutChangeListener(listener)
            content.setTag(R.id.car_screen_fit_listener, listener)
        }
        content.post { apply(activity, content) }
    }

    private fun apply(
        activity: Activity,
        content: View,
    ) {
        if (content.width == 0 || content.height == 0) return
        val margins =
            ScreenFitStore.load(activity)?.let { stored ->
                val display = ScreenFitStore.displaySize(activity)
                ScreenFit.glassBox(stored, display.x, display.y)?.let { glass ->
                    ScreenFit.marginsFor(glass, ScreenFitStore.boxOnScreen(content))
                }
            } ?: ScreenFit.Margins.NONE
        if (content.paddingLeft != margins.left || content.paddingTop != margins.top ||
            content.paddingRight != margins.right || content.paddingBottom != margins.bottom
        ) {
            content.setPadding(margins.left, margins.top, margins.right, margins.bottom)
        }
    }
}
