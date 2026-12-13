package com.energiegemeinschaft.viewer.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.energiegemeinschaft.viewer.R
import java.text.NumberFormat
import java.util.Locale

/** Design tokens taken from the member portal's stylesheet (light theme). */
object Portal {
    val brand50 = Color(0xFFF8FBF8)
    val brand100 = Color(0xFFEFF5EA)
    val brand200 = Color(0xFFD2EFBD)
    val brand400 = Color(0xFF74C14F)
    val brand500 = Color(0xFF539B31)
    val brand700 = Color(0xFF2E6F00)
    val brand900 = Color(0xFF112900)
    val neutral100 = Color(0xFFF6F6F6)
    val neutral200 = Color(0xFFE3E3E3)
    val neutral300 = Color(0xFFD6D6D6)
    val neutral500 = Color(0xFFACACAC)
    val neutral600 = Color(0xFF929292)
    val neutral700 = Color(0xFF5A5A5A)
    val error500 = Color(0xFFD53D47)
    val warning500 = Color(0xFFD77402)
}

/** Chart series, same as the portal: (gradient top, gradient bottom). */
object Series {
    val consumptionCommunity = Color(0xFFFF7020) to Color(0xFFE5A500)
    val consumptionGrid = Color(0xFFFFC977) to Color(0xFFFFE08F)
    val generationCommunity = Color(0xFF2E6F00) to Color(0xFF539B31)
    val generationGrid = Color(0xFF74C14F) to Color(0xFFB9DC9F)

    /** Solid colours for legends, list amounts and the widget. */
    val consumption = Color(0xFFFF7020)
    val generation = Color(0xFF539B31)
    val consumptionText = Color(0xFFB7480A)
    val generationText = Color(0xFF2E6F00)
}

@OptIn(ExperimentalTextApi::class)
private fun montserrat(weight: Int) = Font(
    R.font.montserrat,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Montserrat = FontFamily(montserrat(400), montserrat(500), montserrat(600), montserrat(700))

private fun typography(): Typography {
    val base = Typography()
    fun TextStyle.m(weight: Int = 500) = copy(fontFamily = Montserrat, fontWeight = FontWeight(weight), letterSpacing = 0.sp)
    return Typography(
        displayLarge = base.displayLarge.m(), displayMedium = base.displayMedium.m(), displaySmall = base.displaySmall.m(),
        headlineLarge = base.headlineLarge.m(), headlineMedium = base.headlineMedium.m(), headlineSmall = base.headlineSmall.m(),
        titleLarge = base.titleLarge.m(600), titleMedium = base.titleMedium.m(600), titleSmall = base.titleSmall.m(600),
        bodyLarge = base.bodyLarge.m(), bodyMedium = base.bodyMedium.m(), bodySmall = base.bodySmall.m(),
        labelLarge = base.labelLarge.m(500), labelMedium = base.labelMedium.m(600), labelSmall = base.labelSmall.m(700),
    )
}

private val LightColors = lightColorScheme(
    primary = Portal.brand500,
    onPrimary = Color.White,
    primaryContainer = Portal.brand100,
    onPrimaryContainer = Portal.brand700,
    secondary = Portal.brand700,
    onSecondary = Color.White,
    secondaryContainer = Portal.brand200,
    onSecondaryContainer = Portal.brand900,
    background = Portal.neutral100,
    onBackground = Color.Black,
    surface = Portal.neutral100,
    onSurface = Color.Black,
    surfaceVariant = Portal.neutral200,
    onSurfaceVariant = Portal.neutral700,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    outline = Portal.neutral300,
    outlineVariant = Portal.neutral200,
    error = Portal.error500,
    onError = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = Portal.brand400,
    onPrimary = Portal.brand900,
    primaryContainer = Color(0xFF243A1A),
    onPrimaryContainer = Portal.brand200,
    secondary = Portal.brand400,
    secondaryContainer = Color(0xFF2E4A20),
    onSecondaryContainer = Portal.brand200,
    background = Color(0xFF121412),
    surface = Color(0xFF121412),
    onSurface = Color(0xFFEDEDED),
    onSurfaceVariant = Portal.neutral500,
    surfaceContainerLowest = Color(0xFF1C1F1B),
    surfaceContainerLow = Color(0xFF1C1F1B),
    surfaceContainer = Color(0xFF1C1F1B),
    surfaceContainerHigh = Color(0xFF1C1F1B),
    surfaceContainerHighest = Color(0xFF1C1F1B),
    outline = Color(0xFF3A3D39),
    outlineVariant = Color(0xFF2C2F2B),
    error = Color(0xFFFF8A90),
)

private val PortalShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = typography(),
        shapes = PortalShapes,
        content = content,
    )
}

private val DE_AT = Locale("de", "AT")

fun kwh(v: Double): String {
    val nf = NumberFormat.getNumberInstance(DE_AT).apply {
        maximumFractionDigits = if (v >= 100) 0 else if (v >= 10) 1 else 2
        minimumFractionDigits = 0
    }
    return nf.format(v) + " kWh"
}

fun eur(v: Double): String = NumberFormat.getCurrencyInstance(DE_AT).format(v)

fun pct(v: Double): String = NumberFormat.getNumberInstance(DE_AT).apply { maximumFractionDigits = 0 }.format(v) + " %"
