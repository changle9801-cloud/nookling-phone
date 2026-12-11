package org.nookling.phone

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Holds her WebView in the floating window and reports drag start, instantaneous velocity + raw finger position
 * (for pendulum sway, shake detection, and edge-hide drop zones), and drag end.
 */
@SuppressLint("ViewConstructor")
class DragFrame(
    context: Context,
    private val listener: Listener,
) : FrameLayout(context) {

    interface Listener {
        fun onDragStart()
        fun onDrag(dx: Int, dy: Int, vx: Float, vy: Float, rawX: Float, rawY: Float)
        fun onDragEnd(shaken: Boolean, rawX: Float, rawY: Float)
        fun shouldInterceptTapDirectly(): Boolean = false
        fun onDirectTap() {}
    }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop * 1.5f
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var dragging = false
    private var directTapTracking = false
    private var peakSpeed = 0f
    private var lastSignX = 0
    private var reversals = 0

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                lastX = ev.rawX
                lastY = ev.rawY
                dragging = false
                directTapTracking = listener.shouldInterceptTapDirectly()
                peakSpeed = 0f
                lastSignX = 0
                reversals = 0
                if (directTapTracking) return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && ev.pointerCount == 1 && hypot(ev.rawX - downX, ev.rawY - downY) > slop) {
                    dragging = true
                    lastX = ev.rawX
                    lastY = ev.rawY
                    listener.onDragStart()
                }
            }
        }
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                lastX = ev.rawX
                lastY = ev.rawY
                dragging = false
                directTapTracking = listener.shouldInterceptTapDirectly()
                peakSpeed = 0f
                lastSignX = 0
                reversals = 0
            }
            MotionEvent.ACTION_MOVE -> {
                if (directTapTracking && !dragging && ev.pointerCount == 1 && hypot(ev.rawX - downX, ev.rawY - downY) > slop) {
                    dragging = true
                    directTapTracking = false
                    lastX = ev.rawX
                    lastY = ev.rawY
                    listener.onDragStart()
                }
                if (dragging) {
                    val dxF = ev.rawX - lastX
                    val dyF = ev.rawY - lastY
                    val dx = dxF.toInt()
                    val dy = dyF.toInt()
                    if (dx != 0 || dy != 0) {
                        lastX += dx
                        lastY += dy
                        val speed = hypot(dxF, dyF)
                        if (speed > peakSpeed) peakSpeed = speed
                        if (abs(dxF) > 10f) {
                            val sign = if (dxF > 0f) 1 else -1
                            if (lastSignX != 0 && sign != lastSignX) reversals++
                            lastSignX = sign
                        }
                        listener.onDrag(dx, dy, dxF, dyF, ev.rawX, ev.rawY)
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    dragging = false
                    directTapTracking = false
                    val shaken = peakSpeed > 52f || reversals >= 3
                    listener.onDragEnd(shaken, ev.rawX, ev.rawY)
                } else if (directTapTracking) {
                    directTapTracking = false
                    listener.onDirectTap()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    dragging = false
                    directTapTracking = false
                    val shaken = peakSpeed > 52f || reversals >= 3
                    listener.onDragEnd(shaken, ev.rawX, ev.rawY)
                } else {
                    directTapTracking = false
                }
            }
        }
        return true
    }

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {}
}
