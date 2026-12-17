package com.multigame.launcher

import kotlin.math.ceil
import kotlin.math.sqrt

/** How the selected windows are arranged on screen. */
enum class Arrangement { AUTO, COLUMNS, ROWS }

/** Plain rectangle so the math can be unit-tested on the JVM. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

object LayoutCalculator {

    /**
     * Splits the screen into [count] tiles.
     * AUTO picks a grid that fits the screen's orientation: 2 apps side by side
     * in landscape (stacked in portrait), 3-4 apps in a 2x2 grid, 5-6 in 3x2...
     */
    fun tiles(
        count: Int,
        screenWidth: Int,
        screenHeight: Int,
        arrangement: Arrangement,
        gap: Int = 8,
        topInset: Int = 0,
    ): List<Box> {
        if (count <= 0) return emptyList()
        val landscape = screenWidth >= screenHeight
        val (cols, rows) = when (arrangement) {
            Arrangement.COLUMNS -> count to 1
            Arrangement.ROWS -> 1 to count
            Arrangement.AUTO -> {
                if (count == 1) {
                    1 to 1
                } else {
                    val big = ceil(sqrt(count.toDouble())).toInt()
                    val small = ceil(count.toDouble() / big).toInt()
                    if (landscape) big to small else small to big
                }
            }
        }
        val availH = screenHeight - topInset
        val cellW = (screenWidth - gap * (cols + 1)) / cols
        val cellH = (availH - gap * (rows + 1)) / rows
        return (0 until count).map { i ->
            val c = i % cols
            val r = i / cols
            val left = gap + c * (cellW + gap)
            val top = topInset + gap + r * (cellH + gap)
            Box(left, top, left + cellW, top + cellH)
        }
    }
}
