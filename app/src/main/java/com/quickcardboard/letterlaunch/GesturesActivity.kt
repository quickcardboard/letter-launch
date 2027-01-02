package com.quickcardboard.letterlaunch

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import java.util.UUID

/** What shapes, swipes and single letters are assigned to. */
class GesturesActivity : PageActivity() {
    /** What a shortcut being made in another app is for. */
    private var waiting: String? = null

    override fun onCreate(state: Bundle?) {
        waiting = state?.getString(TeachActivity.KEY)
        super.onCreate(state)
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        state.putString(TeachActivity.KEY, waiting)
    }

    override fun render() {
        // Left behind when someone backs out before drawing a new gesture.
        store.customKeys().filterNot(store::hasSamples).forEach(store::delete)
        text(R.string.gestures, 28f)
        text(R.string.gestures_note)
        store.customKeys().forEach(::row)
        button(R.string.add_gesture, ::addGesture)
        heading(R.string.swipes)
        Keys.SWIPES.forEach(::row)
        heading(R.string.letters)
        text(R.string.letters_note)
        Keys.LETTERS.forEach(::row)
    }

    private fun row(key: String) {
        val target = store.appFor(key)
        row(store.label(key), if (target == null) getString(R.string.none) else Apps.label(this, target) ?: getString(R.string.gone),
            target == null) { edit(key) }
    }

    private fun edit(key: String) {
        val actions = buildList {
            add(R.string.choose_app to { chooseApp(key) })
            add(R.string.choose_action to { chooseAction(key) })
            add(R.string.choose_shortcut to { chooseShortcut(key) })
            if (store.appFor(key) != null) add(R.string.clear_app to { store.assign(key, null); refresh() })
            if (key !in Keys.SWIPES) add(R.string.teach to { teach(key) })
            if (Keys.isCustom(key)) add(R.string.delete to { store.delete(key); refresh() })
            else if (store.hasSamples(key)) add(R.string.forget to { store.forgetSamples(key) })
        }
        AlertDialog.Builder(this).setTitle(store.label(key))
            .setItems(actions.map { getString(it.first) }.toTypedArray()) { _, i -> actions[i].second() }
            .show()
    }

    private fun chooseApp(key: String) =
        Apps.pick(this, store.label(key)) { store.assign(key, it.component); refresh() }

    private fun chooseAction(key: String) {
        AlertDialog.Builder(this).setTitle(store.label(key))
            .setItems(Action.entries.map { getString(it.label) }.toTypedArray()) { _, i ->
                store.assign(key, Action.entries[i].id)
                refresh()
            }.show()
    }

    /** The app that offers the shortcut shows its own screen to make it. */
    private fun chooseShortcut(key: String) {
        val makers = packageManager.queryIntentActivities(Intent(Intent.ACTION_CREATE_SHORTCUT), 0)
            .filter { it.activityInfo.exported && it.activityInfo.permission == null }
            .map { it.loadLabel(packageManager).toString() to ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
            .sortedBy { it.first.lowercase() }
        if (makers.isEmpty()) return toast(R.string.shortcut_none)
        AlertDialog.Builder(this).setTitle(R.string.choose_shortcut)
            .setItems(makers.map { it.first }.toTypedArray()) { _, i ->
                waiting = key
                try {
                    startActivityForResult(Intent(Intent.ACTION_CREATE_SHORTCUT).setComponent(makers[i].second), SHORTCUT)
                } catch (_: Exception) { // Each app has its own ways to refuse.
                    toast(R.string.shortcut_refused)
                }
            }.show()
    }

    private fun teach(key: String) =
        startActivityForResult(Intent(this, TeachActivity::class.java).putExtra(TeachActivity.KEY, key), TEACH)

    @Deprecated("Fine without androidx")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (result != Activity.RESULT_OK || data == null) return
        if (request == SHORTCUT) {
            val key = waiting ?: return
            waiting = null
            val made = Shortcut.from(this, data) ?: return toast(R.string.shortcut_refused)
            store.assign(key, store.addShortcut(made))
            refresh()
        } else {
            val key = data.getStringExtra(TeachActivity.KEY) ?: return
            if (store.appFor(key) == null) edit(key)
        }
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

    private fun toast(id: Int) = Toast.makeText(this, id, Toast.LENGTH_LONG).show()

    private companion object {
        const val TEACH = 1
        const val SHORTCUT = 2
    }
}
