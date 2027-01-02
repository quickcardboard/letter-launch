package com.quickcardboard.letterlaunch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Region

/** The optional circle that shows where drawing works. Touches outside it are left to the launcher. */
object Circle {
    /** As large as fits, in the middle. */
    fun region(width: Int, height: Int): Region {
        val r = minOf(width, height) / 2f
        val path = Path().apply { addCircle(width / 2f, height / 2f, r, Path.Direction.CW) }
        return Region().apply { setPath(path, Region(0, 0, width, height)) }
    }

    /** For the widget, which scales it to fit. */
    fun picture(color: Int): Bitmap {
        val b = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = SIZE / 180f
            this.color = color
        }
        Canvas(b).drawCircle(SIZE / 2f, SIZE / 2f, SIZE / 2f - line.strokeWidth, line)
        return b
    }

    private const val SIZE = 640
}
