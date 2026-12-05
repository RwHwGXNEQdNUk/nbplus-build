package io.nekohasekai.sagernet.ui.compose.motion

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.PathEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Path

/**
 * House motion spec for page changes inside a single activity.
 *
 * Taken from Seal (JunkFood02), which is the reference the user picked: a Material "shared axis X"
 * move with a 10% horizontal offset, 400 ms entering and 200 ms leaving. [EmphasizeEasing] is the
 * same curve AndroidX uses for `fragment_fast_out_extra_slow_in`, so fragment and Compose
 * transitions in this app finally feel identical.
 */
object AppMotion {

    const val DURATION_ENTER = 400
    const val DURATION_EXIT = 200
    const val PAGE_OFFSET = 0.10f

    private const val FADE_IN_MS = 220
    private const val FADE_OUT_MS = 150

    val EmphasizeEasing: PathEasing = PathEasing(
        Path().apply {
            moveTo(0f, 0f)
            cubicTo(0.05f, 0f, 0.133333f, 0.06f, 0.166666f, 0.4f)
            cubicTo(0.208333f, 0.82f, 0.25f, 1f, 1f, 1f)
        },
    )

    val EmphasizedDecelerate: CubicBezierEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate: CubicBezierEasing = CubicBezierEasing(0.3f, 0f, 1f, 1f)

    /** Entering page: fades in quickly while sliding in from the direction of travel. */
    fun pageEnter(forward: Boolean): EnterTransition {
        val offset = if (forward) PAGE_OFFSET else -PAGE_OFFSET
        val slide = slideInHorizontally(
            animationSpec = tween(DURATION_ENTER, easing = EmphasizeEasing),
            initialOffsetX = { (it * offset).toInt() },
        )
        val fade = fadeIn(tween(FADE_IN_MS))
        // Going back the leaving page shrinks slightly, as Seal does for pop transitions.
        return if (forward) fade + slide else fade + slide + scaleIn(
            animationSpec = tween(350, easing = EmphasizedDecelerate),
            initialScale = 0.9f,
        )
    }

    /** Leaving page: fades out early so the incoming page is never fighting it for attention. */
    fun pageExit(forward: Boolean): ExitTransition {
        val offset = if (forward) -PAGE_OFFSET else PAGE_OFFSET
        val slide = slideOutHorizontally(
            animationSpec = tween(DURATION_ENTER, easing = EmphasizeEasing),
            targetOffsetX = { (it * offset).toInt() },
        )
        val fade = fadeOut(tween(FADE_OUT_MS))
        return if (forward) fade + slide else fade + slide + scaleOut(
            animationSpec = tween(350, easing = EmphasizedAccelerate),
            targetScale = 0.9f,
        )
    }
}
