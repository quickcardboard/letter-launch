package com.quickcardboard.letterlaunch

import android.content.Context
import android.os.SystemClock

/**
 * Notices when the wrong app opened: the user comes straight back and draws again. That app then loses
 * the use it was credited with and steps aside for the next try, and if the app that opens instead is
 * the right one, the drawing is remembered for it.
 */
object Retry {
    private class Lesson(val component: String, val drawing: List<List<Stroke>>, val shown: String)

    private var opened: String? = null
    private var at = 0L
    private val rejected = LinkedHashSet<String>()
    private var lesson: Lesson? = null

    /** An app opened because it was the best match. [best] would have been first if none had stepped aside. */
    fun opened(component: String, best: String?, drawing: List<List<Stroke>>) {
        opened = component
        at = SystemClock.elapsedRealtime()
        lesson = if (best != null && best != component && best in rejected) Lesson(component, drawing, best) else null
    }

    /** The user chose an app themselves, so there is nothing to doubt. */
    fun chosen() = reset()

    /** A new drawing begins. */
    fun begin(context: Context) {
        val last = opened ?: return
        if (SystemClock.elapsedRealtime() - at < SOON_MS) {
            Store.get(context).uncountUse(last)
            rejected += last
        } else {
            lesson?.let { Learning.picked(context, it.component, it.drawing, it.shown) }
            rejected.clear()
        }
        opened = null
        lesson = null
    }

    fun order(found: List<SearchApp>) = if (rejected.isEmpty()) found else found.sortedBy { it.component in rejected }

    fun reset() {
        opened = null
        lesson = null
        rejected.clear()
    }

    /** Coming back sooner than this means it was the wrong app. */
    private const val SOON_MS = 8000L
}
