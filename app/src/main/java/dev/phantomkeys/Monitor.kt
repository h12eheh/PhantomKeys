package dev.phantomkeys

import android.content.Context
import android.graphics.*
import android.view.View

val mint = Color.rgb(110,241,197)
val slate = Color.rgb(153,173,198)
val ink = Color.rgb(12,17,26)

class Monitor(context: Context) : View(context) {
    private val bounds = Rect()
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    var image: Bitmap? = null
    var frame: Frame? = null
    var board: Layout? = null
    var highlight: Char? = null

    override fun onDraw(canvas: Canvas) {
        val f = frame ?: return
        val scale = minOf(width.toFloat()/f.width,height.toFloat()/f.height)
        canvas.save()
        canvas.translate((width-scale*f.width)/2,(height-scale*f.height)/2)
        canvas.scale(scale,scale)
        canvas.clipRect(0,0,f.width,f.height)
        bounds.set(0,0,f.width,f.height)
        image?.let { canvas.drawBitmap(it,null,bounds,brush) }
        board?.let { layout ->
            val p = layout.pitch
            val aim = f.hands.map { hand ->
                val tip = hand.points[8]
                layout.aim(tip.x*f.width,tip.y*f.height)
            }
            brush.textSize = p*.39f
            for (key in layout.keys) {
                val w = if(key.letter==' ') p*2.4f else p*.46f
                val h = p*.45f
                val hit = key.letter == highlight
                brush.color = when { hit -> mint; key.letter in aim -> 0xDE355BD6.toInt(); else -> 0x91071220.toInt() }
                canvas.drawRoundRect(key.x-w,key.y-h,key.x+w,key.y+h,p*.1f,p*.1f,brush)
                brush.color = if (hit) ink else Color.WHITE
                canvas.drawText(if(key.letter==' ') "SPACE" else key.letter.uppercase(),
                    key.x,key.y+p*.14f,brush)
            }
        }
        for (hand in f.hands) {
            val points = hand.points
            brush.color = if(points[9].x < .5) mint else Color.rgb(126,190,255)
            brush.strokeWidth = 2f/scale
            points.forEachIndexed { i,p ->
                val x = p.x*f.width
                val y = p.y*f.height
                if (i>0) {
                    val prev = points[if(i%4==1) 0 else i-1]
                    canvas.drawLine(prev.x*f.width,prev.y*f.height,x,y,brush)
                }
                canvas.drawCircle(x,y,(if(i%4==0) 5f else 2.5f)/scale,brush)
            }
        }
        canvas.restore()
    }
}
