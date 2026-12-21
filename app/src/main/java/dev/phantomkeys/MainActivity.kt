package dev.phantomkeys

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.util.Size
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val clock = Handler(Looper.getMainLooper())
    private val simulated = Build.SUPPORTED_ABIS.first().startsWith("x86")
    private lateinit var monitor: Monitor
    private lateinit var info: TextView
    private lateinit var prompt: TextView
    private lateinit var raw: TextView
    private lateinit var mode: Button
    private lateinit var action: Button
    private lateinit var save: Button
    private lateinit var progress: ProgressBar
    private var capture: Capture? = null
    private var analysis: ImageAnalysis? = null
    private var current: Session? = null
    private var completed: Session? = null
    private var lastFrame = 0L
    private var fps = 0f
    private var unsaved = false
    private var exporting = false
    private var failed = false
    private var verified = false
    private fun now() = SystemClock.uptimeMillis()
    private fun dp(n: Int) = (resources.displayMetrics.density*n).roundToInt()

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) startCamera() else {
            prompt.text = getString(R.string.camera_denied)
            action.text = getString(R.string.retry_camera)
            action.isEnabled = true
        }
    }
    private val document = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val s = completed
        if (uri == null || s == null) return@registerForActivityResult
        exporting = true
        controls()
        prompt.text = getString(R.string.writing)
        worker.execute {
            val result = runCatching {
                val out = checkNotNull(contentResolver.openOutputStream(uri))
                s.export(out,if (simulated) "SIMULATED" else Build.MODEL,Build.VERSION.SDK_INT)
            }
            runOnUiThread {
                exporting = false
                if(result.isSuccess) unsaved = false
                prompt.text = if (result.isSuccess) "ZIP saved • Session exported" else "Save failed • Try another folder"
                controls()
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = ink
        window.navigationBarColor = ink
        val root = LinearLayout(this).apply {
            setBackgroundColor(ink)
            fitsSystemWindows = true
        }
        monitor = Monitor(this).apply { setBackgroundColor(Color.BLACK) }
        root.addView(monitor,LinearLayout.LayoutParams(0,-1,1f))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14),dp(8),dp(14),dp(8))
            gravity = Gravity.CENTER_VERTICAL
        }
        root.addView(ScrollView(this).apply {
            isFillViewport = true
            addView(panel)
        },LinearLayout.LayoutParams(dp(276),-1))
        fun label(value: String, size: Float, color: Int) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            setPadding(0,dp(3),0,dp(3))
            panel.addView(this,-1,-2)
        }
        fun button(value: String, primary: Boolean = false, click: () -> Unit) = Button(this).apply {
            text = value
            isAllCaps = false
            textSize = 15f
            setTextColor(if(primary) ink else Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(if(primary) mint else Color.rgb(31,43,61))
            }
            setOnClickListener { click() }
            panel.addView(this,LinearLayout.LayoutParams(-1,dp(48)).apply { topMargin=dp(6) })
        }
        label("PhantomKeys",22f,Color.WHITE).typeface = Typeface.DEFAULT_BOLD
        info = label(if(simulated) "SIMULATED" else "Starting rear camera…",12f,slate)
        mode = button("Reset borders") {
            if(monitor.board.next==null && monitor.image!=null) {
                AlertDialog.Builder(this).setTitle("Keyboard borders")
                    .setMessage("For light keys, move hands away before scanning. Check the fit afterward.")
                    .setPositiveButton("Snap to gaps") { _,_-> monitor.board.snap(monitor.image!!); monitor.invalidate() }
                    .setNegativeButton("Reset") { _,_-> reset() }.show()
            } else reset()
        }
        prompt = label("Tap the center of Q in the preview",18f,Color.WHITE)
        monitor.onAnchor = { valid ->
            val next=monitor.board.next
            prompt.text=when {
                !valid -> "Try again • Tap Q in preview"
                next!=null -> "Tap the center of $next in the preview"
                else -> "Check borders • Tap Start for unplugged cues"
            }
            if(next==null) mode.text="Scan gaps / reset borders"
            controls()
        }
        prompt.minHeight = dp(56)
        progress = ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(mint)
            panel.addView(this,-1,dp(8))
        }
        raw = label("Unplugged • Press Space only if connected",14f,mint).apply { typeface=Typeface.MONOSPACE; maxLines=2 }
        action = button("Start training",true) {
            when {
                failed -> recreate()
                current != null -> stop()
                !simulated && capture == null -> requestCamera()
                monitor.board.next!=null -> return@button

                unsaved -> AlertDialog.Builder(this).setTitle("Replace unsaved session?")
                    .setMessage("Export first to keep the previous session.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Replace") { _,_ -> begin() }.show()
                else -> begin()
            }
        }
        save = button("Export ZIP") {
            val tag = if(simulated) "SIMULATED" else "PhantomKeys"
            document.launch("${tag}_Training_${System.currentTimeMillis()}.zip")
        }
        setContentView(root)
        controls()
        if (!simulated) requestCamera()
    }

    private fun requestCamera() {
        action.isEnabled = false
        if (checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) startCamera()
        else permission.launch(Manifest.permission.CAMERA)
    }

    @Suppress("DEPRECATION")
    private fun startCamera() {
        val provider = ProcessCameraProvider.getInstance(this)
        provider.addListener({
            if(isDestroyed) return@addListener
            try {
                val tracker = Capture(applicationContext,{ bitmap,f ->
                    runOnUiThread { if(!isDestroyed && !isFinishing) displayFrame(bitmap,f) }
                },{ error -> runOnUiThread { problem(error) } })
                capture = tracker
                val stream = ImageAnalysis.Builder().setTargetResolution(Size(640,480))
                    .setTargetRotation(windowManager.defaultDisplay.rotation)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                analysis = stream
                stream.setAnalyzer(worker,tracker)
                provider.get().bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA,stream)
                controls()
            } catch(e: Exception) { problem(e) }
        },mainExecutor)
    }

    private fun problem(e: Throwable) {
        android.util.Log.e("PhantomKeys","Capture failed",e)
        stop()
        failed = true
        prompt.text = getString(R.string.failed,e.javaClass.simpleName)
        controls()
    }

    private fun controls() {
        val busy = current != null
        action.text = when {
            failed -> "Retry"
            busy -> "Stop"
            else -> "Start training"
        }
        action.isEnabled = !exporting && (failed || busy || (monitor.board.next==null && (simulated || capture != null)))
        mode.isEnabled = !busy && !exporting
        save.isEnabled = !busy && !exporting && completed != null
        for (b in listOf(action,mode,save)) b.alpha = if(b.isEnabled) 1f else .45f
    }

    private fun reset() {
        monitor.board.taps.clear()
        monitor.invalidate()
        verified=false
        mode.text="Reset borders"
        prompt.text="Tap the center of Q in the preview"
        controls()
    }

    private fun recentHands()=if(now()-lastFrame<400) monitor.frame?.hands?.size ?: 0 else 0

    override fun dispatchKeyEvent(event: KeyEvent):Boolean {
        if(!::monitor.isInitialized || monitor.board.next!=null || exporting ||
            (!simulated && (event.device?.isVirtual!=false || event.flags and KeyEvent.FLAG_SOFT_KEYBOARD!=0)))
            return super.dispatchKeyEvent(event)
        val key=when(event.keyCode) {
            KeyEvent.KEYCODE_SPACE -> ' '
            in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> 'A'+(event.keyCode-KeyEvent.KEYCODE_A)
            else -> return super.dispatchKeyEvent(event)
        }
        if(event.repeatCount!=0 || event.action==KeyEvent.ACTION_MULTIPLE) return true
        val down=event.action==KeyEvent.ACTION_DOWN
        val session=current
        if(session!=null) session.key(event.eventTime,key,down,recentHands())
        else if(!verified && key==' ' && down) {
            verified=true
            prompt.text="Keyboard ready • Start with 12s of hovering"
            raw.text="Use index fingers and thumbs for space"
            controls()
        }
        return true
    }

    private fun begin() {
        completed = null
        unsaved = false
        current = Session(now(),monitor.board.csv(),!verified)
        prompt.text = "Rest both hands"
        controls()
    }

    private fun displayFrame(bitmap: Bitmap?, f: Frame) {
        val dt = f.ms-lastFrame
        if (dt in 1..1000) fps = .85f*fps + .15f*1000/dt
        lastFrame = f.ms
        info.text = if(simulated) "SIMULATED  /  UI test only" else
            getString(R.string.stats,f.hands.size,fps.roundToInt(),f.inferenceMs.roundToInt())
        monitor.image = bitmap
        monitor.frame = f
        current?.let { if(f.ms>=it.start) it.frames.add(f) }
        monitor.invalidate()
    }

    private val tick = object : Runnable {
        override fun run() {
            val t = now()
            current?.let { s ->
                s.guide(t,recentHands()>0)
                if(t>=s.finishAt || s.frames.size>=16000 || t-s.start>=900000) stop() else {
                    if(s.guided) {
                        val click=s.phase=="CLICK"
                        val key=if(s.expected==' ') "SPACE" else s.expected.toString()
                        monitor.target=if(click || s.phase=="HOVER") s.expected else null
                        prompt.setTextColor(if(click) ink else Color.WHITE)
                        prompt.setBackgroundColor(if(click) mint else ink)
                        prompt.text=when(s.phase) {
                            "HOVER" -> "HOVER   $key"
                            "CLICK" -> "CLICK   $key   once"
                            "REST" -> "Release and rest"
                            "WAIT" -> "Show hands to resume"
                            else -> "Move without pressing"
                        }
                        raw.text="Key ${s.cursor+1}/${s.target.length} • Index / thumb for space"
                    } else {
                    monitor.target=if(t>=s.typing) s.expected else null
                    val tracked=recentHands()
                    prompt.text=when {
                        s.complete -> "Rest hands • Finishing…"
                        tracked==0 -> "Bring hands into view"
                        t<s.typing -> "Hover and reach without pressing • ${(s.typing-t+999)/1000}s"
                        else -> "Type   " + s.target.drop(s.cursor).take(16).replace(' ','␣')
                    }
                    raw.text=when {
                        t<s.typing -> "Next • Index fingers + thumbs for space"
                        else -> "${s.cursor}/${s.target.length}   Next  ${if(s.expected==' ') "SPACE" else s.expected ?: "✓"}  •  Last  ${s.strokes.lastOrNull{it.down}?.key?.let{if(it==' ') "SPACE" else it.toString()} ?: "–"}"
                    }
                    }
                    progress.progress=s.cursor*1000/s.target.length
                }
            }
            if(simulated) displayFrame(null,fixture(t))
            clock.postDelayed(this,50)
        }
    }

    private fun stop() {
        current?.let { s ->
            val finished = s.complete
            monitor.target=null
            current = null
            val visible = s.frames.count { it.hands.isNotEmpty() }
            val both = s.frames.count { it.hands.size==2 }
            if(visible>0) {
                completed = s
                unsaved = true
            }
            prompt.setTextColor(Color.WHITE)
            prompt.setBackgroundColor(ink)
            prompt.text = when {
                visible==0 -> "No hands recorded. Check the preview and retry."
                both==0 -> "Only one hand tracked at a time"
                !finished -> "Stopped early • Partial recording"
                else -> "Complete • Export ZIP now"
            }
            raw.text = "$both / ${s.frames.size} frames with both hands"
            progress.progress = if(finished) 1000 else 0
        }
        controls()
    }

    override fun onResume() {
        super.onResume()
        clock.post(tick)
    }
    override fun onPause() {
        clock.removeCallbacks(tick)
        if(current!=null) stop()
        super.onPause()
    }
    override fun onDestroy() {
        analysis?.clearAnalyzer()
        worker.execute { capture?.close() }
        worker.shutdown()
        super.onDestroy()
    }

    // MediaPipe 0.10.21 lacks x86_64 JNI. Exercise UI and export with labeled fixtures only.
    private fun fixture(t: Long): Frame {
        val hands = listOf(-1,1).map { sign ->
            val points = List(21) { id ->
                val finger = (id+3)/4
                val dx = if(id==0) 110 else if(finger==1) 30 else (finger*40-20)
                val y = if(id==0) 350 else (300-((id-1)%4)*35 + if(finger==1) 100 else 0)
                Point((320+sign*dx)/640f,y/480f,0f)
            }
            Hand(points,"Fixture",1f)
        }
        return Frame(t,640,480,hands,0f,0,t*1000000,0)
    }
}
