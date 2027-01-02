package com.quickcardboard.letterlaunch

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/** Mixes a colour from hue, strength and brightness, and optionally how see-through it is. */
object ColorDialog {
    fun show(activity: Activity, title: Int, start: Int, withOpacity: Boolean, onPick: (Int) -> Unit) {
        val hsv = FloatArray(3).also { Color.colorToHSV(start, it) }
        var opacity = if (withOpacity) Color.alpha(start) else 255
        val sample = View(activity)
        fun color() = Color.HSVToColor(opacity, hsv)
        fun show() {
            sample.background = GradientDrawable().apply {
                setColor(Color.rgb(20, 60, 70)) // Something to see through to.
                cornerRadius = activity.dp(12).toFloat()
                setStroke(activity.dp(10), color())
            }
        }
        val rows = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(24), activity.dp(16), activity.dp(24), 0)
            addView(sample, LinearLayout.LayoutParams(-1, activity.dp(64)))
        }
        fun slider(name: Int, max: Int, now: Int, set: (Int) -> Unit) {
            rows.addView(TextView(activity).apply { setText(name); setPadding(0, activity.dp(12), 0, 0) })
            rows.addView(SeekBar(activity).apply {
                this.max = max
                progress = now
                contentDescription = activity.getString(name)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, value: Int, byUser: Boolean) { set(value); show() }
                    override fun onStartTrackingTouch(bar: SeekBar) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar) = Unit
                })
            })
        }
        slider(R.string.color_hue, 359, hsv[0].toInt()) { hsv[0] = it.toFloat() }
        slider(R.string.color_strength, 100, (hsv[1] * 100).toInt()) { hsv[1] = it / 100f }
        slider(R.string.color_brightness, 100, (hsv[2] * 100).toInt()) { hsv[2] = it / 100f }
        if (withOpacity) slider(R.string.color_opacity, 100, opacity * 100 / 255) { opacity = it * 255 / 100 }
        show()
        AlertDialog.Builder(activity).setTitle(title).setView(rows)
            .setPositiveButton(android.R.string.ok) { _, _ -> onPick(color()) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }
}
