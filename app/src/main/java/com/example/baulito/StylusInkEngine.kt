package com.example.baulito

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.os.Build
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Latch de botón lateral para Lenovo Tab Pen Plus y lápices USI/AES/Bluetooth.
 */
object StylusHardwareButtonLatch {
    private var keyHeld by mutableStateOf(false)
    private var motionHeld by mutableStateOf(false)

    val isEraserHeld: Boolean
        get() = keyHeld || motionHeld

    private const val STYLUS_BUTTON_MASK =
        MotionEvent.BUTTON_STYLUS_PRIMARY or
                MotionEvent.BUTTON_STYLUS_SECONDARY or
                MotionEvent.BUTTON_SECONDARY or
                MotionEvent.BUTTON_TERTIARY

    fun onMotionEvent(event: MotionEvent) {
        if (event.pointerCount > 0 && event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
            motionHeld = (event.buttonState and STYLUS_BUTTON_MASK) != 0
        }
    }

    fun onKeyEvent(keyCode: Int, isDown: Boolean): Boolean {
        if (!isStylusKey(keyCode)) return false
        keyHeld = isDown
        return true
    }

    fun releaseAll() {
        keyHeld = false
        motionHeld = false
    }

    private fun isStylusKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY ||
                keyCode == KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY ||
                keyCode == KeyEvent.KEYCODE_STYLUS_BUTTON_TERTIARY ||
                keyCode == KeyEvent.KEYCODE_STYLUS_BUTTON_TAIL ||
                keyCode == KeyEvent.KEYCODE_BUTTON_THUMBL ||
                keyCode == KeyEvent.KEYCODE_BUTTON_THUMBR
}

/**
 * Filtro 1-Euro causal de alta respuesta:
 * Filtra micro-vibraciones sin crear efecto "banda elástica" ni arrastrar puntos pasados.
 */
class XnotesStabilizer(
    density: Float
) {
    // Trail corto (3.2 dp) y crossover alto para que la tinta esté pegada a la punta del lápiz
    private val trail = 3.2 * density
    private val crossover = 2.0 * PI * 18.0 * density
    private val beta = 1.0 / (2.0 * PI * trail)
    private val minCutoff = crossover / (2.0 * PI * trail)

    var x = 0.0
        private set
    var y = 0.0
        private set

    private var nibX = 0.0
    private var nibY = 0.0
    private var vx = 0.0
    private var vy = 0.0
    private var timeMs = 0.0
    private var initialized = false

    fun start(px: Double, py: Double, tMs: Double) {
        x = px
        y = py
        nibX = px
        nibY = py
        vx = 0.0
        vy = 0.0
        timeMs = tMs
        initialized = true
    }

    fun step(px: Double, py: Double, tMs: Double): Pair<Double, Double> {
        if (!initialized) {
            start(px, py, tMs)
            return x to y
        }
        var dt = (tMs - timeMs) / 1000.0
        if (!(dt > 1e-4)) dt = 1e-3
        timeMs = tMs

        val ad = alpha(dt, 14.0)
        vx += ad * ((px - nibX) / dt - vx)
        vy += ad * ((py - nibY) / dt - vy)
        nibX = px
        nibY = py

        val cutoff = minCutoff + beta * hypot(vx, vy)
        val a = alpha(dt, cutoff)
        x += a * (px - x)
        y += a * (py - y)
        return x to y
    }

    private fun alpha(dt: Double, fc: Double): Double {
        val r = 2.0 * PI * fc * dt
        return r / (r + 1.0)
    }
}

/**
 * Motor de construcción de cinta de tinta causal:
 * Los puntos ya emitidos mantienen sus coordenadas exactas (no se desplazan al seguir escribiendo).
 */
object XnotesStrokeEngine {
    const val PRESSURE_CURVE_K = 8.0
    const val CAP_HOLD_SAMPLES = 3
    const val MIN_TANGENT_LEN = 1e-6
    const val MIN_STEP = 1e-9
    const val MIN_WIDTH_FACTOR = 0.25

