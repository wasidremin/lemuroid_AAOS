package com.swordfish.lemuroid.car.fit

import kotlin.math.ceil
import kotlin.math.floor

/**
 * Screen-fit decisions for the car build. Pure Kotlin, unit-tested (src/testCar).
 *
 * The driver traces the visible glass once ([ScreenFitActivity]). The outline is stored in
 * per-mille of the whole display, not of one window, because Android may place different
 * activities' windows at different offsets (a window avoids a display cutout in DEFAULT mode).
 * Each activity then pads its content so the content stays inside the largest rectangle on the
 * glass. With no calibration nothing is padded, and Android's own cutout avoidance applies.
 */
object ScreenFit {
    data class Margins(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        companion object {
            val NONE = Margins(0, 0, 0, 0)
        }
    }

    /** A rectangle in display pixels: [l, r) × [t, b). */
    data class Box(val l: Int, val t: Int, val r: Int, val b: Int) {
        val width get() = r - l
        val height get() = b - t
    }

    /** Smallest picture the solver may settle on, in display pixels. Below this the fit is refused. */
    private const val MIN_W = 320f
    private const val MIN_H = 240f

    /** Pure: the stored text form, 16 comma-separated per-mille values (x, y per point). */
    fun format(perMille: IntArray): String = perMille.joinToString(",")

    /** Pure: parses [format]'s output; null when missing or malformed. */
    fun parse(stored: String?): IntArray? {
        if (stored.isNullOrBlank()) return null
        val parts = stored.split(',')
        if (parts.size != 16) return null
        val values = parts.map { it.trim().toIntOrNull() ?: return null }
        if (values.any { it !in 0..1000 }) return null
        return values.toIntArray()
    }

    /**
     * Pure: the largest rectangle on the traced glass, in display pixels, for a display of
     * [displayW] × [displayH]. Rounded inwards, so it never reaches past the glass. Null when the
     * outline is invalid or nothing usable fits.
     */
    fun glassBox(
        perMille: IntArray,
        displayW: Int,
        displayH: Int,
    ): Box? {
        val outline = GlassOutline.fromPerMille(perMille, displayW.toFloat(), displayH.toFloat()) ?: return null
        val rect = outline.maxRect(MIN_W, MIN_H) ?: return null
        return Box(ceil(rect.l).toInt(), ceil(rect.t).toInt(), floor(rect.r).toInt(), floor(rect.b).toInt())
    }

    /**
     * Pure: padding for a content view occupying [content] (display pixels) so that what it draws
     * stays inside [glass]. Sides already inside the glass get 0. Returns [Margins.NONE] when the
     * two do not overlap enough to leave a usable area, so a stale calibration never squeezes the
     * app to nothing.
     */
    fun marginsFor(
        glass: Box,
        content: Box,
    ): Margins {
        val margins =
            Margins(
                left = (glass.l - content.l).coerceAtLeast(0),
                top = (glass.t - content.t).coerceAtLeast(0),
                right = (content.r - glass.r).coerceAtLeast(0),
                bottom = (content.b - glass.b).coerceAtLeast(0),
            )
        val usableW = content.width - margins.left - margins.right
        val usableH = content.height - margins.top - margins.bottom
        return if (usableW >= MIN_W && usableH >= MIN_H) margins else Margins.NONE
    }

    /**
     * Pure: how far the window's system-bar and cutout [insets] reach into [content], per side. Both
     * boxes in display pixels. An edge-to-edge screen (Lemuroid's Compose screens) pads itself by
     * exactly this much; a window that fits inside the bars gets 0, because its content view already
     * starts below them.
     */
    fun insetsOverContent(
        insets: Margins,
        window: Box,
        content: Box,
    ): Margins =
        Margins(
            left = (insets.left - (content.l - window.l)).coerceAtLeast(0),
            top = (insets.top - (content.t - window.t)).coerceAtLeast(0),
            right = (insets.right - (window.r - content.r)).coerceAtLeast(0),
            bottom = (insets.bottom - (window.b - content.b)).coerceAtLeast(0),
        )

    /**
     * Pure: the padding still needed once the screen's own inset padding ([selfInset], from
     * [insetsOverContent]) is in place. That padding sits inside ours, so the two add up: on the AAOS
     * 14 emulator (2026-12-18) the library's top bar gained a second status-bar height when a
     * calibration padded the full [margins].
     */
    fun minusSelfInset(
        margins: Margins,
        selfInset: Margins,
    ): Margins =
        Margins(
            left = (margins.left - selfInset.left).coerceAtLeast(0),
            top = (margins.top - selfInset.top).coerceAtLeast(0),
            right = (margins.right - selfInset.right).coerceAtLeast(0),
            bottom = (margins.bottom - selfInset.bottom).coerceAtLeast(0),
        )

    /**
     * Pure: a saved outline (display per-mille) in the editor window's own pixels, clamped to the
     * window. Null when nothing valid is saved.
     */
    fun savedOutlineInWindow(
        saved: IntArray?,
        displayW: Int,
        displayH: Int,
        window: Box,
    ): GlassOutline? {
        val onDisplay =
            saved?.let { GlassOutline.fromPerMille(it, displayW.toFloat(), displayH.toFloat()) } ?: return null
        return GlassOutline(
            onDisplay.pts.map { p ->
                GlassOutline.Pt(
                    (p.x - window.l).coerceIn(0f, window.width.toFloat()),
                    (p.y - window.t).coerceIn(0f, window.height.toFloat()),
                )
            },
        )
    }

    /** Pure: converts an outline traced in the editor window back to display per-mille, for saving. */
    fun toDisplayPerMille(
        outline: GlassOutline,
        window: Box,
        displayW: Int,
        displayH: Int,
    ): IntArray {
        val onDisplay = GlassOutline(outline.pts.map { GlassOutline.Pt(it.x + window.l, it.y + window.t) })
        return onDisplay.toPerMille(displayW.toFloat(), displayH.toFloat())
    }
}
