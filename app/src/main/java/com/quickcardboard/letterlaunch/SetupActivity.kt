package com.quickcardboard.letterlaunch

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** What to do, step by step, before the widget can be drawn on. Each step shows whether it is done. */
class SetupActivity : Activity() {
    private lateinit var list: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
        }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(list) })
    }

    /** Coming back from Android's settings, the steps should be up to date. */
    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        list.removeAllViews()
        text(getString(R.string.setup), 28f)

        val widget = hasWidget(this)
        step(R.string.setup_widget, widget)
        if (!widget) {
            text(getString(R.string.setup_widget_how))
            button(R.string.add_widget) { addWidget(this) }
        }

        val access = canDraw(this)
        step(R.string.setup_access, access)
        if (!access) {
            text(getString(R.string.setup_access_why))
            text(getString(R.string.setup_access_how, getString(R.string.app_name)))
            button(R.string.setup_open) { openAccess(this) }
            // Older versions don't restrict anything.
            if (Build.VERSION.SDK_INT >= 33) {
                heading(R.string.setup_blocked, 16f)
                text(getString(R.string.setup_blocked_how))
                button(R.string.setup_app_info) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                }
            }
        }

        heading(R.string.setup_draw, 19f)
        text(getString(R.string.setup_draw_how))
    }

    private fun step(title: Int, done: Boolean) {
        heading(title, 19f)
        text(getString(if (done) R.string.setup_done else R.string.setup_todo)).alpha = if (done) 1f else 0.6f
    }

    private fun heading(id: Int, size: Float) = text(getString(id), size).apply {
        setTypeface(null, Typeface.BOLD)
        setPadding(0, dp(24), 0, dp(4))
        isAccessibilityHeading = true
    }

    private fun text(words: String, size: Float = 16f) = TextView(this).apply {
        text = words
        textSize = size
        setLineSpacing(0f, 1.2f)
        setPadding(0, dp(4), 0, dp(8))
        list.addView(this)
    }

    private fun button(id: Int, action: () -> Unit) =
        list.addView(Button(this).apply { setText(id); setOnClickListener { action() } })

    companion object {
        fun hasWidget(context: Context) =
            AppWidgetManager.getInstance(context).getAppWidgetIds(PadWidget.component(context)).isNotEmpty()

        fun canDraw(context: Context) = context.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == context.packageName }

        /** Many phones scroll to the service named here and highlight it. The others ignore it. */
        fun openAccess(context: Context) {
            val name = ComponentName(context, PadService::class.java).flattenToString()
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(":settings:fragment_args_key", name)
                .putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", name) }))
        }

        fun addWidget(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            if (!manager.isRequestPinAppWidgetSupported ||
                !manager.requestPinAppWidget(PadWidget.component(context), null, null)
            ) Toast.makeText(context, R.string.add_by_hand, Toast.LENGTH_LONG).show()
        }
    }
}
