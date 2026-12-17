package com.multigame.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/** Miniature of the tablet screen showing where each selected game's window will go. */
class LayoutPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    class Slot(val label: String, val icon: Drawable?, val isClone: Boolean)

    companion object {
        /** Slot colours; MainActivity uses the same ones for the number badges. */
        val SLOT_COLORS = intArrayOf(
            0xFF7C5CFF.toInt(), 0xFF22D3EE.toInt(), 0xFFF472B6.toInt(),
            0xFFFACC15.toInt(), 0xFF34D399.toInt(), 0xFFFB923C.toInt(),
        )
    }

    private var slots: List<Slot> = emptyList()
    private var screenW = 16
    private var screenH = 10
    private var arrangement = Arrangement.AUTO
    private var emptyText = ""

    private val density = resources.displayMetrics.density
    private val screenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0A0B10.toInt() }
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2 * density; color = 0xFF2E3242.toInt()
    }
    private val tileFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tileStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2 * density }
    private val numberPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER
    }
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xDDFFFFFF.toInt(); textSize = 11 * density }
    private val hintPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x88FFFFFF.toInt(); textSize = 13 * density; textAlign = Paint.Align.CENTER
    }

    fun update(slots: List<Slot>, screenW: Int, screenH: Int, arrangement: Arrangement, emptyText: String) {
        this.slots = slots
        this.screenW = screenW.coerceAtLeast(1)
        this.screenH = screenH.coerceAtLeast(1)
        this.arrangement = arrangement
        this.emptyText = emptyText
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = (w * screenH.toFloat() / screenW).toInt()
        setMeasuredDimension(w, resolveSize(h, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val pad = 4 * density
        // Fit the screen's aspect ratio inside the view.
        val availW = width - 2 * pad
        val availH = height - 2 * pad
        val scale = min(availW / screenW, availH / screenH)
        val sw = screenW * scale
        val sh = screenH * scale
        val ox = (width - sw) / 2
        val oy = (height - sh) / 2
        val corner = 10 * density
        val screen = RectF(ox, oy, ox + sw, oy + sh)
        canvas.drawRoundRect(screen, corner, corner, screenPaint)
        canvas.drawRoundRect(screen, corner, corner, framePaint)

        if (slots.isEmpty()) {
            canvas.drawText(emptyText, screen.centerX(), screen.centerY() - (hintPaint.ascent() + hintPaint.descent()) / 2, hintPaint)
            return
        }

        val tiles = LayoutCalculator.tiles(slots.size, sw.toInt(), sh.toInt(), arrangement, gap = (5 * density).toInt())
        tiles.forEachIndexed { i, t ->
            val color = SLOT_COLORS[i % SLOT_COLORS.size]
            val r = RectF(ox + t.left, oy + t.top, ox + t.right, oy + t.bottom)
            tileFill.color = (color and 0x00FFFFFF) or 0x33000000
            tileStroke.color = color
            canvas.drawRoundRect(r, 6 * density, 6 * density, tileFill)
            canvas.drawRoundRect(r, 6 * density, 6 * density, tileStroke)

            val slot = slots[i]
            val iconSize = min(min(r.width(), r.height()) * 0.38f, 40 * density)
            val cx = r.centerX()
            val cy = r.centerY() - 6 * density
            slot.icon?.let {
                it.setBounds((cx - iconSize / 2).toInt(), (cy - iconSize / 2).toInt(), (cx + iconSize / 2).toInt(), (cy + iconSize / 2).toInt())
                it.draw(canvas)
            }
            // Number in the corner.
            numberPaint.textSize = 13 * density
            canvas.drawText((i + 1).toString(), r.left + 10 * density, r.top + 16 * density, numberPaint)

            val name = if (slot.isClone) "${slot.label} (복제)" else slot.label
            val text = TextUtils.ellipsize(name, labelPaint, r.width() - 8 * density, TextUtils.TruncateAt.END).toString()
            val tw = labelPaint.measureText(text)
            if (r.height() > iconSize + 28 * density) {
                canvas.drawText(text, cx - tw / 2, cy + iconSize / 2 + 15 * density, labelPaint)
            }
        }
    }
}
