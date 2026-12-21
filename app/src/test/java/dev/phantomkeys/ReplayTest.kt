package dev.phantomkeys

import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.*
import org.junit.Test

/** Rebuild frames from exported values only, including frames with no hands. */
private class Replay(private val zip: ZipFile) {
    fun read(name: String): List<String> {
        val entry = requireNotNull(zip.getEntry(name))
        require(entry.size in 0..32_000_000)
        return zip.getInputStream(entry).bufferedReader().use { it.readLines() }
    }

    fun run(threshold: Float): List<String> {
        val calibration = read("calibration.json").single()
        fun value(key: String) = calibration.substringAfter("\"$key\":").substringBefore(',').substringBefore('}').toFloat()
        val board = Layout(value("home_g_x"),value("home_y"),value("pitch_px"),value("slope"))
        val landmarks = read("landmarks.csv").drop(1).groupBy { it.substringBefore(',').toLong() }
        val taps = mutableListOf<String>()
        var engine = Detector(board,threshold)
        var cue = ""
        for (line in read("frames.csv").drop(1)) {
            val v = line.split(',')
            val ms = v[0].toLong()
            if (v[8] != cue) {
                cue = v[8]
                engine = Detector(board,threshold)
            }
            val points = landmarks[ms].orEmpty()
            require(points.size == v[5].toInt()*21)
            val hands = points.chunked(21).mapIndexed { slot, rows ->
                val first = rows.first().split(',')
                Hand(rows.mapIndexed { i,row ->
                    val p = row.split(',')
                    require(p[1].toInt()==slot && p[4].toInt()==i)
                    Point(p[5].toFloat(),p[6].toFloat(),p[7].toFloat())
                },first[2],first[3].toFloat())
            }
            val frame = Frame(ms,v[2].toInt(),v[3].toInt(),hands,v[6].toFloat(),
                v[7].toInt(),v[1].toLong(),v[4].toInt())
            for (tap in engine.process(frame).taps) {
                val keys = (0..2).map { i ->
                    tap.candidates.getOrNull(i)?.let { if (it==' ') "SPACE" else it.toString() }.orEmpty()
                }
                taps += (listOf(tap.ms,ms,tap.side,tap.finger,tap.excursion)+keys).joinToString(",")
            }
        }
        return taps
    }
}

class ReplayTest {
    @Test fun replay() {
        val external = System.getenv("PHANTOM_SESSION")
        val file = if (external != null) File(external) else File.createTempFile("fixture",".zip")
        try {
            if (external == null) {
                val s = Session("Baseline",Layout(300f,180f,40f),0)
                for ((i,z) in listOf(0f,.04f,0f,null,0f,.035f,0f).withIndex()) {
                    val hands = if(z==null) emptyList() else listOf(Hand(List(21) {
                        Point(.4f,.375f,if (it == 8) z else 0f)
                    },"Fixture",1f))
                    s.accept(Frame(3000L+i*50,640,480,hands,12f,0,i.toLong(),0))
                }
                s.export(file.outputStream(),"SIMULATED",30,4000)
            }
            ZipFile(file).use {
                val replay = Replay(it)
                val expected = replay.read("taps.csv").drop(1)
                val actual = replay.run(.32f)
                assertTrue("Replayed taps differ from export",expected == actual)
                if (external == null) assertEquals(2,actual.size)
                for (threshold in listOf(.2f,.32f,.5f)) {
                    println("Threshold $threshold • ${replay.run(threshold).size} candidate taps")
                }
            }
        } finally {
            if(external == null) file.delete()
        }
    }
}
