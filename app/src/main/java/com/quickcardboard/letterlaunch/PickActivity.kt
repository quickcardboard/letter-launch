package com.quickcardboard.letterlaunch

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle

/** Lists every app, for a drawing whose app wasn't in the ring. The choice is opened and remembered. */
class PickActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Apps.pick(this, getString(R.string.pick_title), onClose = ::finish) {
            Apps.open(this, it.component)
            Learning.picked(this, it.component, drawing, shown)
            drawing = emptyList()
        }
    }

    companion object {
        /** Handed over in memory. If the process restarts in between, there is just nothing to learn. */
        private var drawing: List<List<Stroke>> = emptyList()
        private var shown: String? = null

        fun start(context: Context, guesses: List<List<Stroke>>, first: String?) {
            drawing = guesses
            shown = first
            context.startActivity(Intent(context, PickActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }
    }
}
