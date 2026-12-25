package com.mremotedroid.app.remote.vnc

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.text.InputType
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Shows the remote framebuffer and turns touches into mouse events.
 *
 * Direct mode (default): tap = click, double tap = double click, touch and hold = right click,
 * touch, hold and move = drag, one-finger drag = pan the zoomed desktop.
 *
 * Touchpad mode: a cursor is drawn on the desktop and one finger moves it like a laptop
 * touchpad. Tap = click at the cursor, touch and hold then move = drag, two-finger tap =
 * right click.
 *
 * In both modes: two-finger drag = wheel (vertical and horizontal), pinch = zoom.
 */
class VncView(context: Context) : View(context) {

    interface Listener {
        fun onPointer(x: Int, y: Int, buttons: Int)
        fun onKeysym(keysym: Int, down: Boolean)
        /** A character or key typed on the keyboard; the activity adds sticky modifiers. */
        fun onTyped(keysym: Int)
    }

    var listener: Listener? = null

    /**
     * Touchpad mode: one finger moves a visible cursor instead of panning the desktop.
     * Switching it on keeps the cursor on screen.
     */
    var touchpadMode = false
        set(value) {
            field = value
            ensureCursorVisible()
            invalidate()
        }

    private val density = context.resources.displayMetrics.density
    private var bitmap: Bitmap? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val matrix = Matrix()
    private var zoom = 1f
    private var offsetX = 0f
    private var offsetY = 0f

