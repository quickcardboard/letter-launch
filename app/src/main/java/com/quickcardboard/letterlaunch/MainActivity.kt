package com.quickcardboard.letterlaunch

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

/** Where all settings start. */
class MainActivity : PageActivity() {
    override fun render() {
        text(R.string.app_name, 28f)
        text(R.string.tagline, 18f)
        text(R.string.tagline_note)
        // Without this the widget can't be drawn on, so it comes before everything else.
        if (!SetupActivity.canDraw(this)) {
            heading(R.string.direct)
            text(R.string.direct_off)
            button(R.string.setup_start) { open(SetupActivity::class.java) }
        }
        heading(R.string.how)
        text(R.string.intro)
        button(R.string.try_pad) { open(DrawActivity::class.java) }

        heading(R.string.customize)
        button(R.string.look) { open(LookActivity::class.java) }
        button(R.string.wallpaper_choose) { open(WallpaperActivity::class.java) }
        button(R.string.clock) { open(ClockActivity::class.java) }
        text(R.string.gestures_about)
        button(R.string.gestures) { open(GesturesActivity::class.java) }

        heading(R.string.apps)
        text(R.string.apps_note)
        for (id in store.adjusted().sortedBy { Apps.label(this, it)?.lowercase() }) {
            val name = Apps.label(this, id) ?: continue
            val about = listOfNotNull(store.nickname(id)?.let { getString(R.string.apps_quoted, it) },
                getString(R.string.apps_hidden).takeIf { store.isHidden(id) })
            row(name, about.joinToString(", ")) { adjust(id, name) }
        }
        button(R.string.apps_choose) { Apps.pick(this, getString(R.string.apps)) { adjust(it.component, it.label) } }

        heading(R.string.learning)
        text(R.string.learning_note)
        button(if (Apps.canSeeUsage(this)) R.string.usage_on else R.string.usage_off, ::explainUsage)
        if (store.hasLearned()) button(R.string.learning_forget) { store.forgetLearned(); refresh() }
        slider(R.string.wait, 0, 1500, 100, store.waitMs,
            { if (it == 0) getString(R.string.wait_none) else getString(R.string.wait_time, it / 1000f) }) { store.waitMs = it }

        heading(R.string.widget)
        button(if (SetupActivity.hasWidget(this)) R.string.add_another else R.string.add_widget) { SetupActivity.addWidget(this) }
        if (SetupActivity.canDraw(this)) {
            text(R.string.direct_on)
            button(R.string.direct_settings) { SetupActivity.openAccess(this) }
        }

        heading(R.string.backup)
        text(R.string.backup_note)
        button(R.string.backup_save) {
            start(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").putExtra(Intent.EXTRA_TITLE, Backup.FILE), SAVE)
        }
        button(R.string.backup_load) { start(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), LOAD) }
    }

    private fun open(page: Class<out Activity>) = startActivity(Intent(this, page))

    private fun start(intent: Intent, request: Int) = try {
        startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE), request)
    } catch (_: android.content.ActivityNotFoundException) {
        toast(R.string.backup_failed)
    }

    @Deprecated("Fine without androidx")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        val file = data?.data ?: return
        if (result != RESULT_OK) return
        if (request == SAVE) toast(if (save(file)) R.string.backup_saved else R.string.backup_failed)
        else AlertDialog.Builder(this).setTitle(R.string.backup_load).setMessage(R.string.backup_replace)
            .setPositiveButton(R.string.backup_load) { _, _ ->
                toast(if (load(file)) R.string.backup_loaded else R.string.backup_bad)
                PadWidget.refresh(this)
                ClockWidget.refresh(this)
                Apps.refresh(this) { refresh() }
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun save(file: Uri) = runCatching {
        // "wt" so that nothing is left over from a longer file.
        contentResolver.openOutputStream(file, "wt")!!.use { it.write(store.backup().toByteArray()) }
    }.isSuccess

    private fun load(file: Uri) = runCatching {
        val bytes = contentResolver.openInputStream(file)!!.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val part = ByteArray(64 * 1024)
            while (out.size() <= Backup.MAX_BYTES) { val n = input.read(part); if (n < 0) break; out.write(part, 0, n) }
            out.toByteArray()
        }
        bytes.size <= Backup.MAX_BYTES && store.restore(String(bytes))
    }.getOrDefault(false)

    private fun adjust(id: String, name: String) {
        val hidden = store.isHidden(id)
        val changed = { Apps.refresh(this) { refresh() } }
        AlertDialog.Builder(this).setTitle(name).setItems(arrayOf(
            getString(if (hidden) R.string.apps_show else R.string.apps_hide), getString(R.string.apps_nickname),
        )) { _, i -> if (i == 0) { store.hide(id, !hidden); changed() } else nickname(id, name, changed) }.show()
    }

    private fun nickname(id: String, name: String, changed: () -> Unit) {
        val input = EditText(this).apply { setText(store.nickname(id).orEmpty()); isSingleLine = true }
        val frame = LinearLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(input, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this).setTitle(name).setMessage(R.string.apps_nickname_note).setView(frame)
            .setPositiveButton(android.R.string.ok) { _, _ -> store.setNickname(id, input.text.toString()); changed() }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun explainUsage() {
        AlertDialog.Builder(this).setTitle(R.string.usage_title).setMessage(R.string.usage_why)
            .setPositiveButton(R.string.open_settings) { _, _ ->
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun toast(id: Int) = Toast.makeText(this, id, Toast.LENGTH_LONG).show()

    private companion object {
        const val SAVE = 1
        const val LOAD = 2
    }
}
