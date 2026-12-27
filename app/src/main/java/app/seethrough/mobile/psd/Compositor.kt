package app.seethrough.mobile.psd

/** Flattens layers with ordinary "source over" blending, the only mode See-through uses. */
object Compositor {
    /** Returns canvas-sized, non-premultiplied ARGB. [layers] runs bottom to top. */
    fun flatten(width: Int, height: Int, layers: List<RasterLayer>): IntArray {
        val out = IntArray(width * height)
        for (layer in layers) {
            for (y in maxOf(layer.top, 0) until minOf(layer.bottom, height)) {
                val layerRow = (y - layer.top) * layer.width - layer.left
                val canvasRow = y * width
                for (x in maxOf(layer.left, 0) until minOf(layer.right, width)) {
                    val src = layer.pixels[layerRow + x]
                    val sa = ((src ushr 24) * layer.opacity + 127) / 255
                    if (sa == 0) continue
                    val i = canvasRow + x
                    out[i] = if (sa == 255) src or OPAQUE else over(src, sa, out[i])
                }
            }
        }
        return out
    }

    private const val OPAQUE = 0xFF shl 24

    private fun over(src: Int, sa: Int, dst: Int): Int {
        val da = (dst ushr 24) * (255 - sa) // scaled by 255
        val oa = sa * 255 + da // scaled by 255
        fun mix(shift: Int): Int {
            val s = src ushr shift and 0xFF
            val d = dst ushr shift and 0xFF
            return (s * sa * 255 + d * da + oa / 2) / oa shl shift
        }
        return ((oa + 127) / 255 shl 24) or mix(16) or mix(8) or mix(0)
    }
}
