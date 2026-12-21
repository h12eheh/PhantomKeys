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
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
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
        advance(1)
        val monitor=ReflectionHelpers.getField<Monitor>(a,"monitor")
        for((x,y) in listOf(.1f to .3f,.8f to .3f,.63f to .5f,.16f to .5f))
            monitor.onAnchor!!.invoke(monitor.board.add(x,y))
        fun press(code:Int)=a.dispatchKeyEvent(android.view.KeyEvent(android.os.SystemClock.uptimeMillis(),android.os.SystemClock.uptimeMillis(),0,code,0))
        press(62)
        button("Start training").performClick()
        advance(1)
        assertTrue(views.joinToString { it.text }, views.any { it.text.contains("Hover") })
        advance(12)
        press(29)
        advance(1)
        assertTrue(views.joinToString { it.text }, views.any { it.text.contains("Next  B") })
        button("Stop").performClick()
        assertTrue(views.joinToString { it.text }, views.any { it.text.contains("frames with both hands") })
        assertTrue(button("Export ZIP").isEnabled)
        button("Export ZIP").performClick()
        val intent = shadowOf(a).nextStartedActivity
        assertEquals("application/zip",intent.type)
        assertTrue(intent.getStringExtra(android.content.Intent.EXTRA_TITLE)!!.startsWith("SIMULATED"))
        controller.pause().stop().destroy()
    }
}
