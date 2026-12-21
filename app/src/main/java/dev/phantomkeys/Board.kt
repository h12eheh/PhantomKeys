package dev.phantomkeys

import android.graphics.*

class Board {
    val taps = mutableListOf<Float>()
    val next get() = "QPMZ".getOrNull(taps.size/2)
    private val matrix = Matrix()
    private val source = floatArrayOf(0f,0f,9f,0f,6.75f,2f,.75f,2f)
    private val keys = buildMap<Char,Pair<Float,Float>> {
        listOf("QWERTYUIOP","ASDFGHJKL","ZXCVBNM").forEachIndexed { row,line ->
            line.forEachIndexed { col,c -> put(c,(col+listOf(0f,.25f,.75f)[row]) to row.toFloat()) }
        }
        put(' ',3.875f to 3f)
    }
    private fun fit(a:FloatArray) = matrix.setPolyToPoly(source,0,a,0,4)
    fun add(x:Float,y:Float):Boolean {
        taps.add(x); taps.add(y)
        if(next!=null) return true
        val a=taps.toFloatArray()
        if(!fit(a) || (0..3).any { i ->
            val j=i*2
            fun d(k:Int)=a[(j+k+2)%8]-a[(j+k)%8]
            d(0)*d(3)-d(1)*d(2)<.015f
        }) { taps.clear(); return false }
        return true
    }
    // Refine the four anchors against dark key gaps on light keycaps.
    fun snap(image:Bitmap) {
        val w=image.width
        val h=image.height
        val pixels=IntArray(w*h)
        image.getPixels(pixels,0,w,0,0,w,h)
        val sample=mutableListOf<Float>()
        for((c,p) in keys) if(c!=' ') for(i in -1..1) for(side in listOf(-1,1)) {
            for(r in listOf(.5f,.32f)) sample.addAll(listOf(p.first+r*side,p.second+i*.2f))
            for(r in listOf(.5f,.32f)) sample.addAll(listOf(p.first+i*.2f,p.second+r*side))
        }
        val a=taps.toFloatArray()
        fun score():Int {
            if(!fit(a)) return Int.MIN_VALUE
            val xy=sample.toFloatArray()
            matrix.mapPoints(xy)
            var result=0
            for(i in xy.indices step 2) {
                val x=(xy[i]*w).toInt()
                val y=(xy[i+1]*h).toInt()
                if(x !in 0 until w || y !in 0 until h) return Int.MIN_VALUE
                result+=(pixels[y*w+x] shr 8 and 255)*if(i%4==0) -1 else 1
            }
            return result
        }
        var best=score()
        for(step in listOf(.009f,.004f,.002f)) for(i in a.indices) {
            val old=a[i]
            var choice=old
            for(sign in listOf(-1,1)) {
                a[i]=old+sign*step
                val s=score()
                if(s>best) { best=s; choice=a[i] }
            }
            a[i]=choice
        }
        fit(a)
    }
    fun csv()=buildString {
        appendLine("key,x,y")
        for((c,p) in keys) {
            val xy=floatArrayOf(p.first,p.second)
            matrix.mapPoints(xy)
            appendLine("${if(c==' ') "SPACE" else c.toString()},${xy[0]},${xy[1]}")
        }
    }
    fun draw(canvas:Canvas,w:Int,h:Int,target:Char?) {
        val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=mint; strokeWidth=w*.003f }
        if(next!=null) {
            for(i in taps.indices step 2) canvas.drawCircle(taps[i]*w,taps[i+1]*h,w*.012f,pen)
            return
        }
        for((c,p) in keys) {
            val dx=if(c==' ') 3.04f else .46f
            val path=Path()
            path.addRect(p.first-dx,p.second-.46f,p.first+dx,p.second+.46f,Path.Direction.CW)
            path.transform(matrix)
            path.transform(Matrix().apply { setScale(w.toFloat(),h.toFloat()) })
            pen.style=Paint.Style.STROKE
            pen.color=0xb56effc9.toInt()
            canvas.drawPath(path,pen)
            if(c==target) {
                pen.color=0xcaffb331.toInt()
                pen.style=Paint.Style.FILL
                canvas.drawPath(path,pen)
            }
        }
    }
}
