package app.seethrough.mobile.layers

import app.seethrough.mobile.psd.RasterLayer

/**
 * Splits a paired part (arms, ears, eyes ...) into its two sides: the on-device version of
 * `part_lr_split` in See-through's `inference_utils.py`.
 *
 * As there, the two largest connected blobs become the two sides, and sides are named from the
 * character's point of view: the blob further left in the picture is `-r`. Unlike the original,
 * specks that belong to neither blob go to the nearer side instead of being dropped, so stacking
 * the two results always reproduces the input exactly.
 */
object LeftRightSplit {
    /** Alpha at or below this counts as empty when looking for blobs; the original's threshold. */
    private const val ALPHA_FLOOR = 10

    class Sides(val right: RasterLayer, val left: RasterLayer)

    /** Returns null when the layer is a single connected piece. */
    fun split(layer: RasterLayer): Sides? {
        val blobs = Blobs.find(layer.width, layer.height) { layer.pixels[it] ushr 24 > ALPHA_FLOOR }
        if (blobs.all.size < 2) return null
        val (first, second) = blobs.all.sortedByDescending { it.area }.take(2).sortedBy { it.centerX }

        // -1 marks pixels outside every blob: fully clear, or fringe too faint to count.
        val goesToFirst = BooleanArray(blobs.all.size) { i ->
            val blob = blobs.all[i]
            blob === first || (blob !== second && blob.distanceTo(first) <= blob.distanceTo(second))
        }
        val middle = (first.centerX + second.centerX) / 2
        fun belongsToFirst(i: Int): Boolean {
            val label = blobs.labels[i]
            return if (label >= 0) goesToFirst[label] else i % layer.width < middle
        }
        return Sides(
            right = layer.keep("${layer.name}-r") { belongsToFirst(it) },
            left = layer.keep("${layer.name}-l") { !belongsToFirst(it) },
        )
    }

    /** The pixels accepted by [accept], cropped to what is left. */
    private fun RasterLayer.keep(name: String, accept: (Int) -> Boolean): RasterLayer {
        var x1 = width
        var y1 = height
        var x2 = 0
        var y2 = 0
        for (i in pixels.indices) {
            if (pixels[i] ushr 24 == 0 || !accept(i)) continue
            val x = i % width
            val y = i / width
            if (x < x1) x1 = x
            if (x >= x2) x2 = x + 1
            if (y < y1) y1 = y
            if (y >= y2) y2 = y + 1
        }
        val w = x2 - x1
        val h = y2 - y1
        val cropped = IntArray(w * h) { i ->
            val source = (y1 + i / w) * width + x1 + i % w
            if (accept(source)) pixels[source] else 0
        }
        return RasterLayer(name, left + x1, top + y1, w, h, cropped, visible, opacity)
    }
}

/** 8-connected components of a mask. */
internal class Blobs private constructor(val labels: IntArray, val all: List<Blob>) {

    class Blob(val area: Int, val x1: Int, val y1: Int, val x2: Int, val y2: Int) {
        val centerX get() = (x1 + x2) / 2f
        private val centerY get() = (y1 + y2) / 2f

        fun distanceTo(o: Blob): Float {
            val dx = centerX - o.centerX
            val dy = centerY - o.centerY
            return dx * dx + dy * dy
        }
    }

    companion object {
        fun find(width: Int, height: Int, isSet: (Int) -> Boolean): Blobs {
            val labels = IntArray(width * height) { -1 }
            val blobs = ArrayList<Blob>()
            val queue = IntArray(width * height)
            for (seed in labels.indices) {
                if (labels[seed] >= 0 || !isSet(seed)) continue
                val label = blobs.size
                var head = 0
                var tail = 0
                queue[tail++] = seed
                labels[seed] = label
                var x1 = width
                var y1 = height
                var x2 = 0
                var y2 = 0
                while (head < tail) {
                    val i = queue[head++]
                    val x = i % width
                    val y = i / width
                    x1 = minOf(x1, x)
                    y1 = minOf(y1, y)
                    x2 = maxOf(x2, x + 1)
                    y2 = maxOf(y2, y + 1)
                    for (ny in maxOf(y - 1, 0)..minOf(y + 1, height - 1)) {
                        for (nx in maxOf(x - 1, 0)..minOf(x + 1, width - 1)) {
                            val n = ny * width + nx
                            if (labels[n] < 0 && isSet(n)) {
                                labels[n] = label
                                queue[tail++] = n
                            }
                        }
                    }
                }
                blobs += Blob(tail, x1, y1, x2, y2)
            }
            return Blobs(labels, blobs)
        }
    }
}
