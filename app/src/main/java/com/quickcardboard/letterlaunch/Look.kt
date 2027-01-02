package com.quickcardboard.letterlaunch

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper

/** How drawing looks and feels. Only ever visible while the finger is down. */
data class Look(
    /** [AUTO], [ACCENT], or a colour. */
    val ink: Int = AUTO,
    /** Percentages of the normal size or strength. */
    val thickness: Int = 100,
    val glow: Int = 0,
    val fade: Int = 100,
    /** Over 100 the ring may be larger than the widget. */
    val ringSize: Int = 100,
    val iconSize: Int = 100,
    val ringCount: Int = Ring.COUNT,
    val names: Boolean = true,
    /** 0 none, 1 light, 2 strong. */
    val vibration: Int = 1,
    /** How long animations take, as a percentage; 0 is none. */
    val motion: Int = 100,
    /** How long the finger has to pause for the ring to appear. */
    val pauseMs: Int = 150,
) {
    companion object {
        // Neither is a visible colour, so they can't be mistaken for one.
        const val AUTO = 0
        const val ACCENT = 1

        val RING_SIZES = 60..200
        val ICON_SIZES = 60..140

        val SOFT = Look()
        val BARE = Look(thickness = 60, fade = 50, ringSize = 85, iconSize = 85, ringCount = 3, names = false, vibration = 0, motion = 60, pauseMs = 500)
        val GLOW = Look(ink = ACCENT, thickness = 130, glow = 80, fade = 170, motion = 130)
        val PRESETS = listOf(R.string.look_bare to BARE, R.string.look_soft to SOFT, R.string.look_glow to GLOW)
    }
}

/** What the wallpaper looks like now, whoever set it. */
class Tones(
    /** Bright enough to need dark ink. */
    val light: Boolean,
    val palette: Palette,
) {
    /** For a dark page over the same wallpaper. */
    fun dark() = Tones(false, palette)

    fun ink(look: Look) = when (look.ink) {
        Look.AUTO -> plain
        Look.ACCENT -> if (light) blend(palette.accent, Color.BLACK, 0.55f) else blend(palette.accent, Color.WHITE, 0.15f)
        else -> look.ink or OPAQUE
    }

    val plain get() = if (light) Color.rgb(24, 28, 30) else Color.WHITE

    companion object {
        private const val OPAQUE = 0xFF shl 24
        @Volatile private var now: Tones? = null
        private var listening = false

        fun get(context: Context): Tones = now ?: read(context.applicationContext).also { now = it }

        /** After setting a wallpaper from here. */
        fun forget() { now = null }

        private fun read(context: Context): Tones {
            val manager = WallpaperManager.getInstance(context)
            synchronized(this) {
                if (!listening) {
                    listening = true
                    manager.addOnColorsChangedListener({ _, which ->
                        if (which and WallpaperManager.FLAG_SYSTEM != 0) {
                            forget()
                            ClockWidget.refresh(context)
                        }
                    }, Handler(Looper.getMainLooper()))
                }
            }
            val store = Store.get(context)
            val own = runCatching { manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM) }.getOrDefault(-1)
            val colors = runCatching { manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull()
            // The designs in here are all dark, and their exact colours are known.
            if (colors == null || (own > 0 && own == store.wallpaperId)) return Tones(false, store.palette)
            val primary = colors.primaryColor.toArgb()
            val light = if (Build.VERSION.SDK_INT >= 31)
                colors.colorHints and android.app.WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
                else Color.luminance(primary) > 0.5f
            return Tones(light, Palette.from(primary, colors.secondaryColor?.toArgb(), colors.tertiaryColor?.toArgb()))
        }
    }
}
