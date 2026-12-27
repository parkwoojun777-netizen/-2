package app.seethrough.mobile

import app.seethrough.mobile.psd.PsdDocument
import app.seethrough.mobile.psd.PsdReader
import app.seethrough.mobile.psd.RasterLayer
import java.io.DataInputStream
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals

/** Files written by See-through's own code; see `tools/make_test_fixtures.py`. */
object Fixtures {
    fun bytes(name: String): ByteArray = checkNotNull(javaClass.getResourceAsStream("/$name")) { "no $name" }.readBytes()

    fun psd(name: String): PsdDocument = PsdReader.read(ByteBuffer.wrap(bytes("$name.psd")))

    /** The layers of the same file as psd-tools reads them. */
    fun expected(name: String): List<RasterLayer> = DataInputStream(bytes("$name.layers").inputStream()).run {
        List(readInt()) {
            val tag = readUTF()
            val left = readInt()
            val top = readInt()
            val width = readInt()
            val height = readInt()
            val visible = readBoolean()
            val opacity = readUnsignedByte()
            RasterLayer(tag, left, top, width, height, IntArray(width * height) { readInt() }, visible, opacity)
        }
    }
}

fun assertSameLayers(expected: List<RasterLayer>, actual: List<RasterLayer>) {
    assertEquals(expected.map { it.name }, actual.map { it.name })
    expected.zip(actual).forEach { (e, a) ->
        assertEquals(e.name, listOf(e.left, e.top, e.width, e.height), listOf(a.left, a.top, a.width, a.height))
        assertEquals("${e.name} visible", e.visible, a.visible)
        assertEquals("${e.name} opacity", e.opacity, a.opacity)
        assertArrayEquals(e.name, e.pixels, a.pixels)
    }
}
