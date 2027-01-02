package com.quickcardboard.letterlaunch

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** Icons from an icon pack made for launchers. Apps it doesn't cover keep their own. */
class IconPack private constructor(private val name: String, private val resources: Resources, private val icons: Map<String, String>) {
    fun icon(component: String): Drawable? = icons[component]?.let { drawable ->
        @Suppress("DiscouragedApi") // The names are only known from the pack.
        val id = resources.getIdentifier(drawable, "drawable", name)
        if (id == 0) null else runCatching { resources.getDrawable(id, null) }.getOrNull()
    }

    companion object {
        private val MARKS = listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME")
        private var last: Pair<String, IconPack?>? = null

        /** Package and name of each pack on the phone. */
        fun installed(context: Context): List<Pair<String, String>> {
            val pm = context.packageManager
            return MARKS.flatMap { pm.queryIntentActivities(Intent(it), 0) }.map { it.activityInfo.packageName }.distinct()
                .map { it to pm.getApplicationLabel(pm.getApplicationInfo(it, 0)).toString() }.sortedBy { it.second.lowercase() }
        }

        /** Changes when the pack is updated; empty if it isn't there. */
        fun version(context: Context, name: String) =
            runCatching { "$name ${context.packageManager.getPackageInfo(name, 0).longVersionCode}" }.getOrDefault("")

        /** Reading a pack takes a moment, so the last one is kept. */
        @Synchronized fun get(context: Context, name: String): IconPack? {
            val version = version(context, name)
            last?.takeIf { it.first == version }?.let { return it.second }
            val pack = if (version.isEmpty()) null else runCatching { read(context, name) }.getOrNull()
            last = version to pack
            return pack
        }

        private fun read(context: Context, name: String): IconPack {
            val resources = context.packageManager.getResourcesForApplication(name)
            @Suppress("DiscouragedApi") val id = resources.getIdentifier("appfilter", "xml", name)
            val icons = if (id != 0) resources.getXml(id).use(::parse) else resources.assets.open("appfilter.xml").use {
                parse(XmlPullParserFactory.newInstance().newPullParser().apply { setInput(it, null) })
            }
            return IconPack(name, resources, icons)
        }

        fun parse(xml: XmlPullParser): Map<String, String> {
            val icons = HashMap<String, String>()
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG || xml.name != "item") continue
                val drawable = xml.getAttributeValue(null, "drawable") ?: continue
                val component = xml.getAttributeValue(null, "component") ?: continue
                val app = ComponentName.unflattenFromString(component.substringAfter('{').substringBefore('}')) ?: continue
                icons.putIfAbsent(app.flattenToString(), drawable)
            }
            return icons
        }
    }
}
