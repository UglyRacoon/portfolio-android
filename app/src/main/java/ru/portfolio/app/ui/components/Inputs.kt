package ru.portfolio.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import ru.portfolio.app.ui.theme.AppType
import ru.portfolio.app.ui.theme.Dimens

/** Общая оболочка полей: подпись капсом сверху, рамка hairline, подсказка снизу. */
@Composable
internal fun FieldShell(
    label: String,
    modifier: Modifier,
    supportingText: String?,
    isError: Boolean,
    enabled: Boolean,
    focused: Boolean,
    onClick: (() -> Unit)? = null,
    role: Role = Role.Button,
    overlay: @Composable () -> Unit = {},
    content: @Composable RowScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(Dimens.RadiusL)
    val borderColor = when {
        isError -> scheme.error
        focused -> scheme.primary
        else -> scheme.outline
    }
    val borderWidth = if (focused || isError) 1.dp else Dp.Hairline
    Column(modifier.alpha(if (enabled) 1f else 0.5f)) {
        Text(
            text = label.uppercase(),
            style = AppType.Label,
            color = if (isError) scheme.error else scheme.onSurfaceVariant,
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = Dimens.FieldHeight)
                    .clip(shape)
                    .background(scheme.surface)
                    .then(
                        if (onClick != null && enabled) Modifier.clickable(role = role, onClick = onClick)
                        else Modifier
                    )
                    .border(borderWidth, borderColor, shape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
            overlay()
        }
        if (supportingText != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = supportingText,
                style = AppType.BodyDense,
                color = if (isError) scheme.error else scheme.onSurfaceVariant,
            )
        }
    }
}

/** Текстовое поле с подписью над рамкой. */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    leadingIcon: ImageVector? = null,
    suffix: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()

    FieldShell(
        label = label,
        modifier = modifier,
        supportingText = supportingText,
        isError = isError,
        enabled = enabled,
        focused = focused,
    ) {
        if (leadingIcon != null) {
            Icon(
                leadingIcon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = label },
            enabled = enabled,
            readOnly = readOnly,
            textStyle = AppType.Body.copy(color = scheme.onSurface),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            singleLine = singleLine,
            maxLines = maxLines,
            visualTransformation = visualTransformation,
            interactionSource = source,
            cursorBrush = SolidColor(scheme.primary),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty() && placeholder != null) {
                        Text(
                            text = placeholder,
                            style = AppType.Body,
                            color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                        )
                    }
                    inner()
                }
            },
        )
        if (suffix != null) {
            Spacer(Modifier.width(8.dp))
            Text(text = suffix, style = AppType.Body, color = scheme.onSurfaceVariant, maxLines = 1)
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/** Поле даты: по нажатию открывает M3 DatePicker. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(
    value: LocalDate?,
    onValueChange: (LocalDate?) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "Выберите дату",
    supportingText: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    minDate: LocalDate? = null,
    maxDate: LocalDate? = null,
    clearable: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    var open by rememberSaveable { mutableStateOf(false) }

    FieldShell(
        label = label,
        modifier = modifier,
        supportingText = supportingText,
        isError = isError,
        enabled = enabled,
        focused = open,
        onClick = { open = true },
    ) {
        Text(
            text = if (value != null) formatDate(value) else placeholder,
            style = AppType.Body,
            color = if (value != null) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.7f),
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (clearable && value != null && enabled) {
            Icon(
                AppIcons.Close,
                contentDescription = "Очистить",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { onValueChange(null) }
                    .padding(6.dp)
                    .size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Icon(
            AppIcons.Calendar,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = scheme.onSurfaceVariant,
        )
    }

    if (open) {
        val selectable = remember(minDate, maxDate) {
            val minMillis = minDate?.toUtcMillis()
            val maxMillis = maxDate?.toUtcMillis()
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    (minMillis == null || utcTimeMillis >= minMillis) &&
                        (maxMillis == null || utcTimeMillis <= maxMillis)

                override fun isSelectableYear(year: Int): Boolean =
                    (minDate == null || year >= minDate.year) &&
                        (maxDate == null || year <= maxDate.year)
            }
        }
        val state = rememberDatePickerState(
            initialSelectedDateMillis = value?.toUtcMillis(),
            selectableDates = selectable,
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedDateMillis != null,
                    onClick = {
                        state.selectedDateMillis?.let { onValueChange(it.utcMillisToLocalDate()) }
                        open = false
                    },
                ) { Text("Готово") }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) { Text("Отмена") }
            },
        ) {
            DatePicker(state = state)
        }
    }
}

private val SelectedMark: @Composable () -> Unit = {
    Icon(
        AppIcons.Check,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
        tint = MaterialTheme.colorScheme.primary,
    )
}

/** Выпадающий список на DropdownMenu, ширина меню равна ширине поля. */
@Composable
fun <T> DropdownField(
    options: List<T>,
    selected: T?,
    onSelected: (T) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    optionLabel: (T) -> String = { it.toString() },
    placeholder: String = "Выберите",
    supportingText: String? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    var expanded by remember { mutableStateOf(false) }
    var widthPx by remember { mutableIntStateOf(0) }

    FieldShell(
        label = label,
        modifier = modifier.onSizeChanged { widthPx = it.width },
        supportingText = supportingText,
        isError = isError,
        enabled = enabled,
        focused = expanded,
        onClick = { expanded = true },
        role = Role.DropdownList,
        overlay = {
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.width(with(density) { widthPx.toDp() }),
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(optionLabel(option), style = AppType.Body, maxLines = 1) },
                        onClick = {
                            onSelected(option)
                            expanded = false
                        },
                        trailingIcon = if (option == selected) SelectedMark else null,
                    )
                }
            }
        },
    ) {
        Text(
            text = if (selected != null) optionLabel(selected) else placeholder,
            style = AppType.Body,
            color = if (selected != null) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.7f),
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Icon(
            AppIcons.ChevronDown,
            contentDescription = null,
            modifier = Modifier
                .size(18.dp)
                .rotate(if (expanded) 180f else 0f),
            tint = scheme.onSurfaceVariant,
        )
    }
}
