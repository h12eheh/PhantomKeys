package dev.phantomkeys

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.*

data class Cue(val label: String, val seconds: Int, val expected: String? = null, val beats: Boolean = false)
val drills = linkedMapOf(
    "Baseline" to listOf(Cue("Rest both hands",10,""),Cue("Hover and move • no taps",10,"")),
    "Index letters" to listOf("qwertyuiop","asdfghjkl","zxcvbnm","bookkeeper").map {
        Cue("Index only • Type once",20,it)
    },
    "Thumb spaces" to listOf("left","right").map { Cue("$it thumb",5,beats=true) },
    "Ten fingers" to listOf("left","right").flatMap { side -> fingers.map {
        Cue("$side $it",5,beats=true)
    }},
    "Home row" to listOf(Cue("Type once",15,"asdf jkl"),Cue("Type once",15,"fall ask dad")),
    "Alphabet" to listOf(Cue("Type once",40,"abcdefghijklmnopqrstuvwxyz")),
    "Sentences" to listOf(Cue("Type slowly",25,"can you read this"),Cue("Type quickly",15,"can you read this")),
    "Free typing" to listOf(Cue("Use sample words only",45))
)
data class Interval(val start: Long, val end: Long, val cue: Cue)
data class Sample(val frame: Frame, val analysis: Analysis, val interval: Interval)

fun distance(a: String, b: String): Int {
    val d = IntArray(b.length+1) { it }
    a.forEachIndexed { i,c ->
        var diag = d[0]
        d[0] = i+1
        b.forEachIndexed { j,v ->
            val old = d[j+1]
            d[j+1] = minOf(d[j]+1,old+1,diag + if(c==v) 0 else 1)
            diag = old
        }
    }
    return d.last()
}

class Session(val mode: String, val layout: Layout, val start: Long, val calibration: Calibration? = null) {
    val schedule = buildList {
        var at = 0L
        for (cue in drills.getValue(mode)) {
            add(Interval(at, at+3000, Cue("Prepare • " + cue.label,3)))
            at += 3000
            val end = at + cue.seconds*1000
            add(Interval(at,end,cue))
            at = end
        }
    }
    val duration = schedule.last().end
    val samples = mutableListOf<Sample>()
    val raw = StringBuilder()
    private var detector = Detector(layout)
    var active: Interval? = null
        private set

    fun accept(frame: Frame): Sample? {
        val elapsed = frame.ms - start
        val interval = schedule.firstOrNull { elapsed >= it.start && elapsed < it.end } ?: return null
        if (active != interval) {
            raw.clear()
            detector = Detector(layout)
            active = interval
        }
        val f = frame.copy(ms=elapsed)
        val result = detector.process(f)
        result.taps.forEach { it.candidates.firstOrNull()?.let(raw::append) }
        return Sample(f,result,interval).also(samples::add)
    }

    fun export(output: OutputStream, device: String, api: Int, elapsed: Long) {
        ZipOutputStream(output.buffered()).use { zip ->
            val writer = zip.bufferedWriter()
            fun row(vararg cells: Any?) {
                writer.appendLine(cells.joinToString(",") { it?.toString().orEmpty() })
            }
            fun file(name: String, body: () -> Unit) {
                zip.putNextEntry(ZipEntry(name))
                body()
                writer.flush()
                zip.closeEntry()
            }
            file("session.json") {
                val model = device.replace(Regex("[^A-Za-z0-9 ._-]"),"_")
                writer.appendLine("""{"schema":1,"app":"0.2.0","model":"$model","api":$api,"mode":"$mode","elapsed_ms":$elapsed,"planned_ms":$duration,"camera":"rear","engine":"index-v2","threshold":0.32,"mediapipe":"0.10.21","frames":${samples.size}}""")
            }
            file("calibration.json") {
                writer.appendLine("""{"slope":${layout.slope},"method":"${calibration?.method ?: "fixture"}","frames_by_hand_count":${calibration?.counts ?: emptyList<Int>()},"home_g_x":${layout.x},"home_y":${layout.y},"pitch_px":${layout.pitch}}""")
            }
            file("frames.csv") {
                row("ms","sensor_ns","width","height","rotation","hands","inference_ms","thermal_status","cue_start_ms")
                for ((f,_,step) in samples) row(f.ms,f.sensorNs,f.width,f.height,f.rotation,f.hands.size,f.inferenceMs,f.thermal,step.start)
            }
            file("landmarks.csv") {
                row("ms","slot","model_label","label_score","id","x","y","z")
                for ((f) in samples) f.hands.forEachIndexed { slot,h ->
                    h.points.forEachIndexed { id,p -> row(f.ms,slot,h.label,h.score,id,p.x,p.y,p.z) }
                }
            }
            file("motion.csv") {
                row("ms","side","finger","depth","speed","acceleration","distal_angle_deg")
                for ((f,a) in samples) for(m in a.motion)
                    row(f.ms,m.side,m.finger,m.depth,m.speed,m.acceleration,m.bend)
            }
            file("taps.csv") {
                row("peak_ms","confirmed_ms","side","finger","excursion","key","second","third")
                for ((f,a) in samples) for(t in a.taps) {
                    fun key(i: Int) = t.candidates.getOrNull(i)?.let { if(it==' ') "SPACE" else it.toString() }
                    row(t.ms,f.ms,t.side,t.finger,t.excursion,key(0),key(1),key(2))
                }
            }
            file("trials.csv") {
                row("start_ms","end_ms","cue","target","planned_beats","frames","taps","raw","cer","raw_wpm","complete")
                for(step in schedule.filter { it.start < elapsed }) {
                    val data = samples.filter { it.interval == step }
                    val taps = data.flatMap { it.analysis.taps }
                    val typed = taps.mapNotNull { it.candidates.firstOrNull() }.joinToString("")
                    val target = step.cue.expected
                    val complete = elapsed >= step.end
                    val cer = if (complete && !target.isNullOrEmpty()) distance(target,typed).toFloat()/target.length else null
                    val wpm = if(complete) typed.length * 12f / step.cue.seconds else null
                    row(step.start,step.end,step.cue.label,target,if(step.cue.beats) 5 else null,data.size,taps.size,typed,cer,wpm,complete)
                }
            }
        }
    }
}
