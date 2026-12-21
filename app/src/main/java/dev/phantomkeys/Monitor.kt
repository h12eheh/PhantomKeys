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
    val board=Board()
    var target:Char?=null
    var onAnchor:((Boolean)->Unit)?=null
    override fun onTouchEvent(event:android.view.MotionEvent):Boolean {
        val f=frame ?: return false
        if(board.next==null) return false
        if(event.action==android.view.MotionEvent.ACTION_UP) {
            val scale=minOf(width.toFloat()/f.width,height.toFloat()/f.height)
            val x=(event.x-width/2f)/(scale*f.width)+.5f
            val y=(event.y-height/2f)/(scale*f.height)+.5f
            if(x in 0f..1f && y in 0f..1f) onAnchor?.invoke(board.add(x,y))
            invalidate()
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val f = frame ?: return
        val scale = minOf(width.toFloat()/f.width,height.toFloat()/f.height)
        canvas.save()
        canvas.translate((width-scale*f.width)/2,(height-scale*f.height)/2)
        canvas.scale(scale,scale)
        canvas.clipRect(0,0,f.width,f.height)
        bounds.set(0,0,f.width,f.height)
        image?.let { canvas.drawBitmap(it,null,bounds,brush) }
        board.draw(canvas,f.width,f.height,target)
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
