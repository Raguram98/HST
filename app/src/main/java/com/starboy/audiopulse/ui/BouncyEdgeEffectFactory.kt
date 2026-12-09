package com.starboy.audiopulse.ui

import android.graphics.Canvas
import android.widget.EdgeEffect
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.min

class BouncyEdgeEffectFactory : RecyclerView.EdgeEffectFactory() {

    override fun createEdgeEffect(view: RecyclerView, direction: Int): EdgeEffect {
        return object : EdgeEffect(view.context) {

            private var translationAnim: SpringAnimation? = null

            override fun onPull(deltaDistance: Float, displacement: Float) {
                handlePull(deltaDistance)
            }

            override fun onPull(deltaDistance: Float) {
                handlePull(deltaDistance)
            }

            private fun handlePull(deltaDistance: Float) {
                val sign = if (direction == DIRECTION_BOTTOM) -1f else 1f
                val translationYDelta = sign * view.height * deltaDistance * 0.35f

                translationAnim?.cancel()
                view.translationY = (view.translationY + translationYDelta)
                    .coerceIn(-view.height * 0.18f, view.height * 0.18f)
            }

            override fun onRelease() {
                if (view.translationY != 0f) {
                    createSpring().start()
                }
            }

            override fun onAbsorb(velocity: Int) {
                // EdgeEffect receives fling velocity in pixels/second. Give the
                // content a visible initial displacement as well as spring momentum.
                val sign = if (direction == DIRECTION_BOTTOM) -1f else 1f
                val flingVelocity = abs(velocity.toFloat())
                val displacement = min(view.height * 0.08f, flingVelocity * 0.025f)
                    .coerceAtLeast(view.resources.displayMetrics.density * 8f)

                translationAnim?.cancel()
                view.translationY = sign * displacement
                createSpring()
                    .setStartVelocity(sign * flingVelocity * 0.08f)
                    .start()
            }

            override fun draw(canvas: Canvas?): Boolean = false

            private fun createSpring(): SpringAnimation {
                return SpringAnimation(view, SpringAnimation.TRANSLATION_Y, 0f).apply {
                    spring = SpringForce(0f).apply {
                        stiffness = SpringForce.STIFFNESS_LOW
                        dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
                    }
                }.also { translationAnim = it }
            }
        }
    }
}