    fun logisticEase(x: Double, k: Double = PRESSURE_CURVE_K): Double {
        if (k <= 0.0) return x.coerceIn(0.0, 1.0)
        val c = x.coerceIn(0.0, 1.0)
        val lo = 1.0 / (1.0 + exp(k * 0.5))
        val hi = 1.0 / (1.0 + exp(-k * 0.5))
        val raw = 1.0 / (1.0 + exp(-k * (c - 0.5)))
        return ((raw - lo) / (hi - lo)).coerceIn(0.0, 1.0)
    }

    fun emaByArc(values: DoubleArray, steps: DoubleArray, lambda: Double): DoubleArray {
        val n = values.size
        if (n == 0 || lambda <= 0.0) return values.copyOf()
        val out = DoubleArray(n)
        out[0] = values[0]
        for (i in 1 until n) {
            val d = steps[i]
            if (d <= MIN_STEP) {
                out[i] = out[i - 1]
            } else {
                val decay = exp(-d / lambda)
                val slope = (values[i] - values[i - 1]) * lambda * (1.0 - decay) / d
                out[i] = decay * out[i - 1] + values[i] - decay * values[i - 1] - slope
            }
        }
        return out
    }

    private fun holdEndPressure(p: DoubleArray) {
        val n = p.size
        val w = min(CAP_HOLD_SAMPLES, (n - 1) / 2)
        if (w < 1) return
        val headFloor = p[w]
        for (i in 0 until w) if (p[i] < headFloor) p[i] = headFloor
        val tailFloor = p[n - 1 - w]
        for (i in n - w until n) if (p[i] < tailFloor) p[i] = tailFloor
    }

    fun buildNativeRibbonPath(
        samples: List<NoteSample>,
        canvasWidth: Float,
        canvasHeight: Float,
        baseWidthPx: Float,
        pressureSensitive: Boolean,
        isHighlighter: Boolean,
        outPath: Path = Path()
    ): Path {
        outPath.reset()
        val n = samples.size
        if (n == 0 || canvasWidth <= 0f || canvasHeight <= 0f) return outPath

        // Las posiciones (sx, sy) ya vienen estabilizadas de forma causal: NO se re-suavizan
        // retroactivamente para que lo ya escrito jamás se mueva al continuar el trazo.
        val sx = DoubleArray(n) { samples[it].x.toDouble() * canvasWidth }
        val sy = DoubleArray(n) { samples[it].y.toDouble() * canvasHeight }
        val rawP = DoubleArray(n) { samples[it].pressure.toDouble().coerceIn(0.05, 1.0) }

        val steps = DoubleArray(n)
        for (i in 1 until n) {
            steps[i] = hypot(sx[i] - sx[i - 1], sy[i] - sy[i - 1])
        }

        // Solo suavizamos el canal de presión para que el grosor transicione como tinta real
        val pressureLambda = max(1.0, baseWidthPx * 0.25)
        val sp = emaByArc(rawP, steps, pressureLambda)

        val usePressure = pressureSensitive && !isHighlighter
        if (usePressure) holdEndPressure(sp)

        fun radiusAt(idx: Int): Float {
            if (isHighlighter) {
                return (baseWidthPx / 2.0).toFloat().coerceAtLeast(3f)
            }
            val pEff = if (usePressure) logisticEase(sp[idx]) else 0.72
            val factor = MIN_WIDTH_FACTOR + (1.0 - MIN_WIDTH_FACTOR) * pEff
            return ((baseWidthPx * factor) / 2.0).toFloat().coerceAtLeast(0.8f)
        }

        if (n == 1) {
            outPath.addCircle(sx[0].toFloat(), sy[0].toFloat(), radiusAt(0), Path.Direction.CW)
            return outPath
        }

        val leftX = FloatArray(n)
        val leftY = FloatArray(n)
        val rightX = FloatArray(n)
        val rightY = FloatArray(n)
        var lastTx = 1.0
        var lastTy = 0.0

        // Tangentes hacia atrás (causales): el vértice i depende únicamente de (i - 1 -> i),
        // garantizando que añadir el punto i + 1 no altere los vértices anteriores.
        for (i in 0 until n) {
            val dx: Double
            val dy: Double
            if (i == 0) {
                dx = sx[1] - sx[0]
                dy = sy[1] - sy[0]
            } else {
                dx = sx[i] - sx[i - 1]
                dy = sy[i] - sy[i - 1]
            }
            val len = hypot(dx, dy)
            val tx: Double
            val ty: Double
            if (len < MIN_TANGENT_LEN) {
                tx = lastTx
                ty = lastTy
            } else {
                tx = dx / len
                ty = dy / len
                lastTx = tx
                lastTy = ty
            }

            val nx = -ty
            val ny = tx
            val r = radiusAt(i)
            leftX[i] = (sx[i] - nx * r).toFloat()
            leftY[i] = (sy[i] - ny * r).toFloat()
            rightX[i] = (sx[i] + nx * r).toFloat()
            rightY[i] = (sy[i] + ny * r).toFloat()
        }

        outPath.moveTo(leftX[0], leftY[0])
        for (i in 1 until n) {
            outPath.lineTo(leftX[i], leftY[i])
        }
        for (i in n - 1 downTo 0) {
            outPath.lineTo(rightX[i], rightY[i])
        }
        outPath.close()

        if (!isHighlighter) {
            outPath.addCircle(sx[0].toFloat(), sy[0].toFloat(), radiusAt(0), Path.Direction.CW)
            outPath.addCircle(sx[n - 1].toFloat(), sy[n - 1].toFloat(), radiusAt(n - 1), Path.Direction.CW)
        }

        return outPath
    }

