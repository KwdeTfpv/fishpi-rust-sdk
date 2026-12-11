package dev.fishpi.mobile.ui.kit

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

@Composable
private fun KitFieldChrome(
    modifier: Modifier,
    label: String?,
    enabled: Boolean,
    isError: Boolean,
    supportingText: String?,
    field: @Composable (Modifier) -> Unit,
) {
    val c = Kit.colors
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(KitRadius.control)
    val border = when {
        !enabled -> c.outline.copy(alpha = 0.26f)
        isError -> c.danger
        focused -> c.accent
        else -> c.outline.copy(alpha = 0.55f)
    }
    val fill = when {
        !enabled -> c.soft.copy(alpha = 0.35f)
        else -> c.soft.copy(alpha = 0.55f)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
        if (label != null) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (isError) c.danger else c.muted,
                fontWeight = FontWeight.Medium,
            )
        }
        field(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(fill)
                .border(1.dp, border, shape)
                .padding(horizontal = KitSpacing.md, vertical = KitSpacing.sm)
                .onFocusChanged { focused = it.isFocused },
        )
        if (supportingText != null) {
            Text(
                supportingText,
                style = MaterialTheme.typography.labelSmall,
                color = if (isError) c.danger else c.muted,
            )
        }
    }
}

@Composable
internal fun KitTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    isError: Boolean = false,
    supportingText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    textStyle: TextStyle? = null,
) {
    KitFieldChrome(modifier, label, enabled, isError, supportingText) { fieldModifier ->
        val style = textStyle ?: MaterialTheme.typography.bodyLarge
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = fieldModifier,
            enabled = enabled,
            readOnly = readOnly,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            keyboardOptions = keyboardOptions,
            visualTransformation = visualTransformation,
            cursorBrush = SolidColor(Kit.colors.accent),
            textStyle = style.copy(
                color = if (enabled) Kit.colors.text else Kit.colors.muted,
                fontFamily = if (textStyle != null) style.fontFamily else FontFamily.Default,
            ),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty() && placeholder != null) {
                        Text(
                            placeholder,
                            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Default),
                            color = Kit.colors.muted.copy(alpha = 0.75f),
                            maxLines = 1,
                        )
                    }
                    inner()
                }
            },
        )
    }
}

@Composable
internal fun KitTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    isError: Boolean = false,
    supportingText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    textStyle: TextStyle? = null,
) {
    KitFieldChrome(modifier, label, enabled, isError, supportingText) { fieldModifier ->
        val style = textStyle ?: MaterialTheme.typography.bodyLarge
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = fieldModifier,
            enabled = enabled,
            readOnly = readOnly,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            keyboardOptions = keyboardOptions,
            cursorBrush = SolidColor(Kit.colors.accent),
            textStyle = style.copy(
                color = if (enabled) Kit.colors.text else Kit.colors.muted,
                fontFamily = if (textStyle != null) style.fontFamily else FontFamily.Default,
            ),
            decorationBox = { inner ->
                Box {
                    if (value.text.isEmpty() && placeholder != null) {
                        Text(
                            placeholder,
                            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Default),
                            color = Kit.colors.muted.copy(alpha = 0.75f),
                            maxLines = 1,
                        )
                    }
                    inner()
                }
            },
        )
    }
}

@Composable
internal fun KitDialog(
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    dismissLabel: String? = "取消",
    confirmLabel: String? = null,
    confirmEnabled: Boolean = true,
    onConfirm: (() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismissRequest) {
        KitPanel(modifier.fillMaxWidth()) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Kit.colors.text,
            )
            content()
            if (actions != null) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            } else if (dismissLabel != null || (confirmLabel != null && onConfirm != null)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (dismissLabel != null) {
                        Box(
                            Modifier
                                .clickable(role = Role.Button, onClick = onDismissRequest)
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = KitSpacing.sm),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                dismissLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = Kit.colors.muted,
                            )
                        }
                    }
                    if (confirmLabel != null && onConfirm != null) {
                        Spacer(Modifier.width(KitSpacing.xs))
                        val fill = if (confirmEnabled) Kit.colors.accent else Kit.colors.soft.copy(alpha = 0.5f)
                        val ink = if (confirmEnabled) Kit.colors.primaryText else Kit.colors.muted
                        Box(
                            Modifier
                                .minimumInteractiveComponentSize()
                                .clickable(enabled = confirmEnabled, role = Role.Button, onClick = onConfirm),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .heightIn(min = 40.dp)
                                    .clip(CircleShape)
                                    .background(fill)
                                    .padding(horizontal = 20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    confirmLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = ink,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun KitConfirmDialog(
    title: String,
    onDismissRequest: () -> Unit,
    confirmLabel: String = "确认",
    dismissLabel: String = "取消",
    text: String? = null,
    confirmEnabled: Boolean = true,
    onConfirm: () -> Unit,
) {
    KitDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        dismissLabel = dismissLabel,
        confirmLabel = confirmLabel,
        confirmEnabled = confirmEnabled,
        onConfirm = onConfirm,
    ) {
        if (!text.isNullOrBlank()) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
        }
    }
}

@Composable
internal fun KitProgressBar(progress: Float?, modifier: Modifier = Modifier, height: Dp = 3.dp) {
    val c = Kit.colors
    val shape = CircleShape
    BoxWithConstraints(modifier.fillMaxWidth().height(height).clip(shape).background(c.soft)) {
        if (progress != null) {
            Box(
                Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(c.accent),
            )
            return@BoxWithConstraints
        }
        val transition = rememberInfiniteTransition(label = "kit-progress")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
            label = "kit-progress-phase",
        )
        val segment = maxWidth * 0.34f
        Box(
            Modifier
                .offset(x = -segment + (maxWidth + segment) * phase)
                .width(segment)
                .fillMaxHeight()
                .background(c.accent),
        )
    }
}

