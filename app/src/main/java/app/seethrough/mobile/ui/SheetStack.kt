package app.seethrough.mobile.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

private val tints = listOf(Sheets.Green, Sheets.Blue, Sheets.Yellow, Sheets.Pink)

/**
 * Tinted sheets lying on a light table, seen at an angle. [spread] runs from 0 (one flat pile) to 1
 * (fully lifted apart). With a [picture], it lies on top as the sheet being separated.
 */
@Composable
fun SheetStack(spread: () -> Float, modifier: Modifier = Modifier, picture: ImageBitmap? = null) {
    Canvas(modifier) {
        val aspect = picture?.let { it.width.toFloat() / it.height } ?: 0.78f
        val gaps = tints.size - if (picture == null) 1 else 0
        // Seen at this angle a w x h sheet spans (w + h) * COS across and (w + h) * SIN down.
        val sheetHeight = minOf(
            size.width / ((1 + aspect) * COS),
            size.height * 0.62f / ((1 + aspect) * SIN),
        ) * 0.96f
        val sheet = Size(sheetHeight * aspect, sheetHeight)
        val depth = (sheet.width + sheet.height) * SIN
        val lift = (size.height - depth) / gaps * spread().coerceIn(0f, 1f) * 0.92f + 3.dp.toPx()

        val pile = lift * gaps
        tints.forEachIndexed { i, tint ->
            drawSheet(sheet, up = i * lift - pile / 2, depth) {
                drawRoundRect(tint.copy(alpha = 0.72f), size = sheet, cornerRadius = corner)
                drawRoundRect(Color.Black.copy(alpha = 0.16f), size = sheet, cornerRadius = corner, style = Stroke(1.dp.toPx()))
            }
        }
        if (picture != null) {
            drawSheet(sheet, up = tints.size * lift - pile / 2, depth) {
                drawRoundRect(Color.White.copy(alpha = 0.55f), size = sheet, cornerRadius = corner)
                drawImage(picture, dstSize = IntSize(sheet.width.toInt(), sheet.height.toInt()))
                drawRoundRect(Color.Black.copy(alpha = 0.2f), size = sheet, cornerRadius = corner, style = Stroke(1.dp.toPx()))
            }
        }
    }
}

private val DrawScope.corner get() = CornerRadius(6.dp.toPx())

private fun DrawScope.drawSheet(sheet: Size, up: Float, depth: Float, draw: DrawScope.() -> Unit) {
    // The sheet's own x axis points down-right and its y axis down-left.
    val left = center.x - (sheet.width - sheet.height) * COS / 2
    val top = center.y - depth / 2 - up
    val lying = Matrix().apply {
        values[Matrix.ScaleX] = COS
        values[Matrix.SkewY] = SIN
        values[Matrix.SkewX] = -COS
        values[Matrix.ScaleY] = SIN
        values[Matrix.TranslateX] = left
        values[Matrix.TranslateY] = top
    }
    withTransform({ transform(lying) }) { draw() }
}

private const val COS = 0.866f
private const val SIN = 0.5f
