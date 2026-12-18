package com.swordfish.lemuroid.car.fit

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenFitTest {
    private val display = ScreenFit.Box(0, 0, 2914, 1134)

    /** What Android gives a DEFAULT-cutout window on the Equinox (ocbm, 2026-10-03 log): 2629×967 at (0,167). */
    private val equinoxWindow = ScreenFit.Box(0, 167, 2629, 1134)

    private val equinoxPerMille =
        GlassOutline(
            listOf(
                GlassOutline.Pt(0f, 60f),
                GlassOutline.Pt(1300f, 110f),
                GlassOutline.Pt(2629f, 167f),
                GlassOutline.Pt(2629f, 650f),
                GlassOutline.Pt(2629f, 1134f),
                GlassOutline.Pt(1300f, 1134f),
                GlassOutline.Pt(0f, 1134f),
                GlassOutline.Pt(0f, 650f),
            ),
        ).toPerMille(2914f, 1134f)

    @Test
    fun theStoredFormRoundTrips() {
        assertArrayEquals(equinoxPerMille, ScreenFit.parse(ScreenFit.format(equinoxPerMille)))
    }

    @Test
    fun aMissingOrDamagedStoredValueMeansNoCalibration() {
        assertNull(ScreenFit.parse(null))
        assertNull(ScreenFit.parse(""))
        assertNull(ScreenFit.parse("1,2,3"))
        assertNull(ScreenFit.parse(List(16) { "x" }.joinToString(",")))
        assertNull(ScreenFit.parse(List(16) { "1200" }.joinToString(",")))
    }

    @Test
    fun aWindowAlreadyOnTheGlassIsNotPadded() {
        val glass = ScreenFit.glassBox(equinoxPerMille, display.width, display.height)!!
        val margins = ScreenFit.marginsFor(glass, equinoxWindow)
        // Within a few pixels of zero on every side (per-mille rounding).
        val sides = listOf(margins.left, margins.top, margins.right, margins.bottom)
        assertTrue(margins.toString(), sides.all { it <= 4 })
    }

    @Test
    fun aFullPanelWindowIsPaddedOffTheCutAwayTopAndRight() {
        val glass = ScreenFit.glassBox(equinoxPerMille, display.width, display.height)!!
        val margins = ScreenFit.marginsFor(glass, display)
        assertEquals(167f, margins.top.toFloat(), 4f)
        assertEquals(285f, margins.right.toFloat(), 8f)
        assertEquals(0, margins.left)
    }

    @Test
    fun theGlassBoxIsRoundedInwards() {
        val glass = ScreenFit.glassBox(equinoxPerMille, display.width, display.height)!!
        assertTrue(glass.l >= 0 && glass.t >= 0 && glass.r <= 2914 && glass.b <= 1134)
    }

    @Test
    fun aCalibrationThatBarelyOverlapsTheWindowIsIgnored() {
        val glass = ScreenFit.Box(2500, 0, 2914, 1134)
        assertEquals(ScreenFit.Margins.NONE, ScreenFit.marginsFor(glass, ScreenFit.Box(0, 0, 2629, 1134)))
    }

    @Test
    fun anOutlineSavedFromOneWindowReopensInTheSamePlaceInAnother() {
        val traced = GlassOutline.box(20f, 30f, 2600f, 950f)
        val saved = ScreenFit.toDisplayPerMille(traced, equinoxWindow, display.width, display.height)
        val reopened = ScreenFit.savedOutlineInWindow(saved, display.width, display.height, equinoxWindow)!!
        traced.pts.zip(reopened.pts).forEach { (a, b) ->
            assertEquals(a.x, b.x, 3f)
            assertEquals(a.y, b.y, 2f)
        }
    }

    @Test
    fun nothingSavedMeansTheEditorStartsFresh() {
        assertNull(ScreenFit.savedOutlineInWindow(null, display.width, display.height, equinoxWindow))
    }
}
