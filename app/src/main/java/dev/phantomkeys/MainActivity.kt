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
    private var elapsed = 0L
    private var calibrating = 0L
    private val calibrationFrames = mutableListOf<Frame>()
    private var lastFrame = 0L
    private var fps = 0f
    private var lastHit = 0L
    private var unsaved = false
    private var exporting = false
    private var failed = false
    private var selection = drills.keys.first()
    private fun now() = SystemClock.elapsedRealtime()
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
        val length = elapsed
        worker.execute {
            val result = runCatching {
                val out = checkNotNull(contentResolver.openOutputStream(uri))
                s.export(out,if (simulated) "SIMULATED" else Build.MODEL,Build.VERSION.SDK_INT,length)
            }
            runOnUiThread {
                exporting = false
                if(result.isSuccess) unsaved = false
                prompt.text = if (result.isSuccess) "ZIP saved • Ready for another drill" else "Save failed • Try another folder"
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
        mode = button(getString(R.string.drill,selection)) {
            val names = drills.keys.toTypedArray()
            AlertDialog.Builder(this).setTitle("Choose a drill").setItems(names) { _,i ->
                selection = names[i]
                mode.text = getString(R.string.drill,selection)
            }.show()
        }
        prompt = label("Mount above both hands. Start, then rest on ASDF and JKL;",16f,Color.WHITE)
        prompt.minHeight = dp(56)
        progress = ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(mint)
            panel.addView(this,-1,dp(8))
        }
        raw = label(getString(R.string.initial_raw),14f,mint).apply { typeface=Typeface.MONOSPACE; maxLines=2 }
        action = button("Calibrate & start",true) {
            when {
                failed -> recreate()
                current != null || calibrating != 0L -> stop()
                !simulated && capture == null -> requestCamera()
                unsaved -> AlertDialog.Builder(this).setTitle("Replace unsaved session?")
                    .setMessage("Export first to keep the previous session.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Replace") { _,_ -> begin() }.show()
                else -> begin()
            }
        }
        save = button("Export ZIP") {
            val tag = if(simulated) "SIMULATED" else "PhantomKeys"
            document.launch("${tag}_${completed?.mode?.replace(' ','_')}_${System.currentTimeMillis()}.zip")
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
        val busy = current != null || calibrating > 0
        action.text = when {
            failed -> "Retry"
            busy -> "Stop"
            else -> "Calibrate & start"
        }
        action.isEnabled = !exporting && (simulated || failed || capture != null)
        mode.isEnabled = !busy && !exporting
        save.isEnabled = !busy && !exporting && completed != null
        for (b in listOf(action,mode,save)) b.alpha = if(b.isEnabled) 1f else .45f
    }

    private fun begin() {
        calibrationFrames.clear()
        monitor.board = null
        calibrating = now()+5000
        raw.text = getString(R.string.initial_raw)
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
        if (calibrating > 0 && f.ms in calibrating-3000..calibrating) {
            calibrationFrames.add(f)
        }
        val s = current
        if (s != null) {
            val result = s.accept(f)
            result?.analysis?.taps?.lastOrNull()?.let {
                monitor.highlight = it.candidates.firstOrNull()
                lastHit = now()
            }
            val prefix = when (s.calibration?.method) {
                "default" -> "Default grid • "
                "approximate" -> "Approx. grid • "
                else -> ""
            }
            raw.text = prefix + getString(R.string.raw,s.raw.takeLast(24).toString().replace(' ','·').ifEmpty { "—" })
        }
        if(now()-lastHit>220) monitor.highlight = null
        monitor.invalidate()
    }

    private val tick = object : Runnable {
        override fun run() {
            val t = now()
            if (simulated) displayFrame(null,fixture(t))
            if(calibrating>0) {
                val left = calibrating-t
                progress.progress = 1000-(left/5).toInt()
                prompt.text = getString(R.string.hold,(left+999)/1000)
                if(left<=0) {
                    calibrating = 0
                    val result = calibrate(calibrationFrames)
                    if (result == null) {
                        prompt.text = getString(R.string.adjust)
                    } else {
                        monitor.board = result.board
                        current = Session(selection,result.board,t,result)
                        completed = null
                        unsaved = false
                    }
                    controls()
                }
            }
            current?.let { s ->
                val ms = t-s.start
                progress.progress = (1000*ms/s.duration).toInt()
                val step = s.schedule.firstOrNull { ms < it.end }
                if (step == null) stop() else {
                    val cue = step.cue
                    val beat = ms-step.start
                    val text = if (cue.beats) getString(R.string.beat,cue.label,1+beat/1000)
                        else getString(R.string.timed,cue.label,(step.end-ms+999)/1000)
                    prompt.text = cue.expected?.takeIf { it.isNotEmpty() }?.let { getString(R.string.target,text,it) } ?: text
                    prompt.setTextColor(if(cue.beats && beat%1000<300) mint else Color.WHITE)
                }
            }
            clock.postDelayed(this,60)
        }
    }

    private fun stop() {
        if(calibrating>0) prompt.text = getString(R.string.cancelled)
        calibrating = 0
        current?.let { s ->
            elapsed = minOf(now()-s.start,s.duration)
            completed = s
            current = null
            unsaved = true
            prompt.setTextColor(Color.WHITE)
            val n = s.samples.size
            val both = s.samples.count { it.frame.hands.size==2 }
            prompt.text = getString(R.string.summary,n,100*both/maxOf(n,1),s.samples.sumOf { it.analysis.taps.size })
        }
        controls()
    }

    override fun onResume() {
        super.onResume()
        clock.post(tick)
    }
    override fun onPause() {
        clock.removeCallbacks(tick)
        if(current!=null || calibrating>0) stop()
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
