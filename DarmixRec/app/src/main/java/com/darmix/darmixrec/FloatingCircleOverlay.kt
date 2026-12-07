package com.darmix.darmixrec

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import kotlin.math.hypot
import kotlin.math.roundToInt

class FloatingCircleOverlay(
    context: Context,
    private val onTogglePause: () -> Unit,
    private val onStop: () -> Unit,
    private val onOpenApp: () -> Unit,
) : RecordingOverlay {
    private companion object {
        const val PREFS = "darmixrec_overlay"
        const val KEY_X = "circle_x"
        const val KEY_Y = "circle_y"
        const val CIRCLE_COLOR = 0xF2111412.toInt()
        const val TRACK_COLOR = 0xFF3A3F3B.toInt()
        const val STOP_COLOR = 0xFFFF6B60.toInt()
        const val SNAP_MS = 260L
        const val WHITE = 0xFFFFFFFF.toInt()
        const val RED = 0xFFFF453A.toInt()
        const val AMBER = 0xFFFFD60A.toInt()
        const val GREEN = 0xFF32D74B.toInt()
        const val DRAG_SETTLE_MS = 350L
    }

    override val maskKind = MaskKind.BACKGROUND
    override val needsReferenceFrame = true

    private val ctx: Context = overlayContext(context)
    private val wm: WindowManager = ctx.getSystemService(WindowManager::class.java)
    private val density = ctx.resources.displayMetrics.density
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop

    private val appContext: Context = context.applicationContext
    private var screen: Rect = readScreenBounds()
    private val size = dp(60)
    private val closeSize = dp(42)

    private val typeface = overlayTypeface(context)
    private val circle = CircleView(ctx, sp(14f), sp(8.5f), dp(3).toFloat(), typeface)
    private var snapAnimator: ValueAnimator? = null
    private val circleParams: WindowManager.LayoutParams
    private val close = CloseView(ctx, dp(13).toFloat())
    private val closeParams: WindowManager.LayoutParams

    private var shown = false
    private var circleAttached = false
    private var hiddenForReference = false
    private var closeShown = false
    private var current: RecState = RecState.Idle
    private var previousRect: Rect? = null

    @Volatile private var rects: Array<Rect> = emptyArray()

    private val relayoutRunnable = Runnable { relayout() }

    private val configCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            relayout()
            mainHandler.removeCallbacks(relayoutRunnable)
            mainHandler.postDelayed(relayoutRunnable, 250)
        }

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Unit
    }

    private fun relayout() {
        if (!shown) return
        screen = readScreenBounds()
        circleParams.x = clampX(circleParams.x)
        circleParams.y = clampY(circleParams.y)
        if (circleAttached) {
            try {
                wm.updateViewLayout(circle, circleParams)
            } catch (_: Throwable) {
            }
        }
        if (closeShown) positionClose(update = true)
        previousRect = null
        rects = arrayOf(currentRect())
    }

    private val settle = Runnable {
        previousRect = null
        rects = arrayOf(currentRect())
    }

    init {
        val startX = prefs.getInt(KEY_X, screen.width() - size - dp(12))
        val startY = prefs.getInt(KEY_Y, (screen.height() * 0.35f).roundToInt())
        circleParams = overlayLayoutParams(size, size, Gravity.TOP or Gravity.START, clampX(startX), clampY(startY), secure = true)
        closeParams = overlayLayoutParams(closeSize, closeSize, Gravity.TOP or Gravity.START, 0, 0, secure = true)
        circle.contentDescription = "Controles de grabación"
        close.contentDescription = "Detener grabación"
        close.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onStop()
        }
        attachDrag()
        rects = arrayOf(currentRect())
    }

    override fun maskRects(): Array<Rect> = rects

    override fun show(): Boolean {
        if (shown) return true
        return try {
            wm.addView(circle, circleParams)
            circleAttached = true
            shown = true
            appContext.registerComponentCallbacks(configCallbacks)
            true
        } catch (_: Throwable) {
            dismiss()
            false
        }
    }

    override fun dismiss() {
        snapAnimator?.cancel()
        snapAnimator = null
        mainHandler.removeCallbacks(settle)
        mainHandler.removeCallbacks(relayoutRunnable)
        if (shown) {
            try {
                appContext.unregisterComponentCallbacks(configCallbacks)
            } catch (_: Throwable) {
            }
        }
        removeSafely(close)
        removeSafely(circle)
        circleAttached = false
        closeShown = false
        shown = false
    }

    override fun setHiddenForReference(hidden: Boolean) {
        if (!shown || hiddenForReference == hidden) return
        hiddenForReference = hidden
        if (hidden) {
            removeSafely(close)
            closeShown = false
            removeSafely(circle)
            circleAttached = false
        } else {
            try {
                wm.addView(circle, circleParams)
                circleAttached = true
            } catch (_: Throwable) {
            }
            render(current)
        }
    }

    override fun render(state: RecState) {
        current = state
        if (!shown) return
        when (state) {
            RecState.Idle -> circle.set("REC", "", WHITE, 0f)
            is RecState.Countdown -> circle.set(
                "${state.secondsLeft}",
                if (state.paused) "PAUSA" else "",
                if (state.paused) AMBER else WHITE,
                1f,
            )
            is RecState.Recording -> circle.set(
                clockText(state.elapsedMs),
                if (state.paused) "PAUSA" else "",
                if (state.paused) AMBER else RED,
                if (state.maxMs > 0) (state.elapsedMs.toFloat() / state.maxMs).coerceIn(0f, 1f) else 0f,
            )
            is RecState.Saving -> circle.set(if (state.pendingFrames > 0) "${state.pendingFrames}" else "...", "GUARDANDO", WHITE, 1f)
            is RecState.Done -> circle.set("Listo", "ABRIR", GREEN, 1f)
            is RecState.Error -> circle.set("Error", "ABRIR", RED, 1f)
        }
        val wantsClose = (state is RecState.Countdown && state.paused) || (state is RecState.Recording && state.paused)
        setCloseVisible(wantsClose && circleAttached)
    }

    private fun setCloseVisible(visible: Boolean) {
        if (visible == closeShown) {
            if (visible) positionClose(update = true)
            return
        }
        if (visible) {
            positionClose(update = false)
            try {
                wm.addView(close, closeParams)
                closeShown = true
            } catch (_: Throwable) {
            }
        } else {
            removeSafely(close)
            closeShown = false
        }
    }

    private fun positionClose(update: Boolean) {
        val gapPx = dp(10)
        closeParams.x = circleParams.x + (size - closeSize) / 2
        val above = circleParams.y - closeSize - gapPx
        closeParams.y = if (above >= screen.top + dp(8)) above else circleParams.y + size + gapPx
        if (update && closeShown) {
            try {
                wm.updateViewLayout(close, closeParams)
            } catch (_: Throwable) {
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDrag() {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        circle.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    snapAnimator = null
                    downX = e.rawX
                    downY = e.rawY
                    startX = circleParams.x
                    startY = circleParams.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!dragging && hypot(dx, dy) > touchSlop) dragging = true
                    if (dragging) {
                        circleParams.x = clampX(startX + dx.roundToInt())
                        circleParams.y = clampY(startY + dy.roundToInt())
                        try {
                            wm.updateViewLayout(circle, circleParams)
                        } catch (_: Throwable) {
                        }
                        if (closeShown) positionClose(update = true)
                        publishMovingRect()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        snapToEdge()
                    } else {
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        v.performClick()
                        onTap()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
    }

    private fun snapToEdge() {
        val margin = dp(8)
        val left = screen.left + margin
        val right = screen.right - size - margin
        val target = if (circleParams.x + size / 2 < screen.centerX()) left else right
        val from = circleParams.x
        if (from == target) {
            finishSnap()
            return
        }
        snapAnimator = ValueAnimator.ofInt(from, target).apply {
            duration = SNAP_MS
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { animator ->
                if (!circleAttached) return@addUpdateListener
                circleParams.x = clampX(animator.animatedValue as Int)
                try {
                    wm.updateViewLayout(circle, circleParams)
                } catch (_: Throwable) {
                }
                if (closeShown) positionClose(update = true)
                publishMovingRect()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (snapAnimator === animation) snapAnimator = null
                    finishSnap()
                }
            })
            start()
        }
    }

    private fun finishSnap() {
        prefs.edit().putInt(KEY_X, circleParams.x).putInt(KEY_Y, circleParams.y).apply()
        mainHandler.removeCallbacks(settle)
        mainHandler.postDelayed(settle, DRAG_SETTLE_MS)
    }

    private fun publishMovingRect() {
        val now = currentRect()
        val before = previousRect
        rects = if (before != null) arrayOf(now, before) else arrayOf(now)
        previousRect = now
        mainHandler.removeCallbacks(settle)
        mainHandler.postDelayed(settle, DRAG_SETTLE_MS)
    }

    private fun onTap() {
        when (current) {
            is RecState.Countdown, is RecState.Recording -> onTogglePause()
            is RecState.Saving, is RecState.Done, is RecState.Error -> onOpenApp()
            RecState.Idle -> Unit
        }
    }

    private fun currentRect() = Rect(circleParams.x, circleParams.y, circleParams.x + size, circleParams.y + size)

    private fun clampX(x: Int) = x.coerceIn(screen.left, screen.right - size)

    private fun clampY(y: Int) = y.coerceIn(screen.top, screen.bottom - size)

    private fun removeSafely(view: View) {
        try {
            if (view.isAttachedToWindow) wm.removeViewImmediate(view)
        } catch (_: Throwable) {
        }
    }

    private fun readScreenBounds(): Rect =
        if (Build.VERSION.SDK_INT >= 30) {
            Rect(wm.currentWindowMetrics.bounds)
        } else {
            val m = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(m)
            Rect(0, 0, m.widthPixels, m.heightPixels)
        }

    private fun dp(v: Int): Int = (v * density).roundToInt()

    private fun sp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, ctx.resources.displayMetrics)

    private class CircleView(
        context: Context,
        mainSize: Float,
        subSize: Float,
        private val stroke: Float,
        typeface: Typeface,
    ) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CIRCLE_COLOR }
        private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = TRACK_COLOR
        }
        private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        private val baseMainSize = mainSize
        private val baseSubSize = subSize
        private val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = mainSize
            this.typeface = typeface
            fontFeatureSettings = "tnum"
            textAlign = Paint.Align.CENTER
            color = WHITE
        }
        private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = subSize
            this.typeface = typeface
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.08f
        }
        private val oval = RectF()
        private var main = ""
        private var sub = ""
        private var accent = WHITE
        private var progress = 0f

        fun set(mainText: String, subText: String, accentColor: Int, progressValue: Float) {
            val stepped = (progressValue * 120f).roundToInt() / 120f
            if (mainText == main && subText == sub && accentColor == accent && stepped == progress) return
            main = mainText
            sub = subText
            accent = accentColor
            progress = stepped
            contentDescription = if (subText.isEmpty()) mainText else "$mainText $subText"
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val r = minOf(w, h) / 2f
            canvas.drawCircle(w / 2f, h / 2f, r, fill)
            val inset = stroke / 2f + stroke
            oval.set(inset, inset, w - inset, h - inset)
            canvas.drawArc(oval, 0f, 360f, false, track)
            if (progress > 0f) {
                arc.color = accent
                canvas.drawArc(oval, -90f, 360f * progress, false, arc)
            }
            subPaint.color = accent
            mainPaint.textSize = baseMainSize
            val maxTextWidth = w * 0.74f
            val measured = mainPaint.measureText(main)
            if (measured > maxTextWidth) mainPaint.textSize = baseMainSize * maxTextWidth / measured
            subPaint.textSize = baseSubSize
            val subMeasured = subPaint.measureText(sub)
            if (subMeasured > maxTextWidth) subPaint.textSize = baseSubSize * maxTextWidth / subMeasured
            if (sub.isEmpty()) {
                val baseline = h / 2f - (mainPaint.descent() + mainPaint.ascent()) / 2f
                canvas.drawText(main, w / 2f, baseline, mainPaint)
            } else {
                val mainHeight = mainPaint.descent() - mainPaint.ascent()
                val subHeight = subPaint.descent() - subPaint.ascent()
                val top = (h - mainHeight - subHeight) / 2f
                canvas.drawText(main, w / 2f, top - mainPaint.ascent(), mainPaint)
                canvas.drawText(sub, w / 2f, top + mainHeight - subPaint.ascent(), subPaint)
            }
        }
    }

    private class CloseView(context: Context, private val corner: Float) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CIRCLE_COLOR }
        private val stop = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = STOP_COLOR }
        private val body = RectF()
        private val square = RectF()

        init {
            isClickable = true
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            body.set(0f, 0f, w, h)
            canvas.drawRoundRect(body, corner, corner, fill)
            val side = minOf(w, h) * 0.34f
            square.set((w - side) / 2f, (h - side) / 2f, (w + side) / 2f, (h + side) / 2f)
            canvas.drawRoundRect(square, side * 0.22f, side * 0.22f, stop)
        }
    }
}
