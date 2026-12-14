package com.smartledger.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatBallLayoutTest {

    @Test
    fun defaultSizeIsTheMarketFortyEight() {
        assertEquals(48, FloatBallLayout.DEFAULT_SIZE_DP)
        assertEquals(48, FloatBallLayout.clampSizeDp(48))
        assertEquals(40, FloatBallLayout.clampSizeDp(10))
        assertEquals(64, FloatBallLayout.clampSizeDp(90))
    }

    @Test
    fun idleShiftLeavesFortyPercentVisible() {
        assertEquals(28, FloatBallLayout.idleShiftPx(48))
    }

    @Test
    fun releaseInTheBottomMiddleRemovesTheBall() {
        assertTrue(FloatBallLayout.overRemoveTarget(500f, 900f, 1000, 1000))
        assertFalse(FloatBallLayout.overRemoveTarget(100f, 900f, 1000, 1000))
        assertFalse(FloatBallLayout.overRemoveTarget(500f, 400f, 1000, 1000))
    }
}
