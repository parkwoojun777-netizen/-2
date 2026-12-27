package app.seethrough.mobile.psd

import java.io.IOException

/**
 * One pixel layer. [pixels] is row-major, non-premultiplied ARGB and covers only the layer's own
 * [width] x [height] box, whose top-left corner sits at ([left], [top]) on the canvas.
 */
class RasterLayer(
    val name: String,
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val pixels: IntArray,
    val visible: Boolean = true,
    val opacity: Int = 255,
) {
    init {
        require(pixels.size == width * height) { "pixel count does not match ${width}x$height" }
    }

    val right get() = left + width
    val bottom get() = top + height

    fun copy(name: String = this.name, visible: Boolean = this.visible) =
        RasterLayer(name, left, top, width, height, pixels, visible, opacity)
}

/** [layers] runs from the bottom of the stack to the top, the order PSD files use. */
class PsdDocument(val width: Int, val height: Int, val layers: List<RasterLayer>)

class PsdException(val reason: Reason, cause: Throwable? = null) :
    IOException("PSD: $reason", cause) {

    enum class Reason {
        /** The file does not start with a PSD signature. */
        NOT_A_PSD,

        /** A PSD variant See-through never writes: PSB, CMYK, 16-bit and so on. */
        UNSUPPORTED,

        /** A layer bigger than Android can draw. */
        TOO_LARGE,

        /** Valid header, but nothing to show: a flattened image. */
        NO_LAYERS,

        CORRUPT,
    }
}