    fun hitTestSamples(
        pts: List<NoteSample>,
        normX: Float,
        normY: Float,
        tolerance: Float = 0.032f
    ): Boolean {
        if (pts.isEmpty()) return false
        if (pts.size == 1) {
            return hypot(pts[0].x - normX, pts[0].y - normY) <= tolerance
        }
        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            if (distanceToSegment(normX, normY, a.x, a.y, b.x, b.y) <= tolerance) {
                return true
            }
        }
        return false
    }

    fun hitTestHighlight(
        hl: PdfHighlight,
        normX: Float,
        normY: Float,
        tolerance: Float = 0.035f
    ): Boolean {
        val samples = hl.safeSamples
        if (samples.isNotEmpty()) {
            return hitTestSamples(samples, normX, normY, tolerance)
        }
        val l = min(hl.startX, hl.endX) - tolerance
        val r = max(hl.startX, hl.endX) + tolerance
        val t = min(hl.startY, hl.endY) - tolerance
        val b = max(hl.startY, hl.endY) + tolerance
        return normX in l..r && normY in t..b
    }

    private fun distanceToSegment(
        px: Float, py: Float,
        ax: Float, ay: Float,
        bx: Float, by: Float
    ): Float {
        val vx = bx - ax
        val vy = by - ay
        val wx = px - ax
        val wy = py - ay
        val c1 = wx * vx + wy * vy
        if (c1 <= 0f) return hypot(px - ax, py - ay)
        val c2 = vx * vx + vy * vy
        if (c2 <= c1) return hypot(px - bx, py - by)
        val t = c1 / c2
        val projX = ax + t * vx
        val projY = ay + t * vy
        return hypot(px - projX, py - projY)
    }
}

/**
 * Vista nativa de tinta con anclaje inmediato en papel (cero desplazamiento de trazos previos).
 */
class XnotesInkCanvasView(context: Context) : View(context) {

