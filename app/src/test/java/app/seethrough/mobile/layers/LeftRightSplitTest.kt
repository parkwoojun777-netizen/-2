package app.seethrough.mobile.layers

import app.seethrough.mobile.Fixtures
import app.seethrough.mobile.psd.Compositor
import app.seethrough.mobile.psd.RasterLayer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeftRightSplitTest {
    private val fixture = Fixtures.expected("split").associateBy { it.name }
    private val whole = fixture.getValue("handwear")
    private val sides = checkNotNull(LeftRightSplit.split(whole))

    @Test
    fun agreesWithTheOriginalOnWhichSideIsWhich() {
        for (mine in listOf(sides.right, sides.left)) {
            val original = canvas(fixture.getValue(mine.name))
            val ours = canvas(mine)
            var checked = 0
            for (i in original.indices) {
                if (original[i] ushr 24 == 0) continue
                assertEquals("${mine.name} pixel $i", original[i], ours[i])
                checked++
            }
            assertTrue(checked > 500)
        }
    }

    @Test
    fun losesNothing() {
        val stacked = Compositor.flatten(100, 100, listOf(sides.right, sides.left))
        assertArrayEquals(canvas(whole), stacked)
    }

    @Test
    fun cropsToWhatIsLeft() {
        assertTrue(sides.right.right < whole.right - 20)
        assertTrue(sides.left.left > whole.left + 20)
    }

    @Test
    fun refusesASinglePiece() {
        assertNull(LeftRightSplit.split(RasterLayer("face", 0, 0, 3, 3, IntArray(9) { -1 })))
        assertNull(LeftRightSplit.split(RasterLayer("empty", 0, 0, 3, 3, IntArray(9))))
        // Touching at a corner counts as connected, as it does in the original.
        val diagonal = IntArray(9) { if (it % 4 == 0) -1 else 0 }
        assertNull(LeftRightSplit.split(RasterLayer("diagonal", 0, 0, 3, 3, diagonal)))
    }

    private fun canvas(layer: RasterLayer) = Compositor.flatten(100, 100, listOf(layer))
}
