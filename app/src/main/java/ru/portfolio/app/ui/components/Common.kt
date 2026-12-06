package ru.portfolio.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.sign
import ru.portfolio.app.ui.theme.AppType
import ru.portfolio.app.ui.theme.Dimens
import ru.portfolio.app.ui.theme.portfolio

/** Толщина в один физический пиксель. */
@Composable
private fun hairlineThickness(): Dp = (1f / LocalDensity.current.density).dp

/** Горизонтальная линия в 1 физический пиксель. */
@Composable
fun Hairline(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.outline,
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(hairlineThickness())
            .background(color)
    )
}

/** Контейнер-карточка: белая поверхность, мягкий радиус 20, тонкая рамка. */
@Composable
fun PortfolioCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(Dimens.CardPadding),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(Dimens.RadiusL)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(contentPadding),
        content = content,
    )
}

/** Метрика: подпись капсом, крупное число, необязательные дельта и пояснение. */
@Composable
fun MetricBlock(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    caption: String? = null,
    delta: (@Composable () -> Unit)? = null,
) {
    Column(modifier) {
        Text(
            text = label,
            style = AppType.Label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = if (hero) AppType.NumberHero else AppType.NumberL,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (delta != null) {
            Spacer(Modifier.height(2.dp))
            delta()
        }
        if (caption != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = caption,
                style = AppType.BodyDense,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun deltaColor(sign: Int): Color = when {
    sign > 0 -> MaterialTheme.portfolio.gain
    sign < 0 -> MaterialTheme.portfolio.loss
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun percentSign(percent: Double): Int =
    if (percent.isFinite()) Math.round(percent * 100.0).sign else 0

/** Изменение в деньгах (копейки) и, опционально, в процентах: знак явный, цвет по знаку. */
@Composable
fun DeltaText(
    kopecks: Long,
    modifier: Modifier = Modifier,
    percent: Double? = null,
    style: TextStyle = AppType.NumberDense,
) {
    val text = buildString {
        append(formatMoney(kopecks, signed = true))
        if (percent != null) {
            append(" · ")
            append(formatPercent(percent, signed = true))
        }
    }
    val sign = if (kopecks != 0L) kopecks.sign else if (percent != null) percentSign(percent) else 0
    Text(text = text, modifier = modifier, style = style, color = deltaColor(sign), maxLines = 1)
}

/** Изменение только в процентах. */
@Composable
fun DeltaText(
    percent: Double,
    modifier: Modifier = Modifier,
    style: TextStyle = AppType.NumberDense,
) {
    Text(
        text = formatPercent(percent, signed = true),
        modifier = modifier,
        style = style,
        color = deltaColor(percentSign(percent)),
        maxLines = 1,
    )
}

/** Заголовок секции: спокойный заголовок и действие справа, без линии. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = AppType.Title,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (action != null) action()
    }
}

/** Плотная строка списка с заголовком, подписью и слотами. */
@Composable
fun DenseRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    showDivider: Boolean = true,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .heightIn(min = if (onClick != null) Dimens.RowHeight else 40.dp)
                .padding(horizontal = Dimens.ScreenPadding, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (leading != null) leading()
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = AppType.Body,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = AppType.BodyDense,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailing != null) Box(Modifier.widthIn(max = 190.dp), contentAlignment = Alignment.CenterEnd) { trailing() }
        }
        if (showDivider) Hairline(Modifier.padding(start = Dimens.ScreenPadding))
    }
}

/** Правая колонка DenseRow: число и вторая строка (например, DeltaText). */
@Composable
fun DenseRowValue(
    primary: String,
    modifier: Modifier = Modifier,
    primaryColor: Color = MaterialTheme.colorScheme.onSurface,
    secondary: (@Composable () -> Unit)? = null,
) {
    Column(modifier, horizontalAlignment = Alignment.End) {
        Text(
            text = primary,
            style = AppType.NumberDense,
            color = primaryColor,
            maxLines = 1,
            textAlign = TextAlign.End,
        )
        if (secondary != null) secondary()
    }
}

/** Фильтр-чип: контурный, выбранный — на контейнере акцента. */
@Composable
fun FilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trailingIcon: ImageVector? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    val container = if (selected) scheme.primary else scheme.surfaceVariant
    val contentColor = if (selected) scheme.onPrimary else scheme.onSurfaceVariant
    Row(
        modifier
            .height(Dimens.ChipHeight)
            .clip(shape)
            .background(container)
            .toggleable(
                value = selected,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = { onClick() },
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = AppType.BodyDense.copy(fontWeight = FontWeight.Medium),
            color = contentColor,
            maxLines = 1,
        )
        if (trailingIcon != null) {
            Icon(trailingIcon, contentDescription = null, modifier = Modifier.size(14.dp), tint = contentColor)
        }
    }
}

/** Переключатель периода (1М / 3М / 1Г / Всё). */
@Composable
fun <T> SegmentedRange(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: (T) -> String = { it.toString() },
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(Dimens.RadiusL)
    val line = hairlineThickness()
    Row(
        modifier
            .height(Dimens.ChipHeight)
            .clip(shape)
            .border(Dp.Hairline, scheme.outline, shape)
            .selectableGroup()
    ) {
        options.forEachIndexed { index, option ->
            val isSelected = option == selected
            if (index > 0) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .width(line)
                        .background(scheme.outline)
                )
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (isSelected) scheme.primaryContainer else Color.Transparent)
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { onSelect(option) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label(option),
                    style = AppType.NumberDense,
                    color = if (isSelected) scheme.primary else scheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

enum class StatusTone { Neutral, Accent, Gain, Loss, Warning }

@Composable
private fun toneColor(tone: StatusTone): Color = when (tone) {
    StatusTone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
    StatusTone.Accent -> MaterialTheme.colorScheme.primary
    StatusTone.Gain -> MaterialTheme.portfolio.gain
    StatusTone.Loss -> MaterialTheme.portfolio.loss
    StatusTone.Warning -> MaterialTheme.portfolio.warning
}

/** Контурный статус-тег капсом. */
@Composable
fun StatusTag(
    text: String,
    modifier: Modifier = Modifier,
    tone: StatusTone = StatusTone.Neutral,
) {
    val color = toneColor(tone)
    Text(
        text = text.uppercase(),
        style = AppType.Label,
        color = color,
        maxLines = 1,
        modifier = modifier
            .border(Dp.Hairline, color, RoundedCornerShape(Dimens.RadiusS))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Метка «цена устарела»; при наличии даты показывает, на какое число цена. */
@Composable
fun StaleBadge(
    modifier: Modifier = Modifier,
    asOf: LocalDate? = null,
) {
    val warning = MaterialTheme.portfolio.warning
    val text = if (asOf != null) "Цена на ${formatDate(asOf)}" else "Цена устарела"
    Row(
        modifier.border(Dp.Hairline, warning, RoundedCornerShape(Dimens.RadiusS))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(AppIcons.Refresh, contentDescription = null, modifier = Modifier.size(12.dp), tint = warning)
        Text(text = text.uppercase(), style = AppType.Label, color = warning, maxLines = 1)
    }
}

/** Пустое состояние экрана или списка. */
@Composable
fun EmptyState(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: ImageVector? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
        }
        Text(
            text = title,
            style = AppType.Title,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        if (description != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = description,
                style = AppType.Body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}
