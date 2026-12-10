package com.starboy.audiopulse.ui

import android.view.Choreographer
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * Owns the complete vertical motion of a spring-scrolling view.
 *
 * A fling is integrated until it reaches a scroll boundary. Its remaining
 * velocity is then transferred directly to the spring; no second native
 * fling or independent SpringAnimation is started.
 */
internal class SpringScrollPhysics(
    private val view: View,
    private val readPosition: () -> Int,
    private val readMaxPosition: () -> Int,
    private val isAtTop: () -> Boolean,
    private val scrollBy: (Int) -> Unit
) : Choreographer.FrameCallback {

    private enum class Motion { IDLE, FLING, SPRING }

    private val choreographer = Choreographer.getInstance()
    private var motion = Motion.IDLE
    private var lastFrameNanos = 0L
    private var velocity = 0f
    private var displacement = 0f

    private val deceleration = 4200f
    private val springStiffness = 190f
    private val dampingRatio = 0.72f
    private val springDamping = 2f * dampingRatio * sqrt(springStiffness)

    fun fling(initialVelocity: Float) {
        stopFrame()
        if (abs(view.translationY) > 0.5f) {
            startSpring(view.translationY, -initialVelocity * 0.22f)
            return
        }
        if (abs(initialVelocity) < 1f) return

        velocity = initialVelocity
        motion = Motion.FLING
        lastFrameNanos = 0L
        postFrame()
    }

    /** Add resisted drag displacement while the content is already at an edge. */
    fun pull(delta: Float) {
        stopFrame()
        displacement = (view.translationY + delta)
            .coerceIn(-view.height * 0.18f, view.height * 0.18f)
        view.translationY = displacement
    }

    /** Release a dragged edge. Scroll velocity is converted to view translation velocity. */
    fun release(scrollVelocity: Float = 0f) {
        if (motion == Motion.SPRING) return
        if (abs(view.translationY) < 0.5f) {
            view.translationY = 0f
            displacement = 0f
            return
        }
        startSpring(view.translationY, -scrollVelocity * 0.35f)
    }

    /** Used if a platform edge reports an absorbed fling. */
    fun absorb(edgeSign: Float, flingVelocity: Int) {
        val amount = minOf(view.height * 0.08f, abs(flingVelocity) * 0.018f)
            .coerceAtLeast(view.resources.displayMetrics.density * 5f)
        startSpring(edgeSign * amount, edgeSign * abs(flingVelocity) * 0.12f)
    }

    /** Interrupts an active frame loop without snapping the current position. */
    fun interrupt() {
        stopFrame()
    }

    fun cancelAndReset() {
        stopFrame()
        view.translationY = 0f
        displacement = 0f
        velocity = 0f
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (motion == Motion.IDLE) return

        val dt = if (lastFrameNanos == 0L) {
            1f / 60f
        } else {
            ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.032f)
        }
        lastFrameNanos = frameTimeNanos

        when (motion) {
            Motion.FLING -> advanceFling(dt)
            Motion.SPRING -> advanceSpring(dt)
            Motion.IDLE -> Unit
        }

        if (motion != Motion.IDLE) postFrame()
    }

    private fun advanceFling(dt: Float) {
        val direction = sign(velocity)
        if (direction == 0f) {
            finish()
            return
        }

        val distance = velocity * dt - direction * deceleration * dt * dt * 0.5f
        val requested = distance.roundToInt()
        val before = readPosition()
        if (requested != 0) scrollBy(requested)
        val after = readPosition()
        val consumed = after - before

        velocity -= direction * deceleration * dt

        val reachedTop = direction < 0f && isAtTop()
        val reachedBottom = after >= readMaxPosition() && velocity > 0f
        // Detect both ends from real layout state: the top uses the first
        // item's visibility, while the bottom uses the final item's bounds.
        // Scrollbar estimates and partial consumption are unreliable for
        // variable-height rows and must not trigger an early top bounce.
        val hitBoundary = if (direction > 0f) reachedBottom else reachedTop

        if (hitBoundary) {
            val edgeDirection = if (velocity >= 0f) -1f else 1f
            val leftover = (requested - consumed).toFloat()
            val visibleKick = max(abs(leftover) * 0.55f, minOf(view.height * 0.035f, abs(velocity) * 0.012f))
            startSpring(edgeDirection * visibleKick, -velocity * 0.55f)
            return
        }

        if (abs(velocity) < 35f) finish()
    }

    private fun advanceSpring(dt: Float) {
        // Semi-implicit Euler integration keeps the spring stable at frame rates
        // that vary between devices.
        val acceleration = -springStiffness * displacement - springDamping * velocity
        velocity += acceleration * dt
        displacement += velocity * dt

        if (abs(displacement) < 0.5f && abs(velocity) < 12f) {
            finish()
        } else {
            view.translationY = displacement
        }
    }

    private fun startSpring(startPosition: Float, startVelocity: Float) {
        stopFrame()
        displacement = startPosition.coerceIn(-view.height * 0.2f, view.height * 0.2f)
        velocity = startVelocity
        view.translationY = displacement
        if (abs(displacement) < 0.5f && abs(velocity) < 12f) {
            finish()
            return
        }
        motion = Motion.SPRING
        postFrame()
    }

    private fun finish() {
        stopFrame()
        displacement = 0f
        velocity = 0f
        view.translationY = 0f
    }

    private fun postFrame() {
        choreographer.removeFrameCallback(this)
        choreographer.postFrameCallback(this)
    }

    private fun stopFrame() {
        choreographer.removeFrameCallback(this)
        motion = Motion.IDLE
        lastFrameNanos = 0L
    }
}
