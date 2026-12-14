package tech.mmarca.openwatch.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * How one page hands over to the next, for every NavHost in the phone app (Haven's own pages and the watches and devices pages).
 *
 * Navigation's default is a 700 ms crossfade, where both pages sit on top of each other half
 * see-through for most of a second. This is Material's shared X axis instead: going deeper, the
 * old page drifts a little to the start and fades out quickly, then the new one drifts in from
 * the end and settles. Going back runs the same motion the other way, and with predictive back
 * it follows the finger. Pages are replaced outright (onboarding into the app) with a fade
 * through, which has no direction.
 *
 * The slide is short on purpose: 30 dp, not the whole screen, so the eye stays on the content.
 * With the system's "Remove animations" on, Compose shortens all of this to nothing.
 */
class PageTransitions internal constructor(private val slidePx: Int) {

    /** Opening a page: it comes in from the end. */
    val enter: AnimatedContentTransitionScope<*>.() -> EnterTransition = {
        incoming(AnimatedContentTransitionScope.SlideDirection.Start)
    }

    /** The page being left for a deeper one: it goes out towards the start. */
    val exit: AnimatedContentTransitionScope<*>.() -> ExitTransition = {
        outgoing(AnimatedContentTransitionScope.SlideDirection.Start)
    }

    /** The page Back returns to: it comes back from the start. */
    val popEnter: AnimatedContentTransitionScope<*>.() -> EnterTransition = {
        incoming(AnimatedContentTransitionScope.SlideDirection.End)
    }

    /** The page Back closes: it leaves towards the end. */
    val popExit: AnimatedContentTransitionScope<*>.() -> ExitTransition = {
        outgoing(AnimatedContentTransitionScope.SlideDirection.End)
    }

    /** A page that replaces another rather than going deeper, such as onboarding's end. */
    val fadeThroughEnter: EnterTransition =
        fadeIn(tween(FADE_IN_MS, delayMillis = FADE_OUT_MS, easing = EmphasizedDecelerate)) +
            scaleIn(
                animationSpec = tween(FADE_IN_MS, delayMillis = FADE_OUT_MS, easing = EmphasizedDecelerate),
                initialScale = 0.94f,
            )

    val fadeThroughExit: ExitTransition = fadeOut(tween(FADE_OUT_MS, easing = LinearEasing))

    private fun AnimatedContentTransitionScope<*>.incoming(
        towards: AnimatedContentTransitionScope.SlideDirection,
    ): EnterTransition =
        fadeIn(tween(FADE_IN_MS, delayMillis = FADE_OUT_MS, easing = LinearEasing)) +
            slideIntoContainer(
                towards = towards,
                animationSpec = tween(DURATION_MS, easing = EmphasizedDecelerate),
                initialOffset = ::shortSlide,
            )

    private fun AnimatedContentTransitionScope<*>.outgoing(
        towards: AnimatedContentTransitionScope.SlideDirection,
    ): ExitTransition =
        fadeOut(tween(FADE_OUT_MS, easing = LinearEasing)) +
            slideOutOfContainer(
                towards = towards,
                animationSpec = tween(DURATION_MS, easing = EmphasizedDecelerate),
                targetOffset = ::shortSlide,
            )

    // The container hands over a full-width offset whose sign carries the direction (and the
    // layout direction, right to left included). Keep the sign, shorten the distance.
    private fun shortSlide(fullSlide: Int): Int = if (fullSlide < 0) -slidePx else slidePx

    private companion object {
        const val DURATION_MS = 300
        const val FADE_OUT_MS = 90
        const val FADE_IN_MS = DURATION_MS - FADE_OUT_MS

        // Material 3's emphasized decelerate: quick to start, long gentle settle.
        val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    }
}

@Composable
fun rememberPageTransitions(): PageTransitions {
    val slidePx = with(LocalDensity.current) { 30.dp.roundToPx() }
    return remember(slidePx) { PageTransitions(slidePx) }
}
