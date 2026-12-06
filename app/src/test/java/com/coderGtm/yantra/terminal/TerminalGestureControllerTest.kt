package com.coderGtm.yantra.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalGestureControllerTest {

    private val density = 3.0f
    private val screenWidth = 1080 // 24dp * 3 = 72px edge exclusion on both sides

    @Test
    fun `24dp edge exclusion blocks left and right predictive back zones`() {
        assertTrue(TerminalGestureController.isInEdgeExclusionZone(0f, screenWidth, density))
        assertTrue(TerminalGestureController.isInEdgeExclusionZone(71.9f, screenWidth, density))
        assertFalse(TerminalGestureController.isInEdgeExclusionZone(72.0f, screenWidth, density))
        assertFalse(TerminalGestureController.isInEdgeExclusionZone(540f, screenWidth, density))
        assertFalse(TerminalGestureController.isInEdgeExclusionZone(1008.0f, screenWidth, density))
        assertTrue(TerminalGestureController.isInEdgeExclusionZone(1008.1f, screenWidth, density))
        assertTrue(TerminalGestureController.isInEdgeExclusionZone(1079f, screenWidth, density))
    }

    @Test
    fun `horizontal flings inside 24dp edge are suppressed while center flings fire`() {
        val suppressedLeft = TerminalGestureController.evaluateFling(
            startX = 20f,
            startY = 800f,
            endX = 320f,
            endY = 810f,
            velocityX = 900f,
            velocityY = 10f,
            screenWidthPx = screenWidth,
            density = density,
            isConsoleAtTop = true,
        )
        assertEquals(TerminalGestureAction.NONE, suppressedLeft)

        val suppressedRightEdge = TerminalGestureController.evaluateFling(
            startX = 1060f,
            startY = 800f,
            endX = 700f,
            endY = 805f,
            velocityX = -900f,
            velocityY = 10f,
            screenWidthPx = screenWidth,
            density = density,
            isConsoleAtTop = true,
        )
        assertEquals(TerminalGestureAction.NONE, suppressedRightEdge)

        val centerLeft = TerminalGestureController.evaluateFling(
            startX = 600f,
            startY = 800f,
            endX = 300f,
            endY = 805f,
            velocityX = -800f,
            velocityY = 15f,
            screenWidthPx = screenWidth,
            density = density,
            isConsoleAtTop = true,
        )
        assertEquals(TerminalGestureAction.SWIPE_LEFT, centerLeft)

        val centerRight = TerminalGestureController.evaluateFling(
            startX = 300f,
            startY = 800f,
            endX = 650f,
            endY = 805f,
            velocityX = 800f,
            velocityY = 15f,
            screenWidthPx = screenWidth,
            density = density,
            isConsoleAtTop = true,
        )
        assertEquals(TerminalGestureAction.SWIPE_RIGHT, centerRight)
    }

    @Test
    fun `vertical swipe down expands notifications only when at top and velocity meets 600`() {
        val validShade = TerminalGestureController.evaluateFling(
            startX = 500f,
            startY = 200f,
            endX = 505f,
            endY = 500f,
            velocityX = 10f,
            velocityY = 600f,
            screenWidthPx = screenWidth,
            density = density,
            isConsoleAtTop = true,
        )
        assertEquals(TerminalGestureAction.EXPAND_NOTIFICATIONS, validShade)

        val slowShade = TerminalGestureController.evaluateFling(
            startX = 500f,
            startY = 200f,
            endX = 505f,
            endY = 500f,
            velocityX = 10f,
            velocityY = 599f,
            screenWidthPx = screenWidth,
            density = density,
            isConsoleAtTop = true,
        )
        assertEquals(TerminalGestureAction.NONE, slowShade)

        val scrolledConsole = TerminalGestureController.evaluateFling(
            startX = 500f,
            startY = 200f,
            endX = 505f,
            endY = 500f,
            velocityX = 10f,
            velocityY = 900f,
            screenWidthPx = screenWidth,
            density = density,
            isConsoleAtTop = false,
        )
        assertEquals(TerminalGestureAction.NONE, scrolledConsole)
    }

    @Test
    fun `double tap triggers lock only when IME is hidden`() {
        assertTrue(TerminalGestureController.shouldTriggerLockOnDoubleTap(isImeVisible = false))
        assertFalse(TerminalGestureController.shouldTriggerLockOnDoubleTap(isImeVisible = true))
    }
}
