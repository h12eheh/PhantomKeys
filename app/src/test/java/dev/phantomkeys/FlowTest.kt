package dev.phantomkeys

import android.os.Build
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[30], qualifiers="land")
class FlowTest {
    private fun texts(v: View): List<TextView> = when(v) {
        is TextView -> listOf(v)
        is ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
        else -> emptyList()
    }

    @Test fun guidedSessionAndExportPicker() {
        ReflectionHelpers.setStaticField(Build::class.java,"SUPPORTED_ABIS",arrayOf("x86_64"))
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = controller.get()
        val views = texts(a.window.decorView)
        fun button(label: String) = views.first { it.text.toString() == label }
        fun advance(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(seconds,TimeUnit.SECONDS)
        assertFalse(button("Export ZIP").isEnabled)
        button("Calibrate & start").performClick()
        advance(10)
        assertTrue(views.any { it.text.contains("Rest both hands") })
        advance(13)
        assertTrue(views.any { it.text.contains("Hover and move") })
        advance(10)
        assertTrue(views.any { it.text.contains("100% both hands") })
        assertTrue(button("Export ZIP").isEnabled)
        button("Export ZIP").performClick()
        val intent = shadowOf(a).nextStartedActivity
        assertEquals("application/zip",intent.type)
        assertTrue(intent.getStringExtra(android.content.Intent.EXTRA_TITLE)!!.startsWith("SIMULATED"))
        controller.pause().stop().destroy()
    }
}
