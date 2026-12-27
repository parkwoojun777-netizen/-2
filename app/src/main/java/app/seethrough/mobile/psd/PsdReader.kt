package app.seethrough.mobile.psd

import app.seethrough.mobile.psd.PsdException.Reason
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import kotlin.math.abs

/**
 * Reads the pixel layers of an 8-bit RGB or grayscale PSD, which is everything the See-through
 * pipeline writes (RGB for the layers, grayscale for the depth maps). Groups are flattened and
 * layer effects ignored.
 */
object PsdReader {
    private const val SIGNATURE_PSD = 0x38425053 // "8BPS"
    private const val SIGNATURE_8BIM = 0x3842494D
    private const val SIGNATURE_8B64 = 0x38423634
    private const val KEY_UNICODE_NAME = 0x6C756E69 // "luni"
    private const val KEY_SECTION_DIVIDER = 0x6C736374 // "lsct"

    private const val MODE_GRAYSCALE = 1
    private const val MODE_RGB = 3

    private const val CHANNEL_ALPHA = -1
    private const val CHANNEL_MASK = -2

    private const val MAX_SIDE = 30_000 // the format's own limit
    private const val MAX_LAYER_PIXELS = 25_000_000L // 100 MB as a bitmap, Android's drawing limit

    private const val FLAG_HIDDEN = 0x02
    private const val MASK_FLAG_DISABLED = 0x02

    fun read(source: ByteBuffer): PsdDocument {
        val buf = source.duplicate().order(ByteOrder.BIG_ENDIAN)
        if (buf.remaining() < 26 || buf.getInt(buf.position()) != SIGNATURE_PSD) {
            throw PsdException(Reason.NOT_A_PSD)
        }
        return try {
            parse(buf)
        } catch (e: RuntimeException) { // reading past the end, negative sizes and the like
            throw PsdException(Reason.CORRUPT, e)
        } catch (e: DataFormatException) {
            throw PsdException(Reason.CORRUPT, e)
        }
    }

    private fun parse(buf: ByteBuffer): PsdDocument {
        buf.skip(4)
        if (buf.short.toInt() != 1) throw PsdException(Reason.UNSUPPORTED) // 2 = PSB
        buf.skip(6 + 2) // reserved, channel count
        val height = buf.int
        val width = buf.int
        val bitDepth = buf.short.toInt()
        val mode = buf.short.toInt()
        requireSane(Box(0, 0, height, width))
        if (width < 1 || height < 1) throw PsdException(Reason.CORRUPT)
        if (bitDepth != 8 || (mode != MODE_RGB && mode != MODE_GRAYSCALE)) {
            throw PsdException(Reason.UNSUPPORTED)
        }

        buf.skip(buf.int) // colour mode data
        buf.skip(buf.int) // image resources
        if (buf.int == 0) throw PsdException(Reason.NO_LAYERS) // layer and mask information
        if (buf.int == 0) throw PsdException(Reason.NO_LAYERS) // layer info

        // Negative when the merged image carries transparency; the magnitude is the count either way.
        val count = abs(buf.short.toInt())
        val records = List(count) { readRecord(buf) }
        val layers = records.mapNotNull { readPixels(buf, it, mode) }
        if (layers.isEmpty()) throw PsdException(Reason.NO_LAYERS)
        return PsdDocument(width, height, layers)
    }

    private class Channel(val id: Int, val length: Int)

    private class Box(val top: Int, val left: Int, val bottom: Int, val right: Int) {
        val width get() = right - left
        val height get() = bottom - top
        fun sameAs(o: Box) = top == o.top && left == o.left && bottom == o.bottom && right == o.right
    }

    private class Mask(val box: Box, val outside: Int, val disabled: Boolean)

    private class Record(
        val name: String,
        val box: Box,
        val channels: List<Channel>,
        val opacity: Int,
        val visible: Boolean,
        val mask: Mask?,
        val isGroupMarker: Boolean,
    )

