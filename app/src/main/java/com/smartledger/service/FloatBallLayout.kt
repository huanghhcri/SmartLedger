package com.smartledger.service

/**
 * 悬浮球的尺寸和手势判断。不碰窗口，方便单测。
 */
object FloatBallLayout {
    const val DEFAULT_SIZE_DP = 48
    const val MIN_SIZE_DP = 40
    const val MAX_SIZE_DP = 64
    const val VISIBLE_FRACTION = 0.4f
    const val IDLE_ALPHA = 0.4f

    fun clampSizeDp(size: Int): Int = size.coerceIn(MIN_SIZE_DP, MAX_SIZE_DP)

    /** 贴右边时，窗口要再往右移多少，才只留下四成。 */
    fun idleShiftPx(sizePx: Int): Int = (sizePx * (1f - VISIBLE_FRACTION)).toInt()

    /** 球心落在底部正中一带，松手就是移除。 */
    fun overRemoveTarget(centerX: Float, centerY: Float, width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        val inMiddle = centerX > width * 0.3f && centerX < width * 0.7f
        val nearBottom = centerY > height * 0.82f
        return inMiddle && nearBottom
    }
}
