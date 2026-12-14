package ca.bitbot.abacus.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import ca.bitbot.abacus.R

/** Warm Mesopotamian palette: bitumen, cedar, lapis lazuli, burnished bronze. */
object Meso {
    val Bitumen = Color(0xFF1A1412)
    val Walnut = Color(0xFF241C17)
    val Cedar = Color(0xFF4F3624)
    val Parchment = Color(0xFFF0DEC7)
    val ParchmentDim = Color(0xFF99857A)
    val Bronze = Color(0xFFD4A04C)
    val Gold = Color(0xFFF2CC70)
    val Lapis = Color(0xFF2E5E99)
    val Amber = Color(0xFFC2851F)
    val Error = Color(0xFFFF6B5C)
}

val CuneiformFont = FontFamily(Font(R.font.noto_sans_cuneiform))

private val colors = darkColorScheme(
    primary = Meso.Bronze,
    onPrimary = Meso.Bitumen,
    primaryContainer = Meso.Cedar,
    onPrimaryContainer = Meso.Parchment,
    secondary = Color(0xFF8AB8E6),
    onSecondary = Meso.Bitumen,
    secondaryContainer = Meso.Lapis,
    onSecondaryContainer = Meso.Parchment,
    tertiary = Meso.Amber,
    background = Meso.Bitumen,
    onBackground = Meso.Parchment,
    surface = Meso.Bitumen,
    onSurface = Meso.Parchment,
    surfaceVariant = Meso.Walnut,
    onSurfaceVariant = Meso.ParchmentDim,
    surfaceContainerLowest = Meso.Bitumen,
    surfaceContainerLow = Meso.Walnut,
    surfaceContainer = Meso.Walnut,
    surfaceContainerHigh = Color(0xFF2E241D),
    surfaceContainerHighest = Color(0xFF382C23),
    outline = Color(0xFF6B4D31),
    outlineVariant = Color(0xFF45331F),
    error = Meso.Error,
    // Snackbars
    inverseSurface = Meso.Parchment,
    inverseOnSurface = Meso.Bitumen,
    inversePrimary = Meso.Cedar,
)

@Composable
fun SumerianTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}

private fun icon(name: String, path: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(path), fill = SolidColor(Color.Black))
        .build()

object AppIcons {
    val MoreVert = icon(
        "MoreVert",
        "M12,8c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2 -2,0.9 -2,2 0.9,2 2,2zM12,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 " +
            "2,-0.9 2,-2 -0.9,-2 -2,-2zM12,16c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z",
    )
    val Copy = icon(
        "Copy",
        "M16,1L4,1c-1.1,0 -2,0.9 -2,2v14h2L4,3h12L16,1zM19,5L8,5c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h11" +
            "c1.1,0 2,-0.9 2,-2L21,7c0,-1.1 -0.9,-2 -2,-2zM19,21L8,21L8,7h11v14z",
    )
}
