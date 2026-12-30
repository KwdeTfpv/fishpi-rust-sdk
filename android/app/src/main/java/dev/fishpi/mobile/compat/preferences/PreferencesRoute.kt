package dev.fishpi.mobile.compat.preferences

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.BuildConfig
import dev.fishpi.mobile.apphost.UpdatePhase
import dev.fishpi.mobile.compat.routes.LegacyRouteBindings
import dev.fishpi.mobile.compat.room.RoomFilters
import dev.fishpi.mobile.data.SessionStore
import dev.fishpi.mobile.data.SwipeQuote
import dev.fishpi.mobile.data.UpdateChannel
import dev.fishpi.mobile.feature.chat.ChatAction
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.nav.Destination
import dev.fishpi.mobile.ui.preferences.*
import java.text.DateFormat
import java.util.Date

@Composable
internal fun SettingsRoute(bindings: LegacyRouteBindings, onBack: () -> Unit, onNavigate: (Destination) -> Unit) {
    var filters by rememberSaveable { mutableStateOf(false) }
    var logout by rememberSaveable { mutableStateOf(false) }
    var swipeOpen by rememberSaveable { mutableStateOf(false) }
    val chat = bindings.chatFilters
    var chosenSwipe by remember { mutableStateOf(chat.swipeQuote) }
    var triggerDp by remember(chat.swipeQuoteTriggerDp) { mutableIntStateOf(chat.swipeQuoteTriggerDp) }
    val openSwipe: () -> Unit = {
        chosenSwipe = chat.swipeQuote
        triggerDp = chat.swipeQuoteTriggerDp
        swipeOpen = true
    }
    if (filters) {
        RoomFilters(chat, bindings.onSaveChatFilters) { filters = false }
        return
    }
    if (logout) KitDialog(
        onDismissRequest = { logout = false },
        title = "退出当前账号？",
        dismissLabel = "取消",
        confirmLabel = "退出",
        onConfirm = { logout = false; bindings.onLogout() },
    ) {}
    if (swipeOpen) KitDialog(
        onDismissRequest = { swipeOpen = false },
        title = "滑动消息引用",
        dismissLabel = "取消",
        confirmLabel = "保存",
        onConfirm = {
            bindings.onSaveChatFilters(chat.copy(swipeQuote = chosenSwipe, swipeQuoteTriggerDp = triggerDp))
            swipeOpen = false
        },
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
            Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                SwipeQuoteOptions.forEach { option ->
                    KitChip(option.second, chosenSwipe == option.first, onClick = { chosenSwipe = option.first })
                }
            }
            Text("在聊天室里把消息框向左或向右滑动，即可引用这条消息。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            if (chosenSwipe != SwipeQuote.Off) {
                Text("触发距离 ${triggerDp}dp", style = MaterialTheme.typography.bodySmall)
                KitSlider(
                    value = triggerDp.toDouble(),
                    onValueChange = { triggerDp = it.toInt().coerceIn(24, 120) },
                    valueRange = 24.0..120.0,
                )
            }
        }
    }
    PreferencePage("设置", onBack) {
        item { PrefSection("账号") {
            KitActionRow(KitIcons.AccountCircle, "账号管理", "已保存 ${bindings.savedAccounts.size} 个账号", { onNavigate(Destination.Accounts) })
            KitActionRow(Icons.Rounded.Lock, "账号与安全", "邮箱、密码、登录设备与两步验证", { onNavigate(Destination.AccountSecurity) })
            KitActionRow(KitIcons.QrCodeScanner, "授权其他设备登录", "生成登录码，让另一台设备登录 App", { onNavigate(Destination.WebAuth) })
            KitActionRow(KitIcons.Logout, "退出登录", "退出后需要重新登录", { logout = true }, danger = true, showDivider = false)
        } }
        item { PrefSection("聊天与通知") {
            KitActionRow(KitIcons.FilterList, "消息屏蔽", "隐藏匹配的聊天室消息并关闭其提醒", { filters = true })
            KitSwitchRow(KitIcons.Image, "显示聊天头像", chat.showAvatars, { bindings.onSaveChatFilters(chat.copy(showAvatars = it)) })
            KitSwitchRow(Icons.AutoMirrored.Rounded.KeyboardReturn, "按回车发送", chat.sendOnEnter, { bindings.onSaveChatFilters(chat.copy(sendOnEnter = it)) })
            KitActionRow(Icons.Rounded.SwapHoriz, "滑动消息引用", swipeDetail(chat.swipeQuote, triggerDp), openSwipe)
            val packets by bindings.chatController.packetState.collectAsState()
            if (packets.gestureClaimReminderHidden) {
                KitActionRow(KitIcons.CardGiftcard, "恢复猜拳红包领取提醒", "恢复后，出拳前会再次确认积分损失风险", {
                    bindings.chatController.dispatch(ChatAction.RestoreGestureClaimReminder)
                    FishPiNotifier.success("已恢复猜拳红包领取提醒")
                })
            }
            KitActionRow(KitIcons.Notifications, "通知设置", null, { onNavigate(Destination.NoticePreferences) }, showDivider = false)
        } }
        item { PrefSection("外观与扩展") {
            KitActionRow(KitIcons.Palette, "应用主题与壁纸", bindings.themeOptions.firstOrNull { it.key == bindings.themeKey }?.label ?: "布局设计", { onNavigate(Destination.Skins) })
            KitActionRow(KitIcons.Extension, "插件管理", null, { onNavigate(Destination.Plugins) }, showDivider = false)
        } }
        item { PrefSection("应用") {
            KitActionRow(KitIcons.Info, "关于 APP", "版本 ${BuildConfig.VERSION_NAME} · 更新与鸣谢", { onNavigate(Destination.About) }, showDivider = false)
        } }
    }
}

