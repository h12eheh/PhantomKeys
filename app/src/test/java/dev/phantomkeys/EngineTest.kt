package dev.phantomkeys

import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Test

class EngineTest {
    private val board = Layout(300f,180f,40f)
    private fun frame(ms: Long, z: Float = 0f): Frame {
        val hands = listOf(-1,1).map { side ->
            val points = List(21) { id ->
                val x = 320 + side * ((id+3)/4*40-20)
                Point(x/640f,180/480f,if (side<0 && id==8) z else 0f)
            }
            Hand(points,"Fixture",1f)
        }
        return Frame(ms,640,480,hands,12f,0,ms*1000000,0)
    }

    @Test fun calibrationNeverBlocksLiveFrames() {
        assertNull(calibrate(emptyList()))
        val empty = frame(0).copy(hands=emptyList())
        val one = frame(0).copy(hands=frame(0).hands.take(1))
        assertEquals("default",calibrate(listOf(empty,one))!!.method)
        val crowded = frame(0).copy(hands=List(2) { frame(0).hands.first() })
        val approx = calibrate(listOf(empty,one,crowded))!!
        assertEquals("approximate",approx.method)
        assertEquals(listOf(1,1,1),approx.counts)
        assertEquals(board,calibrate(List(4) { frame(0) })!!.board)
    }

    @Test fun fitAndMap() {
        assertEquals(board,Layout.fit(frame(0)))
        assertNull(Layout.fit(frame(0).copy(hands=emptyList())))
        assertEquals('f',board.candidates(260f,180f).first())
        assertEquals(' ',board.candidates(300f,260f).first())
        assertTrue(board.candidates(5f,0f).isEmpty())
    }

    @Test fun stationaryHands() {
        val d = Detector(board)
        repeat(150) {
            val result = d.process(frame(it*33L))
            assertTrue(result.taps.isEmpty())
            assertEquals(10,result.motion.size)
        }
    }

    @Test fun reboundAndDebounce() {
        val d = Detector(board)
        val taps = listOf(0f,.04f,0f,.04f,0f,0f,0f,.04f,0f)
            .flatMapIndexed { i,v -> d.process(frame(33L*i,v)).taps }
        assertEquals(listOf(33L,231L),taps.map { it.ms })
        assertEquals("index",taps.first().finger)
        assertEquals('f',taps.first().candidates.first())
    }

    @Test fun gapsAndTrackingLossResetDetection() {
        val d = Detector(board)
        d.process(frame(0))
        d.process(frame(30,.05f))
        assertTrue(d.process(frame(600)).taps.isEmpty())
        d.process(frame(650,.05f))
        d.process(frame(680).copy(hands=emptyList()))
        assertTrue(d.process(frame(710)).taps.isEmpty())
    }

    @Test fun intervalBoundaries() {
        val s = Session("Ten fingers",board,100)
        assertNull(s.accept(frame(99)))
        assertEquals("left thumb",s.accept(frame(3100))!!.interval.cue.label)
        assertEquals(10,s.schedule.count { it.cue.beats })
        assertNull(s.accept(frame(80100)))
    }

    @Test fun characterErrors() {
        assertEquals(1,distance("key","jey"))
        assertEquals(2,distance("","hi"))
        assertEquals(1,distance("abc","ac"))
    }

    @Test fun zipRoundTrip() {
        val s = Session("Home row",board,0)
        s.accept(frame(3000))
        s.accept(frame(3033,.04f))
        s.accept(frame(3066))
        s.accept(frame(3099).copy(hands=emptyList()))
        val bytes = ByteArrayOutputStream()
        s.export(bytes,"SIMULATED",30,3200)
        val files = mutableMapOf<String,String>()
        ZipInputStream(bytes.toByteArray().inputStream()).use { zip ->
            while(true) {
                val name = zip.nextEntry?.name ?: break
                files[name] = zip.readBytes().decodeToString()
            }
        }
        assertEquals(7,files.size)
        assertTrue(files.getValue("taps.csv").contains("3033,3066,left,index"))
        assertTrue(files.getValue("trials.csv").contains(",4,1,f,,,false"))
        assertEquals(126,files.getValue("landmarks.csv").trim().lines().size-1)
        assertEquals(4,files.getValue("frames.csv").trim().lines().size-1)
        assertTrue(files.getValue("session.json").contains("SIMULATED"))
    }
}
