package com.coderGtm.yantra.terminal

import kotlin.math.abs

enum class TerminalGestureAction {
    NONE,
    EXPAND_NOTIFICATIONS,
    SWIPE_LEFT,
    SWIPE_RIGHT,
}

/**
 * Evaluates terminal fling and double-tap gestures while honoring the 24 dp left/right
 * predictive-back edge exclusion zone and >= 600 px/s top-scroll shade expansion.
 */
object TerminalGestureController {

    const val EDGE_EXCLUSION_DP = 24f
    const val MIN_SHADE_VELOCITY_Y_PX_PER_SEC = 600f
    const val MIN_HORIZONTAL_VELOCITY_PX_PER_SEC = 300f
    const val MIN_SWIPE_DISTANCE_DP = 48f

    fun isInEdgeExclusionZone(
        touchX: Float,
        screenWidthPx: Int,
        density: Float,
    ): Boolean {
        if (screenWidthPx <= 0 || density <= 0f) return false
        val exclusionPx = EDGE_EXCLUSION_DP * density
        return touchX < exclusionPx || touchX > (screenWidthPx - exclusionPx)
    }

    fun evaluateFling(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        velocityX: Float,
        velocityY: Float,
        screenWidthPx: Int,
        density: Float,
        isConsoleAtTop: Boolean,
    ): TerminalGestureAction {
        val dx = endX - startX
        val dy = endY - startY
        val minDistancePx = MIN_SWIPE_DISTANCE_DP * density

        // Vertical downward swipe when console is scrolled to top expands notification shade
        if (
            isConsoleAtTop &&
            dy > abs(dx) &&
            dy >= minDistancePx &&
            velocityY >= MIN_SHADE_VELOCITY_Y_PX_PER_SEC
        ) {
            return TerminalGestureAction.EXPAND_NOTIFICATIONS
        }

        // Horizontal swipe excluding 24 dp edges so Android predictive back is never hijacked
        if (
            abs(dx) > abs(dy) &&
            abs(dx) >= minDistancePx &&
            abs(velocityX) >= MIN_HORIZONTAL_VELOCITY_PX_PER_SEC
        ) {
            if (isInEdgeExclusionZone(startX, screenWidthPx, density)) {
                return TerminalGestureAction.NONE
            }
            return if (dx < 0f) {
                TerminalGestureAction.SWIPE_LEFT
            } else {
                TerminalGestureAction.SWIPE_RIGHT
            }
        }

        return TerminalGestureAction.NONE
    }

    fun shouldTriggerLockOnDoubleTap(isImeVisible: Boolean): Boolean {
        return !isImeVisible
    }
}
