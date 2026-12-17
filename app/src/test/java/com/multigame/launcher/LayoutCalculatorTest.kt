package com.multigame.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutCalculatorTest {

    private fun noOverlap(tiles: List<Box>) {
        for (i in tiles.indices) for (j in i + 1 until tiles.size) {
            val a = tiles[i]; val b = tiles[j]
            val overlap = a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom
            assertTrue("tiles $i and $j overlap", !overlap)
        }
    }

    private fun insideScreen(tiles: List<Box>, w: Int, h: Int) =
        tiles.forEach { assertTrue(it.left >= 0 && it.top >= 0 && it.right <= w && it.bottom <= h) }

    @Test fun twoAppsLandscapeSideBySide() {
        val t = LayoutCalculator.tiles(2, 2560, 1600, Arrangement.AUTO, gap = 0)
        assertEquals(Box(0, 0, 1280, 1600), t[0])
        assertEquals(Box(1280, 0, 2560, 1600), t[1])
    }

    @Test fun twoAppsPortraitStacked() {
        val t = LayoutCalculator.tiles(2, 1600, 2560, Arrangement.AUTO, gap = 0)
        assertEquals(0, t[0].top); assertEquals(1280, t[1].top)
        assertEquals(1600, t[0].width)
    }

    @Test fun fourAppsGrid() {
        val t = LayoutCalculator.tiles(4, 2560, 1600, Arrangement.AUTO, gap = 8, topInset = 50)
        assertEquals(4, t.size)
        noOverlap(t); insideScreen(t, 2560, 1600)
        assertTrue(t.all { it.top >= 50 })
    }

    @Test fun sixAppsLandscapeThreeByTwo() {
        val t = LayoutCalculator.tiles(6, 2560, 1600, Arrangement.AUTO, gap = 0)
        assertEquals(3, t.map { it.left }.distinct().size)
        assertEquals(2, t.map { it.top }.distinct().size)
        noOverlap(t)
    }

    @Test fun columnsAndRows() {
        val c = LayoutCalculator.tiles(3, 3000, 1000, Arrangement.COLUMNS, gap = 0)
        assertEquals(listOf(0, 1000, 2000), c.map { it.left })
        val r = LayoutCalculator.tiles(3, 1000, 3000, Arrangement.ROWS, gap = 0)
        assertEquals(listOf(0, 1000, 2000), r.map { it.top })
    }

    @Test fun zeroCount() {
        assertTrue(LayoutCalculator.tiles(0, 100, 100, Arrangement.AUTO).isEmpty())
    }
}