@Composable
internal fun KitDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Kit.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = RoundedCornerShape(KitRadius.control),
        containerColor = c.surface,
        tonalElevation = 0.dp,
        shadowElevation = KitElevation.floating,
        border = BorderStroke(1.dp, c.outline.copy(alpha = 0.4f)),
        content = content,
    )
}

@Composable
internal fun KitDropdownItem(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    detail: String? = null,
) {
    DropdownMenuItem(
        text = {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Default),
                color = if (enabled) Kit.colors.text else Kit.colors.muted,
            )
        },
        onClick = onClick,
        enabled = enabled,
        leadingIcon = leadingIcon?.let { icon ->
            { Icon(icon, contentDescription = null, tint = if (enabled) Kit.colors.muted else Kit.colors.outline) }
        },
        trailingIcon = detail?.let { label ->
            { Text(label, style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, maxLines = 1) }
        },
    )
}

@Composable
internal fun KitCheckRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = Kit.colors
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(KitRadius.control))
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(vertical = KitSpacing.xs, horizontal = KitSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(shape)
                .background(if (checked) c.accent else Color.Transparent)
                .border(1.5.dp, if (checked) c.accent else c.outline.copy(alpha = 0.6f), shape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Canvas(Modifier.size(13.dp)) {
                    val path = Path().apply {
                        moveTo(size.width * 0.14f, size.height * 0.52f)
                        lineTo(size.width * 0.42f, size.height * 0.80f)
                        lineTo(size.width * 0.88f, size.height * 0.22f)
                    }
                    drawPath(
                        path,
                        color = c.primaryText,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Default),
            color = if (enabled) c.text else c.muted,
        )
    }
}

@Composable
internal fun KitIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Kit.colors.muted,
    size: Dp = KitSpacing.touch,
    iconSize: Dp = 22.dp,
) {
    Box(
        modifier
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size)
                .clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize),
                tint = if (enabled) tint else Kit.colors.outline,
            )
        }
    }
}

@Composable
internal fun KitCountBadge(count: Long, modifier: Modifier = Modifier) {
    if (count <= 0L) return
    val label = if (count > 99L) "99+" else count.toString()
    Box(
        modifier
            .heightIn(min = 18.dp)
            .clip(CircleShape)
            .background(Kit.colors.danger)
            .padding(horizontal = 5.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = Kit.colors.bg,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
internal fun KitSlider(
    value: Double,
    onValueChange: (Double) -> Unit,
    valueRange: ClosedFloatingPointRange<Double>,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val c = Kit.colors
    val start = valueRange.start
    val span = (valueRange.endInclusive - start).takeIf { it > 0.0 } ?: 1.0
    val fraction = ((value - start) / span).toFloat().coerceIn(0f, 1f)
    var trackWidth by remember { mutableStateOf(0f) }
    val finished by rememberUpdatedState(onValueChangeFinished)
    fun emit(x: Float) {
        if (trackWidth <= 0f) return
        onValueChange(start + span * (x / trackWidth).coerceIn(0f, 1f))
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics(mergeDescendants = true) {
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = value.toFloat(),
                    range = valueRange.start.toFloat()..valueRange.endInclusive.toFloat(),
                )
                setProgress { target ->
                    onValueChange(target.toDouble().coerceIn(valueRange))
                    true
                }
            }
            .onSizeChanged { trackWidth = it.width.toFloat() }
            .pointerInput(start, span) {
                detectTapGestures { offset ->
                    emit(offset.x)
                    finished?.invoke()
                }
            }
            .pointerInput(start, span) {
                detectHorizontalDragGestures(
                    onDragStart = { offset -> emit(offset.x) },
                    onHorizontalDrag = { change, _ -> emit(change.position.x) },
                    onDragEnd = { finished?.invoke() },
                    onDragCancel = { finished?.invoke() },
                )
            },
    ) {
        Canvas(Modifier.fillMaxWidth().height(40.dp)) {
            val y = size.height / 2f
            val radius = 8.dp.toPx()
            val inset = radius
            val usable = (size.width - inset * 2).coerceAtLeast(1f)
            val thumbX = inset + usable * fraction
            val stroke = 4.dp.toPx()
            drawLine(c.soft, Offset(inset, y), Offset(size.width - inset, y), stroke, StrokeCap.Round)
            drawLine(c.accent, Offset(inset, y), Offset(thumbX, y), stroke, StrokeCap.Round)
            drawCircle(c.accent, radius, Offset(thumbX, y))
        }
    }
}


@Composable
internal fun KitShowcase(
    modifier: Modifier = Modifier,
    height: Dp = 210.dp,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    KitCard(
        modifier = modifier.fillMaxWidth(),
        padding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        spacing = 0.dp,
    ) {
        Box(
            Modifier.fillMaxWidth().height(height).clipToBounds(),
        ) { content() }
    }
}