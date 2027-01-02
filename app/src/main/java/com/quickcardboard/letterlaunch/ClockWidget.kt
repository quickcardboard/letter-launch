package com.quickcardboard.letterlaunch

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.AlarmClock
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class ClockStyle(val label: Int, val layout: Int) {
    LINE(R.string.clock_line, R.layout.clock_drawn),
    CIRCLE(R.string.clock_circle, R.layout.clock_drawn),
    WORDS(R.string.clock_words, R.layout.clock_drawn),
    HORIZON(R.string.clock_horizon, R.layout.clock_drawn),
    THIN(R.string.clock_thin, R.layout.clock_thin),
    BOLD(R.string.clock_bold, R.layout.clock_bold),
    STACKED(R.string.clock_stacked, R.layout.clock_stacked),
    SPLIT(R.string.clock_split, R.layout.clock_split),
    HANDS(R.string.clock_hands, R.layout.clock_hands);

    /** A picture by [ClockArt] that has to be replaced every minute. */
    val drawn get() = layout == R.layout.clock_drawn
}

/**
 * A clock that matches the rest. Android keeps the time on most by itself. Only [PadService] is sure to
 * run every minute, so without it the drawn ones give way to [ClockStyle.THIN] rather than be wrong.
 */
class ClockWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = show(context, manager, ids)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        show(context, manager, intArrayOf(id))

    companion object {
        private fun show(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val style = Store.get(context).clockStyle.takeUnless { it.drawn && PadService.running == null } ?: ClockStyle.THIN
            for (id in ids) {
                // Upright, a widget is as narrow and as high as it gets.
                val size = manager.getAppWidgetOptions(id)
                val wide = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 280
                val high = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 160
                manager.updateAppWidget(id, views(context, style, context.dp(wide), context.dp(high)))
            }
        }

        /** [width] and [height] are in pixels. */
        fun views(context: Context, style: ClockStyle, width: Int, height: Int): RemoteViews {
            val store = Store.get(context)
            val tones = Tones.get(context)
            val color = tones.ink(Look(ink = store.clockColor))
            return RemoteViews(context.packageName, style.layout).apply {
                when {
                    style.drawn -> {
                        val art = ClockArt(color, if (store.clockColor == Look.AUTO) tones.ink(Look(ink = Look.ACCENT)) else color,
                            DateFormat.is24HourFormat(context))
                        val now = Calendar.getInstance()
                        val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
                        val date = if (store.clockDate) SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(now.time).uppercase() else null
                        // Launchers refuse pictures much larger than the screen.
                        val scale = minOf(1f, MOST / maxOf(width, height))
                        setImageViewBitmap(R.id.picture, art.draw(style, (width * scale).toInt().coerceAtLeast(1),
                            (height * scale).toInt().coerceAtLeast(1), minute, date, context.dp(14) * scale))
                        setContentDescription(R.id.picture, listOfNotNull(art.time(minute), date).joinToString(", "))
                    }
                    style == ClockStyle.HANDS -> if (Build.VERSION.SDK_INT >= 31) {
                        val tint = ColorStateList.valueOf(color)
                        for (part in listOf("setDialTintList", "setHourHandTintList", "setMinuteHandTintList"))
                            setColorStateList(R.id.hands, part, tint)
                    }
                    else -> {
                        setTextColor(R.id.time, color)
                        if (style == ClockStyle.STACKED || style == ClockStyle.SPLIT) setTextColor(R.id.minutes, color)
                    }
                }
                if (!style.drawn) {
                    setTextColor(R.id.date, color)
                    setViewVisibility(R.id.date, if (store.clockDate) View.VISIBLE else View.GONE)
                }
                setOnClickPendingIntent(R.id.clock, PendingIntent.getActivity(context, 0, opens(context),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
        }

        /** The phone's own clock app, or the settings of this clock if there is none. */
        fun opens(context: Context): Intent = context.packageManager.run {
            resolveActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS), 0)?.activityInfo?.packageName
                ?.let(::getLaunchIntentForPackage)
        } ?: Intent(context, ClockActivity::class.java)

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, ClockWidget::class.java))
            if (ids.isNotEmpty()) show(context, manager, ids)
        }

        /** For [PadService]: keeps drawn clocks on time, while someone can see them. */
        class Ticker : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (Store.get(context).clockStyle.drawn && context.getSystemService(PowerManager::class.java).isInteractive) refresh(context)
            }

            fun start(context: Context) = context.registerReceiver(this, IntentFilter().apply {
                for (event in listOf(Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                    Intent.ACTION_DATE_CHANGED, Intent.ACTION_SCREEN_ON)) addAction(event)
            })
        }

        private const val MOST = 1000f
    }
}
