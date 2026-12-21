package dev.phantomkeys

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class Stage(val duration: Long) { BEFORE(2500), CLICK(1200), AFTER(1800) }
data class Window(val round: Int, val stage: Stage, val start: Long, var end: Long = Long.MAX_VALUE)

class Session(val mode: String, val start: Long) {
    init { require(mode.length == 1 && mode.first() in 'A'..'Z') }
    val windows = mutableListOf(Window(1,Stage.BEFORE,start))
    val frames = mutableListOf<Frame>()
    val active get() = windows.last()
    val complete get() = active.round == 5 && active.stage == Stage.AFTER && active.end != Long.MAX_VALUE

    // Log actual UI cue changes. Never skip a cue after a delayed UI tick.
    fun advance(now: Long) {
        val w = active
        if (w.end != Long.MAX_VALUE || now-w.start < w.stage.duration) return
        w.end = now
        if (complete) return
        val next = (w.stage.ordinal+1)%3
        windows.add(Window(w.round + if(next==0) 1 else 0,Stage.values()[next],now))
    }

    fun accept(f: Frame) {
        if (f.ms >= start && f.ms < active.end) frames.add(f)
    }

    fun export(output: OutputStream, device: String, api: Int) {
        ZipOutputStream(output.buffered()).use { zip ->
            val out = zip.bufferedWriter()
            fun file(name: String, body: () -> Unit) {
                zip.putNextEntry(ZipEntry(name))
                body()
                out.flush()
                zip.closeEntry()
            }
            file("cues.csv") {
                out.appendLine("letter,round,stage,start_ms,end_ms,frames,both_hands,source,api")
                val source = device.replace(Regex("[^A-Za-z0-9_-]"),"_")
                for(w in windows) {
                    val data = frames.filter { it.ms in w.start until w.end }
                    out.appendLine("$mode,${w.round},${w.stage},${w.start-start},${w.end-start},${data.size},${data.count { it.hands.size==2 }},$source,$api")
                }
            }
            file("motion.csv") {
                out.appendLine("frame,ms,sensor_ns,letter,round,stage,hands,width,height,rotation,slot,model_label,label_score,landmark,x,y,z")
                frames.forEachIndexed { id,f ->
                    val w = windows.last { it.start <= f.ms }
                    val row = "$id,${f.ms-start},${f.sensorNs},$mode,${w.round},${w.stage},${f.hands.size},${f.width},${f.height},${f.rotation}"
                    if(f.hands.isEmpty()) out.appendLine("$row,,,,,,,")
                    f.hands.forEachIndexed { slot,h ->
                        h.points.forEachIndexed { i,p ->
                            out.appendLine("$row,$slot,${h.label},${h.score},$i,${p.x},${p.y},${p.z}")
                        }
                    }
                }
            }
        }
    }
}
