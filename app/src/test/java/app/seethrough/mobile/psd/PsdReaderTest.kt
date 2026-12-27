package app.seethrough.mobile.psd

import app.seethrough.mobile.Fixtures
import app.seethrough.mobile.assertSameLayers
import app.seethrough.mobile.psd.PsdException.Reason
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PsdReaderTest {
    @Test
    fun readsWhatThePipelineWrites() {
        val doc = Fixtures.psd("pipeline")
        assertEquals(64 to 64, doc.width to doc.height)
        assertSameLayers(Fixtures.expected("pipeline"), doc.layers)
    }

    @Test
    fun readsDepthMapsAsGrey() = assertSameLayers(Fixtures.expected("pipeline_depth"), Fixtures.psd("pipeline_depth").layers)

    @Test
    fun readsEveryCompressionAndFlattensGroups() {
        val isMasked = { layer: RasterLayer -> layer.name == "masked" }
        val expected = Fixtures.expected("variants")
        val actual = Fixtures.psd("variants").layers
        assertSameLayers(expected.filterNot(isMasked), actual.filterNot(isMasked))
        assertTrue("앞머리" in actual.map { it.name })

        // Applying a mask rounds, so allow for one step of difference in transparency.
        expected.first(isMasked).pixels.zip(actual.first(isMasked).pixels.toList()).forEach { (e, a) ->
            assertTrue(abs((e ushr 24) - (a ushr 24)) <= 1)
        }
    }

    @Test
    fun saysWhyAFileCannotBeRead() {
        assertEquals(Reason.NOT_A_PSD, failure("PNG, not PSD, and long enough".toByteArray()))
        assertEquals(Reason.NOT_A_PSD, failure(ByteArray(0)))

        val good = Fixtures.bytes("pipeline.psd")
        fun with(at: Int, value: Int) = good.copyOf().also { it[at] = value.toByte() }
        assertEquals("PSB", Reason.UNSUPPORTED, failure(with(at = 5, value = 2)))
        assertEquals("16 bits per channel", Reason.UNSUPPORTED, failure(with(at = 23, value = 16)))
        assertEquals("CMYK", Reason.UNSUPPORTED, failure(with(at = 25, value = 4)))
        assertEquals("flattened", Reason.NO_LAYERS, failure(good.copyOf(26) + ByteArray(12)))
    }

    @Test
    fun damageNeverCausesAnythingButAPsdException() {
        val random = Random(1)
        for (name in listOf("pipeline", "variants", "pipeline_depth")) {
            val good = Fixtures.bytes("$name.psd")
            repeat(400) {
                val bad = good.copyOf(if (it % 4 == 0) random.nextInt(good.size) else good.size)
                repeat(random.nextInt(1, 6)) { if (bad.isNotEmpty()) bad[random.nextInt(bad.size)] = random.nextInt().toByte() }
                try {
                    PsdReader.read(ByteBuffer.wrap(bad))
                } catch (_: PsdException) {
                }
            }
        }
    }

    private fun failure(bytes: ByteArray) =
        assertThrows(PsdException::class.java) { PsdReader.read(ByteBuffer.wrap(bytes)) }.reason
}
