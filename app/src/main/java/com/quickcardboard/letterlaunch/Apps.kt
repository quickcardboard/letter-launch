package com.quickcardboard.letterlaunch

import android.app.Activity
import android.app.AlertDialog
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

object Apps {
    /** An app's id is its component, followed by the number of its profile if that isn't the user's own. */
    private class Id(val component: ComponentName, val profile: UserHandle?)

    private fun parse(context: Context, id: String): Id? {
        val component = ComponentName.unflattenFromString(id.substringBefore(PROFILE)) ?: return null
        if (PROFILE !in id) return Id(component, null)
        val profile = id.substringAfter(PROFILE).toLongOrNull()?.let(context.getSystemService(UserManager::class.java)::getUserForSerialNumber)
        return profile?.let { Id(component, it) }
    }

    private fun work(context: Context, id: Id) = context.getSystemService(LauncherApps::class.java)
        .getActivityList(id.component.packageName, id.profile).first { it.componentName == id.component }

    /** Null if it isn't there any more. Also knows [Action]s and [Shortcut]s, as do [icon] and [open]. */
    fun label(context: Context, id: String): String? = runCatching {
        Action.of(id)?.let { return context.getString(it.label) }
        if (id.startsWith(Shortcut.PREFIX)) return Store.get(context).shortcut(id)?.label
        val app = parse(context, id)!!
        if (app.profile != null) return context.getString(R.string.work_app, work(context, app).label)
        val pm = context.packageManager
        pm.getActivityInfo(app.component, 0).loadLabel(pm).toString()
    }.getOrNull()

    fun icon(context: Context, id: String): Drawable? = runCatching {
        Action.of(id)?.let { return it.icon(context) }
        if (id.startsWith(Shortcut.PREFIX)) return Store.get(context).shortcut(id)?.icon(context)
        val app = parse(context, id)!!
        val pack = Store.get(context).iconPack.takeIf { it.isNotEmpty() }
            ?.let { IconPack.get(context, it)?.icon(app.component.flattenToString()) }
        when {
            app.profile != null -> pack?.let { context.packageManager.getUserBadgedIcon(it, app.profile) } ?: work(context, app).getBadgedIcon(0)
            else -> pack ?: context.packageManager.getActivityIcon(app.component)
        }
    }.getOrNull()

    /** What a drawing can lead to: apps that aren't hidden, and whatever gestures are [assigned] to. */
    fun forSearch(context: Context, assigned: Collection<String>): List<SearchApp> {
        val store = Store.get(context)
        val shown = all.filterNot { store.isHidden(it.component) }
        val there = shown.mapTo(HashSet()) { it.component }
        return shown + assigned.distinct().filter { it !in there }.mapNotNull { id ->
            val label = all.find { it.component == id }?.label
                ?: label(context, id).takeIf { Action.of(id) != null || id.startsWith(Shortcut.PREFIX) }
            label?.let { SearchApp(it, id, store.uses(id), names = emptyList()) }
        }
    }

    /** Every app that can be opened, as of the last [refresh]. */
    @Volatile var all: List<SearchApp> = emptyList()
        private set

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private const val PROFILE = '#'
    private const val ICONS_READY = 30

    /** Reading every label is slow, so this happens off the main thread. */
    fun refresh(context: Context, done: () -> Unit = {}) {
        val app = context.applicationContext
        val store = Store.get(app)
        worker.execute {
            val pm = app.packageManager
            val opens = recentOpens(app)
            // An app moves to another folder whenever it is updated.
            val versions = HashMap<String, String>()
            all = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map {
                    val name = ComponentName(it.activityInfo.packageName, it.activityInfo.name)
                    versions[name.flattenToString()] = "${it.activityInfo.applicationInfo?.sourceDir} ${Build.TIME}"
                    name to it.loadLabel(pm).toString()
                }
                .distinctBy { it.first }
                .map { (name, label) ->
                    val id = name.flattenToString()
                    SearchApp(label, id, maxOf(store.uses(id), opens[name.packageName] ?: 0f), listOfNotNull(store.nickname(id), label))
                }
                .plus(workApps(app, versions))
                .sortedBy { it.label.lowercase() }
            main.post {
                // So that they are at hand for the ring.
                Icons.prepare(app, versions, all.sortedByDescending { it.uses }.take(ICONS_READY).map { it.component })
                done()
            }
        }
    }

