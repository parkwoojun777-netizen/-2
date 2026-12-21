package com.multigame.launcher.shizuku

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.multigame.launcher.R

/**
 * One cell of the native split screen: a SurfaceView that a virtual display
 * draws into, plus a small ⋯ handle. Touches on the cell are scaled to the
 * display's size and injected into it, so they reach the Roblox running there.
 */
@SuppressLint("ViewConstructor")
class GameCell(
    private val host: NativeSplitActivity,
    val index: Int,
    val instance: RobloxInstance,
    /** Size of the virtual display: the cell's size times the chosen quality. */
    val displayWidth: Int,
    val displayHeight: Int,
    val densityDpi: Int,
) : SurfaceHolder.Callback {

    val root = FrameLayout(host)
    private val surfaceView = TouchSurface()
    private val status = TextView(host)
    private val handle = TextView(host)

    // Read from MultiRun's worker thread too.
    @Volatile var displayId = -1
    var displayFlags = 0
    var displayNotes = ""
    var launchInfo = ""
    @Volatile var muted = false
    private var hasError = false

    private val hideStatus = Runnable { if (!hasError) status.visibility = View.GONE }

    init {
        root.setBackgroundColor(Color.BLACK)
        // SurfaceView defaults to 16-bit colour; games need the full 32-bit format.
        surfaceView.holder.setFormat(PixelFormat.OPAQUE)
        surfaceView.holder.setFixedSize(displayWidth, displayHeight)
        surfaceView.holder.addCallback(this)
        root.addView(surfaceView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val d = host.resources.displayMetrics.density
        status.apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding((24 * d).toInt(), 0, (24 * d).toInt(), 0)
            setShadowLayer(4f, 0f, 1f, Color.BLACK)
            visibility = View.GONE
        }
        root.addView(status, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        handle.apply {
            text = host.getString(R.string.native_cell_label, index + 1, instance.label)
            setTextColor(Color.WHITE)
            textSize = 12f
            maxLines = 1
            alpha = 0.8f
            setPadding((12 * d).toInt(), (3 * d).toInt(), (12 * d).toInt(), (3 * d).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 12 * d
                setColor(0xB3000000.toInt())
                setStroke((1 * d).toInt(), 0x66FFFFFF)
            }
            isClickable = true
            setOnClickListener { host.showCellMenu(this@GameCell) }
        }
        root.addView(handle, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = (4 * d).toInt() })
    }

    /** A message in the middle of the cell; [error] keeps it until the next one. */
    fun showStatus(text: String?, error: Boolean = false, hideAfterMs: Long = 0) {
        root.removeCallbacks(hideStatus)
        hasError = error && text != null
        if (text == null) {
            status.visibility = View.GONE
            return
        }
        status.text = text
        status.setTextColor(if (error) 0xFFFFB4B4.toInt() else Color.WHITE)
        status.visibility = View.VISIBLE
        if (hideAfterMs > 0) root.postDelayed(hideStatus, hideAfterMs)
    }

    fun surfaceIfReady() = surfaceView.holder.surface?.takeIf { it.isValid }

    override fun surfaceCreated(holder: SurfaceHolder) = host.onCellSurface(this, holder.surface)

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(holder: SurfaceHolder) = host.onCellSurfaceGone(this)

    private inner class TouchSurface : SurfaceView(host) {
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val id = displayId
            val client = host.client()
            if (id >= 0 && client != null && width > 0 && height > 0) {
                if (event.actionMasked == MotionEvent.ACTION_DOWN && !hasError) showStatus(null)
                client.injectTouch(
                    id, event,
                    displayWidth.toFloat() / width, displayHeight.toFloat() / height,
                    displayWidth - 1f, displayHeight - 1f,
                )
            }
            return true
        }
    }
}