    private fun readBox(buf: ByteBuffer) = Box(buf.int, buf.int, buf.int, buf.int)

    private fun readRecord(buf: ByteBuffer): Record {
        val box = readBox(buf)
        val channels = List(buf.short.toInt()) { Channel(buf.short.toInt(), buf.int) }
        if (buf.int != SIGNATURE_8BIM) throw PsdException(Reason.CORRUPT)
        buf.skip(4) // blend mode
        val opacity = buf.u8()
        buf.skip(1) // clipping
        val flags = buf.u8()
        buf.skip(1) // filler

        val extraLength = buf.int
        val extraEnd = buf.position() + extraLength

        val maskLength = buf.int
        val maskEnd = buf.position() + maskLength
        val mask = if (maskLength >= 18) {
            val maskBox = readBox(buf)
            val outside = buf.u8()
            Mask(maskBox, outside, disabled = buf.u8() and MASK_FLAG_DISABLED != 0)
        } else {
            null
        }
        buf.position(maskEnd)
        buf.skip(buf.int) // blending ranges

        val nameStart = buf.position()
        val nameBytes = ByteArray(buf.u8()).also { buf.get(it) }
        var name = String(nameBytes, Charsets.ISO_8859_1)
        buf.position(nameStart + paddedTo4(1 + nameBytes.size))

        var isGroupMarker = false
        while (buf.position() + 12 <= extraEnd) {
            val signature = buf.int
            if (signature != SIGNATURE_8BIM && signature != SIGNATURE_8B64) {
                buf.position(buf.position() - 3) // some writers pad blocks to 4 bytes, not 2
                continue
            }
            val key = buf.int
            val length = buf.int
            val end = buf.position() + length
            when (key) {
                KEY_UNICODE_NAME -> {
                    val size = buf.int
                    if (size > length / 2) throw PsdException(Reason.CORRUPT)
                    name = String(CharArray(size) { buf.short.toInt().toChar() }).trimEnd('\u0000')
                }
                KEY_SECTION_DIVIDER -> isGroupMarker = buf.int != 0
            }
            buf.position(end + (length and 1))
        }
        buf.position(extraEnd)
        return Record(name, box, channels, opacity, flags and FLAG_HIDDEN == 0, mask, isGroupMarker)
    }

    /** Consumes the record's channel data and returns null for groups and empty layers. */
    private fun readPixels(buf: ByteBuffer, record: Record, mode: Int): RasterLayer? {
        val box = record.box
        val dataLength = record.channels.sumOf { it.length.toLong() }
        if (record.isGroupMarker || box.width <= 0 || box.height <= 0) {
            buf.position(Math.toIntExact(buf.position() + dataLength))
            return null
        }
        requireSane(box)

        val planes = HashMap<Int, ByteArray>()
        for (channel in record.channels) {
            if (channel.length > buf.remaining()) throw PsdException(Reason.CORRUPT)
            val end = buf.position() + channel.length
            val channelBox = if (channel.id == CHANNEL_MASK) record.mask?.box else box
            val wanted = channel.id in CHANNEL_MASK..2
            if (wanted && channelBox != null && channelBox.width > 0 && channelBox.height > 0) {
                requireSane(channelBox)
                planes[channel.id] = readPlane(buf, channel.length, channelBox.width, channelBox.height)
            }
            buf.position(end)
        }

        val red = planes[0] ?: return null
        val green = if (mode == MODE_RGB) planes[1] ?: return null else red
        val blue = if (mode == MODE_RGB) planes[2] ?: return null else red
        val alpha = effectiveAlpha(record, planes[CHANNEL_ALPHA], planes[CHANNEL_MASK])
        val pixels = IntArray(box.width * box.height) { i ->
            val a = alpha?.get(i)?.toInt()?.and(0xFF) ?: 0xFF
            (a shl 24) or
                (red[i].toInt() and 0xFF shl 16) or
                (green[i].toInt() and 0xFF shl 8) or
                (blue[i].toInt() and 0xFF)
        }
        return RasterLayer(
            record.name, box.left, box.top, box.width, box.height, pixels, record.visible, record.opacity,
        )
    }

