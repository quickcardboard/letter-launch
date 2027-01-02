package com.quickcardboard.letterlaunch

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/** Remembers what a drawing meant, when the user had to say so. */
object Learning {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** The user picked [component] for a drawing; [guesses] are the possible extents of its ink. [shown] came first. */
    fun picked(context: Context, component: String, guesses: List<List<Stroke>>, shown: String?) {
        val store = Store.get(context)
        val search = Search(store.recognizer, store.joinedRecognizer)
        val apps = Apps.all
        worker.execute {
            val drawing = search.lesson(guesses, component, apps, shown) ?: return@execute
            val points = Recognizer.normalize(drawing) ?: return@execute
            main.post { store.learn(component, points + drawing.size.toFloat()) }
        }
    }
}
