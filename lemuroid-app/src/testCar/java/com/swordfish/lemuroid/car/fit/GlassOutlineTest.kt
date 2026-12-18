package com.swordfish.lemuroid.car.fit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassOutlineTest {
    /**
     * The Equinox EV's 17.7" panel as measured on the 2026-10-18 drive (ocbm
     * docs/host/01_ANDROID_AND_AAOS.md): a 2914×1134 window with a top cutout Rect(0,0-2629,167)
     * whose edge slopes down left to right, and the right side cut away from x=2629. The left end of
     * the slope is illustrative; the measured fact is the 167 px depth at the right.
     */
    private val equinox =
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
        )

    @Test
    fun theEquinoxOutlineFitsTheMeasuredVisibleGlass() {
        val rect = equinox.maxRect()
        assertNotNull(rect)
        // The drive measured about 2629×967 of usable glass at (0,167).
        assertEquals(0f, rect!!.l, 8f)
        assertEquals(167f, rect.t, 2f)
        assertEquals(2629f, rect.r, 8f)
        assertEquals(1134f, rect.b, 6f)
    }

    @Test
    fun theFittedRectangleNeverLeavesTheGlass() {
        val rect = equinox.maxRect()!!
        for (x in listOf(rect.l, (rect.l + rect.r) / 2, rect.r)) {
            for (y in listOf(rect.t, (rect.t + rect.b) / 2, rect.b)) {
                assertTrue("($x,$y) off glass", equinox.contains(x, y))
            }
        }
    }

    @Test
    fun aBoxIsItsOwnLargestRectangle() {
        val rect = GlassOutline.box(10f, 20f, 1010f, 620f).maxRect()!!
        assertEquals(10f, rect.l, 2f)
        assertEquals(20f, rect.t, 2f)
        assertEquals(1010f, rect.r, 2f)
        assertEquals(620f, rect.b, 2f)
    }

    @Test
    fun anOutlineSmallerThanTheMinimumPictureHasNoRectangle() {
        assertNull(GlassOutline.box(0f, 0f, 200f, 100f).maxRect())
    }

    @Test
    fun perMilleRoundTripsWithinOnePixelPerThousand() {
        val back = GlassOutline.fromPerMille(equinox.toPerMille(2914f, 1134f), 2914f, 1134f)!!
        equinox.pts.zip(back.pts).forEach { (a, b) ->
            assertEquals(a.x, b.x, 2914f / 1000f)
            assertEquals(a.y, b.y, 1134f / 1000f)
        }
    }

    @Test
    fun perMilleWithTheWrongCountOrOutOfRangeIsRejected() {
        assertNull(GlassOutline.fromPerMille(IntArray(15), 100f, 100f))
        assertNull(GlassOutline.fromPerMille(IntArray(16) { 1001 }, 100f, 100f))
    }

    @Test
    fun aPointAboveTheSlopedTopIsOffGlass() {
        assertFalse(equinox.contains(2500f, 120f))
        assertTrue(equinox.contains(100f, 120f))
    }
}
