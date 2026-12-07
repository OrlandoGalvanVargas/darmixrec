package com.darmix.darmixrec

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowInsets
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class RecorderService : Service() {

    companion object {
        const val ACTION_START = "com.darmix.darmixrec.action.START"
        const val ACTION_STOP = "com.darmix.darmixrec.action.STOP"
        const val ACTION_TOGGLE_PAUSE = "com.darmix.darmixrec.action.TOGGLE_PAUSE"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_MAX_SECONDS = "max_seconds"
        const val EXTRA_FPS = "fps"
        const val EXTRA_WIDTH = "width"
        const val EXTRA_CROP_TOP_PX = "crop_top_px"
        const val EXTRA_CROP_BOTTOM_PX = "crop_bottom_px"
        const val EXTRA_DELAY_SECONDS = "delay_seconds"
        const val EXTRA_KEEP_PREVIOUS = "keep_previous"
        const val EXTRA_QUALITY = "quality"
        const val EXTRA_SHOW_BUBBLE = "show_bubble"
        const val EXTRA_BUBBLE_STYLE = "bubble_style"
        const val EXTRA_ORIENTATION = "orientation"
        const val EXTRA_HIDE_STATUS_BAR = "hide_status_bar"
        const val EXTRA_HIDE_NAV_BAR = "hide_nav_bar"
        const val EXTRA_MODE = "mode"
        const val EXTRA_VIDEO_QUALITY = "video_quality"
        const val EXTRA_VIDEO_CODEC = "video_codec"
        const val EXTRA_AUDIO_SOURCE = "audio_source"

        private const val CHANNEL_ID = "darmixrec_recording"
        private const val NOTIFICATION_ID = 1001
        private const val MAX_BUFFERED_FRAMES = 8
        private const val RESIZE_SETTLE_MS = 150L
        private const val MIN_FREE_BYTES = 300L * 1024 * 1024
        private const val MAX_VIDEO_MS = 4L * 60 * 60 * 1000
        private const val RESUME_DELAY_MS = 300L
        private const val BUBBLE_RESULT_MS = 4000L
        private const val REFERENCE_DELAY_MS = 220L
    }

    private class CapturedFrame(val pixels: IntArray, val timeMs: Long)

    private val endMarker = CapturedFrame(IntArray(0), -1L)

    private var captureThread: HandlerThread? = null
    @Volatile private var handler: Handler? = null
    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null

    private var encoder: GifEncoder? = null
    private var encodeThread: Thread? = null
    private var freeBuffers: ArrayBlockingQueue<IntArray>? = null
    private var workQueue: ArrayBlockingQueue<CapturedFrame>? = null
    @Volatile private var encodeError: String? = null

    private var outStream: OutputStream? = null
    private var outFile: File? = null

    @Volatile private var sessionActive = false
    @Volatile private var capturing = false
    @Volatile private var paused = false
    @Volatile private var finishing = false
    private var resumePending = false
    private var pauseStartedMs = 0L
    private var countdownLeft = 0

    private var maxMs = 0L
    private var fps = 15
    private var tickIndex = 0L
    @Volatile private var framesKept = 0
    @Volatile private var framesMissed = 0
    private var dropTracking = false
    private var recordStartMs = 0L
    private var lastStateUpdateMs = 0L
    private var dpi = 0

    @Volatile private var displayW = 0
    @Volatile private var displayH = 0
    @Volatile private var callbackW = 0
    @Volatile private var callbackH = 0
    private var contentW = 0
    private var contentH = 0
    private var vdW = 0
    private var vdH = 0
    private var srcLeft = 0
    private var srcTop = 0
    private var srcW = 0
    private var srcH = 0
    private var outW = 0
    private var outH = 0
    private var orientation = GifOrientation.AUTO
    private var hideStatusBar = false
    private var hideNavBar = false
    private var displayListener: DisplayManager.DisplayListener? = null
    private var mode = CaptureMode.GIF
    private var videoQuality = VideoQuality.EQUILIBRADA
    private var videoCodec = VideoCodecChoice.AUTO
    private var audioSource = AudioSource.NONE
    private var videoRecorder: VideoRecorder? = null
    private var lastSpaceCheckMs = 0L
    private var barsContext: Context? = null

    private var reqWidth = 720
    private var reqCropTopPx = 0
    private var reqCropBottomPx = 0
    private var keepPrevious = false
    private var quality = GifQuality.EQUILIBRADA

    private val mainHandler = Handler(Looper.getMainLooper())
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var bubble: RecordingOverlay? = null
    private var bubbleJob: Job? = null
    private var bubbleStyle = BubbleStyle.ISLA
    private var background: IntArray? = null
    private var backgroundReady = false
    @Volatile private var awaitingReference = false
    private var referenceImage: Image? = null
    private val endBubble = Runnable {
        closeBubble()
        if (!sessionActive && !finishing) stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStart(intent)
            ACTION_STOP -> {
                val h = handler
                if (h != null && sessionActive) {
                    h.post { finishRecording() }
                } else if (!sessionActive && !finishing) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
            ACTION_TOGGLE_PAUSE -> handler?.post { togglePause() }
            else -> if (!sessionActive && !finishing) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun handleStart(intent: Intent) {
        val requestedMode = intent.getStringExtra(EXTRA_MODE)
            ?.let { name -> CaptureMode.entries.firstOrNull { it.name == name } }
            ?: CaptureMode.GIF
        val requestedAudio = intent.getStringExtra(EXTRA_AUDIO_SOURCE)
            ?.let { name -> AudioSource.entries.firstOrNull { it.name == name } }
            ?: AudioSource.NONE
        val wantsMic = requestedMode == CaptureMode.VIDEO && requestedAudio.usesMic &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        startAsForeground(if (sessionActive || finishing) false else wantsMic)
        if (sessionActive || finishing) return
        mode = requestedMode
        audioSource = requestedAudio
        videoQuality = intent.getStringExtra(EXTRA_VIDEO_QUALITY)
            ?.let { name -> VideoQuality.entries.firstOrNull { it.name == name } }
            ?: VideoQuality.EQUILIBRADA
        videoCodec = intent.getStringExtra(EXTRA_VIDEO_CODEC)
            ?.let { name -> VideoCodecChoice.entries.firstOrNull { it.name == name } }
            ?: VideoCodecChoice.AUTO

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val data = IntentCompat.getParcelableExtra(intent, EXTRA_RESULT_DATA, Intent::class.java)
        if (data == null || resultCode != Activity.RESULT_OK) {
            fail("No se recibió el permiso de captura de pantalla")
            return
        }

        sessionActive = true
        paused = false
        resumePending = false
        val seconds = intent.getIntExtra(EXTRA_MAX_SECONDS, 15)
        maxMs = if (mode == CaptureMode.VIDEO) {
            if (seconds <= 0) 0L else (seconds * 1000L).coerceAtMost(MAX_VIDEO_MS)
        } else {
            seconds.coerceIn(1, 120) * 1000L
        }
        fps = intent.getIntExtra(EXTRA_FPS, 15).coerceIn(1, if (mode == CaptureMode.VIDEO) 144 else 50)
        reqWidth = intent.getIntExtra(EXTRA_WIDTH, 720)
        reqCropTopPx = intent.getIntExtra(EXTRA_CROP_TOP_PX, 0).coerceAtLeast(0)
        reqCropBottomPx = intent.getIntExtra(EXTRA_CROP_BOTTOM_PX, 0).coerceAtLeast(0)
        hideStatusBar = intent.getBooleanExtra(EXTRA_HIDE_STATUS_BAR, reqCropTopPx > 0)
        hideNavBar = intent.getBooleanExtra(EXTRA_HIDE_NAV_BAR, reqCropBottomPx > 0)
        orientation = intent.getStringExtra(EXTRA_ORIENTATION)
            ?.let { name -> GifOrientation.entries.firstOrNull { it.name == name } }
            ?: GifOrientation.AUTO
        callbackW = 0
        callbackH = 0
        keepPrevious = intent.getBooleanExtra(EXTRA_KEEP_PREVIOUS, false)
        quality = intent.getStringExtra(EXTRA_QUALITY)
            ?.let { name -> GifQuality.entries.firstOrNull { it.name == name } }
            ?: GifQuality.EQUILIBRADA
        val delaySeconds = intent.getIntExtra(EXTRA_DELAY_SECONDS, 3).coerceAtLeast(0)
        dpi = resources.displayMetrics.densityDpi

        bubbleStyle = intent.getStringExtra(EXTRA_BUBBLE_STYLE)
            ?.let { name -> BubbleStyle.entries.firstOrNull { it.name == name } }
            ?: BubbleStyle.ISLA
        RecorderState.state.value = RecState.Countdown(delaySeconds)
        if (intent.getBooleanExtra(EXTRA_SHOW_BUBBLE, false)) openBubble()

        val t = HandlerThread("DarmixRec-capture", Process.THREAD_PRIORITY_DISPLAY).also { it.start() }
        captureThread = t
        val h = Handler(t.looper)
        handler = h

        try {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            val proj = mpm.getMediaProjection(resultCode, data)
                ?: error("el sistema no entregó la proyección")
            val cb = object : MediaProjection.Callback() {
                override fun onStop() {
                    finishRecording()
                }

                override fun onCapturedContentResize(width: Int, height: Int) {
                    onContentResize(width, height)
                }
            }
            proj.registerCallback(cb, h)
            projection = proj
            projectionCallback = cb

            refreshDisplaySize()
            registerDisplayListener()
            computeGeometry(displayW, displayH)
            createDisplay(proj, h)
            beginCountdown(delaySeconds)
        } catch (e: Throwable) {
            fail("No se pudo iniciar la captura: ${e.message}")
        }
    }

    private fun buildNotification(): Notification {
        val stopPi = PendingIntent.getService(
            this, 0,
            Intent(this, RecorderService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pausePi = PendingIntent.getService(
            this, 1,
            Intent(this, RecorderService::class.java).setAction(ACTION_TOGGLE_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val openPi = PendingIntent.getActivity(
            this, 2,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val video = mode == CaptureMode.VIDEO
        val saving = RecorderState.state.value is RecState.Saving
        val elapsed = if (capturing && !saving) {
            (if (paused) pauseStartedMs else SystemClock.uptimeMillis()) - recordStartMs
        } else {
            0L
        }
        val title = when {
            saving -> if (video) "Guardando el video" else "Creando el GIF"
            paused && capturing -> "En pausa · ${clock(elapsed)}"
            paused -> "Cuenta regresiva en pausa"
            capturing -> if (video) "Grabando video" else "Grabando GIF"
            countdownLeft > 0 -> "Empieza en $countdownLeft s"
            else -> "Preparando la grabación"
        }
        val text = when {
            saving -> "Termina en unos segundos"
            paused -> "Toca Reanudar para continuar"
            capturing -> if (video) "Se guarda como video al detener" else "Se convierte en GIF al detener"
            else -> "La pantalla se graba al terminar la cuenta"
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_darmixrec)
            .setColor(if (video) 0xFF2C66CC.toInt() else 0xFF1E8A52.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openPi)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
        if (capturing && !paused && !saving) {
            builder.setUsesChronometer(true)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis() - elapsed.coerceAtLeast(0L))
        } else {
            builder.setShowWhen(false)
        }
        if (!saving) {
            builder.addAction(0, if (paused) "Reanudar" else "Pausar", pausePi)
            builder.addAction(0, "Detener", stopPi)
        }
        return builder.build()
    }

    private fun startAsForeground(withMic: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Grabación de pantalla", NotificationManager.IMPORTANCE_LOW)
        )
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 30 && withMic) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } else if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun clock(ms: Long): String {
        val total = (ms.coerceAtLeast(0L) / 1000L).toInt()
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    private fun notifyNow() {
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
        } catch (_: Throwable) {
        }
    }

    private fun updateNotification() {
        if (!sessionActive) return
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
        } catch (_: Throwable) {
        }
    }

    private fun openBubble() {
        mainHandler.removeCallbacks(endBubble)
        closeBubble()
        if (!Settings.canDrawOverlays(this)) return
        val b = try {
            createRecordingOverlay(
                bubbleStyle,
                this,
                onTogglePause = { handler?.post { togglePause() } },
                onStop = { handler?.post { finishRecording() } },
                onOpenApp = { openApp() },
            )
        } catch (_: Throwable) {
            return
        }
        if (!b.show()) return
        bubble = b
        bubbleJob = uiScope.launch { RecorderState.state.collect { b.render(it) } }
    }

    private fun closeBubble() {
        bubbleJob?.cancel()
        bubbleJob = null
        bubble?.dismiss()
        bubble = null
    }

    private fun openApp() {
        packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            try {
                startActivity(launch)
            } catch (_: Throwable) {
            }
        }
        if (!sessionActive && !finishing) {
            mainHandler.removeCallbacks(endBubble)
            closeBubble()
            stopSelf()
        }
    }

    private fun endSession() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        mainHandler.post {
            mainHandler.removeCallbacks(endBubble)
            if (bubble != null && RecorderState.state.value !is RecState.Idle) {
                mainHandler.postDelayed(endBubble, BUBBLE_RESULT_MS)
            } else {
                closeBubble()
                if (!sessionActive && !finishing) stopSelf()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun refreshDisplaySize() {
        val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) ?: return
        val m = DisplayMetrics()
        display.getRealMetrics(m)
        displayW = m.widthPixels
        displayH = m.heightPixels
    }

    private fun registerDisplayListener() {
        if (displayListener != null) return
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY) refreshDisplaySize()
            }
        }
        getSystemService(DisplayManager::class.java).registerDisplayListener(listener, mainHandler)
        displayListener = listener
    }

    private fun unregisterDisplayListener() {
        val listener = displayListener ?: return
        try {
            getSystemService(DisplayManager::class.java).unregisterDisplayListener(listener)
        } catch (_: Throwable) {
        }
        displayListener = null
    }

    private fun barInsets(): BarInsets? {
        if (!hideStatusBar && !hideNavBar) return null
        if (Build.VERSION.SDK_INT >= 30) {
            val ctx = barsContext ?: overlayContext(this).also { barsContext = it }
            val insets = ctx.getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
            val status = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars())
            val nav = insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
            return BarInsets(
                top = if (hideStatusBar) status.top else 0,
                bottom = if (hideNavBar) nav.bottom else 0,
                left = if (hideNavBar) nav.left else 0,
                right = if (hideNavBar) nav.right else 0,
            )
        }
        return BarInsets(reqCropTopPx, reqCropBottomPx, 0, 0)
    }

    private fun computeGeometry(width: Int, height: Int) {
        val displayPortrait = displayH >= displayW
        val supersample = mode == CaptureMode.GIF
        val probe = CaptureGeometry.compute(width, height, orientation, reqWidth, null, supersample)
        val insets = if (probe.isPortrait && displayPortrait) barInsets() else null
        val g = if (insets == null) probe else CaptureGeometry.compute(width, height, orientation, reqWidth, insets, supersample)
        contentW = g.contentW
        contentH = g.contentH
        vdW = g.vdW
        vdH = g.vdH
        srcLeft = g.srcLeft
        srcTop = g.srcTop
        srcW = g.srcW
        srcH = g.srcH
        outW = g.outW
        outH = g.outH
    }

    private fun reconfigure(): Boolean {
        val vd = virtualDisplay ?: return false
        val h = handler ?: return false
        val baseW = if (callbackW > 0) callbackW else displayW
        val baseH = if (callbackH > 0) callbackH else displayH
        val oldW = vdW
        val oldH = vdH
        computeGeometry(baseW, baseH)
        if (vdW == oldW && vdH == oldH) return false
        val old = reader
        val r = newReader(h)
        reader = r
        vd.resize(vdW, vdH, dpi)
        vd.surface = r.surface
        old?.close()
        return true
    }

    private fun newReader(h: Handler): ImageReader =
        ImageReader.newInstance(vdW, vdH, PixelFormat.RGBA_8888, 3).apply {
            setOnImageAvailableListener({ r ->
                try {
                    if (!capturing || paused) {
                        r.acquireLatestImage()?.close()
                    } else if (awaitingReference) {
                        val latest = r.acquireLatestImage()
                        if (latest != null) {
                            referenceImage?.close()
                            referenceImage = latest
                        }
                    }
                } catch (_: Throwable) {
                }
            }, h)
        }

    private fun createDisplay(proj: MediaProjection, h: Handler) {
        val r = newReader(h)
        reader = r
        virtualDisplay = proj.createVirtualDisplay(
            "DarmixRec",
            vdW, vdH, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            r.surface, null, h,
        )
    }

    private fun onContentResize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        callbackW = width
        callbackH = height
        if (!sessionActive || capturing) return
        try {
            reconfigure()
        } catch (e: Throwable) {
            fail("No se pudo ajustar la captura a la app elegida: ${e.message}")
        }
    }

    private val countdownTick = object : Runnable {
        override fun run() {
            if (!sessionActive || paused) return
            if (countdownLeft <= 0) {
                startCapture()
                return
            }
            RecorderState.state.value = RecState.Countdown(countdownLeft)
            updateNotification()
            countdownLeft--
            handler?.postDelayed(this, 1000)
        }
    }

    private fun beginCountdown(seconds: Int) {
        countdownLeft = seconds
        handler?.post(countdownTick)
    }

    private fun togglePause() {
        if (!sessionActive) return
        if (paused && !resumePending) requestResume() else pause()
    }

    private fun pause() {
        val h = handler ?: return
        if (resumePending) {
            resumePending = false
            h.removeCallbacks(resumeRunnable)
            publishPaused()
            updateNotification()
            return
        }
        if (paused) return
        paused = true
        if (capturing) {
            pauseStartedMs = SystemClock.uptimeMillis()
            h.removeCallbacks(tick)
            h.removeCallbacks(videoTick)
            videoRecorder?.pause()
        } else {
            h.removeCallbacks(countdownTick)
        }
        publishPaused()
        updateNotification()
    }

    private fun publishPaused() {
        RecorderState.state.value = if (capturing) {
            RecState.Recording(clampElapsed(pauseStartedMs - recordStartMs), maxMs, paused = true)
        } else {
            RecState.Countdown(countdownLeft + 1, paused = true)
        }
    }

    private fun requestResume() {
        val h = handler ?: return
        if (capturing) {
            resumePending = true
            RecorderState.state.value = RecState.Recording(clampElapsed(pauseStartedMs - recordStartMs), maxMs)
            h.postDelayed(resumeRunnable, RESUME_DELAY_MS)
        } else {
            paused = false
            countdownLeft += 1
            h.post(countdownTick)
            updateNotification()
        }
    }

    private val resumeRunnable = Runnable {
        if (!sessionActive || !resumePending) return@Runnable
        resumePending = false
        recordStartMs += SystemClock.uptimeMillis() - pauseStartedMs
        paused = false
        lastStateUpdateMs = 0L
        dropTracking = false
        if (mode == CaptureMode.VIDEO) {
            videoRecorder?.resume()
            handler?.post(videoTick)
        } else {
            handler?.post(tick)
        }
        updateNotification()
    }

    private fun startCapture() {
        if (mode == CaptureMode.VIDEO) {
            startVideoCapture()
            return
        }
        try {
            refreshDisplaySize()
            val resized = reconfigure()
            openOutput()
            val frameSize = srcW * srcH
            val budget = Runtime.getRuntime().maxMemory() / 6
            val bufferCount = (budget / (frameSize * 4L)).toInt().coerceIn(2, MAX_BUFFERED_FRAMES)
            val free = ArrayBlockingQueue<IntArray>(bufferCount)
            repeat(bufferCount) { free.offer(IntArray(frameSize)) }
            val work = ArrayBlockingQueue<CapturedFrame>(bufferCount + 1)
            freeBuffers = free
            workQueue = work

            val enc = GifEncoder(outStream!!, outW, outH, quality)
            encoder = enc
            val resampler = if (outW != srcW || outH != srcH) AreaResampler(srcW, srcH, outW, outH) else null
            val scaled = if (resampler != null) IntArray(outW * outH) else null

            encodeError = null
            encodeThread = Thread({ encodeLoop(enc, work, free, resampler, scaled) }, "DarmixRec-encoder")
                .also { it.start() }

            val overlay = bubble
            val needsReference = overlay?.needsReferenceFrame == true
            background = if (needsReference) IntArray(frameSize) else null
            backgroundReady = false
            awaitingReference = needsReference

            capturing = true
            recordStartMs = SystemClock.uptimeMillis()
            tickIndex = 0L
            framesKept = 0
            framesMissed = 0
            dropTracking = false
            lastStateUpdateMs = 0L
            updateNotification()
            if (needsReference) {
                mainHandler.post { bubble?.setHiddenForReference(true) }
                handler?.postDelayed(tick, max(REFERENCE_DELAY_MS, if (resized) RESIZE_SETTLE_MS else 0L))
            } else if (resized) {
                handler?.postDelayed(tick, RESIZE_SETTLE_MS)
            } else {
                handler?.post(tick)
            }
        } catch (e: Throwable) {
            fail("No se pudo empezar a grabar: ${e.message}")
        }
    }

    private fun encodeLoop(
        enc: GifEncoder,
        work: ArrayBlockingQueue<CapturedFrame>,
        free: ArrayBlockingQueue<IntArray>,
        resampler: AreaResampler?,
        scaled: IntArray?,
    ) {
        try {
            while (true) {
                val f = work.take()
                if (f === endMarker) break
                val pixels = if (resampler != null && scaled != null) {
                    resampler.resample(f.pixels, scaled)
                    scaled
                } else {
                    f.pixels
                }
                enc.addFrame(pixels, f.timeMs)
                free.offer(f.pixels)
            }
        } catch (_: InterruptedException) {
        } catch (e: Throwable) {
            val msg = e.message ?: e.javaClass.simpleName
            encodeError = msg
            handler?.post { abortWithError("Error al procesar el GIF: $msg") }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!capturing || paused) return
            val now = SystemClock.uptimeMillis()
            val elapsed = now - recordStartMs
            if (awaitingReference && elapsed > 1500) {
                awaitingReference = false
                mainHandler.post { bubble?.setHiddenForReference(false) }
            }
            try {
                grabFrame(elapsed)
            } catch (e: Throwable) {
                abortWithError("Error al capturar un cuadro: ${e.message}")
                return
            }

            if (now - lastStateUpdateMs >= 250) {
                lastStateUpdateMs = now
                RecorderState.state.value = RecState.Recording(min(elapsed, maxMs), maxMs)
            }
            if (elapsed >= maxMs) {
                finishRecording()
                return
            }
            var next: Long
            var steps = 0
            do {
                tickIndex++
                steps++
                next = recordStartMs + tickIndex * 1000L / fps
            } while (next <= now)
            if (dropTracking) framesMissed += steps - 1
            dropTracking = true
            handler?.postAtTime(this, min(next, recordStartMs + maxMs))
        }
    }

    private fun grabFrame(elapsed: Long) {
        val r = reader ?: return
        val pendingReference = referenceImage
        referenceImage = null
        val image = pendingReference ?: try {
            r.acquireLatestImage()
        } catch (_: IllegalStateException) {
            null
        } ?: return
        try {
            if (image.width != vdW || image.height != vdH) return
            val free = freeBuffers ?: return
            val work = workQueue ?: return
            val buf = free.poll()
            if (buf == null) {
                framesMissed++
                return
            }
            val plane = image.planes[0]
            val stride = plane.rowStride / plane.pixelStride
            val ints = plane.buffer.order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
            for (y in 0 until srcH) {
                ints.position((srcTop + y) * stride + srcLeft)
                ints.get(buf, y * srcW, srcW)
            }
            applyOverlayMask(buf)
            if (work.offer(CapturedFrame(buf, elapsed))) {
                framesKept++
            } else {
                free.offer(buf)
                framesMissed++
            }
        } finally {
            image.close()
        }
    }

    private fun applyOverlayMask(buf: IntArray) {
        val overlay = bubble ?: return
        if (awaitingReference) {
            background?.let { System.arraycopy(buf, 0, it, 0, srcW * srcH) }
            backgroundReady = true
            awaitingReference = false
            mainHandler.post { bubble?.setHiddenForReference(false) }
            return
        }
        if (isAppCapture()) return
        val rects = overlay.maskRects()
        when (overlay.maskKind) {
            MaskKind.INPAINT -> for (rect in rects) inpaint(buf, rect)
            MaskKind.BACKGROUND -> {
                val bg = background ?: return
                if (!backgroundReady) return
                for (rect in rects) restoreFromBackground(buf, bg, rect)
                System.arraycopy(buf, 0, bg, 0, srcW * srcH)
            }
        }
    }

    private fun isAppCapture(): Boolean {
        val cw = callbackW
        val ch = callbackH
        if (cw <= 0 || ch <= 0) return false
        val dw = displayW
        val dh = displayH
        return !((cw == dw && ch == dh) || (cw == dh && ch == dw))
    }

    private fun toBufferRect(area: Rect, margin: Int): Rect? {
        val dw = displayW
        val dh = displayH
        if (dw <= 0 || dh <= 0) return null
        val scale = min(vdW.toDouble() / dw, vdH.toDouble() / dh)
        val offsetX = (vdW - dw * scale) / 2.0
        val offsetY = (vdH - dh * scale) / 2.0
        val x0 = (floor(area.left * scale + offsetX).toInt() - margin - srcLeft).coerceAtLeast(0)
        val x1 = (ceil(area.right * scale + offsetX).toInt() + margin - 1 - srcLeft).coerceAtMost(srcW - 1)
        val y0 = (floor(area.top * scale + offsetY).toInt() - margin - srcTop).coerceAtLeast(0)
        val y1 = (ceil(area.bottom * scale + offsetY).toInt() + margin - 1 - srcTop).coerceAtMost(srcH - 1)
        if (x0 > x1 || y0 > y1) return null
        return Rect(x0, y0, x1, y1)
    }

    private fun isBlackedOut(buf: IntArray, r: Rect): Boolean {
        val center = buf[((r.top + r.bottom) / 2) * srcW + (r.left + r.right) / 2]
        return (center and 0xFF) <= 12 && ((center shr 8) and 0xFF) <= 12 && ((center shr 16) and 0xFF) <= 12
    }

    private fun restoreFromBackground(buf: IntArray, bg: IntArray, area: Rect) {
        val r = toBufferRect(area, 3) ?: return
        if (!isBlackedOut(buf, r)) return
        val width = r.right - r.left + 1
        for (y in r.top..r.bottom) {
            val start = y * srcW + r.left
            System.arraycopy(bg, start, buf, start, width)
        }
    }

    private fun inpaint(buf: IntArray, area: Rect) {
        val r = toBufferRect(area, 2) ?: return
        if (!isBlackedOut(buf, r)) return
        val x0 = r.left
        val x1 = r.right
        val hasLeft = x0 > 0
        val hasRight = x1 < srcW - 1
        if (!hasLeft && !hasRight) return
        val span = x1 - x0 + 2
        for (y in r.top..r.bottom) {
            val row = y * srcW
            val left = if (hasLeft) buf[row + x0 - 1] else buf[row + x1 + 1]
            val right = if (hasRight) buf[row + x1 + 1] else left
            for (x in x0..x1) {
                val t = x - x0 + 1
                val u = span - t
                val rr = ((left and 0xFF) * u + (right and 0xFF) * t) / span
                val gg = (((left shr 8) and 0xFF) * u + ((right shr 8) and 0xFF) * t) / span
                val bb = (((left shr 16) and 0xFF) * u + ((right shr 16) and 0xFF) * t) / span
                buf[row + x] = rr or (gg shl 8) or (bb shl 16) or (0xFF shl 24)
            }
        }
    }

    private fun clampElapsed(ms: Long): Long = if (maxMs > 0) ms.coerceIn(0L, maxMs) else ms.coerceAtLeast(0L)

    private fun startVideoCapture() {
        try {
            refreshDisplaySize()
            reconfigure()
            val dir = GifExport.videoDir(this)
            if (dir.usableSpace < MIN_FREE_BYTES) {
                fail("No hay espacio suficiente para grabar video (se necesitan al menos 300 MB libres).")
                return
            }
            openVideoOutput(dir)
            val recorder = VideoRecorder(
                context = this,
                projection = projection,
                output = outFile!!,
                inW = vdW,
                inH = vdH,
                srcLeft = srcLeft,
                srcTop = srcTop,
                srcW = srcW,
                srcH = srcH,
                fps = fps,
                quality = videoQuality,
                codecChoice = videoCodec,
                audioSource = audioSource,
                maskProvider = { glMask() },
                onFirstFrame = { mainHandler.post { bubble?.setHiddenForReference(false) } },
            )
            recorder.prepare()
            videoRecorder = recorder
            val needsReference = bubble?.needsReferenceFrame == true
            if (needsReference) mainHandler.post { bubble?.setHiddenForReference(true) }
            handler?.postDelayed({ beginVideo(recorder) }, if (needsReference) REFERENCE_DELAY_MS else 0L)
        } catch (e: Throwable) {
            videoRecorder?.abort()
            videoRecorder = null
            fail("No se pudo empezar a grabar el video: ${e.message}")
        }
    }

    private fun beginVideo(recorder: VideoRecorder) {
        if (!sessionActive || videoRecorder !== recorder) return
        try {
            val vd = virtualDisplay ?: error("sin pantalla virtual")
            val old = reader
            vd.surface = recorder.inputSurface
            reader = null
            old?.close()
            recorder.start()
            capturing = true
            recordStartMs = SystemClock.uptimeMillis()
            lastStateUpdateMs = 0L
            lastSpaceCheckMs = recordStartMs
            updateNotification()
            handler?.post(videoTick)
        } catch (e: Throwable) {
            abortWithError("No se pudo empezar a grabar el video: ${e.message}")
        }
    }

    private val videoTick = object : Runnable {
        override fun run() {
            if (!capturing || paused) return
            val now = SystemClock.uptimeMillis()
            val elapsed = now - recordStartMs
            RecorderState.state.value = RecState.Recording(clampElapsed(elapsed), maxMs)
            if (maxMs > 0 && elapsed >= maxMs) {
                finishRecording()
                return
            }
            if (now - lastSpaceCheckMs >= 5000) {
                lastSpaceCheckMs = now
                if (GifExport.videoDir(this@RecorderService).usableSpace < MIN_FREE_BYTES / 2) {
                    finishRecording()
                    return
                }
            }
            handler?.postDelayed(this, 250)
        }
    }

    private fun glMask(): GlMask? {
        val overlay = bubble ?: return null
        if (isAppCapture()) return null
        val dw = displayW
        val dh = displayH
        if (dw <= 0 || dh <= 0) return null
        val scale = min(vdW.toDouble() / dw, vdH.toDouble() / dh)
        val offsetX = (vdW - dw * scale) / 2.0
        val offsetY = (vdH - dh * scale) / 2.0
        val rects = overlay.maskRects().map { r ->
            val x0 = (r.left * scale + offsetX - 2) / vdW
            val x1 = (r.right * scale + offsetX + 2) / vdW
            val yTop = (r.top * scale + offsetY - 2) / vdH
            val yBottom = (r.bottom * scale + offsetY + 2) / vdH
            floatArrayOf(
                x0.coerceIn(0.0, 1.0).toFloat(),
                (1.0 - yBottom).coerceIn(0.0, 1.0).toFloat(),
                x1.coerceIn(0.0, 1.0).toFloat(),
                (1.0 - yTop).coerceIn(0.0, 1.0).toFloat(),
            )
        }
        val mode = if (overlay.maskKind == MaskKind.INPAINT) 1 else 2
        return GlMask(mode, rects.getOrNull(0), rects.getOrNull(1))
    }

    private fun openVideoOutput(dir: File) {
        dir.listFiles()?.forEach { if (it.extension == "mp4") it.delete() }
        val name = "DarmixRec_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        outFile = File(dir, name)
        outStream = null
    }

    private fun finishRecording() {
        if (!sessionActive) return
        finishing = true
        val wasCapturing = capturing
        val stopAt = if (paused && wasCapturing) pauseStartedMs else SystemClock.uptimeMillis()
        capturing = false
        sessionActive = false
        resumePending = false
        handler?.removeCallbacksAndMessages(null)

        var error: String? = null
        var result: RecState.Done? = null
        if (wasCapturing && mode == CaptureMode.VIDEO) {
            RecorderState.state.value = RecState.Saving(0)
            notifyNow()
            try {
                virtualDisplay?.surface = null
            } catch (_: Throwable) {
            }
            val recorder = videoRecorder
            videoRecorder = null
            try {
                val drop = recorder?.let { FrameDrop.measure(it.targetFps, it.framesRendered, it.framesMissed) }
                val frames = recorder?.finish() ?: 0
                releaseCapture()
                result = outFile?.let {
                    val stored = CaptureHistory.add(this, it, drop) ?: it
                    RecState.Done(stored.absolutePath, frames, recorder?.warning)
                }
                outFile = null
            } catch (e: Throwable) {
                discardOutput()
                error = "No se pudo guardar el video: ${e.message}"
            }
        } else if (wasCapturing) {
            val endMs = min(stopAt - recordStartMs, maxMs)
            releaseCapture()
            try {
                val work = workQueue
                work?.put(endMarker)
                RecorderState.state.value = RecState.Saving(work?.size ?: 0)
                notifyNow()
                val t = encodeThread
                while (t != null && t.isAlive) {
                    RecorderState.state.value = RecState.Saving(work?.size ?: 0)
                    t.join(200)
                }
                encodeError?.let { throw IllegalStateException(it) }
                val frames = encoder?.finish(endMs) ?: 0
                outStream?.flush()
                outStream?.close()
                outStream = null
                if (frames == 0) {
                    discardOutput()
                    error = "No se capturó ningún cuadro."
                } else {
                    result = outFile?.let {
                        CaptureHistory.add(this, it, FrameDrop.measure(fps, framesKept, framesMissed))
                        RecState.Done(it.absolutePath, frames)
                    }
                }
            } catch (e: Throwable) {
                discardOutput()
                error = "No se pudo guardar el GIF: ${e.message}"
            }
        }
        releaseAll()
        paused = false
        RecorderState.state.value = error?.let { RecState.Error(it) } ?: result ?: RecState.Idle
        finishing = false
        endSession()
    }

    private fun abortWithError(message: String) {
        if (!sessionActive) return
        fail(message)
    }

    private fun fail(message: String) {
        sessionActive = false
        capturing = false
        paused = false
        resumePending = false
        handler?.removeCallbacksAndMessages(null)
        stopEncoder()
        discardOutput()
        releaseAll()
        RecorderState.state.value = RecState.Error(message)
        endSession()
    }

    private fun stopEncoder() {
        val t = encodeThread ?: return
        t.interrupt()
        try {
            if (Thread.currentThread() !== t) t.join(1500)
        } catch (_: InterruptedException) {
        }
        encodeThread = null
    }

    private fun releaseCapture() {
        try {
            virtualDisplay?.surface = null
        } catch (_: Throwable) {
        }
        try {
            referenceImage?.close()
        } catch (_: Throwable) {
        }
        referenceImage = null
        awaitingReference = false
        try {
            virtualDisplay?.release()
        } catch (_: Throwable) {
        }
        virtualDisplay = null
        try {
            reader?.close()
        } catch (_: Throwable) {
        }
        reader = null
        try {
            projectionCallback?.let { projection?.unregisterCallback(it) }
            projection?.stop()
        } catch (_: Throwable) {
        }
        projection = null
        projectionCallback = null
    }

    private fun releaseAll() {
        releaseCapture()
        videoRecorder?.abort()
        videoRecorder = null
        mainHandler.post { unregisterDisplayListener() }
        encoder = null
        encodeThread = null
        background = null
        backgroundReady = false
        freeBuffers = null
        workQueue = null
        captureThread?.quitSafely()
        captureThread = null
        handler = null
    }

    override fun onDestroy() {
        if (sessionActive) {
            sessionActive = false
            capturing = false
            paused = false
            stopEncoder()
            discardOutput()
            releaseAll()
            RecorderState.state.value = RecState.Idle
        }
        mainHandler.removeCallbacks(endBubble)
        closeBubble()
        unregisterDisplayListener()
        uiScope.cancel()
        super.onDestroy()
    }

    private fun openOutput() {
        val dir = GifExport.tempDir(this)
        dir.listFiles()?.forEach { if (!keepPrevious || it.extension != "gif") it.delete() }
        val name = "DarmixRec_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + ".gif"
        val file = File(dir, name)
        outFile = file
        outStream = BufferedOutputStream(FileOutputStream(file), 128 * 1024)
    }

    private fun discardOutput() {
        try {
            outStream?.close()
        } catch (_: Throwable) {
        }
        outStream = null
        try {
            outFile?.delete()
        } catch (_: Throwable) {
        }
        outFile = null
    }
}
