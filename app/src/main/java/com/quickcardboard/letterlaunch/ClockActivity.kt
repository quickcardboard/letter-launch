package com.quickcardboard.letterlaunch

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast

/** How the clock looks, over the real wallpaper. Also shown by launchers when it is added. */
class ClockActivity : PageActivity() {
    private lateinit var preview: FrameLayout

    override fun onCreate(state: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        super.onCreate(state)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        // Without this a launcher would take the widget away again.
        if (id != AppWidgetManager.INVALID_APPWIDGET_ID)
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
    }

    override fun frame(page: View): View {
        preview = FrameLayout(this)
        val top = FrameLayout(this).apply {
            fitsSystemWindows = true
            addView(preview, FrameLayout.LayoutParams(dp(280), dp(180), Gravity.CENTER))
        }
        page.setBackgroundColor(getColor(R.color.page))
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(top, LinearLayout.LayoutParams(-1, 0, 2f))
            addView(page, LinearLayout.LayoutParams(-1, 0, 3f))
        }
    }

    private fun changed() {
        ClockWidget.refresh(this)
        refresh()
    }

    override fun render() {
        preview.removeAllViews()
        preview.addView(ClockWidget.views(this, store.clockStyle, dp(280), dp(180)).apply(this, preview))
        text(R.string.clock, 24f)
        for (kind in ClockStyle.entries.partition { it.drawn }.toList()) list.addView(LinearLayout(this).apply {
            for (style in kind) addView(Button(context).apply {
                setText(style.label)
                textSize = 12f
                setPadding(0, 0, 0, 0)
                isSelected = store.clockStyle == style
                alpha = if (isSelected) 1f else 0.65f
                setOnClickListener { store.clockStyle = style; changed() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        })
        if (store.clockStyle.drawn && !SetupActivity.canDraw(this)) text(R.string.clock_needs)
        switch(R.string.clock_date, store.clockDate) { store.clockDate = it; changed() }
        color(R.string.clock_color, store.clockColor) { store.clockColor = it; changed() }
        text(R.string.clock_note)
        button(R.string.clock_add) {
            val manager = AppWidgetManager.getInstance(this)
            if (!manager.isRequestPinAppWidgetSupported ||
                !manager.requestPinAppWidget(ComponentName(this, ClockWidget::class.java), null, null)
            ) Toast.makeText(this, R.string.clock_add_by_hand, Toast.LENGTH_LONG).show()
        }
        heading(R.string.clock_lock)
        text(R.string.clock_lock_note)
    }
}
