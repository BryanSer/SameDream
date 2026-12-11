package app.samedream.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.samedream.core.model.ItemColor
import org.jetbrains.compose.resources.Font
import samedream.composeapp.generated.resources.Res
import samedream.composeapp.generated.resources.samedream_zh

object E3Colors {
    val CreamBg = Color(0xFFFAF6F0)
    val CardSurface = Color(0xFFFFFDF9)
    val CardBorder = Color(0xFFB58E68)
    val CardBorderSoft = Color(0xFFDCC6AE)
    val ButtonBorderStrong = Color(0xFF8F6B4B)
    val InkBrown = Color(0xFF3A271D)
    val MutedBrown = Color(0xFF6B5344)

    // WCAG-AA high-contrast action button fills (legible with bold white text on high-res PC displays)
    val CoralRed = Color(0xFFD65149)
    val SkyBlue = Color(0xFF3874BE)
    val ButterYellow = Color(0xFFD99B16)
    val MintGreen = Color(0xFF319462)

    val PositiveGreen = Color(0xFF2E8B5A)
    val PositiveBg = Color(0xFFEAF7EF)
    val ConflictRed = Color(0xFFC93B38)
    val ConflictBg = Color(0xFFFCEBEB)
    val GoldAccent = Color(0xFFD99814)
    val GoldBg = Color(0xFFFFF6DE)
    val ComparePurple = Color(0xFF7D4EC2)
    val SpotlightDim = Color(0x6E241C16)
    val DisabledSurface = Color(0xFFEFE7DC)
    val DisabledText = Color(0xFF9A8778)

    fun of(color: ItemColor): Color = when (color) {
        ItemColor.RED -> CoralRed
        ItemColor.BLUE -> SkyBlue
        ItemColor.YELLOW -> ButterYellow
        ItemColor.GREEN -> MintGreen
    }

    fun symbolFill(color: ItemColor): Color = when (color) {
        ItemColor.RED -> Color(0xFFD9463E)
        ItemColor.BLUE -> Color(0xFF2F72C4)
        ItemColor.YELLOW -> Color(0xFFE2A212)
        ItemColor.GREEN -> Color(0xFF28915C)
    }
}

object E3ButtonStyles {
    @Composable
    fun secondaryColors(): ButtonColors = ButtonDefaults.outlinedButtonColors(
        containerColor = E3Colors.CardSurface,
        contentColor = E3Colors.InkBrown,
        disabledContainerColor = E3Colors.DisabledSurface,
        disabledContentColor = E3Colors.DisabledText,
    )

    fun secondaryBorder(enabled: Boolean = true): BorderStroke = BorderStroke(
        width = 1.5.dp,
        color = if (enabled) E3Colors.ButtonBorderStrong else E3Colors.CardBorderSoft,
    )

    @Composable
    fun primaryColors(container: Color = E3Colors.CoralRed): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = container,
        contentColor = Color.White,
        disabledContainerColor = E3Colors.DisabledSurface,
        disabledContentColor = E3Colors.DisabledText,
    )
}

private val SameDreamColorScheme = lightColorScheme(
    primary = E3Colors.CoralRed,
    onPrimary = Color.White,
    secondary = E3Colors.MintGreen,
    onSecondary = Color.White,
    tertiary = E3Colors.SkyBlue,
    background = E3Colors.CreamBg,
    onBackground = E3Colors.InkBrown,
    surface = E3Colors.CardSurface,
    onSurface = E3Colors.InkBrown,
    outline = E3Colors.ButtonBorderStrong,
)

@Composable
fun SameDreamTheme(content: @Composable () -> Unit) {
    val zhFont = FontFamily(Font(Res.font.samedream_zh))
    val base = Typography()
    val typography = Typography(
        displayLarge = base.displayLarge.copy(fontFamily = zhFont),
        displayMedium = base.displayMedium.copy(fontFamily = zhFont),
        displaySmall = base.displaySmall.copy(fontFamily = zhFont),
        headlineLarge = base.headlineLarge.copy(fontFamily = zhFont),
        headlineMedium = base.headlineMedium.copy(fontFamily = zhFont),
        headlineSmall = base.headlineSmall.copy(fontFamily = zhFont),
        titleLarge = base.titleLarge.copy(fontFamily = zhFont),
        titleMedium = base.titleMedium.copy(fontFamily = zhFont),
        titleSmall = base.titleSmall.copy(fontFamily = zhFont),
        bodyLarge = base.bodyLarge.copy(fontFamily = zhFont),
        bodyMedium = base.bodyMedium.copy(fontFamily = zhFont),
        bodySmall = base.bodySmall.copy(fontFamily = zhFont),
        labelLarge = base.labelLarge.copy(fontFamily = zhFont),
        labelMedium = base.labelMedium.copy(fontFamily = zhFont),
        labelSmall = base.labelSmall.copy(fontFamily = zhFont),
    )

    MaterialTheme(
        colorScheme = SameDreamColorScheme,
        typography = typography,
        content = content,
    )
}
