package com.swordfish.lemuroid.car.fit

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.swordfish.lemuroid.R
import kotlin.math.roundToInt

/**
 * Screen-fit calibration (after ocbm_equinoxev's ScribbleActivity, Unlicense, same author).
 *
 * A full-panel window (bars hidden, cutout mode ALWAYS) shows the whole display. The driver drags
 * eight dots ([OutlineEditorView]) onto the edge of the visible glass. Save stores the outline in
 * display per-mille ([ScreenFitStore]); from then on every screen of the app is padded to the
 * largest rectangle inside it ([ScreenFitInstaller]). Reset clears the calibration, returning to
 * Android's own cutout avoidance.
 */
class ScreenFitActivity : Activity(), FullWindowActivity {
    private lateinit var editor: OutlineEditorView
    private lateinit var hint: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        editor = OutlineEditorView(this)
        root.addView(editor, FrameLayout.LayoutParams(-1, -1))
        hint =
            TextView(this).apply {
                text = getString(R.string.car_fit_instructions)
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 16f
                maxWidth = dp(420)
                setPadding(dp(8), dp(6), dp(8), dp(6))
            }
        val arrows =
            row(
                command("◀") { editor.nudge(-NUDGE, 0f) },
                command("▲") { editor.nudge(0f, -NUDGE) },
                command("▼") { editor.nudge(0f, NUDGE) },
                command("▶") { editor.nudge(NUDGE, 0f) },
            )
        val actions =
            row(
                command(getString(R.string.car_fit_automatic)) { resetToAutomatic() },
                command(getString(R.string.car_cancel)) { finish() },
                command(getString(R.string.car_save)) { save() },
            )
        // Compact and centred: every dot sits on an edge, so the panel never covers one. It fades
        // while a dot is dragged.
        val panel =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setBackgroundColor(0xB0000000.toInt())
                setPadding(dp(8), dp(6), dp(8), dp(8))
                addView(hint, LinearLayout.LayoutParams(-2, -2))
                addView(arrows, LinearLayout.LayoutParams(-2, -2))
                addView(actions, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
            }
        root.addView(panel, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        editor.onDragging = { on -> panel.animate().alpha(if (on) 0.15f else 1f).setDuration(120).start() }
        editor.onChanged = { refresh() }
        editor.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            // Posted: replacing the outline inside a layout pass would not redraw the hint.
            if (r - l != or - ol || b - t != ob - ot) editor.post { startEditing() }
        }
        setContentView(root)
        // After setContentView: before it the window has no decor view, and insetsController threw a
        // NullPointerException on the AAOS 14 emulator (2026-12-18). Still before the first layout,
        // so the cutout mode applies to the first measurement.
        useWholePanel()
    }

    private fun useWholePanel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Deprecated at API 35 in favour of enforced edge-to-edge; still needed on API 30-34 cars.
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
            window.attributes =
                window.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            window.insetsController?.hide(WindowInsets.Type.systemBars())
        }
    }

    private fun windowBox(): ScreenFit.Box = ScreenFitStore.boxOnScreen(editor)

    /** The saved outline, or a box on the glass Android vouches for, pulled in so every dot is visible. */
    private fun startEditing() {
        val w = editor.width.toFloat()
        val h = editor.height.toFloat()
        if (w < 320 || h < 240) return
        val display = ScreenFitStore.displaySize(this)
        editor.outline =
            ScreenFit.savedOutlineInWindow(ScreenFitStore.load(this), display.x, display.y, windowBox())
                ?: freshOutline(w, h)
        refresh()
    }

    private fun freshOutline(
        w: Float,
        h: Float,
    ): GlassOutline {
        val cutout =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) editor.rootWindowInsets?.displayCutout else null
        val pad = dp(24).toFloat()
        return GlassOutline.box(
            (cutout?.safeInsetLeft ?: 0) + pad,
            (cutout?.safeInsetTop ?: 0) + pad,
            w - (cutout?.safeInsetRight ?: 0) - pad,
            h - (cutout?.safeInsetBottom ?: 0) - pad,
        )
    }

    private fun refresh() {
        val rect = editor.outline?.maxRect()
        editor.solved = rect
        val base = getString(R.string.car_fit_instructions)
        hint.text =
            when (rect) {
                null -> base + "\n" + getString(R.string.car_fit_nothing_fits)
                else ->
                    base + "\n" +
                        getString(R.string.car_fit_picture, rect.width.roundToInt(), rect.height.roundToInt())
            }
    }

    private fun save() {
        val outline = editor.outline
        if (outline?.maxRect() == null) {
            Toast.makeText(this, R.string.car_fit_nothing_fits, Toast.LENGTH_LONG).show()
            return
        }
        val display = ScreenFitStore.displaySize(this)
        ScreenFitStore.save(this, ScreenFit.toDisplayPerMille(outline, windowBox(), display.x, display.y))
        Toast.makeText(this, R.string.car_fit_saved, Toast.LENGTH_LONG).show()
        finish()
    }

    private fun resetToAutomatic() {
        ScreenFitStore.clear(this)
        Toast.makeText(this, R.string.car_fit_reset, Toast.LENGTH_LONG).show()
        finish()
    }

    private fun command(
        label: String,
        onClick: () -> Unit,
    ): Button =
        Button(this).apply {
            text = label
            textSize = 18f
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(18), dp(10), dp(18), dp(10))
            setOnClickListener { onClick() }
        }

    private fun row(vararg buttons: Button): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            for (b in buttons) {
                val params =
                    LinearLayout.LayoutParams(-2, -2).apply {
                        marginStart = dp(4)
                        marginEnd = dp(4)
                    }
                addView(b, params)
            }
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        const val NUDGE = 2f
    }
}
