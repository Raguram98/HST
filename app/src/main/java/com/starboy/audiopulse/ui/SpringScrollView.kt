package com.starboy.audiopulse.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.ScrollView
import kotlin.math.max

/**
 * ScrollView adapter for the shared spring physics engine. Native touch
 * scrolling is retained; fling motion and edge rebound are owned by the engine.
 */
class SpringScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ScrollView(context, attrs, defStyleAttr) {

    private var lastTouchY = 0f
    private var draggingPastEdge = false

    private val springPhysics = SpringScrollPhysics(
        view = this,
        readPosition = { scrollY },
        readMaxPosition = { maxScrollY() },
        isAtTop = { scrollY <= 0 },
        scrollBy = { dy -> scrollBy(0, dy) }
    )

    init {
        overScrollMode = OVER_SCROLL_NEVER
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchY = event.y
                draggingPastEdge = false
                springPhysics.interrupt()
            }

            MotionEvent.ACTION_MOVE -> {
                val deltaY = event.y - lastTouchY
                val handled = super.onTouchEvent(event)
                val atTopAndPulling = scrollY <= 0 && deltaY > 0f
                val atBottomAndPulling = scrollY >= maxScrollY() && deltaY < 0f

                if (atTopAndPulling || atBottomAndPulling) {
                    springPhysics.pull(deltaY * 0.32f)
                    draggingPastEdge = true
                }
                lastTouchY = event.y
                return handled
            }

            MotionEvent.ACTION_UP -> {
                val handled = super.onTouchEvent(event)
                if (draggingPastEdge) springPhysics.release()
                draggingPastEdge = false
                lastTouchY = 0f
                return handled
            }

            MotionEvent.ACTION_CANCEL -> {
                val handled = super.onTouchEvent(event)
                if (draggingPastEdge) springPhysics.release()
                draggingPastEdge = false
                lastTouchY = 0f
                return handled
            }
        }

        return super.onTouchEvent(event)
    }

    override fun fling(velocityY: Int) {
        if (draggingPastEdge) {
            springPhysics.release(velocityY.toFloat())
        } else {
            springPhysics.fling(velocityY.toFloat())
        }
    }

    override fun onDetachedFromWindow() {
        springPhysics.cancelAndReset()
        super.onDetachedFromWindow()
    }

    private fun maxScrollY(): Int =
        max(0, (getChildAt(0)?.height ?: 0) - height)
}
