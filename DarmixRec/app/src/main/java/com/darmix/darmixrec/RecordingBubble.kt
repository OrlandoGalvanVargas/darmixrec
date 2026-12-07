package com.darmix.darmixrec

import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class RecordingBubble(
    context: Context,
    private val onTogglePause: () -> Unit,
    private val onStop: () -> Unit,
    private val onOpenApp: () -> Unit,
) : RecordingOverlay {
    private companion object {
        const val PILL_COLOR = 0xF5111412.toInt()
        const val PANEL_COLOR = 0xF7111412.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val RED = 0xFFFF453A.toInt()
        const val AMBER = 0xFFFFD60A.toInt()
        const val GREEN = 0xFF32D74B.toInt()
        const val SOFT_RED = 0xFFFF6B60.toInt()
        const val BUTTON_SECONDARY = 0xFF2B302D.toInt()
        const val BUTTON_PRIMARY_TEXT = 0xFF111412.toInt()
    }

    private val typeface: Typeface = overlayTypeface(context)

    override val maskKind = MaskKind.INPAINT
    override val needsReferenceFrame = false

    private val ctx: Context = overlayContext(context)
    private val wm: WindowManager = ctx.getSystemService(WindowManager::class.java)
    private val density = ctx.resources.displayMetrics.density

    private val appContext: Context = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var screenWidth: Int = readScreenWidth()
    private var statusBarHeight: Int = readStatusBarHeight()

    private var pillHeight = pillHeightFor(statusBarHeight)
    private var pillY = ((statusBarHeight - pillHeight) / 2).coerceAtLeast(0)
    private val pill: PillView
    private val pillParams: WindowManager.LayoutParams
    private val touchView: View
    private val touchParams: WindowManager.LayoutParams
    private val panel: LinearLayout
    private val panelTitle: TextView
    private val primaryButton: TextView
    private val secondaryButton: TextView
    private val panelParams: WindowManager.LayoutParams

    private var shown = false
    private var panelShown = false
    private var current: RecState = RecState.Idle

    @Volatile private var capturedArea = Rect()

    init {
        pill = PillView(ctx, pillHeight, textSizeFor(pillHeight), dp(10), typeface).apply {
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onPillTap()
            }
            contentDescription = "Controles de grabación"
        }
        pill.setGap(if (Build.VERSION.SDK_INT >= 30) cutoutGap(readCutoutApi30()) else 0)
        pill.fitWithin(availableWidth())
        pillParams = overlayLayoutParams(pill.fixedWidth, pillHeight, ISLAND_GRAVITY, 0, pillY, secure = true)

        touchView = View(ctx).apply {
            isClickable = true
            contentDescription = "Controles de grabación"
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onPillTap()
            }
        }
        touchParams = overlayLayoutParams(max(pill.fixedWidth, dp(132)), dp(26), ISLAND_GRAVITY, 0, statusBarHeight, secure = false)
        updateCapturedArea()

        panelTitle = TextView(ctx).apply {
            setTextColor(WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = this@RecordingBubble.typeface
            gravity = Gravity.CENTER
        }
        primaryButton = button(AMBER, BUTTON_PRIMARY_TEXT) {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onTogglePause()
        }
        secondaryButton = button(BUTTON_SECONDARY, SOFT_RED) {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onStop()
        }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(primaryButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(
                secondaryButton,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { marginStart = dp(10) },
            )
        }
        panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(PANEL_COLOR)
            }
            addView(panelTitle)
            addView(
                row,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(12) },
            )
        }
        panelParams = overlayLayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            ISLAND_GRAVITY,
            0,
            statusBarHeight + dp(8),
            secure = true,
        )
    }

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

    override fun maskRects(): Array<Rect> = arrayOf(capturedArea)

    private fun pillHeightFor(barHeight: Int) = (barHeight - dp(4)).coerceAtLeast(dp(18))

    private fun textSizeFor(height: Int) = minOf(sp(12f), height * 0.52f)

    private fun relayout() {
        if (!shown) return
        screenWidth = readScreenWidth()
        statusBarHeight = readStatusBarHeight()
        pillHeight = pillHeightFor(statusBarHeight)
        pillY = ((statusBarHeight - pillHeight) / 2).coerceAtLeast(0)
        pill.setMetrics(pillHeight, textSizeFor(pillHeight))
        pill.setGap(if (Build.VERSION.SDK_INT >= 30) cutoutGap(readCutoutApi30()) else 0)
        pill.fitWithin(availableWidth())
        pillParams.width = pill.fixedWidth
        pillParams.height = pillHeight
        pillParams.y = pillY
        touchParams.width = max(pill.fixedWidth, dp(132))
        touchParams.y = statusBarHeight
        panelParams.y = statusBarHeight + dp(8)
        try {
            wm.updateViewLayout(pill, pillParams)
            wm.updateViewLayout(touchView, touchParams)
            if (panelShown) wm.updateViewLayout(panel, panelParams)
        } catch (_: Throwable) {
        }
        updateCapturedArea()
        if (Build.VERSION.SDK_INT in 28..29) pill.post { applyLegacyCutout() }
    }

    override fun setHiddenForReference(hidden: Boolean) = Unit

    override fun show(): Boolean {
        if (shown) return true
        return try {
            wm.addView(pill, pillParams)
            wm.addView(touchView, touchParams)
            shown = true
            appContext.registerComponentCallbacks(configCallbacks)
            if (Build.VERSION.SDK_INT in 28..29) pill.post { applyLegacyCutout() }
            true
        } catch (_: Throwable) {
            dismiss()
            false
        }
    }

    override fun dismiss() {
        mainHandler.removeCallbacks(relayoutRunnable)
        if (shown) {
            try {
                appContext.unregisterComponentCallbacks(configCallbacks)
            } catch (_: Throwable) {
            }
        }
        removeSafely(panel)
        removeSafely(touchView)
        removeSafely(pill)
        panelShown = false
        shown = false
    }

    override fun render(state: RecState) {
        current = state
        if (!shown) return
        when (state) {
            RecState.Idle -> {
                pill.setTexts("DARMIXREC", WHITE, "", dot = false)
                setPanel(null)
            }
            is RecState.Countdown -> {
                pill.setTexts(if (state.paused) "PAUSA" else "INICIA", if (state.paused) AMBER else WHITE, "${state.secondsLeft}", dot = state.paused)
                setPanel(if (state.paused) PanelContent("Cuenta regresiva en pausa", "Continuar", "Cancelar") else null)
            }
            is RecState.Recording -> {
                val time = if (state.maxMs > 0) "${clockText(state.elapsedMs)} / ${clockText(state.maxMs)}" else clockText(state.elapsedMs)
                pill.setTexts(if (state.paused) "PAUSA" else "REC", if (state.paused) AMBER else RED, time, dot = true)
                setPanel(if (state.paused) PanelContent("Grabación en pausa · $time", "Reanudar", "Detener") else null)
            }
            is RecState.Saving -> {
                pill.setTexts("GUARDANDO", WHITE, if (state.pendingFrames > 0) "${state.pendingFrames}" else "...", dot = true)
                setPanel(null)
            }
            is RecState.Done -> {
                pill.setTexts("LISTO", GREEN, "Abrir", dot = true)
                setPanel(null)
            }
            is RecState.Error -> {
                pill.setTexts("ERROR", RED, "Abrir", dot = true)
                setPanel(null)
            }
        }
    }

    private class PanelContent(val title: String, val primary: String, val secondary: String)

    private fun setPanel(content: PanelContent?) {
        if (content == null) {
            if (panelShown) {
                removeSafely(panel)
                panelShown = false
            }
            return
        }
        if (panelTitle.text != content.title) panelTitle.text = content.title
        if (primaryButton.text != content.primary) primaryButton.text = content.primary
        if (secondaryButton.text != content.secondary) secondaryButton.text = content.secondary
        if (!panelShown) {
            try {
                wm.addView(panel, panelParams)
                panelShown = true
            } catch (_: Throwable) {
            }
        }
    }

    private fun onPillTap() {
        when (current) {
            is RecState.Countdown, is RecState.Recording -> onTogglePause()
            is RecState.Saving, is RecState.Done, is RecState.Error -> onOpenApp()
            RecState.Idle -> Unit
        }
    }

    private fun applyLegacyCutout() {
        if (Build.VERSION.SDK_INT < 28 || !shown) return
        val cutout = pill.rootWindowInsets?.displayCutout
        val top = cutout?.boundingRects?.firstOrNull { it.top <= 0 && it.bottom <= statusBarHeight + dp(8) }
        val gap = cutoutGap(top)
        pill.setGap(gap)
        pill.fitWithin(availableWidth())
        pillParams.width = pill.fixedWidth
        touchParams.width = max(pill.fixedWidth, dp(132))
        try {
            wm.updateViewLayout(pill, pillParams)
            wm.updateViewLayout(touchView, touchParams)
        } catch (_: Throwable) {
        }
        updateCapturedArea()
    }

    private fun updateCapturedArea() {
        capturedArea = Rect(
            (screenWidth - pill.fixedWidth) / 2,
            pillY,
            (screenWidth + pill.fixedWidth) / 2,
            pillY + pillHeight,
        )
    }

    private fun cutoutGap(rect: Rect?): Int {
        if (rect == null || rect.isEmpty) return 0
        val centered = abs(rect.centerX() - screenWidth / 2) < screenWidth * 0.12f
        if (!centered || rect.width() > screenWidth * 0.6f) return 0
        return rect.width() + dp(14)
    }

    private fun availableWidth(): Int = screenWidth - dp(16)

    private fun readCutoutApi30(): Rect? {
        if (Build.VERSION.SDK_INT < 30) return null
        return wm.currentWindowMetrics.windowInsets.displayCutout?.boundingRectTop
    }

    private fun button(background: Int, textColor: Int, onClick: (View) -> Unit): TextView =
        TextView(ctx).apply {
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = this@RecordingBubble.typeface
            gravity = Gravity.CENTER
            minWidth = dp(104)
            setPadding(dp(18), dp(11), dp(18), dp(11))
            this.background = GradientDrawable().apply {
                cornerRadius = dp(13).toFloat()
                setColor(background)
            }
            isClickable = true
            setOnClickListener(onClick)
        }

    private fun removeSafely(view: View) {
        try {
            if (view.isAttachedToWindow) wm.removeViewImmediate(view)
        } catch (_: Throwable) {
        }
    }

    private fun readScreenWidth(): Int =
        if (Build.VERSION.SDK_INT >= 30) {
            wm.currentWindowMetrics.bounds.width()
        } else {
            val m = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(m)
            m.widthPixels
        }

    private fun readStatusBarHeight(): Int {
        if (Build.VERSION.SDK_INT >= 30) {
            val top = wm.currentWindowMetrics.windowInsets
                .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
            if (top > 0) return top
        }
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) ctx.resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun dp(v: Int): Int = (v * density).roundToInt()

    private fun sp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, ctx.resources.displayMetrics)

    private class PillView(
        context: Context,
        private var pillHeight: Int,
        textSize: Float,
        private val padding: Int,
        typeface: Typeface,
    ) : View(context) {
        private val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PILL_COLOR }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val leftPaint = textPaint(textSize, typeface).apply { letterSpacing = 0.06f }
        private val rightPaint = textPaint(textSize, typeface)
        private val bounds = RectF()
        private var spacing = textSize * 0.6f
        private var leftSlot = 0f
        private var rightSlot = 0f
        private var gap = 0
        private var compact = false

        var fixedWidth: Int = 0
            private set

        private var leftText = ""
        private var rightText = ""
        private var showDot = false

        init {
            measureSlots()
            setGap(0)
        }

        private val dotSize: Float get() = pillHeight * 0.34f
        private val dotSpace: Float get() = dotSize + spacing * 0.7f

        private fun measureSlots() {
            val leftCandidates = listOf("INICIA", "REC", "PAUSA", "GUARDANDO", "LISTO", "ERROR", "DARMIXREC")
            val rightCandidates = listOf("00:00 / 00:00", "0:00:00", "Abrir", "999", "...")
            leftSlot = if (compact) dotSize else dotSpace + leftCandidates.maxOf { leftPaint.measureText(it) }
            rightSlot = rightCandidates.maxOf { rightPaint.measureText(it) }
        }

        fun setMetrics(height: Int, textSize: Float) {
            if (height == pillHeight && textSize == leftPaint.textSize) return
            pillHeight = height
            leftPaint.textSize = textSize
            rightPaint.textSize = textSize
            spacing = textSize * 0.6f
            compact = false
            measureSlots()
            setGap(gap)
        }

        fun fitWithin(available: Int) {
            if (compact) {
                compact = false
                measureSlots()
                setGap(gap)
            }
            if (fixedWidth > available) {
                compact = true
                measureSlots()
                setGap(gap)
            }
        }

        fun setGap(value: Int) {
            gap = value
            fixedWidth = if (gap > 0) {
                (gap + 2 * (max(leftSlot, rightSlot) + 2 * padding)).roundToInt()
            } else {
                (leftSlot + spacing + rightSlot + 2 * padding + pillHeight * 0.4f).roundToInt()
            }
            requestLayout()
            invalidate()
        }

        private fun textPaint(size: Float, face: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = size
            typeface = face
            fontFeatureSettings = "tnum"
            color = WHITE
        }

        fun setTexts(left: String, leftColor: Int, right: String, dot: Boolean) {
            if (left == leftText && right == rightText && leftPaint.color == leftColor && dot == showDot) return
            leftText = left
            rightText = right
            showDot = dot
            leftPaint.color = leftColor
            dotPaint.color = leftColor
            contentDescription = if (right.isEmpty()) left else "$left $right"
            invalidate()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            setMeasuredDimension(fixedWidth, pillHeight)
        }

        private fun leftWidth(): Float = when {
            compact -> if (showDot) dotSize else 0f
            showDot -> dotSpace + leftPaint.measureText(leftText)
            else -> leftPaint.measureText(leftText)
        }

        private fun drawLeft(canvas: Canvas, start: Float, baseline: Float) {
            val cy = height / 2f
            if (showDot) canvas.drawCircle(start + dotSize / 2f, cy, dotSize / 2f, dotPaint)
            if (!compact) {
                val textStart = if (showDot) start + dotSpace else start
                canvas.drawText(leftText, textStart, baseline, leftPaint)
            }
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            bounds.set(0f, 0f, w, h)
            canvas.drawRoundRect(bounds, h / 2f, h / 2f, background)
            val baseline = h / 2f - (leftPaint.descent() + leftPaint.ascent()) / 2f
            val lw = leftWidth()
            val rightWidth = rightPaint.measureText(rightText)
            if (gap > 0) {
                val half = (w - gap) / 2f
                drawLeft(canvas, (half - lw) / 2f, baseline)
                canvas.drawText(rightText, half + gap + (half - rightWidth) / 2f, baseline, rightPaint)
            } else {
                val hasRight = rightText.isNotEmpty()
                val between = if (lw > 0f && hasRight) spacing else 0f
                val total = lw + between + if (hasRight) rightWidth else 0f
                val start = (w - total) / 2f
                drawLeft(canvas, start, baseline)
                if (hasRight) canvas.drawText(rightText, start + lw + between, baseline, rightPaint)
            }
        }
    }
}
