package com.quickcardboard.letterlaunch

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.provider.AlarmClock
import android.view.View
import android.widget.RemoteViews

enum class ClockStyle(val label: Int, val layout: Int) {
    THIN(R.string.clock_thin, R.layout.clock_thin),
    BOLD(R.string.clock_bold, R.layout.clock_bold),
    STACKED(R.string.clock_stacked, R.layout.clock_stacked),
    SPLIT(R.string.clock_split, R.layout.clock_split),
    HANDS(R.string.clock_hands, R.layout.clock_hands),
}

/** A clock that matches the rest. Android keeps the time on it by itself. */
class ClockWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        manager.updateAppWidget(ids, views(context))

    companion object {
        fun views(context: Context): RemoteViews {
            val store = Store.get(context)
            val style = store.clockStyle
            val color = Tones.get(context).ink(Look(ink = store.clockColor))
            return RemoteViews(context.packageName, style.layout).apply {
                when (style) {
                    ClockStyle.HANDS -> if (Build.VERSION.SDK_INT >= 31) {
                        val tint = ColorStateList.valueOf(color)
                        for (part in listOf("setDialTintList", "setHourHandTintList", "setMinuteHandTintList"))
                            setColorStateList(R.id.hands, part, tint)
                    }
                    ClockStyle.STACKED, ClockStyle.SPLIT -> {
                        setTextColor(R.id.time, color)
                        setTextColor(R.id.minutes, color)
                    }
                    else -> setTextColor(R.id.time, color)
                }
                setTextColor(R.id.date, color)
                setViewVisibility(R.id.date, if (store.clockDate) View.VISIBLE else View.GONE)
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
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context))
        }
    }
}
