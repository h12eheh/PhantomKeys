package dev.phantomkeys

import org.junit.Assert.*
import org.junit.Test

class IndexTest {
    private val board = Layout(300f,180f,40f,.18f)

    private fun taps(key: Key, side: Int, ids: Set<Int>, depth: Float=.04f, sweep: Float=0f): List<Tap> {
        val detector = Detector(board)
        return (0..2).flatMap { step ->
            val hands = (0..1).map { slot ->
                Hand(List(21) { id ->
                    if (slot==side && id in ids)
                        Point((key.x+step*sweep)/640f,key.y/480f,if(step==1) depth else 0f)
                    else Point(if(slot==0) .25f else .75f,.5f,0f)
                },"Synthetic",1f)
            }
            detector.process(Frame(50L*step,640,480,hands,0f,0,0,0)).taps
        }
    }

    @Test fun everyLetterFromEitherIndex() {
        for (side in 0..1) for (key in board.keys.dropLast(1)) {
            val tap = taps(key.copy(x=key.x+4,y=key.y-4),side,setOf(8)).single()
            assertEquals(key.letter,tap.candidates.first())
            assertFalse(' ' in tap.candidates)
            assertEquals(if(side==0) "left" else "right",tap.side)
        }
    }

    @Test fun thumbsOnlySpace() {
        for (side in 0..1) {
            assertEquals(listOf(' '),taps(board.keys.first(),side,setOf(4)).single().candidates)
            assertTrue(taps(board.keys.last(),side,setOf(8)).isEmpty())
        }
    }

    @Test fun rejectNoiseOtherFingersSweepsAndSharedMotion() {
        val key = board.keys[12]
        for(id in listOf(12,16,20)) assertTrue(taps(key,0,setOf(id)).isEmpty())
        assertTrue(taps(key,0,setOf(8),.008f).isEmpty())
        assertTrue(taps(key,0,setOf(8),sweep=50f).isEmpty())
        assertTrue(taps(key,0,setOf(4,8,12,16,20)).isEmpty())
    }
}
