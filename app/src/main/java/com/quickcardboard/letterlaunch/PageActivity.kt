package com.quickcardboard.letterlaunch

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

/** A scrolling page of settings. It is built anew by [render] whenever it may have changed. */
abstract class PageActivity : Activity() {
    protected val store by lazy { Store.get(this) }
    protected lateinit var list: LinearLayout
        private set

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
        }
        setContentView(frame(ScrollView(this).apply { addView(list) }))
    }

    /** Puts something around the page. */
    protected open fun frame(page: View): View = page.apply { fitsSystemWindows = true }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    protected fun refresh() {
        list.removeAllViews()
        render()
    }

    protected abstract fun render()

    protected fun text(words: String, size: Float = 15f) = TextView(this).apply {
        text = words
        textSize = size
        setPadding(0, dp(4), 0, dp(8))
        list.addView(this)
    }

    protected fun text(id: Int, size: Float = 15f) = text(getString(id), size)

    protected fun heading(id: Int) = text(id, 19f).apply {
        setTypeface(null, Typeface.BOLD)
        setPadding(0, dp(24), 0, dp(4))
        isAccessibilityHeading = true
    }

    protected fun button(id: Int, action: () -> Unit) =
        list.addView(Button(this).apply { setText(id); setOnClickListener { action() } })

    protected fun switch(id: Int, on: Boolean, action: (Boolean) -> Unit) = list.addView(Switch(this).apply {
        setText(id)
        textSize = 16f
        setPadding(0, dp(12), 0, dp(8))
        isChecked = on
        setOnCheckedChangeListener { _, now -> action(now) }
    })

    /** A name and what it is set to, to tap. */
    protected fun row(name: String, value: String, faint: Boolean = false, action: () -> Unit) = TextView(this).apply {
        text = value
        textSize = 15f
        alpha = if (faint) 0.5f else 1f
    }.also { end ->
        list.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            val ripple = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            background = ripple.getDrawable(0)
            ripple.recycle()
            setOnClickListener { action() }
            addView(TextView(context).apply { text = name; textSize = 17f }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(end)
        })
    }

    /** A slider from [from] to [to] in steps of [step]. [show] words the value. */
    protected fun slider(id: Int, from: Int, to: Int, step: Int, now: Int, show: (Int) -> String, set: (Int) -> Unit) {
        val label = text("")
        fun say(v: Int) { label.text = getString(R.string.setting, getString(id), show(v)) }
        say(now)
        list.addView(SeekBar(this).apply {
            max = (to - from) / step
            progress = (now - from) / step
            contentDescription = getString(id)
            setPadding(dp(16), dp(4), dp(16), dp(12))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, byUser: Boolean) {
                    if (byUser) (from + value * step).let { say(it); set(it) }
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        })
    }

    /** An ink colour: [Look.AUTO], [Look.ACCENT] or one of one's own. */
    protected fun color(title: Int, now: Int, set: (Int) -> Unit) {
        val custom = now.takeIf { it != Look.AUTO && it != Look.ACCENT }
        val inks = listOf(R.string.ink_auto, R.string.ink_accent, R.string.ink_custom).map(::getString)
        row(getString(title), custom?.let { "#%06X".format(it and 0xFFFFFF) } ?: inks[now]) {
            choose(title, inks, if (custom != null) 2 else now) { i ->
                if (i < 2) set(i)
                else ColorDialog.show(this, title, custom ?: Tones.get(this).ink(Look(ink = now)), false, set)
            }
        }
    }

    /** One of a few choices, by number. */
    protected fun choose(title: Int, names: List<String>, now: Int, pick: (Int) -> Unit) {
        android.app.AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(names.toTypedArray(), now) { dialog, i -> dialog.dismiss(); pick(i) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }
}
