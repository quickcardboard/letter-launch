package com.quickcardboard.letterlaunch

import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SetupTest {
    private fun all(v: View): List<TextView> =
        if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else listOfNotNull(v as? TextView)

    @Test fun `settings lead to the steps, and the steps to Android's settings`() {
        val main = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        fun press(a: android.app.Activity, id: Int) = all(a.window.decorView).first { it is Button && it.text == a.getString(id) }.performClick()
        assertEquals("DRWN", main.applicationInfo.loadLabel(main.packageManager).toString())
        assertEquals(listOf("DRWN", "A widget for any launcher"), all(main.window.decorView).take(2).map { it.text.toString() })
        press(main, R.string.setup_start)
        assertEquals(SetupActivity::class.java.name, shadowOf(main).nextStartedActivity.component!!.className)

        val setup = Robolectric.buildActivity(SetupActivity::class.java).setup().get()
        assertEquals(2, all(setup.window.decorView).count { it.text == setup.getString(R.string.setup_todo) })
        assertTrue(all(setup.window.decorView).none { "%1" in it.text })
        press(setup, R.string.setup_open)
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(setup).nextStartedActivity.action)
        press(setup, R.string.setup_app_info)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(setup).nextStartedActivity.action)
    }
}