    /**
     * psd-tools, which See-through saves with, stores a layer's transparency twice: as the alpha
     * channel and again as an identical layer mask. Multiplying the two would square every soft
     * edge, so an exact duplicate is dropped and only a genuinely different mask is applied.
     */
    private fun effectiveAlpha(record: Record, alpha: ByteArray?, maskPlane: ByteArray?): ByteArray? {
        val mask = record.mask ?: return alpha
        if (maskPlane == null || mask.disabled) return alpha
        val box = record.box
        if (alpha != null && mask.box.sameAs(box) && alpha.contentEquals(maskPlane)) return alpha
        return ByteArray(box.width * box.height) { i ->
            val x = box.left + i % box.width - mask.box.left
            val y = box.top + i / box.width - mask.box.top
            val m = if (x in 0 until mask.box.width && y in 0 until mask.box.height) {
                maskPlane[y * mask.box.width + x].toInt() and 0xFF
            } else {
                mask.outside
            }
            val a = alpha?.get(i)?.toInt()?.and(0xFF) ?: 0xFF
            ((a * m + 127) / 255).toByte()
        }
    }

    private fun readPlane(buf: ByteBuffer, length: Int, width: Int, height: Int): ByteArray {
        val out = ByteArray(width * height)
        when (val compression = buf.short.toInt()) {
            0 -> buf.get(out)
            1 -> {
                buf.skip(2 * height) // row byte counts: rows are self-delimiting
                for (y in 0 until height) unpackRow(buf, out, y * width, width)
            }
            2, 3 -> {
                inflate(ByteArray(length - 2).also { buf.get(it) }, out)
                if (compression == 3) undoPrediction(out, width)
            }
            else -> throw PsdException(Reason.CORRUPT)
        }
        return out
    }

    /** Predicted rows hold each byte as the difference from its left neighbour. */
    private fun undoPrediction(plane: ByteArray, width: Int) {
        for (i in plane.indices) {
            if (i % width != 0) plane[i] = (plane[i] + plane[i - 1]).toByte()
        }
    }

    private fun unpackRow(buf: ByteBuffer, out: ByteArray, start: Int, width: Int) {
        var at = start
        val end = start + width
        while (at < end) {
            val header = buf.get().toInt()
            if (header >= 0) {
                val n = header + 1
                if (at + n > end) throw PsdException(Reason.CORRUPT)
                buf.get(out, at, n)
                at += n
            } else if (header != -128) {
                val n = 1 - header
                if (at + n > end) throw PsdException(Reason.CORRUPT)
                out.fill(buf.get(), at, at + n)
                at += n
            }
        }
    }

    private fun inflate(packed: ByteArray, out: ByteArray) {
        val inflater = Inflater()
        try {
            inflater.setInput(packed)
            var at = 0
            while (at < out.size) {
                val n = inflater.inflate(out, at, out.size - at)
                if (n == 0) throw PsdException(Reason.CORRUPT)
                at += n
            }
        } finally {
            inflater.end()
        }
    }

    private fun requireSane(box: Box) {
        if (box.width > MAX_SIDE || box.height > MAX_SIDE) throw PsdException(Reason.CORRUPT)
        if (box.width.toLong() * box.height > MAX_LAYER_PIXELS) throw PsdException(Reason.TOO_LARGE)
    }

    private fun ByteBuffer.u8() = get().toInt() and 0xFF

    private fun ByteBuffer.skip(n: Int) {
        if (n < 0) throw PsdException(Reason.CORRUPT)
        position(position() + n)
    }
}

internal fun paddedTo4(n: Int) = (n + 3) and 3.inv()
