package app.seethrough.mobile.psd

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream

/** Writes an 8-bit RGB PSD with transparency, RLE-compressed the way Photoshop does it. */
object PsdWriter {
    private const val CHANNELS = 4
    private const val FLAG_HIDDEN = 0x02
    private const val FLAG_PHOTOSHOP_5 = 0x08

    fun write(doc: PsdDocument, target: OutputStream) {
        val out = DataOutputStream(target.buffered())

        out.writeBytes("8BPS")
        out.writeShort(1)
        out.write(ByteArray(6))
        out.writeShort(CHANNELS)
        out.writeInt(doc.height)
        out.writeInt(doc.width)
        out.writeShort(8) // bits per channel
        out.writeShort(3) // RGB
        out.writeInt(0) // colour mode data
        out.writeInt(0) // image resources

        val packed = doc.layers.map(::packChannels)
        val records = ByteArrayOutputStream()
        DataOutputStream(records).run {
            // Negative: the merged image's extra channel is its transparency.
            writeShort(-doc.layers.size)
            doc.layers.forEachIndexed { i, layer -> writeRecord(this, layer, packed[i]) }
        }
        val unpadded = records.size() + packed.sumOf { layer -> layer.sumOf { it.size } }
        val layerInfoLength = paddedTo4(unpadded)
        out.writeInt(4 + layerInfoLength + 4)
        out.writeInt(layerInfoLength)
        records.writeTo(out)
        packed.forEach { layer -> layer.forEach(out::write) }
        repeat(layerInfoLength - unpadded) { out.writeByte(0) }
        out.writeInt(0) // global layer mask info

        writeMerged(out, doc)
        out.flush()
    }

    private fun writeRecord(out: DataOutputStream, layer: RasterLayer, channels: List<ByteArray>) {
        out.writeInt(layer.top)
        out.writeInt(layer.left)
        out.writeInt(layer.bottom)
        out.writeInt(layer.right)
        out.writeShort(CHANNELS)
        channels.forEachIndexed { i, data ->
            out.writeShort(i - 1) // alpha is channel -1, then red, green, blue
            out.writeInt(data.size)
        }
        out.writeBytes("8BIMnorm")
        out.writeByte(layer.opacity)
        out.writeByte(0) // clipping
        out.writeByte(FLAG_PHOTOSHOP_5 or if (layer.visible) 0 else FLAG_HIDDEN)
        out.writeByte(0)

        val extra = ByteArrayOutputStream()
        DataOutputStream(extra).run {
            writeInt(0) // no layer mask
            writeInt(8 * (1 + CHANNELS)) // blending ranges, all wide open
            repeat(2 * (1 + CHANNELS)) { writeInt(0x0000FFFF) }

            val legacyName = layer.name.map { if (it in ' '..'~') it else '_' }.joinToString("").take(255)
            writeByte(legacyName.length)
            writeBytes(legacyName)
            repeat(paddedTo4(1 + legacyName.length) - (1 + legacyName.length)) { writeByte(0) }

            val unicodeLength = 4 + 2 * layer.name.length
            writeBytes("8BIMluni")
            writeInt(paddedTo4(unicodeLength))
            writeInt(layer.name.length)
            writeChars(layer.name)
            repeat(paddedTo4(unicodeLength) - unicodeLength) { writeByte(0) }
        }
        out.writeInt(extra.size())
        extra.writeTo(out)
    }

    /** Alpha, red, green, blue; each with its own compression marker and row table. */
    private fun packChannels(layer: RasterLayer): List<ByteArray> = listOf(24, 16, 8, 0).map { shift ->
        val plane = Plane(layer.width, layer.height) { layer.pixels[it] ushr shift }
        ByteArrayOutputStream().also { bytes ->
            DataOutputStream(bytes).run {
                writeShort(1)
                plane.rowSizes.forEach(::writeShort)
                write(plane.data)
            }
        }.toByteArray()
    }

    private fun writeMerged(out: DataOutputStream, doc: PsdDocument) {
        val merged = Compositor.flatten(doc.width, doc.height, doc.layers.filter { it.visible })
        val planes = listOf(16, 8, 0, 24).map { shift ->
            Plane(doc.width, doc.height) { i ->
                val argb = merged[i]
                val value = argb ushr shift and 0xFF
                if (shift == 24) {
                    value
                } else {
                    // Photoshop stores merged colours already blended onto white.
                    val a = argb ushr 24
                    (value * a + 127) / 255 + 255 - a
                }
            }
        }
        out.writeShort(1)
        planes.forEach { it.rowSizes.forEach(out::writeShort) }
        planes.forEach { out.write(it.data) }
    }

    /** One channel, PackBits-encoded row by row. */
    private class Plane(width: Int, height: Int, valueAt: (Int) -> Int) {
        val rowSizes = IntArray(height)
        val data: ByteArray

        init {
            val bytes = ByteArrayOutputStream(width * height / 4 + 64)
            val row = ByteArray(width)
            for (y in 0 until height) {
                for (x in 0 until width) row[x] = valueAt(y * width + x).toByte()
                val before = bytes.size()
                packRow(row, bytes)
                rowSizes[y] = bytes.size() - before
            }
            data = bytes.toByteArray()
        }
    }

    private fun packRow(row: ByteArray, out: ByteArrayOutputStream) {
        var i = 0
        while (i < row.size) {
            var run = 1
            while (run < 128 && i + run < row.size && row[i + run] == row[i]) run++
            if (run >= 3) {
                out.write(1 - run)
                out.write(row[i].toInt())
                i += run
                continue
            }
            val start = i
            while (i < row.size && i - start < 128) {
                val runAhead = i + 2 < row.size && row[i] == row[i + 1] && row[i] == row[i + 2]
                if (runAhead) break
                i++
            }
            out.write(i - start - 1)
            out.write(row, start, i - start)
        }
    }
}
