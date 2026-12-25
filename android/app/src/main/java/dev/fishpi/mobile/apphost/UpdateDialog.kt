package dev.fishpi.mobile.apphost

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import dev.fishpi.mobile.ui.components.FishPiDialog
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitButton
import dev.fishpi.mobile.ui.kit.KitDropdownItem
import dev.fishpi.mobile.ui.kit.KitDropdownMenu
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitProgressBar
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.rememberReducedMotion
import java.util.Locale

@Composable
internal fun UpdateDialog(state: UpdateUi, onAction: (UpdateAction) -> Unit) {
    val info = state.info
    val phase = state.phase
    var confirming by remember(info.tagName, phase) { mutableStateOf(false) }
    val hide = { onAction(UpdateAction.Hide) }
    FishPiDialog(onDismissRequest = { if (confirming) confirming = false else hide() }) {
        key(info.tagName, phase, confirming) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
            ) {
                if (confirming) {
                    val ready = phase == UpdatePhase.Ready
                    UpdateHeading(if (ready) "删除安装包？" else "取消下载？")
                    Text(
                        "将删除 ${info.tagName} 已下载的文件。下次更新需要重新下载。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Kit.colors.text,
                    )
                    KitButton("保留文件", { confirming = false }, Modifier.fillMaxWidth())
                    UpdateLink("确认删除", danger = true) { onAction(UpdateAction.Cancel) }
                    return@Column
                }
                val title = when (phase) {
                    UpdatePhase.Available -> if (info.downgrade) "回退版本" else "发现新版本"
                    UpdatePhase.Downloading -> "正在下载"
                    UpdatePhase.Paused -> "下载已暂停"
                    UpdatePhase.Failed -> "下载失败"
                    UpdatePhase.Ready -> "安装包已就绪"
                    UpdatePhase.Installing -> "正在准备安装"
                }
                UpdateHeading(title)
                val size = info.sizeBytes.takeIf { it > 0 }?.let { "  ·  ${updateSize(it)}" }.orEmpty()
                val channel = dev.fishpi.mobile.data.UpdateChannel.fromKey(info.channel).label
                Text("${info.tagName}  ·  $channel$size", style = MaterialTheme.typography.titleMedium, color = Kit.colors.text)
                Text("当前版本 v${dev.fishpi.mobile.BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                if (info.downgrade && (phase == UpdatePhase.Available || phase == UpdatePhase.Ready)) {
                    Text("旧版可能无法读取新版数据，建议先备份。若系统拒绝覆盖安装，已下载的安装包会保留。",
                        style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
                }
                val transferring = phase == UpdatePhase.Downloading || phase == UpdatePhase.Paused || phase == UpdatePhase.Failed
                if (!info.canInstall) {
                    Text(
                        "缺少有效的安装包校验信息，请前往官方发布页查看更新。",
                        color = Kit.colors.text,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else if (transferring) {
                    DownloadProgress(state)
                } else if (phase == UpdatePhase.Installing && !rememberReducedMotion()) {
                    KitProgressBar(null, Modifier.progressSemantics())
                }
                state.error?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Kit.colors.danger,
                    )
                }
                if (phase == UpdatePhase.Available) UpdateNotes(info.changelog)
                if (info.canInstall && (phase == UpdatePhase.Available || transferring)) {
                    DownloadSource(state, onAction)
                }
                UpdateControls(state, onAction, hide, onDelete = { confirming = true })
                if (phase != UpdatePhase.Available) UpdateNotes(info.changelog)
            }
        }
    }
}

@Composable
private fun UpdateHeading(title: String) {
    Text(
        title,
        modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = Kit.colors.text,
    )
}

@Composable
private fun UpdateNotes(notes: String) {
    var expanded by remember(notes) { mutableStateOf(false) }
    var overflow by remember(notes) { mutableStateOf(false) }
    KitHairline(Modifier.padding(vertical = KitSpacing.xs))
    Text("更新内容", style = MaterialTheme.typography.titleSmall, color = Kit.colors.text)
    Text(
        notes.ifBlank { "此版本暂无更新说明。" },
        style = MaterialTheme.typography.bodyMedium,
        color = Kit.colors.text,
        maxLines = if (expanded) Int.MAX_VALUE else 4,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow },
    )
    if (expanded || overflow) {
        UpdateLink(if (expanded) "收起说明" else "展开全部说明") { expanded = !expanded }
    }
}

