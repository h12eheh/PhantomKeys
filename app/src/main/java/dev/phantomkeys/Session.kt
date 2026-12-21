package dev.phantomkeys

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class Stroke(val ms:Long,val key:Char,val down:Boolean,val expected:Char?,val tracked:Int)
class Session(val start:Long,val layout:String) {
    val frames = mutableListOf<Frame>()
    val strokes = mutableListOf<Stroke>()
    private val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    val drills = listOf(alphabet, "QWERTYUIOP ASDFGHJKL ZXCVBNM",
        "MNBVCXZ LKJHGFDSA POIUYTREWQ", "THE QUICK BROWN FOX JUMPS OVER THE LAZY DOG",
        "PACK MY BOX WITH FIVE DOZEN LIQUOR JUGS", "HOW QUICKLY DAFT JUMPING ZEBRAS VEX")
    val target = drills.joinToString(" ")
    var cursor = 0
    var finishAt = Long.MAX_VALUE
    val complete get() = cursor == target.length
    val expected get() = target.getOrNull(cursor)
    val typing get() = start+12000
    fun key(ms:Long,k:Char,down:Boolean,tracked:Int) {
        if(ms<start) return
        val want = if(ms>=typing) expected else null
        strokes.add(Stroke(ms,k,down,want,tracked))
        if(down && k==want && tracked>0) {
            cursor++
            if(complete) finishAt=ms+1800
        }
    }
    fun export(output: OutputStream, device: String, api:Int) {
        ZipOutputStream(output.buffered()).use { zip ->
            val out = zip.bufferedWriter()
            fun file(name: String, body: () -> Unit) {
                zip.putNextEntry(ZipEntry(name))
                body()
                out.flush()
                zip.closeEntry()
            }
            file("session.txt") {
                out.appendLine("$device API $api\nCorrect $cursor of ${target.length}\n$target")
                out.appendLine("Relative milliseconds from uptime. Hover 0-11999, then type. Frame ms is analyzer entry. Key ms is Android event time. Coordinates normalized to upright image.")
            }
            file("layout.csv") { out.append(layout) }
            file("keys.csv") {
                out.appendLine("ms,key,action,expected,recent_hands")
                fun name(c:Char?)=if(c==' ') "SPACE" else c?.toString().orEmpty()
                for(e in strokes) out.appendLine("${e.ms-start},${name(e.key)},${if(e.down) "DOWN" else "UP"},${name(e.expected)},${e.tracked}")
            }
            file("motion.csv") {
                out.appendLine("frame,ms,sensor_ns,hands,width,height,rotation,slot,model_label,label_score,landmark,x,y,z")
                frames.forEachIndexed { id,f ->
                    val row = "$id,${f.ms-start},${f.sensorNs},${f.hands.size},${f.width},${f.height},${f.rotation}"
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
