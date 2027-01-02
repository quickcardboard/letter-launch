package com.quickcardboard.letterlaunch

import android.annotation.SuppressLint
import android.content.Context
import kotlin.math.pow
import org.json.JSONArray

/** Everything the user has set up, kept in private preferences. Use from the main thread. */
class Store private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("letterlaunch", Context.MODE_PRIVATE)
    private val usage = context.getSharedPreferences("usage", Context.MODE_PRIVATE)
    private var cached: Recognizer? = null
    private var cachedJoined: Recognizer? = null

    /** For letters drawn in separate strokes. */
    val recognizer: Recognizer
        get() = cached ?: Recognizer(builtIn(R.raw.letters) + samples()).also { cached = it }

    /** For letters drawn without lifting. */
    val joinedRecognizer: Recognizer
        get() = cachedJoined ?: Recognizer(
            // A letter taught in two strokes still has much the same shape in one.
            builtIn(R.raw.joined) + samples().map { Template(it.key, it.points, personal = it.personal) },
            Search.JOINED_SHORTLIST,
        ).also { cachedJoined = it }

    private fun builtIn(id: Int) = Recognizer.readLetters(context.resources.openRawResource(id))

    var showOutline: Boolean
        get() = prefs.getBoolean("outline", false)
        set(value) = prefs.edit().putBoolean("outline", value).apply()

    /** How apps look in the ring. */
    var iconStyle: IconStyle
        get() = IconStyle.entries.find { it.name == prefs.getString("icons", null) } ?: IconStyle.ORIGINAL
        set(value) = prefs.edit().putString("icons", value.name).apply()

    /** The colours of the wallpaper last set from here. */
    var palette: Palette
        get() = Palette.ALL.getOrElse(prefs.getInt("palette", 0)) { Palette.ALL[0] }
        set(value) = prefs.edit().putInt("palette", Palette.ALL.indexOf(value)).apply()

    /** How long to wait after a stroke before opening the top app. 0 means letters are joined in one stroke. */
    var waitMs: Int
        get() = prefs.getInt("wait", 0)
        set(value) = prefs.edit().putInt("wait", value).apply()

    /** Key to app component, for everything assigned by hand. */
    fun assigned(): Map<String, String> = prefs.all.filterKeys { it.startsWith("app/") }
        .map { it.key.removePrefix("app/") to it.value as String }.toMap()

    /** Opens of [app], halving every [HALF_LIFE_DAYS] so that old habits fade. */
    fun uses(app: String): Float {
        val (count, at) = usage.getString(app, null)?.split(" ") ?: return 0f
        val days = (System.currentTimeMillis() - at.toLong()).coerceAtLeast(0) / 86_400_000f
        return count.toFloat() * 0.5f.pow(days / HALF_LIFE_DAYS)
    }

    fun countUse(app: String) =
        usage.edit().putString(app, "${uses(app) + 1} ${System.currentTimeMillis()}").apply()

    /** Takes back one use, for an app that opened by mistake. */
    fun uncountUse(app: String) =
        usage.edit().putString(app, "${(uses(app) - 1).coerceAtLeast(0f)} ${System.currentTimeMillis()}").apply()

    /** Flattened ComponentName assigned to [key]. */
    fun appFor(key: String): String? = prefs.getString("app/$key", null)

    fun assign(key: String, app: String?) =
        prefs.edit().apply { if (app == null) remove("app/$key") else putString("app/$key", app) }.apply()

    fun customKeys(): List<String> = prefs.all.keys.filter { it.startsWith("name/") }
        .map { it.removePrefix("name/") }.sortedBy { label(it).lowercase() }

    fun label(key: String): String = Keys.letterOf(key)?.toString() ?: when (key) {
        Keys.SWIPE_UP -> context.getString(R.string.swipe_up)
        Keys.SWIPE_DOWN -> context.getString(R.string.swipe_down)
        Keys.SWIPE_LEFT -> context.getString(R.string.swipe_left)
        Keys.SWIPE_RIGHT -> context.getString(R.string.swipe_right)
        else -> prefs.getString("name/$key", null) ?: "?"
    }

    fun rename(key: String, name: String) = prefs.edit().putString("name/$key", name).apply()

    fun hasSamples(key: String) = prefs.contains("ink/$key")

    /** Each drawing is its normalized points followed by its stroke count. */
    fun teach(key: String, drawings: List<FloatArray>) {
        val all = JSONArray(prefs.getString("ink/$key", "[]"))
        drawings.forEach { d -> all.put(JSONArray().also { a -> d.forEach { a.put(it.toDouble()) } }) }
        prefs.edit().putString("ink/$key", all.toString()).apply()
        cached = null
        cachedJoined = null
    }

    fun forgetSamples(key: String) {
        prefs.edit().remove("ink/$key").apply()
        cached = null
        cachedJoined = null
    }

    fun delete(key: String) {
        prefs.edit().remove("ink/$key").remove("name/$key").remove("app/$key").apply()
        cached = null
        cachedJoined = null
    }

    /**
     * The user picked [component] although [shown], which has the same first letter, came first. True the
     * second time in a row: once can be an exception, twice is a habit.
     */
    fun pickedAgain(component: String, shown: String): Boolean {
        val again = prefs.getString("instead/$shown", null) == component
        prefs.edit().apply { if (again) remove("instead/$shown") else putString("instead/$shown", component) }.apply()
        return again
    }

    /** [shown] came first and that was right. */
    fun accepted(shown: String) = prefs.edit().remove("instead/$shown").apply()

    /** Remembers a drawing, normalized and followed by its stroke count, as meaning [component]. */
    fun learn(component: String, drawing: FloatArray) {
        unlearn(component, drawing)
        val old = JSONArray(prefs.getString("learned/$component", "[]"))
        val all = JSONArray()
        for (i in maxOf(0, old.length() - KEEP + 1) until old.length()) all.put(old.get(i))
        all.put(JSONArray().also { a -> drawing.forEach { a.put(it.toDouble()) } })
        prefs.edit().putString("learned/$component", all.toString()).apply()
        cached = null
        cachedJoined = null
    }

    /** The latest choice counts, so drawings like this one no longer mean any other app. */
    private fun unlearn(component: String, drawing: FloatArray) {
        val edit = prefs.edit()
        for ((key, value) in prefs.all) {
            if (!key.startsWith("learned/") || key == "learned/$component") continue
            val all = JSONArray(value as String)
            val kept = JSONArray()
            for (i in 0 until all.length()) {
                val a = all.getJSONArray(i)
                val other = FloatArray(a.length()) { a.getDouble(it).toFloat() }
                if (Recognizer.distance(other, drawing) > SAME_DRAWING) kept.put(a)
            }
            if (kept.length() == 0) edit.remove(key) else if (kept.length() < all.length()) edit.putString(key, kept.toString())
        }
        edit.apply()
    }

    fun hasLearned() = prefs.all.keys.any { it.startsWith("learned/") }

    fun forgetLearned() {
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith("learned/") }.forEach(::remove) }.apply()
        cached = null
        cachedJoined = null
    }

    private fun samples(): List<Template> = prefs.all.keys.filter { it.startsWith("ink/") || it.startsWith("learned/") }.flatMap { k ->
        val learned = k.startsWith("learned/")
        val key = if (learned) Keys.app(k.removePrefix("learned/")) else k.removePrefix("ink/")
        val all = JSONArray(prefs.getString(k, "[]"))
        List(all.length()) { i ->
            val a = all.getJSONArray(i)
            val points = Recognizer.N * 4
            // Samples saved by the first version have no stroke count.
            Template(key, FloatArray(points) { a.getDouble(it).toFloat() },
                strokes = a.optInt(points), personal = !learned)
        }
    }

    companion object {
        private const val HALF_LIFE_DAYS = 30f
        /** Learned drawings per app; older ones make way as handwriting changes. */
        private const val KEEP = 5
        private const val SAME_DRAWING = 0.1f
        @SuppressLint("StaticFieldLeak") // Holds the application context.
        private var instance: Store? = null
        fun get(context: Context) = instance ?: Store(context.applicationContext).also { instance = it }
    }
}
