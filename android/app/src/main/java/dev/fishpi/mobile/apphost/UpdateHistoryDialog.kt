package dev.fishpi.mobile.apphost

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.fishpi.mobile.BuildConfig
import dev.fishpi.mobile.data.ReleaseUpdateInfo
import dev.fishpi.mobile.data.UpdateChannel
import dev.fishpi.mobile.data.UpdateChecker
import dev.fishpi.mobile.ui.components.FishPiDialog
import dev.fishpi.mobile.ui.components.FishPiDialogTitle
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitActionRow
import dev.fishpi.mobile.ui.kit.KitButton
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTextAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun UpdateHistoryDialog(onClose: () -> Unit, onChoose: (ReleaseUpdateInfo) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    var selecting by remember { mutableStateOf<ReleaseUpdateInfo?>(null) }
    LaunchedEffect(selecting) {
        val selected = selecting ?: return@LaunchedEffect
        val resolved = try { withContext(Dispatchers.IO) { UpdateChecker.resolveHistory(context, selected) } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { selected }
        onChoose(resolved)
    }
    var versions by remember { mutableStateOf(emptyList<ReleaseUpdateInfo>()) }
    var page by remember { mutableIntStateOf(1) }
    var more by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(loading) {
        if (!loading) return@LaunchedEffect
        error = null
        try {
            val next = withContext(Dispatchers.IO) { UpdateChecker.history(page) }
            versions = (versions + next.versions).distinctBy { it.tagName }
            more = next.more
            page++
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { error = "无法读取 GitHub 发布记录，请稍后重试。" }
        finally { loading = false }
    }
    FishPiDialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            FishPiDialogTitle("选择历史版本")
            Text("当前 v${BuildConfig.VERSION_NAME} · 选择版本不会更改更新通道", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(versions, key = { it.tagName }) { info ->
                    val status = when {
                        info.isCurrent -> "当前版本"
                        selecting == info -> "正在验证清单…"
                        !info.canInstall && !info.signedAsset -> "查看发布页"
                        info.downgrade -> "可回退"
                        else -> "可更新"
                    }
                    KitActionRow(null, info.tagName, "${UpdateChannel.fromKey(info.channel).label} · $status",
                        { selecting = info }, enabled = !info.isCurrent && selecting == null)
                }
                item {
                    when {
                        loading -> Text("正在读取发布记录…", color = Kit.colors.muted)
                        error != null -> Column {
                            Text(error.orEmpty(), color = Kit.colors.danger)
                            KitTextAction("重试", { loading = true })
                        }
                        more -> KitTextAction("加载更早版本", { loading = true })
                        versions.isEmpty() -> Text("暂无可查看的版本", color = Kit.colors.muted)
                    }
                }
            }
            KitButton("关闭", onClose, Modifier.fillMaxWidth(), prominent = false)
        }
    }
}
