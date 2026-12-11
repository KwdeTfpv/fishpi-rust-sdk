package dev.fishpi.mobile.ui.plugins

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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
            val panel: @Composable () -> Unit = {
                Column(Modifier.fillMaxSize()) {
                    KitTopBar(document.title.ifBlank { document.pluginId }, close)
                    LazyColumn(
                        Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(Kit.sizes.page),
                        verticalArrangement = Arrangement.spacedBy(Kit.sizes.item),
                    ) {
                        document.error?.let { item { Text(it, color = Kit.colors.danger) } }
                        if (error != null) item {
                            Text(error, color = Kit.colors.danger)
                            KitTextAction("关闭提示", { controller.dispatch(PluginUiAction.ClearError) }, compact = true)
                        }
                        if (document.nodes.isEmpty() && document.error == null && error == null) item { KitEmpty("暂无插件内容") }
                        document.nodes.forEachIndexed { i, node -> item("$i:${node.id}") { renderer.Node(node) } }
                    }
                }
            }
            FishPiFullScreenDialog(onDismissRequest = close) {
                if (page) {
                    KitSurface(Modifier.fillMaxSize().systemBarsPadding(), color = Kit.colors.bg, contentColor = Kit.colors.onBg) { panel() }
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)),
                        contentAlignment = if (sheet) Alignment.BottomCenter else Alignment.Center,
                    ) {
                        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { close() } })
                        KitSurface(
                            modifier = Modifier
                                .fillMaxWidth(if (sheet) 1f else 0.92f)
                                .fillMaxHeight(0.86f)
                                .pointerInput(Unit) { detectTapGestures { } }
                                .padding(if (sheet) 0.dp else 20.dp),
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
