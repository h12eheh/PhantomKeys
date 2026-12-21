package dev.phantomkeys

import kotlin.math.*

data class Point(val x: Float, val y: Float, val z: Float)
data class Hand(val points: List<Point>, val label: String, val score: Float)
data class Frame(val ms: Long, val width: Int, val height: Int, val hands: List<Hand>,
                 val inferenceMs: Float, val thermal: Int, val sensorNs: Long, val rotation: Int)

data class Key(val letter: Char, val x: Float, val y: Float)
data class Layout(val x: Float, val y: Float, val pitch: Float, val slope: Float = 0f) {
    val keys = buildList {
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { row, letters ->
            letters.forEachIndexed { column, c ->
                add(Key(c, x + pitch * (column - listOf(4.25f, 4f, 3.5f)[row]), y + pitch * (row - 1 + slope * (column - listOf(4.25f, 4f, 3.5f)[row]))))
            }
        }
        add(Key(' ', x, y + pitch * 2))
    }

    // Use keyboard coordinates so row choice follows the calibrated hand angle.
    private val letters = keys.filter { it.letter != ' ' }
    fun aim(px: Float, py: Float): Char? {
        var best = .78f * pitch
        var letter: Char? = null
        for (key in letters) {
            val d = hypot(px-key.x,py-key.y)
            if (d < best) {
                best = d
                letter = key.letter
            }
        }
        return letter
    }

    fun candidates(px: Float, py: Float): List<Char> {
        if (aim(px,py) == null) return emptyList()
        return letters.sortedBy { hypot(px-it.x,py-it.y) }.take(3).map { it.letter }
    }

    companion object {
        // Fit ASDF and JKL; to the eight non-thumb fingertips, in image pixels.
        fun fit(frame: Frame): Layout? {
            if (frame.hands.size != 2) return null
            val tips = frame.hands.flatMap { h -> listOf(8,12,16,20).map { h.points[it] } }.sortedBy { it.x }
            val xs = tips.map { it.x * frame.width }
            val ys = tips.map { it.y * frame.height }
            val pitch = (xs.last() - xs.first()) / 9
            val slope = ((ys.takeLast(4).average()-ys.take(4).average())/(6*pitch)).toFloat().coerceIn(-.45f,.45f)
            val levels = ys.mapIndexed { i,v -> v-slope*(xs[i]-xs[0]) }
            if (pitch < frame.width / 35f || pitch > frame.width / 8f ||
                levels.max() - levels.min() > pitch * 2 || xs.zipWithNext().any { (a,b) -> b-a < pitch * .25f })
                return null
            return Layout(xs.average().toFloat() - pitch * .5f, ys.average().toFloat()-pitch*.5f*slope, pitch, slope)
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
                             var at: Long = time, var pos: Point, var lastTap: Long = -1000, var since: Long = time) {
        fun reset(ms: Long, z: Float, point: Point) {
            low = z
            peak = z
            at = ms
            since = ms
            pos = point
        }
    }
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
                // Inactive fingers provide a reference for shared hand movement.
                val reference = listOf(p[12].z,p[16].z,p[20].z).sorted()[1]
                val z = (tip.z - reference) * f.width / layout.pitch
                val t = tracks.getOrPut(key) { Track(f.ms,z,pos=tip) }
                val dt = (f.ms - t.time) / 1000f
                val speed = if (dt > 0 && dt <= .2f) (z - t.depth) / dt else null
                val accel = t.speed?.let { old -> speed?.let { (it-old) / dt } }
                motion.add(Motion(side,name,z,speed,accel,angle(p[id-2],p[id-1],tip,f)))
                val limit = if (i == 0) threshold * 1.25f else threshold
                if (i <= 1) {
                    val travel = hypot((tip.x-t.pos.x)*f.width,(tip.y-t.pos.y)*f.height)/layout.pitch
                    val expired = f.ms-t.at > 240 || f.ms-t.since > 360
                    if (speed == null || expired || travel > 1.1f) {
                        t.reset(f.ms,z,tip)
                    } else if (t.peak-z >= limit*.45f && t.peak-t.low >= limit) {
                        // Require a distinct downstroke and prompt reversal near the same key.
                        val down = (t.peak-t.low)*1000/maxOf(1L,t.at-t.since)
                        if (down >= 1.6f && speed < -.6f && travel < .75f && t.at-t.lastTap >= 150) {
                            val choices = if (i==0) listOf(' ') else layout.candidates(
                                (.8f*t.pos.x+.2f*tip.x)*f.width,(.8f*t.pos.y+.2f*tip.y)*f.height)
                            if (choices.isNotEmpty()) {
                                taps.add(Tap(t.at,side,name,t.peak-t.low,choices))
                                t.lastTap = t.at
                            }
                        }
                        t.reset(f.ms,z,tip)
                    } else if (z <= t.low || (abs(speed)<.15f && t.peak-t.low < limit*.25f)) {
                        t.reset(f.ms,z,tip)
                    } else if (z > t.peak) {
                        t.peak = z
                        t.at = f.ms
                        t.pos = tip
                    }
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

data class Calibration(val board: Layout, val method: String, val counts: List<Int>)

fun calibrate(frames: List<Frame>): Calibration? {
    val last = frames.lastOrNull() ?: return null
    val counts = (0..2).map { n -> frames.count { it.hands.size == n } }
    val fits = frames.mapNotNull(Layout::fit)
    if (fits.size >= 3) {
        fun median(fn: (Layout)->Float) = fits.map(fn).sorted()[fits.size/2]
        return Calibration(Layout(median { it.x },median { it.y },median { it.pitch }, median { it.slope }),"fitted",counts)
    }
    // When tips overlap or the hands are tilted, fit their overall envelope.
    val pair = frames.lastOrNull { it.hands.size == 2 }
    val w = last.width.toFloat()
    val h = last.height.toFloat()
    if (pair == null) return Calibration(Layout(w*.46f,h*.44f,minOf(w/13,h/5)),"default",counts)
    val tips = pair.hands.flatMap { hand -> listOf(8,12,16,20).map { hand.points[it] } }
    val pitch = ((tips.maxOf { it.x }-tips.minOf { it.x })*w/9).coerceIn(w/50,w/9)
    val x = tips.map { it.x }.average().toFloat()*w-pitch*.5f
    val y = tips.map { it.y }.average().toFloat()*h
    return Calibration(Layout(x,y,pitch),"approximate",counts)
}