private fun swipeDetail(value: SwipeQuote, trigger: Int): String =
    SwipeQuoteOptions.firstOrNull { it.first == value }?.second?.let {
        if (value == SwipeQuote.Off) "已关闭" else "$it · 触发 ${trigger}dp"
    } ?: "已关闭"

private const val repository = "https://github.com/KwdeTfpv/fishpi-rust-sdk"
private val SwipeQuoteOptions = listOf(
    SwipeQuote.Off to "关闭",
    SwipeQuote.Left to "左滑",
    SwipeQuote.Right to "右滑",
)
private val credits = listOf(Triple("只有午安(Kirito)", "Kirito", "作者"), Triple("adlered", "adlered", "社区创始人 / 赞助"), Triple("csfwff", "csfwff", "社区创始人 / 赞助"), Triple("Yui", "Yui", "贡献者 / 赞助"), Triple("18", "18", "贡献者 / 赞助"), Triple("涛之雨(taozhiyu)", "taozhiyu", "贡献者 / 赞助"), Triple("开摆（8888）", "8888", "贡献者 / 赞助"))
private data class UpdateRecord(val checked: Long, val result: String, val downloaded: Long, val downloadResult: String, val channel: UpdateChannel)
private fun SessionStore.record() = UpdateRecord(getUpdateCheckAt(), getUpdateCheckResult(), getUpdateDownloadAt(), getUpdateDownloadResult(), getUpdateChannel())
private fun stamp(at: Long, result: String, empty: String) = if (at <= 0L) empty else listOf(DateFormat.getDateTimeInstance().format(Date(at)), result).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
internal fun AboutRoute(bindings: LegacyRouteBindings, onBack: () -> Unit, onNavigate: (Destination) -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { SessionStore(context) }
    val updates = (context.applicationContext as dev.fishpi.mobile.FishPiApplication).updates
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var record by remember(store) { mutableStateOf(store.record()) }
    var allowed by remember(context) { mutableStateOf(context.packageManager.canRequestPackageInstalls()) }
    var license by rememberSaveable { mutableStateOf(false) }
    DisposableEffect(context, lifecycle) {
        val prefs = context.getSharedPreferences("fishpi-session", Context.MODE_PRIVATE)
        val observer = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> record = store.record() }
        val resume = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) { record = store.record(); allowed = context.packageManager.canRequestPackageInstalls() } }
        prefs.registerOnSharedPreferenceChangeListener(observer); lifecycle.addObserver(resume)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(observer); lifecycle.removeObserver(resume) }
    }
    fun launch(intent: Intent) { runCatching { context.startActivity(intent) }.onFailure { FishPiNotifier.error("无法打开：${it.localizedMessage.orEmpty()}") } }
    fun web(url: String) = launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    if (license) KitDialog(
        onDismissRequest = { license = false },
        title = "MIT License",
        actions = {
            KitTextAction("关闭", { license = false }, compact = true)
            KitTextAction("复制全文", { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("MIT License", mitLicense)); license = false; FishPiNotifier.success("已复制许可证全文") }, compact = true)
        },
    ) {
        Text(mitLicense, Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall)
    }
    PreferencePage("关于 APP", onBack) {
        item { PrefGroup("FishPi Android") { Text("开源社区客户端", style = MaterialTheme.typography.titleLarge); Text("版本 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）"); Text("在摸鱼派聊聊天、写帖子，或用清风明月记下今天。也可以用主题和插件，把这里变成喜欢的样子。") } }
        item { PrefGroup("版本与更新") {
            Text("更新通道"); Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) { UpdateChannel.entries.forEach { channel ->
                KitChip(channel.label, record.channel == channel, { updates.changeChannel(channel) })
            } }
            Text("最近检查：${stamp(record.checked, record.result, "尚未检查")}"); Text("最近下载：${stamp(record.downloaded, record.downloadResult, "尚未下载")}")
            KitActionRow(Icons.Rounded.Settings, "安装未知应用", if (allowed) "已允许 · 打开系统设置" else "未允许 · 打开系统设置", { launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))) }, showDivider = false)
            updates.state?.let { transfer ->
                val label = when (transfer.phase) {
                    UpdatePhase.Downloading -> "正在下载 · ${transfer.bytes * 100 / transfer.info.sizeBytes}%"
                    UpdatePhase.Paused -> "已暂停 · 继续下载"
                    UpdatePhase.Ready -> "安装包已就绪"
                    UpdatePhase.Installing -> "等待安装结果"
                    UpdatePhase.Failed -> "下载失败 · 重试"
                    UpdatePhase.Available -> "查看版本详情"
                }
                KitActionRow(KitIcons.Info, transfer.info.tagName, label, updates::open)
            }
            KitButton(if (updates.checking) "正在检查…" else "检查更新", bindings.onCheckUpdate, enabled = !updates.checking)
            KitActionRow(Icons.Rounded.SwapHoriz, "历史版本", "查看稳定版和候选版，选择要回退的版本", { updates.showHistory(true) })
            KitActionRow(Icons.AutoMirrored.Rounded.OpenInNew, "发布页", "GitHub Releases", { web("$repository/releases") }, showDivider = false)
            KitActionRow(Icons.Rounded.Description, "更新日志", null, { web("$repository/blob/main/android/CHANGELOG.md") }, showDivider = false)
        } }
        item { PrefGroup("开源项目") { KitActionRow(Icons.Rounded.Code, "源代码", "KwdeTfpv / fishpi-rust-sdk", { web(repository) }, showDivider = false); KitActionRow(Icons.AutoMirrored.Rounded.Article, "许可证", "MIT License · 查看与复制", { license = true }, showDivider = false) } }
        item { PrefGroup("鸣谢 · 7 位伙伴") { credits.forEach { (name, id, role) -> KitActionRow(KitIcons.PersonOutline, name, role, { onNavigate(Destination.User(id)) }, showDivider = false) } } }
        item { PrefGroup("相关项目") { KitActionRow(Icons.Rounded.Public, "FishPi / 摸鱼派社区", "fishpi.cn", { web("https://fishpi.cn") }, showDivider = false); KitActionRow(Icons.AutoMirrored.Rounded.MenuBook, "插件开发文档", "FishPi Rust SDK", { web("https://kwdetfpv.github.io/fishpi-rust-sdk/") }, showDivider = false) } }
    }
}

private val mitLicense = """MIT License

Copyright (c) 2026 只有午安

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE."""

