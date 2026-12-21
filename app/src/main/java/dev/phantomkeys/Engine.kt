package dev.phantomkeys

import kotlin.math.*

data class Point(val x: Float, val y: Float, val z: Float)
data class Hand(val points: List<Point>, val label: String, val score: Float)
data class Frame(val ms: Long, val width: Int, val height: Int, val hands: List<Hand>,
                 val inferenceMs: Float, val thermal: Int, val sensorNs: Long, val rotation: Int)

data class Key(val letter: Char, val x: Float, val y: Float)
data class Layout(val x: Float, val y: Float, val pitch: Float) {
    val keys = buildList {
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { row, letters ->
            letters.forEachIndexed { column, c ->
                add(Key(c, x + pitch * (column - listOf(4.25f, 4f, 3.5f)[row]), y + pitch * (row - 1)))
            }
        }
        add(Key(' ', x, y + pitch * 2))
    }

    fun candidates(px: Float, py: Float): List<Char> {
        if (abs(px - x) > pitch * 5.5 || py < y - 1.6 * pitch || py > y + 2.6 * pitch)
            return emptyList()
        return keys.sortedBy {
            val dx = if (it.letter == ' ') max(abs(px - x) - 2 * pitch, 0f) else abs(px - it.x)
            hypot(dx, py - it.y)
        }.take(3).map { it.letter }
    }

    companion object {
        // Fit ASDF and JKL; to the eight non-thumb fingertips, in image pixels.
        fun fit(frame: Frame): Layout? {
            if (frame.hands.size != 2) return null
            val tips = frame.hands.flatMap { h -> listOf(8,12,16,20).map { h.points[it] } }.sortedBy { it.x }
            val xs = tips.map { it.x * frame.width }
            val ys = tips.map { it.y * frame.height }
            val pitch = (xs.last() - xs.first()) / 9
            if (pitch < frame.width / 35f || pitch > frame.width / 8f ||
                ys.max() - ys.min() > pitch * 2 || xs.zipWithNext().any { (a,b) -> b-a < pitch * .25f })
                return null
            return Layout(xs.average().toFloat() - pitch * .5f, ys.average().toFloat(), pitch)
        }
    }
}

val fingers = listOf("thumb", "index", "middle", "ring", "pinky")
data class Motion(val side: String, val finger: String, val depth: Float, val speed: Float?,
                  val acceleration: Float?, val bend: Float)
data class Tap(val ms: Long, val side: String, val finger: String, val excursion: Float,
               val candidates: List<Char>)
data class Analysis(val motion: List<Motion>, val taps: List<Tap>)

class Detector(private val layout: Layout, private val threshold: Float = .32f) {
    private data class Track(var time: Long, var depth: Float, var speed: Float? = null,
                             var low: Float = depth, var peak: Float = depth,
                             var at: Long = time, var pos: Point, var lastTap: Long = -1000)
    private val tracks = mutableMapOf<Pair<String,Int>, Track>()

    fun process(f: Frame): Analysis {
        val motion = mutableListOf<Motion>()
        val taps = mutableListOf<Tap>()
        val seen = mutableSetOf<Pair<String,Int>>()
        // Camera looks over the user's shoulders. Spatial sides avoid mirrored handedness.
        val sorted = f.hands.sortedBy { it.points[9].x }
        sorted.forEachIndexed { index, hand ->
            val p = hand.points
            val left = if (sorted.size == 2) index == 0 else p[9].x * f.width < layout.x
            val side = if (left) "left" else "right"
            fingers.forEachIndexed { i, name ->
                val key = side to i
                seen.add(key)
                val id = (i+1)*4
                val tip = p[id]
                // MediaPipe z increases away from camera. Subtract palm depth to reduce drift.
                val z = (tip.z - p[9].z) * f.width / layout.pitch
                val t = tracks.getOrPut(key) { Track(f.ms,z,pos=tip) }
                val dt = (f.ms - t.time) / 1000f
                val speed = if (dt > 0 && dt <= .2f) (z - t.depth) / dt else null
                val accel = t.speed?.let { old -> speed?.let { (it-old) / dt } }
                motion.add(Motion(side,name,z,speed,accel,angle(p[id-2],p[id-1],tip,f)))
                if (speed == null || z < t.low && t.peak - t.low < threshold || f.ms - t.at > 300) {
                    t.low = z
                    t.peak = z
                    t.at = f.ms
                } else if (z >= t.peak) {
                    t.peak = z
                    t.at = f.ms
                    t.pos = tip
                } else if (t.peak - z >= threshold * .45f && t.peak - t.low >= threshold) {
                    if (t.at - t.lastTap >= 150) {
                        val choices = layout.candidates(t.pos.x*f.width,t.pos.y*f.height)
                        taps.add(Tap(t.at,side,name,t.peak-t.low,choices))
                        t.lastTap = t.at
                    }
                    t.low = z
                    t.peak = z
                    t.at = f.ms
                }
                t.time = f.ms
                t.speed = speed
                t.depth = z
            }
        }
        tracks.keys.retainAll(seen)
        return Analysis(motion,taps)
    }

    private fun angle(a: Point,b: Point,c: Point,f: Frame): Float {
        fun delta(p: Point) = floatArrayOf((p.x-b.x)*f.width,(p.y-b.y)*f.height,(p.z-b.z)*f.width)
        fun dot(u: FloatArray,v: FloatArray) = u[0]*v[0]+u[1]*v[1]+u[2]*v[2]
        val u = delta(a)
        val v = delta(c)
        val cos = dot(u,v) / sqrt(dot(u,u)*dot(v,v)).coerceAtLeast(.00001f)
        return acos(cos.coerceIn(-1f,1f)) * 180f / PI.toFloat()
    }
}
