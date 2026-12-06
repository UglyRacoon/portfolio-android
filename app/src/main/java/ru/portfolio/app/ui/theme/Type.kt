package ru.portfolio.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private const val TNUM = "tnum"

private val Sans: FontFamily = FontFamily.SansSerif

/**
 * Набор текстовых стилей приложения. Все стили используют табличные цифры (tnum).
 * Подписи — обычным регистром, без капса: так интерфейс читается спокойнее.
 */
object AppType {
    val NumberHero = TextStyle(
        fontFamily = Sans, fontWeight = FontWeight.SemiBold,
        fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.9).sp,
        fontFeatureSettings = TNUM,
    )
    val NumberL = TextStyle(
        fontFamily = Sans, fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.3).sp,
        fontFeatureSettings = TNUM,
    )
    val NumberM = TextStyle(
        fontFamily = Sans, fontWeight = FontWeight.Medium,
        fontSize = 17.sp, lineHeight = 22.sp, fontFeatureSettings = TNUM,
    )
    val Title = TextStyle(
        fontFamily = Sans, fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = (-0.2).sp,
        fontFeatureSettings = TNUM,
    )
    val Body = TextStyle(
        fontFamily = Sans, fontWeight = FontWeight.Normal,
        fontSize = 14.sp, lineHeight = 20.sp, fontFeatureSettings = TNUM,
    )
    val BodyDense = TextStyle(
        fontFamily = Sans, fontWeight = FontWeight.Normal,
        fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = TNUM,
    )
    val NumberDense = TextStyle(
        fontFamily = Sans, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, lineHeight = 18.sp, fontFeatureSettings = TNUM,
    )
    val Label = TextStyle(
        fontFamily = Sans, fontWeight = FontWeight.Medium,
        fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp,
        fontFeatureSettings = TNUM,
    )
    val Caption = TextStyle(
        fontFamily = Sans, fontWeight = FontWeight.Normal,
        fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.sp,
        fontFeatureSettings = TNUM,
    )
}

val PortfolioTypography = Typography(
    headlineLarge = AppType.NumberHero,
    headlineMedium = AppType.NumberL,
    headlineSmall = AppType.Title,
    titleLarge = AppType.Title,
    titleMedium = AppType.Title.copy(fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = AppType.Body.copy(fontWeight = FontWeight.Medium),
    bodyLarge = AppType.Body,
    bodyMedium = AppType.Body,
    bodySmall = AppType.BodyDense,
    labelLarge = AppType.Body.copy(fontWeight = FontWeight.Medium),
    labelMedium = AppType.Label,
    labelSmall = AppType.Caption,
)
