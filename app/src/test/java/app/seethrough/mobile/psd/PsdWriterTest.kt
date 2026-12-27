package app.seethrough.mobile.psd

import app.seethrough.mobile.Fixtures
import app.seethrough.mobile.assertSameLayers
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class PsdWriterTest {
    @Test
    fun keepsEveryPixelNamePositionAndFlag() {
        for (name in listOf("pipeline", "variants", "split")) {
            val doc = Fixtures.psd(name)
            assertSameLayers(doc.layers, reread(doc).layers)
        }
    }

    @Test
    fun packsRunsAndNoiseOfAnyLength() {
        val random = Random(7)
        for (width in listOf(1, 2, 3, 127, 128, 129, 130, 255, 256, 257, 300)) {
            val pixels = IntArray(width * 3) { i ->
                when (i / width) {
                    0 -> 0x7F112233 // one long run
                    1 -> random.nextInt() // no runs
                    else -> if (i % 7 < 4) -1 else random.nextInt()
                }
            }
            val doc = PsdDocument(width, 3, listOf(RasterLayer("앞머리 $width", 0, 0, width, 3, pixels)))
            assertSameLayers(doc.layers, reread(doc).layers)
        }
    }

    /** Programs without layer support, thumbnails included, show the merged image at the end of the file. */
    @Test
    fun mergedImageIsTheVisibleStackOnWhite() {
        val red = RasterLayer("red", 0, 0, 1, 1, intArrayOf(0xFFFF0000.toInt()))
        val halfBlue = RasterLayer("blue", 1, 0, 1, 1, intArrayOf(0x800000FF.toInt()))
        val hidden = RasterLayer("hidden", 0, 0, 2, 1, intArrayOf(-1, -1), visible = false)
        val file = written(PsdDocument(2, 1, listOf(red, halfBlue, hidden)))
        // Four rows of two pixels, each stored as a literal: a length byte (1) and two values.
        val merged = file.takeLast(4 * 3).chunked(3).map { row -> row.map { it.toInt() and 0xFF } }
        assertEquals(listOf(listOf(1, 255, 127), listOf(1, 0, 127), listOf(1, 0, 255), listOf(1, 255, 128)), merged)
    }

    private fun written(doc: PsdDocument) = ByteArrayOutputStream().also { PsdWriter.write(doc, it) }.toByteArray()

    private fun reread(doc: PsdDocument) = PsdReader.read(ByteBuffer.wrap(written(doc)))
}
