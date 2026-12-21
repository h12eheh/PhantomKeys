package dev.phantomkeys

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.PowerManager
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker

class Capture(private val context: Context, val deliver: (Bitmap,Frame) -> Unit,
              val failure: (Throwable) -> Unit) : ImageAnalysis.Analyzer {
    private var model: HandLandmarker? = null
    private var failed = false
    private val power = context.getSystemService(PowerManager::class.java)

    private fun create(): HandLandmarker {
        val base = BaseOptions.builder().setModelAssetPath("hand_landmarker.task").build()
        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(base).setNumHands(2).setRunningMode(RunningMode.VIDEO).build()
        return HandLandmarker.createFromOptions(context,options)
    }

    override fun analyze(image: ImageProxy) {
        try {
            if (failed) return
            val tracker = model ?: create().also { model = it }
            val ms = SystemClock.elapsedRealtime()
            val rotation = image.imageInfo.rotationDegrees
            val source = image.toBitmap()
            val upright = if (rotation == 0) source else Bitmap.createBitmap(source,0,0,
                source.width,source.height,Matrix().apply { postRotate(rotation.toFloat()) },true)
            val input = BitmapImageBuilder(upright).build()
            try {
                val begin = SystemClock.elapsedRealtimeNanos()
                val result = tracker.detectForVideo(input,ms)
                val latency = (SystemClock.elapsedRealtimeNanos()-begin)/1e6f
                val hands = result.landmarks().mapIndexed { i, points ->
                    val category = result.handedness()[i].first()
                    Hand(points.map { Point(it.x(),it.y(),it.z()) }, category.categoryName(),category.score())
                }
                // Closing MPImage recycles its backing bitmap. The view owns a separate copy.
                deliver(upright.copy(Bitmap.Config.ARGB_8888,false),Frame(ms,upright.width,upright.height,
                    hands,latency,power.currentThermalStatus,image.imageInfo.timestamp,rotation))
            } finally { input.close() }
        } catch (e: Exception) {
            failed = true
            failure(e)
        } catch (e: LinkageError) {
            failed = true
            failure(e)
        } finally { image.close() }
    }

    fun close() = model?.close()
}
