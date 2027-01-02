package com.quickcardboard.letterlaunch

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.view.KeyEvent
import android.widget.Toast
import java.io.ByteArrayOutputStream
import org.json.JSONObject

/** Things a drawing can do besides opening an app. Their ids take the place of an app's component. */
enum class Action(val label: Int, val picture: Int, private val global: Int = 0) {
    TORCH(R.string.action_torch, R.drawable.act_torch),
    LOCK(R.string.action_lock, R.drawable.act_lock, AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN),
    SCREENSHOT(R.string.action_screenshot, R.drawable.act_screenshot, AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT),
    NOTIFICATIONS(R.string.action_notifications, R.drawable.act_notifications, AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS),
    QUICK_SETTINGS(R.string.action_quick_settings, R.drawable.act_quick_settings, AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS),
    RECENTS(R.string.action_recents, R.drawable.act_recents, AccessibilityService.GLOBAL_ACTION_RECENTS),
    POWER(R.string.action_power, R.drawable.act_power, AccessibilityService.GLOBAL_ACTION_POWER_DIALOG),
    PLAY(R.string.action_play, R.drawable.act_play),
    NEXT(R.string.action_next, R.drawable.act_next);

    val id get() = "$PREFIX$name"

    /** False if it couldn't be done; the user has been told why. */
    fun run(context: Context): Boolean = when (this) {
        TORCH -> toggleTorch(context)
        PLAY -> press(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        NEXT -> press(context, KeyEvent.KEYCODE_MEDIA_NEXT)
        else -> {
            val service = PadService.running
            if (service == null) Toast.makeText(context, R.string.action_needs_access, Toast.LENGTH_LONG).show()
            // The line and the ring should be gone from the picture.
            else if (this == SCREENSHOT) Handler(Looper.getMainLooper()).postDelayed({ service.performGlobalAction(global) }, 600)
            else service.performGlobalAction(global)
            service != null
        }
    }

    private fun press(context: Context, key: Int): Boolean {
        val audio = context.getSystemService(AudioManager::class.java)
        val now = SystemClock.uptimeMillis()
        for (what in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) audio.dispatchMediaKeyEvent(KeyEvent(now, now, what, key, 0))
        return true
    }

    private fun toggleTorch(context: Context): Boolean {
        val cameras = context.getSystemService(CameraManager::class.java)
        val id = runCatching {
            cameras.cameraIdList.firstOrNull { cameras.getCameraCharacteristics(it)[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true }
        }.getOrNull()
        if (id == null) {
            Toast.makeText(context, R.string.action_no_torch, Toast.LENGTH_LONG).show()
            return false
        }
        // Registering reports whether it is on now.
        cameras.registerTorchCallback(object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(camera: String, on: Boolean) {
                if (camera != id) return
                cameras.unregisterTorchCallback(this)
                runCatching { cameras.setTorchMode(id, !on) }
            }
        }, Handler(Looper.getMainLooper()))
        return true
    }

    /** A light symbol on a dark disc, like an app icon. */
    fun icon(context: Context): Drawable = LayerDrawable(arrayOf(
        GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.rgb(38, 46, 50)) },
        InsetDrawable(context.getDrawable(picture), 0.27f),
    ))

    companion object {
        const val PREFIX = "action:"
        fun of(id: String) = entries.find { it.id == id }
    }
}

/** A shortcut another app handed over, such as one chat or one playlist. */
class Shortcut(val label: String, private val uri: String, private val icon: String?) {
    /** Null if it can't be used. Shortcuts come from other apps, or a backup file, so they aren't trusted. */
    fun intent(context: Context): Intent? {
        val intent = runCatching { Intent.parseUri(uri, Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return null
        intent.selector = null
        intent.clipData = null
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        val to = intent.resolveActivityInfo(context.packageManager, 0) ?: return null
        // Another app must not get at the parts of this one that are closed to it, by way of this one.
        if (to.packageName == context.packageName || !to.exported) return null
        intent.component = ComponentName(to.packageName, to.name)
        return intent
    }

    fun icon(context: Context): Drawable? = icon?.let {
        runCatching {
            val bytes = Base64.decode(it, Base64.NO_WRAP)
            BitmapDrawable(context.resources, BitmapFactory.decodeByteArray(bytes, 0, bytes.size)!!)
        }.getOrNull()
    } ?: intent(context)?.component?.let { runCatching { context.packageManager.getActivityIcon(it) }.getOrNull() }

    fun save(): String = JSONObject().put("label", label).put("intent", uri).putOpt("icon", icon).toString()

    companion object {
        const val PREFIX = "shortcut:"

        fun read(saved: String): Shortcut? = runCatching {
            JSONObject(saved).let { Shortcut(it.getString("label"), it.getString("intent"), it.optString("icon").ifEmpty { null }) }
        }.getOrNull()

        /** From what an app's own shortcut screen returns. Null if it only works for the phone's launcher. */
        @Suppress("DEPRECATION") // Still how apps hand shortcuts to anything but the launcher.
        fun from(context: Context, result: Intent): Shortcut? = runCatching {
            val intent = result.getParcelableExtra<Intent>(Intent.EXTRA_SHORTCUT_INTENT) ?: return null
            val label = result.getStringExtra(Intent.EXTRA_SHORTCUT_NAME)?.takeIf { it.isNotBlank() } ?: return null
            val icon = result.getParcelableExtra<Bitmap>(Intent.EXTRA_SHORTCUT_ICON)?.let { BitmapDrawable(context.resources, it) }
                ?: result.getParcelableExtra<Intent.ShortcutIconResource>(Intent.EXTRA_SHORTCUT_ICON_RESOURCE)?.let { r ->
                    val from = context.packageManager.getResourcesForApplication(r.packageName)
                    from.getDrawable(from.getIdentifier(r.resourceName, null, null), null)
                }
            Shortcut(label, intent.toUri(Intent.URI_INTENT_SCHEME), icon?.let(::encode)).takeIf { it.intent(context) != null }
        }.getOrNull()

        private fun encode(d: Drawable): String {
            val b = Bitmap.createBitmap(ICON, ICON, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, ICON, ICON)
            d.draw(Canvas(b))
            return Base64.encodeToString(ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(), Base64.NO_WRAP)
        }

        private const val ICON = 192
    }
}
