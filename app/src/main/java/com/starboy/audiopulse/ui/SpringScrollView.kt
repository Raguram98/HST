package com.starboy.audiopulse.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.ScrollView
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs
import kotlin.math.min

/**
 * ScrollView with the same custom spring overscroll used by the Library list.
 * Android's platform stretch/glow is disabled; edge pulls and flings are
 * rendered by translating this view and springing it back into place.
 */
class SpringScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ScrollView(context, attrs, defStyleAttr) {

    private var lastTouchY = 0f
    private var draggingPastEdge = false
    private var pendingFlingVelocity = 0
    private var translationAnim: SpringAnimation? = null

    init {
        overScrollMode = OVER_SCROLL_NEVER
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchY = event.y
                draggingPastEdge = false
                translationAnim?.cancel()
            }

            MotionEvent.ACTION_MOVE -> {
                val deltaY = event.y - lastTouchY
                val handled = super.onTouchEvent(event)
                val maxScroll = maxScrollY()
                val pullingPastTop = scrollY <= 0 && deltaY > 0f
                val pullingPastBottom = scrollY >= maxScroll && deltaY < 0f

                if (pullingPastTop || pullingPastBottom) {
                    translationAnim?.cancel()
                    translationY = (translationY + deltaY * 0.28f)
                        .coerceIn(-height * 0.16f, height * 0.16f)
                    draggingPastEdge = true
                }
                lastTouchY = event.y
                return handled
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val handled = super.onTouchEvent(event)
                if (draggingPastEdge) springBack()
                draggingPastEdge = false
                lastTouchY = 0f
                return handled
            }
        }

        return super.onTouchEvent(event)
    }

    override fun fling(velocityY: Int) {
        pendingFlingVelocity = velocityY
        super.fling(velocityY)

        if ((scrollY <= 0 && velocityY < 0) ||
            (scrollY >= maxScrollY() && velocityY > 0)
        ) {
            absorbFling(velocityY)
        }
    }

    override fun onScrollChanged(
        left: Int,
        top: Int,
        oldLeft: Int,
        oldTop: Int
    ) {
        super.onScrollChanged(left, top, oldLeft, oldTop)

        val velocity = pendingFlingVelocity
        if (velocity < 0 && top <= 0) {
            absorbFling(velocity)
        } else if (velocity > 0 && top >= maxScrollY()) {
            absorbFling(velocity)
        }
    }

    private fun absorbFling(velocityY: Int) {
        if (velocityY == 0) return
        pendingFlingVelocity = 0

        val sign = if (velocityY > 0) -1f else 1f
        val flingVelocity = abs(velocityY.toFloat())
        val displacement = min(height * 0.08f, flingVelocity * 0.025f)
            .coerceAtLeast(resources.displayMetrics.density * 8f)

        translationAnim?.cancel()
        translationY = sign * displacement
        createSpring()
            .setStartVelocity(sign * flingVelocity * 0.08f)
            .start()
    }

    private fun springBack() {
        if (translationY != 0f) createSpring().start()
    }

    private fun maxScrollY(): Int =
        ((getChildAt(0)?.height ?: 0) - height).coerceAtLeast(0)

    private fun createSpring(): SpringAnimation {
        return SpringAnimation(this, SpringAnimation.TRANSLATION_Y, 0f).apply {
            spring = SpringForce(0f).apply {
                stiffness = SpringForce.STIFFNESS_LOW
                dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
            }
        }.also { translationAnim = it }
    }
}