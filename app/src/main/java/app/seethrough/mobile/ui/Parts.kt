package app.seethrough.mobile.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import app.seethrough.mobile.R

@Composable
fun TopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(R.drawable.ic_back, R.string.back, onBack)
        Text(
            title,
            Modifier.weight(1f).padding(horizontal = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

/** A headline that wraps between words only. Android would break a Korean word anywhere. */
@Composable
fun Headline(text: String, modifier: Modifier = Modifier) = Text(
    remember(text) { text.replace(INSIDE_WORDS, "\u2060") },
    // Screen readers get the text without the invisible joiners.
    modifier.clearAndSetSemantics {
        this.text = AnnotatedString(text)
        liveRegion = LiveRegionMode.Polite
    },
    style = MaterialTheme.typography.headlineSmall,
)

private val INSIDE_WORDS = Regex("(?<=\\S)(?=\\S)")

@Composable
fun IconAction(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick, modifier.size(48.dp)) {
        Icon(painterResource(icon), stringResource(label))
    }
}

@Composable
fun PrimaryButton(
    @StringRes label: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
) {
    Button(onClick, modifier.heightIn(min = 54.dp), enabled = enabled, shape = MaterialTheme.shapes.large) {
        ButtonContent(label, icon)
    }
}

@Composable
fun SecondaryButton(
    @StringRes label: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick,
        modifier.heightIn(min = 54.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        ButtonContent(label, icon)
    }
}

@Composable
private fun ButtonContent(@StringRes label: Int, @DrawableRes icon: Int?) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.size(22.dp))
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
    }
}

/** True on a phone lying on its side, where pictures have to make way for text and buttons. */
@Composable
fun isShortWindow(): Boolean =
    with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < 480.dp

/** The grey-and-white squares that stand for transparency. */
@Composable
fun rememberCheckerboard(): ShaderBrush {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val cell = with(LocalDensity.current) { 7.dp.roundToPx() }
    return remember(dark, cell) {
        val a = if (dark) Color(0xFF34363F) else Color.White
        val b = if (dark) Color(0xFF2A2C34) else Color(0xFFE9EBF1)
        val tile = createBitmap(cell * 2, cell * 2)
        for (y in 0 until cell * 2) {
            for (x in 0 until cell * 2) {
                tile.setPixel(x, y, (if ((x < cell) == (y < cell)) a else b).toArgb())
            }
        }
        ShaderBrush(ImageShader(tile.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
    }
}

@Composable
fun Modifier.checkerboard(): Modifier {
    val brush = rememberCheckerboard()
    return drawBehind { drawRect(brush) }
}
