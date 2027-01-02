package com.quickcardboard.letterlaunch

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** How drawing looks and feels, with the real wallpaper on top to try it on. */
class LookActivity : PageActivity() {
    private lateinit var circle: ImageView
    private var advanced = false

    override fun onCreate(state: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        advanced = state?.getBoolean(ADVANCED) == true
        super.onCreate(state)
        Apps.refresh(this)
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        state.putBoolean(ADVANCED, advanced)
    }

    override fun frame(page: View): View {
        circle = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        val tones = Tones.get(this)
        val hint = TextView(this).apply {
            setText(R.string.look_try)
            setTextColor(fade(tones.plain, 0.7f))
            textSize = 15f
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val top = FrameLayout(this).apply {
            fitsSystemWindows = true
            addView(hint, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(6) })
            addView(circle, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = dp(28) })
            addView(SearchPad(context).apply { trial = true }, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = dp(28) })
        }
        page.setBackgroundColor(getColor(R.color.page))
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(top, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(page, LinearLayout.LayoutParams(-1, 0, 1f))
        }
    }

    override fun render() {
        showCircle()
        text(R.string.look, 24f)
        list.addView(LinearLayout(this).apply {
            for ((name, preset) in Look.PRESETS) addView(Button(context).apply {
                setText(name)
                isSelected = store.look == preset
                alpha = if (isSelected) 1f else 0.65f
                setOnClickListener { store.look = preset; refresh() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        })

        heading(R.string.circle)
        switch(R.string.circle_show, store.showCircle) { store.showCircle = it; PadWidget.refresh(this); refresh() }
        if (store.showCircle) {
            text(if (android.os.Build.VERSION.SDK_INT >= 33) R.string.circle_note else R.string.circle_note_old)
            row(getString(R.string.circle_color), hex(store.circleColor)) {
                ColorDialog.show(this, R.string.circle_color, store.circleColor, true) {
                    store.circleColor = it
                    PadWidget.refresh(this)
                    refresh()
                }
            }
        }

        heading(R.string.icons)
        icons()

        switch(R.string.look_advanced, advanced) { advanced = it; refresh() }
        if (advanced) advanced()
    }

    private fun showCircle() =
        circle.setImageBitmap(if (store.showCircle) Circle.picture(store.circleColor) else null)

    private fun hex(color: Int) = "#%06X · %d%%".format(color and 0xFFFFFF, (color ushr 24) * 100 / 255)

    private fun icons() {
        val styles = IconStyle.entries
        row(getString(R.string.icons_style), getString(store.iconStyle.label)) {
            choose(R.string.icons_style, styles.map { getString(it.label) }, store.iconStyle.ordinal) { store.iconStyle = styles[it]; refresh() }
        }
        if (store.iconStyle != IconStyle.ORIGINAL) {
            val names = listOf(getString(R.string.color_wallpaper)) + Palette.ALL.map { getString(it.name) }
            row(getString(R.string.icons_colors), names[store.iconPalette + 1]) {
                choose(R.string.icons_colors, names, store.iconPalette + 1) { store.iconPalette = it - 1; refresh() }
            }
        }
        val packs = IconPack.installed(this)
        val names = listOf(getString(R.string.icons_no_pack)) + packs.map { it.second }
        val now = packs.indexOfFirst { it.first == store.iconPack } + 1
        row(getString(R.string.icons_pack), if (packs.isEmpty()) getString(R.string.icons_none_found) else names[now], packs.isEmpty()) {
            if (packs.isNotEmpty()) choose(R.string.icons_pack, names, now) { store.iconPack = packs.getOrNull(it - 1)?.first.orEmpty(); refresh() }
        }
        val samples = LinearLayout(this).apply { setPadding(0, dp(8), 0, dp(8)) }
        list.addView(samples)
        val apps = Apps.all.sortedByDescending { it.uses }.take(6).map { it.component }
        fun show() {
            samples.removeAllViews()
            for (app in apps) samples.addView(ImageView(this).apply { setImageBitmap(Icons.ready(context, app)) },
                LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(10) })
        }
        show()
        Icons.load(this, apps, ::show)
    }

    private fun advanced() {
        val percent = { v: Int -> "$v%" }
        heading(R.string.line)
        val custom = store.look.ink.takeIf { it != Look.AUTO && it != Look.ACCENT }
        val inks = listOf(R.string.ink_auto, R.string.ink_accent, R.string.ink_custom).map(::getString)
        row(getString(R.string.ink), custom?.let { "#%06X".format(it and 0xFFFFFF) } ?: inks[store.look.ink]) {
            choose(R.string.ink, inks, if (custom != null) 2 else store.look.ink) { i ->
                if (i < 2) { store.look = store.look.copy(ink = i); refresh() }
                else ColorDialog.show(this, R.string.ink, custom ?: Tones.get(this).ink(store.look), false) {
                    store.look = store.look.copy(ink = it)
                    refresh()
                }
            }
        }
        slider(R.string.line_thickness, 40, 250, 10, store.look.thickness, percent) { store.look = store.look.copy(thickness = it) }
        slider(R.string.line_glow, 0, 100, 10, store.look.glow, percent) { store.look = store.look.copy(glow = it) }
        slider(R.string.line_fade, 30, 300, 10, store.look.fade, percent) { store.look = store.look.copy(fade = it) }

        heading(R.string.ring)
        slider(R.string.ring_size, 60, 120, 5, store.look.ringSize, percent) { store.look = store.look.copy(ringSize = it) }
        slider(R.string.ring_count, 1, Ring.COUNT, 1, store.look.ringCount, { "$it" }) { store.look = store.look.copy(ringCount = it) }
        switch(R.string.ring_names, store.look.names) { store.look = store.look.copy(names = it) }

        heading(R.string.feel)
        slider(R.string.feel_pause, 100, 1000, 50, store.look.pauseMs, { getString(R.string.seconds, it / 1000f) }) { store.look = store.look.copy(pauseMs = it) }
        slider(R.string.feel_motion, 0, 300, 10, store.look.motion, { if (it == 0) getString(R.string.feel_none) else "$it%" }) { store.look = store.look.copy(motion = it) }
        val levels = listOf(R.string.feel_none, R.string.feel_light, R.string.feel_strong).map(::getString)
        row(getString(R.string.feel_vibration), levels[store.look.vibration.coerceIn(0, 2)]) {
            choose(R.string.feel_vibration, levels, store.look.vibration) { store.look = store.look.copy(vibration = it); refresh() }
        }
    }

    private companion object { const val ADVANCED = "advanced" }
}
