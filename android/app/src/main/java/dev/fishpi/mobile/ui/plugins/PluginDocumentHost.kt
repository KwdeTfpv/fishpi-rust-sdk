package dev.fishpi.mobile.ui.plugins

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.feature.pluginui.*
import dev.fishpi.mobile.ui.components.FishPiFullScreenDialog
import dev.fishpi.mobile.ui.kit.*

@Composable
internal fun PluginDocumentHost(owner: String, onOpenUser: (String) -> Unit, onOpenArticle: (String) -> Unit) {
    val controller = remember { PluginUiController.get() }
    key(owner) {
        DisposableEffect(owner) {
            controller.attachOwner(owner)
            onDispose { controller.detachOwner(owner) }
        }
        val state by controller.state.collectAsState()
        val document = state.current?.takeIf { it.open }
        val error = state.lastError
        if (document == null && error != null) {
            val dismiss = { controller.dispatch(PluginUiAction.ClearError) }
            KitDialog(onDismissRequest = dismiss, title = "插件操作失败", dismissLabel = "关闭", onConfirm = dismiss) {
                Text(error, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
            }
        }
        if (document != null) key(document.pluginId, document.id) {
            val token = state.frameToken
            val close = { controller.dispatch(PluginUiAction.Close(document.pluginId)) }
            fun navigate(value: String, open: (String) -> Unit) {
                if (value.isBlank() || controller.state.value.frameToken != token) return
                repeat(controller.state.value.backStack.size + 1) { controller.dispatch(PluginUiAction.Close()) }
                open(value)
            }
            val renderer = DocumentRenderer(token, state.form, controller, { navigate(it, onOpenUser) }, { navigate(it, onOpenArticle) })
            val page = document.container == PluginUiContainerType.Page
            val sheet = document.container == PluginUiContainerType.Sheet
            val maxPanelHeight = (LocalConfiguration.current.screenHeightDp * 0.78f).dp
            val fill = page || sheet
            val panel: @Composable () -> Unit = {
                Column(if (fill) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
                    KitTopBar(document.title.ifBlank { document.pluginId }, actions = {
                        document.actions.forEach { a ->
                            pluginUiIcon(a.icon)?.let { icon ->
                                KitIconAction(icon, a.label, { controller.dispatchFrame(token, PluginUiAction.TriggerAction(a.actionId, a.id)) }, enabled = a.enabled && a.actionId.isNotBlank())
                            }
                        }
                        KitIconAction(KitIcons.Close, "关闭", close)
                    })
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .then(if (fill) Modifier.weight(1f) else Modifier.heightIn(max = maxPanelHeight - KitSpacing.top))
                            .verticalScroll(rememberScrollState())
                            .padding(Kit.sizes.page),
                        verticalArrangement = Arrangement.spacedBy(Kit.sizes.section),
                    ) {
                        document.error?.let { Text(it, color = Kit.colors.danger) }
                        if (error != null) {
                            Text(error, color = Kit.colors.danger)
                            KitTextAction("关闭提示", { controller.dispatch(PluginUiAction.ClearError) }, compact = true)
                        }
                        if (document.nodes.isEmpty() && document.error == null && error == null) KitEmpty("暂无插件内容")
                        document.nodes.forEachIndexed { i, node -> key("$i:${node.id}") { renderer.Node(node) } }
                    }
                }
            }
            if (page) {
                FishPiFullScreenDialog(onDismissRequest = close) {
                    KitSurface(Modifier.fillMaxSize().systemBarsPadding(), color = Kit.colors.bg, contentColor = Kit.colors.onBg) { panel() }
                }
            } else {
                FishPiFullScreenDialog(onDismissRequest = close, background = Color.Transparent) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)),
                        contentAlignment = if (sheet) Alignment.BottomCenter else Alignment.Center,
                    ) {
                        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { close() } })
                        KitSurface(
                            modifier = (if (sheet) Modifier.fillMaxWidth().fillMaxHeight(0.86f) else Modifier.fillMaxWidth(0.92f).heightIn(max = maxPanelHeight))
                                .pointerInput(Unit) { detectTapGestures { } },
                            shape = if (sheet) RoundedCornerShape(topStart = Kit.sizes.card, topEnd = Kit.sizes.card) else RoundedCornerShape(Kit.sizes.card),
                            color = Kit.colors.surface,
                            contentColor = Kit.colors.text,
                        ) { panel() }
                    }
                }
            }
        }
    }
}