    // cursor position in remote pixels (touchpad mode)
    private var cursorX = 0f
    private var cursorY = 0f
    private val cursorPath = Path().apply {
        // a classic arrow, 17 dp tall, tip at (0, 0)
        moveTo(0f, 0f)
        lineTo(0f, 16f)
        lineTo(4.2f, 12.4f)
        lineTo(7f, 18.6f)
        lineTo(9.4f, 17.6f)
        lineTo(6.6f, 11.6f)
        lineTo(12f, 11.6f)
        close()
    }
    private val cursorFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val cursorEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 1f
        strokeJoin = Paint.Join.ROUND
    }

    // touch and hold: release in place = right click, move = left-button drag (direct mode)
    private var holding = false
    private var dragging = false
    private var holdX = 0f
    private var holdY = 0f
    private val dragSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var multiTouch = false
    private var lastTwoFingerX = 0f
    private var lastTwoFingerY = 0f
    private var twoDownX = 0f
    private var twoDownY = 0f
    private var twoDownTime = 0L
    private var twoMoved = false
    private var wheelRemainder = 0f
    private var wheelRemainderX = 0f

    // touchpad mode state for the current gesture
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
    private val tapTimeout = ViewConfiguration.getTapTimeout().toLong()
    private var tpMoved = false      // the finger went further than a tap allows
    private var tpDragging = false   // left button held down by touch and hold
    private var tpPinched = false    // a pinch happened during this gesture
    private var tpPointers = 0       // most fingers down at once during this gesture
    private var tpDownTime = 0L
    private var tpDownX = 0f
    private var tpDownY = 0f
    private var tpLastX = 0f
    private var tpLastY = 0f
    private val startLongPress = Runnable {
        if (!tpMoved && !tpPinched && tpPointers == 1) {
            tpDragging = true
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            sendCursor(BUTTON_LEFT)
        }
    }

    fun setFramebuffer(width: Int, height: Int) {
        bitmap = Bitmap.createBitmap(maxOf(1, width), maxOf(1, height), Bitmap.Config.ARGB_8888)
        zoom = 1f
        offsetX = 0f
        offsetY = 0f
        cursorX = bitmap!!.width / 2f
        cursorY = bitmap!!.height / 2f
        invalidate()
    }

    /** Copies a changed region; safe to call from the connection thread. */
    fun update(pixels: IntArray, stride: Int, x: Int, y: Int, w: Int, h: Int) {
        val b = bitmap ?: return
        if (x + w > b.width || y + h > b.height || pixels.size < stride * b.height) return
        b.setPixels(pixels, y * stride + x, stride, x, y, w, h)
        postInvalidateOnAnimation()
    }

    private fun fitScale(): Float {
        val b = bitmap ?: return 1f
        return minOf(width / b.width.toFloat(), height / b.height.toFloat())
    }

    private fun scale() = fitScale() * zoom

    private fun clampOffsets() {
        val b = bitmap ?: return
        val s = scale()
        val contentW = b.width * s
        val contentH = b.height * s
        offsetX = if (contentW <= width) (width - contentW) / 2 else offsetX.coerceIn(width - contentW, 0f)
        offsetY = if (contentH <= height) (height - contentH) / 2 else offsetY.coerceIn(height - contentH, 0f)
    }

    fun resetZoom() {
        zoom = 1f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        val b = bitmap ?: return
        clampOffsets()
        val s = scale()
        matrix.setScale(s, s)
        matrix.postTranslate(offsetX, offsetY)
        canvas.drawBitmap(b, matrix, paint)
        if (touchpadMode) {
            canvas.save()
            canvas.translate(offsetX + cursorX * s, offsetY + cursorY * s)
            canvas.scale(density, density)
            canvas.drawPath(cursorPath, cursorFill)
            canvas.drawPath(cursorPath, cursorEdge)
            canvas.restore()
        }
    }

    private fun remoteX(x: Float) = ((x - offsetX) / scale()).toInt()
    private fun remoteY(y: Float) = ((y - offsetY) / scale()).toInt()

    private fun click(e: MotionEvent, button: Int) {
        val x = remoteX(e.x)
        val y = remoteY(e.y)
        listener?.onPointer(x, y, 0)
        listener?.onPointer(x, y, button)
        listener?.onPointer(x, y, 0)
    }

    /** Sends the pointer at the cursor with these buttons held (0 = none). */
    private fun sendCursor(buttons: Int) {
        listener?.onPointer(cursorX.toInt(), cursorY.toInt(), buttons)
    }

    private fun clickAtCursor(button: Int) {
        sendCursor(0)
        sendCursor(button)
        sendCursor(0)
    }

    private fun placeCursor(x: Float, y: Float) {
        val b = bitmap ?: return
        cursorX = x.coerceIn(0f, b.width - 1f)
        cursorY = y.coerceIn(0f, b.height - 1f)
    }

    /** Moves the cursor by a finger movement in view pixels, faster for quick movements. */
    private fun moveCursor(dx: Float, dy: Float) {
        val b = bitmap ?: return
        val s = scale()
        if (s <= 0f) return
        val speedDp = hypot(dx, dy) / density
        val gain = TOUCHPAD_GAIN + TOUCHPAD_ACCELERATION * min(speedDp / 12f, 1f)
        placeCursor(cursorX + dx / s * gain, cursorY + dy / s * gain)
        ensureCursorVisible()
        sendCursor(if (tpDragging) BUTTON_LEFT else 0)
        invalidate()
    }

    /** Pans the zoomed desktop when the cursor reaches its edge, so the cursor stays in view. */
    private fun ensureCursorVisible() {
        val b = bitmap ?: return
        val s = scale()
        val margin = 40 * density
        val sx = offsetX + cursorX * s
        val sy = offsetY + cursorY * s
        if (b.width * s > width) {
            if (sx < margin) offsetX += margin - sx
            else if (sx > width - margin) offsetX -= sx - (width - margin)
        }
        if (b.height * s > height) {
            if (sy < margin) offsetY += margin - sy
            else if (sy > height - margin) offsetY -= sy - (height - margin)
        }
    }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            click(e, BUTTON_LEFT)
            return true
        }

        override fun onDoubleTapEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP) click(e, BUTTON_LEFT)
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            if (multiTouch) return
            holding = true
            dragging = false
            holdX = e.x
            holdY = e.y
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (holding || multiTouch) return false
            offsetX -= dx
            offsetY -= dy
            invalidate()
            return true
        }
    })

    private val scaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val old = scale()
            zoom = (zoom * detector.scaleFactor).coerceIn(1f, 6f)
            val s = scale()
            // keep the point under the fingers in place
            offsetX = detector.focusX - (detector.focusX - offsetX) * s / old
            offsetY = detector.focusY - (detector.focusY - offsetY) * s / old
            invalidate()
            return true
        }
    })

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaler.onTouchEvent(event)
        if (touchpadMode) {
            touchpadTouch(event)
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> if (event.pointerCount == 2) {
                multiTouch = true
                if (!dragging) holding = false // a second finger cancels the right click
                startTwoFingers(event)
            }
            MotionEvent.ACTION_MOVE -> {
                if (holding && !dragging &&
                    abs(event.x - holdX) + abs(event.y - holdY) > dragSlop
                ) {
                    dragging = true
                    listener?.onPointer(remoteX(holdX), remoteY(holdY), BUTTON_LEFT)
                }
                if (dragging) {
                    listener?.onPointer(remoteX(event.x), remoteY(event.y), BUTTON_LEFT)
                } else if (multiTouch && event.pointerCount >= 2 && !scaler.isInProgress) {
                    scrollWithTwoFingers(event, remoteX(event.x), remoteY(event.y))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    listener?.onPointer(remoteX(event.x), remoteY(event.y), 0)
                } else if (holding && event.actionMasked == MotionEvent.ACTION_UP) {
                    val x = remoteX(holdX)
                    val y = remoteY(holdY)
                    listener?.onPointer(x, y, BUTTON_RIGHT)
                    listener?.onPointer(x, y, 0)
                }
                holding = false
                dragging = false
                if (multiTouch) {
                    multiTouch = false
                    return true
                }
            }
        }
        if (!multiTouch) gestures.onTouchEvent(event)
        return true
    }

    /** Touchpad mode: the finger moves the cursor, and taps click where the cursor is. */
    private fun touchpadTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tpMoved = false
                tpDragging = false
                tpPinched = false
                tpPointers = 1
                tpDownTime = event.eventTime
                tpDownX = event.x
                tpDownY = event.y
                tpLastX = event.x
                tpLastY = event.y
                postDelayed(startLongPress, longPressTimeout)
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (event.pointerCount == 2) {
                removeCallbacks(startLongPress)
                tpPointers = 2
                startTwoFingers(event)
            }
            MotionEvent.ACTION_MOVE -> {
                if (scaler.isInProgress) {
                    tpPinched = true
                    removeCallbacks(startLongPress)
                    return
                }
                if (event.pointerCount >= 2) {
                    removeCallbacks(startLongPress)
                    scrollWithTwoFingers(event, cursorX.toInt(), cursorY.toInt())
                } else {
                    val dx = event.x - tpLastX
                    val dy = event.y - tpLastY
                    tpLastX = event.x
                    tpLastY = event.y
                    if (!tpMoved && hypot(event.x - tpDownX, event.y - tpDownY) > dragSlop) {
                        tpMoved = true
                        removeCallbacks(startLongPress)
                    }
                    moveCursor(dx, dy)
                }
            }
            MotionEvent.ACTION_POINTER_UP -> if (event.pointerCount == 2) {
                // one of two fingers lifted: a quick two-finger tap is a right click
                if (!tpPinched && !twoMoved && event.eventTime - twoDownTime < tapTimeout) {
                    clickAtCursor(BUTTON_RIGHT)
                }
                // the finger left on the glass continues from where it is now
                val rest = if (event.actionIndex == 0) 1 else 0
                tpLastX = event.getX(rest)
                tpLastY = event.getY(rest)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(startLongPress)
                if (tpDragging) {
                    sendCursor(0) // release the button where the drag ended
                    tpDragging = false
                } else if (event.actionMasked == MotionEvent.ACTION_UP && tpPointers == 1 &&
                    !tpMoved && !tpPinched
                ) {
                    clickAtCursor(BUTTON_LEFT)
                }
                tpPointers = 0
            }
        }
    }

    private fun startTwoFingers(event: MotionEvent) {
        twoDownX = (event.getX(0) + event.getX(1)) / 2
        twoDownY = (event.getY(0) + event.getY(1)) / 2
        twoDownTime = event.eventTime
        lastTwoFingerX = twoDownX
        lastTwoFingerY = twoDownY
        twoMoved = false
        wheelRemainder = 0f
        wheelRemainderX = 0f
    }

    /**
     * Two fingers moving: vertical movement is the wheel, horizontal movement scrolls
     * sideways. [atX]/[atY] are the remote pixel where the wheel events are sent.
     */
    private fun scrollWithTwoFingers(event: MotionEvent, atX: Int, atY: Int) {
        val x = (event.getX(0) + event.getX(1)) / 2
        val y = (event.getY(0) + event.getY(1)) / 2
        if (abs(x - twoDownX) > dragSlop || abs(y - twoDownY) > dragSlop) twoMoved = true
        wheelRemainder += y - lastTwoFingerY
        wheelRemainderX += x - lastTwoFingerX
        lastTwoFingerX = x
        lastTwoFingerY = y
        val step = 40 * density
        while (abs(wheelRemainder) >= step) {
            val button = if (wheelRemainder > 0) BUTTON_WHEEL_UP else BUTTON_WHEEL_DOWN
            wheel(atX, atY, button)
            wheelRemainder -= if (wheelRemainder > 0) step else -step
        }
        while (abs(wheelRemainderX) >= step) {
            val button = if (wheelRemainderX > 0) BUTTON_WHEEL_LEFT else BUTTON_WHEEL_RIGHT
            wheel(atX, atY, button)
            wheelRemainderX -= if (wheelRemainderX > 0) step else -step
        }
    }

    private fun wheel(x: Int, y: Int, button: Int) {
        listener?.onPointer(x, y, button)
        listener?.onPointer(x, y, 0)
    }

    /** Mouse or touchpad (DeX, OTG): hover moves the pointer, buttons click. */
    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val x = remoteX(event.x)
        val y = remoteY(event.y)
        return when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_MOVE -> {
                if (touchpadMode) {
                    // a mouse moves the cursor itself
                    placeCursor(x.toFloat(), y.toFloat())
                    invalidate()
                }
                listener?.onPointer(x, y, 0)
                true
            }
            MotionEvent.ACTION_SCROLL -> {
                val v = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                if (v != 0f) {
                    listener?.onPointer(x, y, if (v > 0) BUTTON_WHEEL_UP else BUTTON_WHEEL_DOWN)
                    listener?.onPointer(x, y, 0)
                }
                val h = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
                if (h != 0f) {
                    listener?.onPointer(x, y, if (h > 0) BUTTON_WHEEL_RIGHT else BUTTON_WHEEL_LEFT)
                    listener?.onPointer(x, y, 0)
                }
                true
            }
            else -> super.onGenericMotionEvent(event)
        }
    }

    // --- keyboard ---

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_ACTION_NONE
        return object : BaseInputConnection(this, false) {
            override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
                text.codePoints().forEach { listener?.onTyped(Keysyms.forChar(it)) }
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                repeat(maxOf(1, beforeLength)) { listener?.onTyped(Keysyms.BACKSPACE) }
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN) onKeyDown(event.keyCode, event)
                return true
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) return super.onKeyDown(keyCode, event)
        val special = Keysyms.forKeyCode(keyCode)
        if (special != 0) {
            // hardware modifiers go through as they are; other keys as one press
            if (special in MODIFIERS) listener?.onKeysym(special, true) else listener?.onTyped(special)
            return true
        }
        val unicode = event.getUnicodeChar(event.metaState and KeyEvent.META_CTRL_MASK.inv())
        if (unicode != 0) {
            listener?.onTyped(Keysyms.forChar(unicode))
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val special = Keysyms.forKeyCode(keyCode)
        if (special in MODIFIERS) {
            listener?.onKeysym(special, false)
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        ensureCursorVisible()
        invalidate()
    }

    companion object {
        const val BUTTON_LEFT = 1
        const val BUTTON_RIGHT = 4
        const val BUTTON_WHEEL_UP = 8
        const val BUTTON_WHEEL_DOWN = 16
        const val BUTTON_WHEEL_LEFT = 32
        const val BUTTON_WHEEL_RIGHT = 64
        // cursor speed in touchpad mode: a base gain, and more for quick movements
        private const val TOUCHPAD_GAIN = 1.2f
        private const val TOUCHPAD_ACCELERATION = 1.3f
        private val MODIFIERS = setOf(Keysyms.CONTROL_L, Keysyms.ALT_L, Keysyms.SHIFT_L, Keysyms.SUPER_L)
    }
}
