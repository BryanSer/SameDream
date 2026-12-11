package app.samedream.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.samedream.core.model.ItemColor

/**
 * Vector color-blind symbol icon for the 4 game colors — razor-sharp at any DPI (4K PC to mobile)
 * with zero font glyph dependencies:
 * - RED    -> Diamond (菱形)
 * - BLUE   -> Circle (圆形)
 * - YELLOW -> 4-Point Star (四角星)
 * - GREEN  -> Upward Triangle (三角形)
 */
@Composable
fun ColorSymbolIcon(
    color: ItemColor,
    size: Dp = 14.dp,
    fillOverride: Color? = null,
    outlineColor: Color = Color.White,
    showOutline: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val fill = fillOverride ?: E3Colors.symbolFill(color)
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val pad = if (showOutline) w * 0.12f else w * 0.06f
        val strokeW = (w * 0.13f).coerceAtLeast(1.4f)

        when (color) {
            ItemColor.RED -> {
                // Diamond (菱形)
                val path = Path().apply {
                    moveTo(w / 2f, pad)
                    lineTo(w - pad, h / 2f)
                    lineTo(w / 2f, h - pad)
                    lineTo(pad, h / 2f)
                    close()
                }
                if (showOutline) drawPath(path, color = outlineColor, style = Stroke(width = strokeW * 1.9f))
                drawPath(path, color = fill)
            }

            ItemColor.BLUE -> {
                // Circle (圆形)
                val r = (minOf(w, h) / 2f) - pad
                val center = Offset(w / 2f, h / 2f)
                if (showOutline) drawCircle(color = outlineColor, radius = r + strokeW * 0.7f, center = center)
                drawCircle(color = fill, radius = r, center = center)
            }

            ItemColor.YELLOW -> {
                // 4-Point Sparkle Star (四角星)
                val cx = w / 2f
                val cy = h / 2f
                val outer = (minOf(w, h) / 2f) - pad * 0.6f
                val inner = outer * 0.38f
                val path = Path().apply {
                    moveTo(cx, cy - outer)
                    lineTo(cx + inner, cy - inner)
                    lineTo(cx + outer, cy)
                    lineTo(cx + inner, cy + inner)
                    lineTo(cx, cy + outer)
                    lineTo(cx - inner, cy + inner)
                    lineTo(cx - outer, cy)
                    lineTo(cx - inner, cy - inner)
                    close()
                }
                if (showOutline) drawPath(path, color = outlineColor, style = Stroke(width = strokeW * 1.8f))
                drawPath(path, color = fill)
            }

            ItemColor.GREEN -> {
                // Upward Triangle (三角形)
                val path = Path().apply {
                    moveTo(w / 2f, pad)
                    lineTo(w - pad, h - pad)
                    lineTo(pad, h - pad)
                    close()
                }
                if (showOutline) drawPath(path, color = outlineColor, style = Stroke(width = strokeW * 1.9f))
                drawPath(path, color = fill)
            }
        }
    }
}

/**
 * Compact accessibility legend showing the 4 color-blind shape symbols alongside their color names.
 */
@Composable
fun ColorSymbolLegendBar(
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .background(E3Colors.CardSurface, RoundedCornerShape(8.dp))
            .border(1.dp, E3Colors.CardBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = if (compact) 7.dp else 10.dp, vertical = if (compact) 3.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
    ) {
        Text(
            text = "颜色符号：",
            fontSize = if (compact) 10.sp else 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = E3Colors.MutedBrown,
            maxLines = 1,
            softWrap = false,
        )
        for (c in ItemColor.entries) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                ColorSymbolIcon(
                    color = c,
                    size = if (compact) 12.dp else 14.dp,
                    outlineColor = E3Colors.InkBrown,
                    showOutline = false,
                )
                Text(
                    text = c.zhLabel,
                    fontSize = if (compact) 10.5.sp else 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = E3Colors.InkBrown,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
