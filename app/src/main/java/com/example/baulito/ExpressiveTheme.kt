package com.example.baulito

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.palette.graphics.Palette

@OptIn(ExperimentalTextApi::class)
val PlusJakartaSansFamily = FontFamily(
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Light,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(300),
            FontVariation.italic(0f)
        )
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Normal,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(400),
            FontVariation.italic(0f)
        )
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Normal,
        style = FontStyle.Italic,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(400),
            FontVariation.italic(1f)
        )
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Medium,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(500),
            FontVariation.italic(0f)
        )
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.SemiBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(600),
            FontVariation.italic(0f)
        )
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Bold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(700),
            FontVariation.italic(0f)
        )
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Bold,
        style = FontStyle.Italic,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(700),
            FontVariation.italic(1f)
        )
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.ExtraBold,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(800),
            FontVariation.italic(0f)
        )
    ),
    Font(
        resId = R.font.plus_jakarta_sans,
        weight = FontWeight.Black,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(800),
            FontVariation.italic(0f)
        )
    )
)

val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

val ExpressiveTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Black,
        fontSize = 46.sp,
        lineHeight = 52.sp,
        letterSpacing = (-1.2).sp
    ),
    displayMedium = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Black,
        fontSize = 40.sp,
        lineHeight = 46.sp,
        letterSpacing = (-0.9).sp
    ),
    displaySmall = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Black,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.8).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Black,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.7).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Black,
        fontSize = 21.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.2).sp
    ),
    titleSmall = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 14.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = PlusJakartaSansFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.5.sp
    )
)

@Composable
fun ExpressiveReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val iconSeedColor = remember {
        try {
            val drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
            if (drawable != null) {
                val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, 128, 128)
                drawable.draw(canvas)
                val palette = Palette.from(bmp).generate()
                val extracted = palette.getVibrantColor(
                    palette.getDominantColor(0xFF49671D.toInt())
                )
                Color(extracted)
            } else {
                Color(0xFF49671D)
            }
        } catch (_: Exception) {
            Color(0xFF49671D)
        }
    }

    val colorScheme = remember(iconSeedColor, darkTheme) {
        buildColorSchemeFromSeed(iconSeedColor, darkTheme)
    }

    MaterialTheme(
        colorScheme = colorScheme,
        shapes = ExpressiveShapes,
        typography = ExpressiveTypography,
        content = content
    )
}

private fun buildColorSchemeFromSeed(seed: Color, darkTheme: Boolean): ColorScheme {
    fun blend(c1: Color, c2: Color, ratio: Float): Color {
        val inv = 1f - ratio
        return Color(
            red = c1.red * inv + c2.red * ratio,
            green = c1.green * inv + c2.green * ratio,
            blue = c1.blue * inv + c2.blue * ratio,
            alpha = 1f
        )
    }

    return if (darkTheme) {
        val primary = blend(seed, Color.White, 0.42f)
        val container = blend(seed, Color.Black, 0.45f)
        darkColorScheme(
            primary = primary,
            onPrimary = blend(seed, Color.Black, 0.78f),
            primaryContainer = container,
            onPrimaryContainer = blend(seed, Color.White, 0.82f),
            secondary = blend(seed, Color(0xFFCCCCCC), 0.55f),
            onSecondary = Color(0xFF1C1C1C),
            secondaryContainer = blend(seed, Color(0xFF2B2B2B), 0.65f),
            onSecondaryContainer = blend(seed, Color.White, 0.85f),
            tertiary = blend(seed, Color(0xFF80CBC4), 0.5f),
            onTertiary = Color(0xFF002521),
            tertiaryContainer = blend(seed, Color(0xFF1A3A36), 0.6f),
            onTertiaryContainer = Color(0xFFB8F0E6),
            background = blend(seed, Color(0xFF101110), 0.92f),
            onBackground = Color(0xFFE5E5E2),
            surface = blend(seed, Color(0xFF101110), 0.92f),
            onSurface = Color(0xFFE5E5E2),
            surfaceContainerLowest = blend(seed, Color(0xFF0B0C0B), 0.93f),
            surfaceContainerLow = blend(seed, Color(0xFF171817), 0.90f),
            surfaceContainer = blend(seed, Color(0xFF1C1E1C), 0.88f),
            surfaceContainerHigh = blend(seed, Color(0xFF252725), 0.85f),
            surfaceContainerHighest = blend(seed, Color(0xFF303230), 0.82f),
            outline = Color(0xFF8E918D),
            outlineVariant = blend(seed, Color(0xFF3D403D), 0.75f)
        )
    } else {
        val primary = blend(seed, Color.Black, 0.12f)
        val container = blend(seed, Color.White, 0.72f)
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = container,
            onPrimaryContainer = blend(seed, Color.Black, 0.75f),
            secondary = blend(seed, Color(0xFF555555), 0.45f),
            onSecondary = Color.White,
            secondaryContainer = blend(seed, Color.White, 0.80f),
            onSecondaryContainer = blend(seed, Color.Black, 0.80f),
            tertiary = blend(seed, Color(0xFF00695C), 0.45f),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFB6EDE2),
            onTertiaryContainer = Color(0xFF00201C),
            background = blend(seed, Color(0xFFFAFAFA), 0.94f),
            onBackground = Color(0xFF181918),
            surface = blend(seed, Color(0xFFFAFAFA), 0.94f),
            onSurface = Color(0xFF181918),
            surfaceContainerLow = blend(seed, Color(0xFFF3F4F3), 0.92f),
            surfaceContainer = blend(seed, Color(0xFFECEEEC), 0.90f),
            surfaceContainerHigh = blend(seed, Color(0xFFE5E7E5), 0.88f),
            surfaceContainerHighest = blend(seed, Color(0xFFDFE1DF), 0.85f),
            outline = Color(0xFF737673),
            outlineVariant = blend(seed, Color(0xFFC4C7C4), 0.80f)
        )
    }
}