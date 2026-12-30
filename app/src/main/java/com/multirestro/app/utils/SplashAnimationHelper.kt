package com.multirestro.app.utils

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

/**
 * Reusable animation helper for entrance & splash transitions.
 * Can be reused across Splash, Welcome, Onboarding, and Auth screens.
 */
object SplashAnimationHelper {

    /**
     * Performs choreographed spring entrance animation for splash screen components.
     */
    fun startChoreographedSplashEntrance(
        logoView: View,
        taglineView: View,
        loadingView: View,
        footerView: View
    ) {
        // Initial hidden states for choreography
        logoView.alpha = 0f
        logoView.scaleX = 0.6f
        logoView.scaleY = 0.6f
        logoView.translationY = 40f

        taglineView.alpha = 0f
        taglineView.translationY = 20f

        loadingView.alpha = 0f
        footerView.alpha = 0f

        // 1. Logo Scale + Fade + Spring Overshoot Entrance
        val logoAlpha = ObjectAnimator.ofFloat(logoView, View.ALPHA, 0f, 1f)
        val logoScaleX = ObjectAnimator.ofFloat(logoView, View.SCALE_X, 0.6f, 1.0f)
        val logoScaleY = ObjectAnimator.ofFloat(logoView, View.SCALE_Y, 0.6f, 1.0f)
        val logoTransY = ObjectAnimator.ofFloat(logoView, View.TRANSLATION_Y, 40f, 0f)

        val logoAnimSet = AnimatorSet().apply {
            playTogether(logoAlpha, logoScaleX, logoScaleY, logoTransY)
            duration = 1400
            interpolator = OvershootInterpolator(1.2f)
        }

        // 2. Tagline Slide Up + Fade In
        val taglineAlpha = ObjectAnimator.ofFloat(taglineView, View.ALPHA, 0f, 1f)
        val taglineTransY = ObjectAnimator.ofFloat(taglineView, View.TRANSLATION_Y, 20f, 0f)

        val taglineAnimSet = AnimatorSet().apply {
            playTogether(taglineAlpha, taglineTransY)
            duration = 600
            startDelay = 350
            interpolator = DecelerateInterpolator()
        }

        // 3. Loading Indicator & Footer Fade In
        val pbAlpha = ObjectAnimator.ofFloat(loadingView, View.ALPHA, 0f, 1f).setDuration(400)
        pbAlpha.startDelay = 500

        val footerAlpha = ObjectAnimator.ofFloat(footerView, View.ALPHA, 0f, 1f).setDuration(500)
        footerAlpha.startDelay = 600

        // Play full sequence
        AnimatorSet().apply {
            playTogether(logoAnimSet, taglineAnimSet, pbAlpha, footerAlpha)
            start()
        }
    }
}
