package com.starboy.audiopulse.ui

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.EdgeEffect
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.LinearLayoutManager

/**
 * RecyclerView with the app-wide spring physics. New vertical lists can use
 * this widget directly and inherit the same drag release and fling behaviour.
 */
class SpringRecyclerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : RecyclerView(context, attrs, defStyleAttr) {

    private val springPhysics = SpringScrollPhysics(
        view = this,
        readPosition = { computeVerticalScrollOffset() },
        readMaxPosition = {
            val manager = layoutManager as? LinearLayoutManager
            val itemCount = adapter?.itemCount ?: 0
            val lastPosition = itemCount - 1
            val lastItem = if (manager != null && lastPosition >= 0 &&
                manager.findLastVisibleItemPosition() == lastPosition
            ) manager.findViewByPosition(lastPosition) else null

            if (lastItem != null && manager != null) {
                val params = lastItem.layoutParams as RecyclerView.LayoutParams
                val lastItemBottom = manager.getDecoratedBottom(lastItem) + params.bottomMargin
                val viewportBottom = height - paddingBottom
                if (lastItemBottom <= viewportBottom) computeVerticalScrollOffset()
                else Int.MAX_VALUE
            } else {
                Int.MAX_VALUE
            }
        },
        isAtTop = {
            val manager = layoutManager as? LinearLayoutManager
            val firstPosition = manager?.findFirstVisibleItemPosition() ?: NO_POSITION
            val firstItem = if (manager != null && firstPosition == 0) {
                manager.findViewByPosition(0)
            } else {
                null
            }

            manager != null && firstItem != null &&
                manager.getDecoratedTop(firstItem) >= paddingTop &&
                manager.getDecoratedBottom(firstItem) <= height - paddingBottom
        },
        scrollBy = { dy -> scrollBy(0, dy) }
    )

    init {
        overScrollMode = OVER_SCROLL_ALWAYS
        edgeEffectFactory = SpringEdgeEffectFactory()
    }

    override fun fling(velocityX: Int, velocityY: Int): Boolean {
        if (velocityY == 0) return super.fling(velocityX, velocityY)
        springPhysics.fling(velocityY.toFloat())
        return true
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            springPhysics.interrupt()
        }
        return super.onInterceptTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        springPhysics.cancelAndReset()
        super.onDetachedFromWindow()
    }

    private inner class SpringEdgeEffectFactory : EdgeEffectFactory() {
        override fun createEdgeEffect(view: RecyclerView, direction: Int): EdgeEffect {
            return object : EdgeEffect(context) {
                private val edgeSign = if (direction == DIRECTION_TOP) 1f else -1f

                override fun onPull(deltaDistance: Float) {
                    springPhysics.pull(edgeSign * height * deltaDistance * 0.35f)
                }

                override fun onPull(deltaDistance: Float, displacement: Float) {
                    onPull(deltaDistance)
                }

                override fun onRelease() {
                    springPhysics.release()
                }

                override fun onAbsorb(velocity: Int) {
                    springPhysics.absorb(edgeSign, velocity)
                }

                override fun draw(canvas: Canvas?): Boolean = false
            }
        }
    }
}
