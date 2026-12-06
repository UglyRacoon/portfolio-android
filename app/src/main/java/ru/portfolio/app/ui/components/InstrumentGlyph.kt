package ru.portfolio.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Тип актива для иконки: акции, облигации, фонды, валюта/кэш, прочее. */
enum class GlyphKind { STOCK, BOND, FUND, CURRENCY, OTHER }

fun glyphKindOf(assetClass: String): GlyphKind = when (assetClass.uppercase()) {
    "STOCK", "SHARE", "EQUITY" -> GlyphKind.STOCK
    "BOND", "BOND_OFZ", "BOND_CORP" -> GlyphKind.BOND
    "FUND", "ETF", "PIF" -> GlyphKind.FUND
    "CURRENCY", "CASH" -> GlyphKind.CURRENCY
    else -> GlyphKind.OTHER
}

/**
 * Сдержанная иконка класса актива: штрих акцентного цвета на нейтральной подложке.
 * Без эмодзи и градиентов; декоративна, подпись дает строка рядом.
 */
@Composable
fun InstrumentGlyph(kind: GlyphKind, modifier: Modifier = Modifier, tile: Dp = 40.dp) {
    val ink = MaterialTheme.colorScheme.primary
    val bg = MaterialTheme.colorScheme.surfaceVariant
    Box(
        modifier.size(tile).clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(tile * 0.5f)) { drawGlyph(kind, ink) }
    }
}

private fun DrawScope.drawGlyph(kind: GlyphKind, ink: Color) {
    val w = size.minDimension
    val strokeW = 1.6.dp.toPx()
    val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val c = Offset(w / 2f, w / 2f)
    when (kind) {
        // Акции: восходящая линия цены
        GlyphKind.STOCK -> {
            val path = Path().apply {
                moveTo(w * 0.06f, w * 0.74f)
                lineTo(w * 0.38f, w * 0.46f)
                lineTo(w * 0.58f, w * 0.62f)
                lineTo(w * 0.94f, w * 0.24f)
            }
            drawPath(path, ink, style = stroke)
        }
        // Облигации: купонный лист с двумя строками
        GlyphKind.BOND -> {
            drawRoundRect(
                ink,
                topLeft = Offset(w * 0.20f, w * 0.12f),
                size = Size(w * 0.60f, w * 0.76f),
                cornerRadius = CornerRadius(w * 0.08f),
                style = stroke,
            )
            drawLine(ink, Offset(w * 0.34f, w * 0.40f), Offset(w * 0.66f, w * 0.40f), strokeW, StrokeCap.Round)
            drawLine(ink, Offset(w * 0.34f, w * 0.60f), Offset(w * 0.66f, w * 0.60f), strokeW, StrokeCap.Round)
        }
        // Фонды: корзина из четырёх ячеек
        GlyphKind.FUND -> {
            val cell = w * 0.34f
            val gap = w * 0.08f
            for (i in 0..1) for (j in 0..1) {
                drawRoundRect(
                    ink,
                    topLeft = Offset(w * 0.16f + i * (cell + gap), w * 0.16f + j * (cell + gap)),
                    size = Size(cell, cell),
                    cornerRadius = CornerRadius(w * 0.05f),
                    style = stroke,
                )
            }
        }
        // Валюта и кэш: монета с вертикальной чертой
        GlyphKind.CURRENCY -> {
            drawCircle(ink, radius = w * 0.36f, center = c, style = stroke)
            drawLine(ink, Offset(w / 2f, w * 0.32f), Offset(w / 2f, w * 0.68f), strokeW, StrokeCap.Round)
        }
        // Прочее: нейтральная точка
        GlyphKind.OTHER -> drawCircle(ink, radius = w * 0.09f, center = c)
    }
}