@Composable
private fun DownloadProgress(state: UpdateUi) {
    val total = state.info.sizeBytes
    val bytes = state.bytes.coerceAtLeast(0L)
    val downloading = state.phase == UpdatePhase.Downloading
    val fraction = if (total > 0) (bytes.toDouble() / total).coerceIn(0.0, 1.0) else null
    val percent = fraction?.let { "${(it * 100).toInt()}%  ·  " }.orEmpty()
    Text(
        "${percent}已下载 ${updateSize(bytes)}",
        style = MaterialTheme.typography.titleMedium,
        color = Kit.colors.text,
    )
    if (fraction != null) {
        val progress = fraction.toFloat()
        KitProgressBar(progress, Modifier.progressSemantics(progress), height = KitSpacing.sm)
    } else if (downloading && !rememberReducedMotion()) {
        KitProgressBar(null, Modifier.progressSemantics(), height = KitSpacing.sm)
    }
    if (!downloading) return
    val speed = state.speed
    val status = when {
        total > 0 && bytes >= total -> "下载完成，等待校验结果"
        speed <= 0 -> if (bytes == 0L) "正在连接…" else "等待数据…"
        total <= 0 -> "${updateSize(speed)}/秒"
        else -> "${updateSize(speed)}/秒  ·  预计还需 ${timeLeft((total - bytes - 1) / speed + 1)}"
    }
    Text(status, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
}

@Composable
private fun DownloadSource(state: UpdateUi, onAction: (UpdateAction) -> Unit) {
    val urls = remember(state.info.urls) { state.info.urls.filter { it.isNotBlank() }.distinct() }
    val hosts = remember(urls) { urls.map { Uri.parse(it).host.orEmpty() } }
    fun label(url: String): String {
        val index = urls.indexOf(url)
        val host = hosts.getOrNull(index) ?: Uri.parse(url).host.orEmpty()
        return when {
            index < 0 -> host.ifBlank { "未知来源" }
            host == "github.com" -> "GitHub 官方"
            host == "gh-proxy.com" -> "加速线路 · gh-proxy.com"
            host.isBlank() -> "线路 ${index + 1}"
            hosts.count { it == host } > 1 -> "$host · ${index + 1}"
            else -> host
        }
    }
    if (urls.isEmpty()) return
    var expanded by remember(urls) { mutableStateOf(false) }
    val selectable = urls.size > 1
    val source = state.selected?.let(::label) ?: if (selectable) "自动选择" else label(urls.first())
    Box {
        Row(
            Modifier.fillMaxWidth().then(
                if (selectable) Modifier.clickable(role = Role.Button, onClickLabel = "切换下载线路") {
                    expanded = true
                }.heightIn(min = KitSpacing.touch) else Modifier.padding(vertical = KitSpacing.sm),
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "下载线路  $source",
                modifier = Modifier.weight(1f),
                color = Kit.colors.text,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (selectable) Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = Kit.colors.muted)
        }
        if (selectable) {
            KitDropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                (listOf<String?>(null) + urls).forEach { url ->
                    val selected = state.selected == url
                    KitDropdownItem(
                        text = url?.let(::label) ?: "自动选择",
                        detail = if (selected) "已选" else null,
                        onClick = {
                            expanded = false
                            if (!selected) onAction(UpdateAction.Select(url))
                        },
                    )
                }
            }
        }
    }
    if (selectable && state.active != null && state.active != state.selected) {
        Text("实际线路  ${label(state.active)}", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpdateControls(state: UpdateUi, onAction: (UpdateAction) -> Unit, hide: () -> Unit, onDelete: () -> Unit) {
    val phase = state.phase
    val webOnly = !state.info.canInstall
    val primary = when {
        webOnly -> "前往官方发布页" to UpdateAction.Web
        phase == UpdatePhase.Downloading -> "后台下载" to UpdateAction.Hide
        phase == UpdatePhase.Paused -> "继续下载" to UpdateAction.Start
        phase == UpdatePhase.Failed -> "重试下载" to UpdateAction.Start
        phase == UpdatePhase.Ready -> when {
            state.error != null -> "重试安装"
            state.info.downgrade -> "确认回退到 ${state.info.tagName}"
            else -> "立即安装"
        } to UpdateAction.Install
        phase == UpdatePhase.Installing -> "收起" to UpdateAction.Hide
        else -> "立即下载" to UpdateAction.Start
    }
    KitButton(primary.first, { onAction(primary.second) }, Modifier.fillMaxWidth())
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        if (primary.second != UpdateAction.Hide) UpdateLink("稍后", onClick = hide)
        if (!webOnly && phase != UpdatePhase.Installing) {
            if (phase == UpdatePhase.Downloading) UpdateLink("暂停") { onAction(UpdateAction.Pause) }
            if (phase != UpdatePhase.Available) {
                UpdateLink(if (phase == UpdatePhase.Ready) "删除安装包" else "取消下载", danger = true, onClick = onDelete)
            }
            if (phase != UpdatePhase.Downloading) UpdateLink("发布页") { onAction(UpdateAction.Web) }
        }
    }
}

@Composable
private fun UpdateLink(label: String, danger: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.clickable(role = Role.Button, onClick = onClick)
            .sizeIn(minWidth = KitSpacing.touch, minHeight = KitSpacing.touch)
            .padding(horizontal = KitSpacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (danger) Kit.colors.danger else Kit.colors.link, style = MaterialTheme.typography.labelLarge)
    }
}

private fun updateSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024))
}

private fun timeLeft(seconds: Long): String = when {
    seconds < 60 -> "$seconds 秒"
    seconds < 3600 -> "${seconds / 60} 分 ${seconds % 60} 秒"
    else -> "${seconds / 3600} 小时 ${(seconds / 60) % 60} 分"
}
