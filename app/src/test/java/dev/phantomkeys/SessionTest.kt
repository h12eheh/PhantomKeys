package dev.phantomkeys

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class SessionTest {
    @Test fun fiveCompleteRounds() {
        val s = Session("K",100)
        repeat(15) { s.advance(s.active.start+s.active.stage.duration) }
        assertTrue(s.complete)
        assertEquals(27600L,s.active.end)
        assertEquals(5,s.windows.count { it.stage == Stage.CLICK })
    }

    @Test fun delayedFramesAndGaps() {
        val s = Session("K",100)
        s.advance(2700)
        val h = Hand(List(21) { Point(.3f,.5f,.1f) },"Left",.9f)
        s.accept(Frame(2699,640,480,listOf(h,h),5f,0,10,0))
        s.accept(Frame(2700,640,480,emptyList(),5f,0,11,0))
        s.advance(3900)
        s.active.end = 4100
        val bytes = ByteArrayOutputStream()
        s.export(bytes,"SIMULATED",30)
        ZipInputStream(bytes.toByteArray().inputStream()).use {
            assertEquals("cues.csv",it.nextEntry.name)
            assertTrue(it.readBytes().decodeToString().contains("K,1,CLICK,2600,3800,1,0"))
            assertEquals("motion.csv",it.nextEntry.name)
            val rows=it.readBytes().decodeToString().trim().lines()
            assertEquals(44,rows.size)
            assertTrue(rows[42].contains("K,1,BEFORE,2"))
            assertTrue(rows.last().contains("K,1,CLICK,0"))
            assertTrue(rows.all { row -> row.split(',').size == 17 })
        }
    }
}
