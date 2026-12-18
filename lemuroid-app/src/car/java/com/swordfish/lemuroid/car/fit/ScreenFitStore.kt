package com.swordfish.lemuroid.car.fit

import android.app.Activity
import android.content.Context
import android.graphics.Point
import android.os.Build
import android.view.View

/** Where the traced glass is kept, and the two measurements the fit needs from a live window. */
object ScreenFitStore {
    private const val PREFS = "car_screen_fit"

    /** 16 per-mille values of the whole display (see [ScreenFit.format]). Absent: automatic fit. */
    private const val KEY_GLASS = "glass_display_permille"

    fun load(context: Context): IntArray? =
        ScreenFit.parse(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_GLASS, null))

    fun save(
        context: Context,
        perMille: IntArray,
    ) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_GLASS, ScreenFit.format(perMille))
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_GLASS).apply()
    }

    /** The whole display's size in pixels (not one window's). */
    fun displaySize(activity: Activity): Point {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = activity.windowManager.maximumWindowMetrics.bounds
            return Point(bounds.width(), bounds.height())
        }
        val size = Point()
        @Suppress("DEPRECATION")
        activity.windowManager.defaultDisplay.getRealSize(size)
        return size
    }

    /** Where [view] sits on the display, in pixels. */
    fun boxOnScreen(view: View): ScreenFit.Box {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        return ScreenFit.Box(location[0], location[1], location[0] + view.width, location[1] + view.height)
    }
}
