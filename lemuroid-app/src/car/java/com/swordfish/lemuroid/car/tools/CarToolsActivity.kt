package com.swordfish.lemuroid.car.tools

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.car.diag.CarDiagnosticsActivity
import com.swordfish.lemuroid.car.fit.ScreenFitActivity
import com.swordfish.lemuroid.car.fit.ScreenFitStore

/** Settings ▸ Car: the entry to the car build's own tools. Framework views, car-sized buttons. */
class CarToolsActivity : Activity() {
    private lateinit var fitState: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(24), dp(16), dp(24), dp(16))
            }
        column.addView(label(getString(R.string.car_tools_title), 24f))
        column.addView(entry(getString(R.string.car_tools_diagnostics)) { open(CarDiagnosticsActivity::class.java) })
        column.addView(label(getString(R.string.car_tools_diagnostics_help), 16f))
        column.addView(entry(getString(R.string.car_tools_screen_fit)) { open(ScreenFitActivity::class.java) })
        fitState = label("", 16f)
        column.addView(fitState)
        setContentView(column)
    }

    override fun onResume() {
        super.onResume()
        val calibrated = ScreenFitStore.load(this) != null
        fitState.text =
            getString(if (calibrated) R.string.car_tools_fit_calibrated else R.string.car_tools_fit_automatic)
    }

    private fun open(target: Class<out Activity>) = startActivity(Intent(this, target))

    private fun entry(
        text: String,
        onClick: () -> Unit,
    ): Button =
        Button(this).apply {
            this.text = text
            textSize = 20f
            isAllCaps = false
            minHeight = dp(76)
            setOnClickListener { onClick() }
        }

    private fun label(
        text: String,
        size: Float,
    ): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setPadding(0, dp(8), 0, dp(12))
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
}
