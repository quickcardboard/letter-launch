package com.quickcardboard.letterlaunch

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import java.util.UUID

/** Setup and assignments. */
class MainActivity : Activity() {
    private val store by lazy { Store.get(this) }
    private lateinit var list: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
        }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(list) })
    }

    override fun onResume() {
        super.onResume()
        // Left behind when someone backs out before drawing a new gesture.
        store.customKeys().filterNot(store::hasSamples).forEach(store::delete)
        render()
    }

    private fun render() {
        list.removeAllViews()
        text(R.string.app_name, 28f)
        text(R.string.tagline, 18f)
        text(R.string.tagline_note)
        text(R.string.intro)
        // Without this the widget can't be drawn on, so it comes before everything else.
        if (!SetupActivity.canDraw(this)) {
            heading(R.string.direct)
            text(R.string.direct_off)
            button(R.string.setup_start) { startActivity(Intent(this, SetupActivity::class.java)) }
        }
        button(if (Apps.canSeeUsage(this)) R.string.usage_on else R.string.usage_off, ::explainUsage)
        waitSlider()

        heading(R.string.widget)
        button(if (SetupActivity.hasWidget(this)) R.string.add_another else R.string.add_widget) { SetupActivity.addWidget(this) }
        button(R.string.try_pad) { startActivity(Intent(this, DrawActivity::class.java)) }
        if (SetupActivity.canDraw(this)) {
            heading(R.string.direct)
            text(R.string.direct_on)
            button(R.string.direct_settings) { SetupActivity.openAccess(this) }
        }

        list.addView(Switch(this).apply {
            setText(R.string.outline)
            textSize = 16f
            setPadding(0, dp(16), 0, dp(8))
            isChecked = store.showOutline
            setOnCheckedChangeListener { _, on -> store.showOutline = on; PadWidget.refresh(this@MainActivity) }
        })

        heading(R.string.menu_wallpaper)
        button(R.string.wallpaper_choose) { startActivity(Intent(this, WallpaperActivity::class.java)) }

        heading(R.string.icons)
        iconStyles()

        heading(R.string.learning)
        text(R.string.learning_note)
        if (store.hasLearned()) button(R.string.learning_forget) { store.forgetLearned(); render() }

        heading(R.string.gestures)
        text(R.string.gestures_note)
        store.customKeys().forEach(::row)
        button(R.string.add_gesture, ::addGesture)
        heading(R.string.swipes)
        Keys.SWIPES.forEach(::row)
        heading(R.string.letters)
        text(R.string.letters_note)
        Keys.LETTERS.forEach(::row)
    }

    private fun iconStyles() {
        val samples = LinearLayout(this)
        fun show() {
            samples.removeAllViews()
            for (app in Apps.all.sortedByDescending { it.uses }.take(6)) samples.addView(ImageView(this).apply {
                setImageBitmap(Icons.get(context, app.component))
            }, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(10) })
        }
        list.addView(RadioGroup(this).apply {
            for (style in IconStyle.entries) addView(RadioButton(context).apply {
                id = style.ordinal + 1
                setText(style.label)
                textSize = 16f
                minHeight = dp(44)
            })
            check(store.iconStyle.ordinal + 1)
            setOnCheckedChangeListener { _, id -> store.iconStyle = IconStyle.entries[id - 1]; show() }
        })
        samples.setPadding(0, dp(8), 0, dp(8))
        list.addView(samples)
        if (Apps.all.isEmpty()) Apps.refresh(this) { show() } else show()
    }

    private fun waitSlider() {
        val label = text(R.string.wait)
        fun show() { label.text =
            if (store.waitMs == 0) getString(R.string.wait_none) else getString(R.string.wait, store.waitMs / 1000f) }
        show()
        list.addView(SeekBar(this).apply {
            max = 15
            progress = store.waitMs / 100
            setPadding(dp(16), dp(8), dp(16), dp(8))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, byUser: Boolean) {
                    if (byUser) { store.waitMs = value * 100; show() }
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        })
    }

    private fun explainUsage() {
        AlertDialog.Builder(this).setTitle(R.string.usage_title).setMessage(R.string.usage_why)
            .setPositiveButton(R.string.open_settings) { _, _ ->
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun text(id: Int, size: Float = 15f) = TextView(this).apply {
        setText(id)
        textSize = size
        setPadding(0, dp(4), 0, dp(8))
        list.addView(this)
    }

    private fun heading(id: Int) = text(id, 19f).apply {
        setTypeface(null, Typeface.BOLD)
        setPadding(0, dp(24), 0, dp(4))
        isAccessibilityHeading = true
    }

    private fun button(id: Int, action: () -> Unit) =
        list.addView(Button(this).apply { setText(id); setOnClickListener { action() } })

    private fun row(key: String) {
        val app = store.appFor(key)
        list.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            val ripple = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            background = ripple.getDrawable(0)
            ripple.recycle()
            setOnClickListener { edit(key) }
            addView(TextView(context).apply { text = store.label(key); textSize = 18f },
                LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(context).apply {
                text = if (app == null) getString(R.string.none) else Apps.label(context, app) ?: getString(R.string.gone)
                textSize = 15f
                alpha = if (app == null) 0.5f else 1f
            })
        })
    }

    private fun edit(key: String) {
        val actions = buildList {
            add(R.string.choose_app to { chooseApp(key) })
            if (store.appFor(key) != null) add(R.string.clear_app to { store.assign(key, null); render() })
            if (key !in Keys.SWIPES) add(R.string.teach to { teach(key) })
            if (Keys.isCustom(key)) add(R.string.delete to { store.delete(key); render() })
            else if (store.hasSamples(key)) add(R.string.forget to { store.forgetSamples(key) })
        }
        AlertDialog.Builder(this).setTitle(store.label(key))
            .setItems(actions.map { getString(it.first) }.toTypedArray()) { _, i -> actions[i].second() }
            .show()
    }

    private fun chooseApp(key: String) =
        Apps.pick(this, store.label(key)) { store.assign(key, it.component); render() }

    private fun teach(key: String) =
        startActivityForResult(Intent(this, TeachActivity::class.java).putExtra(TeachActivity.KEY, key), 1)

    @Deprecated("Fine without androidx")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        val key = data?.getStringExtra(TeachActivity.KEY) ?: return
        if (result == RESULT_OK && store.appFor(key) == null) chooseApp(key)
    }

    private fun addGesture() {
        val name = EditText(this).apply { setHint(R.string.gesture_name); isSingleLine = true }
        val frame = LinearLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(name, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this).setTitle(R.string.add_gesture).setView(frame)
            .setPositiveButton(R.string.draw_it) { _, _ ->
                val key = Keys.custom(UUID.randomUUID().toString())
                store.rename(key, name.text.toString().trim().ifEmpty { getString(R.string.unnamed) })
                teach(key)
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }
}
