package com.quickcardboard.letterlaunch

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Everything set up or learned, as one readable file. The wallpaper itself isn't in it. */
object Backup {
    const val FILE = "drwn-backup.json"
    const val MAX_BYTES = 8_000_000

    fun write(settings: SharedPreferences, usage: SharedPreferences): String = JSONObject()
        .put("format", "drwn").put("version", 1)
        .put("settings", JSONObject(settings.all.filterKeys { it != Store.WALLPAPER_ID }))
        .put("usage", JSONObject(usage.all)).toString()

    /** Replaces everything, but only once the whole file turned out to be fine. False if it isn't. */
    fun read(text: String, settings: SharedPreferences, usage: SharedPreferences): Boolean {
        val (new, uses) = runCatching {
            val all = JSONObject(text)
            require(all.getString("format") == "drwn" && all.getInt("version") == 1)
            all.getJSONObject("settings").let { s -> s.keys().asSequence().associateWith { checked(it, s.get(it)) } } to
                all.getJSONObject("usage").let { u -> u.keys().asSequence().associateWith { use(u.getString(it)) } }
        }.getOrNull() ?: return false
        put(settings, new.filterValues { it != null })
        put(usage, uses)
        return true
    }

    private fun put(prefs: SharedPreferences, all: Map<String, Any?>) = prefs.edit().clear().apply {
        for ((key, value) in all) when (value) {
            is String -> putString(key, value)
            is Int -> putInt(key, value)
            is Boolean -> putBoolean(key, value)
        }
    }.apply()

    private fun use(value: String) = value.also {
        val (count, at) = it.split(" ")
        require(count.toFloat().isFinite() && at.toLong() > 0)
    }

    /** Null for things this version doesn't know. Throws if a known one is broken. */
    private fun checked(key: String, value: Any): Any? = when (key.substringBefore('/', "")) {
        "app", "name", "instead", "nick" -> value as String
        "hidden" -> value as Boolean
        "shortcut" -> (value as String).also { requireNotNull(Shortcut.read(it)) }
        "ink", "learned" -> (value as String).also(::drawings)
        "look" -> number(value)
        else -> when (key) {
            "outline", "clockDate" -> value as Boolean
            "icons", "pack", "clock" -> value as String
            "wait", "palette", "iconPalette", "circle", "clockColor" -> number(value)
            else -> null
        }
    }

    private fun number(value: Any) = if (value is Boolean) value else value as Int

    private fun drawings(value: String) {
        val all = JSONArray(value)
        for (i in 0 until all.length()) all.getJSONArray(i).let { a ->
            require(a.length() in Recognizer.N * 4..Recognizer.N * 4 + 1)
            for (k in 0 until a.length()) require(a.getDouble(k).let { it.isFinite() && it in -100.0..100.0 })
        }
    }
}
