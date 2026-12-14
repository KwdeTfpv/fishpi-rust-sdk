package dev.fishpi.mobile.ui.room.composer

import dev.fishpi.mobile.ui.kit.KitIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitSpacing

internal enum class RoomTray { None, Tools, Emoji }

@Composable
internal fun RoomComposer(
    input: String, resetKey: Int, cursorRequest: Int?, focusRequested: Boolean,
    sendOnEnter: Boolean, sending: Boolean, hasExtrasToSend: Boolean,
    tray: RoomTray, onTray: (RoomTray) -> Unit,
    onChange: (String) -> Unit, onCursor: (Int) -> Unit,
    onRequestHandled: () -> Unit, onFocusHandled: () -> Unit, onSubmit: (String) -> Unit,
    extras: @Composable () -> Unit, panel: @Composable (Dp) -> Unit, panelHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = Kit.colors
    val darkChrome = colors.bg.luminance() < 0.35f
    val dockSurface = if (darkChrome) lerp(colors.surface, Color.White, 0.055f) else colors.surface
    var field by remember(resetKey) { mutableStateOf(TextFieldValue(input, TextRange(input.length))) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    LaunchedEffect(input, resetKey, cursorRequest) {
        val next = when {
            field.text != input -> TextFieldValue(input, TextRange(input.length))
            else -> field
        }
        field = if (cursorRequest == null) next else next.copy(selection = TextRange(cursorRequest.coerceIn(0, input.length)))
        onCursor(field.selection.end)
        if (cursorRequest != null) onRequestHandled()
    }
    LaunchedEffect(focusRequested) {
        if (focusRequested) {
            focus.requestFocus()
            keyboard?.show()
            onFocusHandled()
        }
    }
    fun toggle(target: RoomTray) {
        keyboard?.hide()
        focusManager.clearFocus(force = true)
        onTray(if (tray == target) RoomTray.None else target)
    }
    val canSend = !sending && (field.text.isNotBlank() || hasExtrasToSend)
    val fieldStyle = MaterialTheme.typography.bodyLarge.copy(
        color = colors.onRaised,
        fontFamily = FontFamily.Default,
    )
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val trayLimit = panelHeight.coerceAtMost(maxHeight * 0.62f)
        val extrasLimit = maxHeight * if (tray == RoomTray.None) 0.36f else 0.22f
        Column(Modifier.fillMaxWidth().background(dockSurface)) {
            Column(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().heightIn(max = extrasLimit).verticalScroll(rememberScrollState())) { extras() }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = KitSpacing.top)
                        .padding(
                            horizontal = KitSpacing.xs,
                            vertical = 0.dp,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(KitSpacing.touch).clip(CircleShape).clickable { toggle(RoomTray.Emoji) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KitIcons.InsertEmoticon, "表情", tint = if (tray == RoomTray.Emoji) colors.link else colors.text)
                    }
                    BasicTextField(
                        value = field,
                        onValueChange = { next ->
                            val changed = field.text != next.text
                            field = next
                            if (changed) onChange(next.text)
                            onCursor(next.selection.end)
                        },
                        modifier = Modifier.weight(1f).focusRequester(focus).onFocusChanged {
                            if (it.isFocused) onFocusHandled()
                        }.semantics { contentDescription = "消息" },
                        textStyle = fieldStyle,
                        cursorBrush = SolidColor(colors.link), maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = if (sendOnEnter) ImeAction.Send else ImeAction.Default),
                        keyboardActions = KeyboardActions(onSend = { if (canSend) onSubmit(field.text) }),
                        decorationBox = { inner ->
                            Box(
                                Modifier.fillMaxWidth().heightIn(min = KitSpacing.touch - KitSpacing.sm)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(colors.raised)
                                    .padding(
                                        horizontal = KitSpacing.md,
                                        vertical = KitSpacing.sm,
                                    ),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (field.text.isEmpty()) Text("说点什么吧…", color = colors.muted, style = fieldStyle)
                                inner()
                            }
                        },
                    )
                    Box(
                        Modifier.size(KitSpacing.touch).clip(CircleShape).clickable { toggle(RoomTray.Tools) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KitIcons.Add, "添加内容", tint = if (tray == RoomTray.Tools) colors.link else colors.text)
                    }
                    Box(Modifier.size(KitSpacing.touch).clip(CircleShape)
                        .clickable(enabled = canSend) { onSubmit(field.text) },
                        contentAlignment = Alignment.Center) {
                        Box(Modifier.size(KitSpacing.touch - KitSpacing.sm).clip(CircleShape)
                            .background(if (canSend && colors.primaryFill) colors.accent else colors.raised), contentAlignment = Alignment.Center) {
                            Icon(KitIcons.Send, if (sending) "发送中" else "发送", tint = when {
                                canSend && colors.primaryFill -> colors.primaryText
                                canSend -> colors.link
                                else -> colors.muted.copy(alpha = 0.55f)
                            }, modifier = Modifier.size(KitSpacing.xl))
                        }
                    }
                }
                if (tray != RoomTray.None) panel(trayLimit)
            }
        }
    }
}