    var pageIndex: Int = 0
    var paperPattern: NotePaperPattern = NotePaperPattern.LINES
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var isNightMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                rebuildDryBitmap()
                invalidate()
            }
        }

    var paperBgColor: Int = 0xFFFCFBF7.toInt()
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var rulingLineColor: Int = 0x5590A4AE
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var isEraserMode: Boolean = false
    var isHighlighterMode: Boolean = false
    var activeColorHex: Long = 0xFF1A1C1EL
    var activeWidthRatio: Float = 0.0045f
    var touchDrawEnabled: Boolean = false
    var isPdfHighlightOverlay: Boolean = false
    var isDrawingEnabled: Boolean = true

    var onStylusActiveChanged: ((Boolean) -> Unit)? = null
    var onStrokeCommitted: ((NoteStroke) -> Unit)? = null
    var onStrokesErased: ((Set<String>) -> Unit)? = null
    var onSingleTap: (() -> Unit)? = null

    private var committedStrokes: List<NoteStroke> = emptyList()
    private val pendingDeletedIds = HashSet<String>()
    private val activeSamples = ArrayList<NoteSample>(256)
    private val stabilizer = XnotesStabilizer(resources.displayMetrics.density)

    private var dryBitmap: Bitmap? = null
    private var dryCanvas: Canvas? = null
    private val livePath = Path()
    private val tempPath = Path()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val rulingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * resources.displayMetrics.density
    }
    private val eraserCursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
        color = 0x99EF5350.toInt()
    }

    private var isDrawingGesture = false
    private var isErasingGesture = false
    private var eraserCursorX = -1f
    private var eraserCursorY = -1f
    private var downTouchX = 0f
    private var downTouchY = 0f
    private var movedTooMuchForTap = false

    init {
        setWillNotDraw(false)
        isFocusable = true
    }

    fun setStrokes(newStrokes: List<NoteStroke>) {
        if (committedStrokes == newStrokes && pendingDeletedIds.isEmpty()) return
        committedStrokes = newStrokes
        pendingDeletedIds.clear()
        rebuildDryBitmap()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            dryBitmap?.recycle()
            dryBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            dryCanvas = Canvas(dryBitmap!!)
            rebuildDryBitmap()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        dryBitmap?.recycle()
        dryBitmap = null
        dryCanvas = null
    }

    private fun rebuildDryBitmap() {
        val canvas = dryCanvas ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawColor(0, PorterDuff.Mode.CLEAR)
        val visible = committedStrokes.filterNot { it.id in pendingDeletedIds }

        for (stroke in visible) {
            if (!stroke.isHighlighter) continue
            XnotesStrokeEngine.buildNativeRibbonPath(
                samples = stroke.samples,
                canvasWidth = w,
                canvasHeight = h,
                baseWidthPx = w * stroke.baseWidthRatio,
                pressureSensitive = false,
                isHighlighter = true,
                outPath = tempPath
            )
            fillPaint.color = stroke.colorHex.toInt()
            fillPaint.alpha = 108
            canvas.drawPath(tempPath, fillPaint)
        }

        for (stroke in visible) {
            if (stroke.isHighlighter) continue
            val resolvedColor = if (isNightMode && stroke.colorHex == 0xFF1A1C1EL) {
                0xFFF2F4F3.toInt()
            } else {
                stroke.colorHex.toInt()
            }
            XnotesStrokeEngine.buildNativeRibbonPath(
                samples = stroke.samples,
                canvasWidth = w,
                canvasHeight = h,
                baseWidthPx = w * stroke.baseWidthRatio,
                pressureSensitive = stroke.pressureSensitive,
                isHighlighter = false,
                outPath = tempPath
            )
            fillPaint.color = resolvedColor
            fillPaint.alpha = 255
            canvas.drawPath(tempPath, fillPaint)
        }
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        StylusHardwareButtonLatch.onMotionEvent(event)
        if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
            val sidePressed = (event.buttonState and (
                    MotionEvent.BUTTON_STYLUS_PRIMARY or
                            MotionEvent.BUTTON_STYLUS_SECONDARY or
                            MotionEvent.BUTTON_SECONDARY
                    )) != 0 || StylusHardwareButtonLatch.isEraserHeld

            if (sidePressed || isEraserMode) {
                eraserCursorX = event.x
                eraserCursorY = event.y
                invalidate()
            } else if (eraserCursorX >= 0f) {
                eraserCursorX = -1f
                eraserCursorY = -1f
                invalidate()
            }
        }
        return super.onHoverEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        StylusHardwareButtonLatch.onMotionEvent(event)
        if (!isDrawingEnabled) return false

        val isStylus = event.pointerCount > 0 && event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
        val canDraw = isStylus || touchDrawEnabled

        if (!canDraw) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downTouchX = event.x
                    downTouchY = event.y
                    movedTooMuchForTap = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (hypot(event.x - downTouchX, event.y - downTouchY) > 14f) {
                        movedTooMuchForTap = true
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!movedTooMuchForTap) onSingleTap?.invoke()
                }
            }
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            requestUnbufferedDispatch(event)
        }

        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)

        val sideButtonDown = (event.buttonState and (
                MotionEvent.BUTTON_STYLUS_PRIMARY or
                        MotionEvent.BUTTON_STYLUS_SECONDARY or
                        MotionEvent.BUTTON_SECONDARY
                )) != 0 || StylusHardwareButtonLatch.isEraserHeld

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                isDrawingGesture = true
                if (isStylus) onStylusActiveChanged?.invoke(true)

                isErasingGesture = isEraserMode || sideButtonDown
                activeSamples.clear()
                pendingDeletedIds.clear()

                if (isErasingGesture) {
                    eraserCursorX = event.x
                    eraserCursorY = event.y
                    eraseAtPoint(event.x, event.y, w, h)
                } else {
                    eraserCursorX = -1f
                    eraserCursorY = -1f
                    stabilizer.start(event.x.toDouble(), event.y.toDouble(), event.eventTime.toDouble())
                    activeSamples.add(
                        NoteSample(
                            x = (event.x / w).coerceIn(0f, 1f),
                            y = (event.y / h).coerceIn(0f, 1f),
                            pressure = if (isStylus) event.pressure.coerceIn(0.05f, 1f) else 0.65f,
                            timeMs = event.eventTime
                        )
                    )
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isDrawingGesture) return false
                parent?.requestDisallowInterceptTouchEvent(true)

                if (sideButtonDown && !isErasingGesture) {
                    isErasingGesture = true
                    activeSamples.clear()
                }

                if (isErasingGesture) {
                    eraserCursorX = event.x
                    eraserCursorY = event.y
                    for (i in 0 until event.historySize) {
                        eraseAtPoint(event.getHistoricalX(i), event.getHistoricalY(i), w, h)
                    }
                    eraseAtPoint(event.x, event.y, w, h)
                } else {
                    val p = if (isStylus) event.pressure.coerceIn(0.05f, 1f) else 0.65f
                    for (i in 0 until event.historySize) {
                        val hx = event.getHistoricalX(i).toDouble()
                        val hy = event.getHistoricalY(i).toDouble()
                        val ht = event.getHistoricalEventTime(i).toDouble()
                        val (sx, sy) = stabilizer.step(hx, hy, ht)
                        appendSampleIfDistinct(sx.toFloat() / w, sy.toFloat() / h, p, ht.toLong(), w, h)
                    }
                    val (fx, fy) = stabilizer.step(
                        event.x.toDouble(),
                        event.y.toDouble(),
                        event.eventTime.toDouble()
                    )
                    appendSampleIfDistinct(fx.toFloat() / w, fy.toFloat() / h, p, event.eventTime, w, h)
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (isStylus) onStylusActiveChanged?.invoke(false)

                if (isErasingGesture) {
                    if (pendingDeletedIds.isNotEmpty()) {
                        val toDelete = pendingDeletedIds.toSet()
                        committedStrokes = committedStrokes.filterNot { it.id in toDelete }
                        pendingDeletedIds.clear()
                        rebuildDryBitmap()
                        onStrokesErased?.invoke(toDelete)
                    }
                } else if (activeSamples.isNotEmpty()) {
                    val p = if (isStylus) event.pressure.coerceIn(0.05f, 1f) else 0.65f
                    appendSampleIfDistinct(event.x / w, event.y / h, p, event.eventTime, w, h)

                    val isHl = isHighlighterMode || isPdfHighlightOverlay
                    val resolvedColor = if (!isHl && isNightMode && activeColorHex == 0xFF1A1C1EL) {
                        0xFFF2F4F3L
                    } else {
                        activeColorHex
                    }
                    val newStroke = NoteStroke(
                        pageIndex = pageIndex,
                        samples = activeSamples.toList(),
                        colorHex = resolvedColor,
                        baseWidthRatio = activeWidthRatio,
                        pressureSensitive = isStylus && !isHl,
                        isHighlighter = isHl
                    )
                    committedStrokes = committedStrokes + newStroke
                    activeSamples.clear()
                    rebuildDryBitmap()
                    onStrokeCommitted?.invoke(newStroke)
                }

                isDrawingGesture = false
                isErasingGesture = false
                eraserCursorX = -1f
                eraserCursorY = -1f
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun appendSampleIfDistinct(
        normX: Float,
        normY: Float,
        pressure: Float,
        timeMs: Long,
        w: Float,
        h: Float
    ) {
        val cx = normX.coerceIn(0f, 1f)
        val cy = normY.coerceIn(0f, 1f)
        val last = activeSamples.lastOrNull()
        if (last != null) {
            val distPx = hypot((cx - last.x) * w, (cy - last.y) * h)
            if (distPx < 0.8f) return
        }
        activeSamples.add(NoteSample(cx, cy, pressure, timeMs))
    }

    private fun eraseAtPoint(px: Float, py: Float, w: Float, h: Float) {
        val nx = (px / w).coerceIn(0f, 1f)
        val ny = (py / h).coerceIn(0f, 1f)
        var changed = false
        for (stroke in committedStrokes) {
            if (stroke.id !in pendingDeletedIds &&
                XnotesStrokeEngine.hitTestSamples(stroke.samples, nx, ny, tolerance = 0.032f)
            ) {
                pendingDeletedIds.add(stroke.id)
                changed = true
            }
        }
        if (changed) {
            rebuildDryBitmap()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // 1. Fondo y rayado del cuaderno
        if (!isPdfHighlightOverlay) {
            canvas.drawColor(paperBgColor)
            drawRuling(canvas, w, h)
        }

        // 2. Capa de tinta seca pre-renderizada
        dryBitmap?.let { canvas.drawBitmap(it, 0f, 0f, null) }

        // 3. Tinta húmeda estrictamente anclada (sin puntos predichos que arrastren el trazo previo)
        if (activeSamples.isNotEmpty()) {
            val isHl = isHighlighterMode || isPdfHighlightOverlay
            XnotesStrokeEngine.buildNativeRibbonPath(
                samples = activeSamples,
                canvasWidth = w,
                canvasHeight = h,
                baseWidthPx = w * activeWidthRatio,
                pressureSensitive = !isHl,
                isHighlighter = isHl,
                outPath = livePath
            )

            if (isHl) {
                fillPaint.color = activeColorHex.toInt()
                fillPaint.alpha = 108
            } else {
                fillPaint.color = if (isNightMode && activeColorHex == 0xFF1A1C1EL) {
                    0xFFF2F4F3.toInt()
                } else {
                    activeColorHex.toInt()
                }
                fillPaint.alpha = 255
            }
            canvas.drawPath(livePath, fillPaint)
        }

        // 4. Aro indicador cuando el borrador está activo
        if (eraserCursorX >= 0f && eraserCursorY >= 0f) {
            val radius = w * 0.025f
            canvas.drawCircle(eraserCursorX, eraserCursorY, radius, eraserCursorPaint)
        }
    }

    private fun drawRuling(canvas: Canvas, w: Float, h: Float) {
        if (paperPattern == NotePaperPattern.BLANK) return
        val spacing = 26f * resources.displayMetrics.density
        rulingPaint.color = rulingLineColor

        when (paperPattern) {
            NotePaperPattern.LINES -> {
                var y = spacing * 1.6f
                while (y < h - spacing * 0.5f) {
                    canvas.drawLine(0f, y, w, y, rulingPaint)
                    y += spacing
                }
            }
            NotePaperPattern.GRID -> {
                var y = spacing
                while (y < h) {
                    canvas.drawLine(0f, y, w, y, rulingPaint)
                    y += spacing
                }
                var x = spacing
                while (x < w) {
                    canvas.drawLine(x, 0f, x, h, rulingPaint)
                    x += spacing
                }
            }
            NotePaperPattern.DOTS -> {
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = rulingLineColor
                }
                val dotR = 2.0f * resources.displayMetrics.density
                var y = spacing
                while (y < h) {
                    var x = spacing
                    while (x < w) {
                        canvas.drawCircle(x, y, dotR, dotPaint)
                        x += spacing
                    }
                    y += spacing
                }
            }
            NotePaperPattern.BLANK -> Unit
        }
    }
}