    /** Apps in a work profile, if there is one. */
    private fun workApps(context: Context, versions: HashMap<String, String>): List<SearchApp> = runCatching {
        val users = context.getSystemService(UserManager::class.java)
        val store = Store.get(context)
        users.userProfiles.filter { it != Process.myUserHandle() && !users.isQuietModeEnabled(it) }.flatMap { profile ->
            context.getSystemService(LauncherApps::class.java).getActivityList(null, profile).map {
                val id = it.componentName.flattenToString() + PROFILE + users.getSerialNumberForUser(profile)
                versions[id] = "${it.applicationInfo.sourceDir} ${Build.TIME}"
                val name = it.label.toString()
                SearchApp(context.getString(R.string.work_app, name), id, store.uses(id), listOfNotNull(store.nickname(id), name))
            }
        }
    }.getOrDefault(emptyList())

    fun open(context: Context, id: String): Boolean {
        val done = Action.of(id)?.run(context) ?: start(context, id)
        if (done) Store.get(context).countUse(id)
        return done
    }

    private fun start(context: Context, id: String): Boolean = try {
        if (id.startsWith(Shortcut.PREFIX)) {
            val intent = Store.get(context).shortcut(id)?.intent(context)
            if (intent != null) context.startActivity(intent)
            else Toast.makeText(context, R.string.shortcut_gone, Toast.LENGTH_LONG).show()
            intent != null
        } else {
            val app = parse(context, id)
            when {
                app == null -> false
                app.profile != null -> {
                    context.getSystemService(LauncherApps::class.java).startMainActivity(app.component, app.profile, null, null)
                    true
                }
                else -> {
                    context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app.component)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
                    true
                }
            }
        }
    } catch (_: ActivityNotFoundException) {
        false // Uninstalled a moment ago.
    } catch (_: SecurityException) {
        false
    }

    fun canSeeUsage(context: Context) = context.getSystemService(AppOpsManager::class.java)
        .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) ==
        AppOpsManager.MODE_ALLOWED

    /** Times each package was switched to lately, if the user lets us see. Android keeps a few days. */
    private fun recentOpens(context: Context): Map<String, Float> {
        if (!canSeeUsage(context)) return emptyMap()
        val now = System.currentTimeMillis()
        val events = context.getSystemService(UsageStatsManager::class.java)
            .queryEvents(now - 10 * 86_400_000L, now) ?: return emptyMap()
        val opens = HashMap<String, Float>()
        val event = UsageEvents.Event()
        var last = ""
        while (events.getNextEvent(event)) {
            if (event.eventType != UsageEvents.Event.ACTIVITY_RESUMED || event.packageName == last) continue
            last = event.packageName
            opens.merge(last, 1f, Float::plus)
        }
        return opens
    }

    fun pick(activity: Activity, title: String, onClose: () -> Unit = {}, onPick: (SearchApp) -> Unit) = refresh(activity) {
        if (activity.isDestroyed) return@refresh
        val apps = all
        val adapter = AppAdapter(activity).apply { rows = apps }
        val search = EditText(activity).apply {
            setHint(R.string.search_apps)
            isSingleLine = true
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable) {
                    adapter.rows = apps.filter { it.label.contains(s.trim(), true) }
                }
                override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) = Unit
            })
        }
        val list = ListView(activity).apply { this.adapter = adapter; divider = null }
        val dialog = AlertDialog.Builder(activity).setTitle(title)
            .setView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                val p = activity.dp(20)
                setPadding(p, p / 2, p, 0)
                addView(search)
                addView(list)
            })
            .setNegativeButton(android.R.string.cancel, null)
            .setOnDismissListener { onClose() }.show()
        list.setOnItemClickListener { _, _, i, _ -> onPick(adapter.rows[i]); dialog.dismiss() }
    }
}

class AppAdapter(private val context: Context) : BaseAdapter() {
    var rows: List<SearchApp> = emptyList()
        set(value) { field = value; notifyDataSetChanged() }

    override fun getCount() = rows.size
    override fun getItem(i: Int) = rows[i]
    override fun getItemId(i: Int) = i.toLong()
    override fun getView(i: Int, old: View?, parent: ViewGroup): View {
        val view = old as? LinearLayout ?: LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(4), context.dp(8), context.dp(4), context.dp(8))
            addView(ImageView(context), LinearLayout.LayoutParams(context.dp(40), context.dp(40)))
            addView(TextView(context).apply {
                textSize = 16f
                setPadding(context.dp(16), 0, 0, 0)
            })
        }
        val row = rows[i]
        (view.getChildAt(0) as ImageView).setImageDrawable(Apps.icon(context, row.component))
        (view.getChildAt(1) as TextView).text = row.label
        return view
    }
}

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
