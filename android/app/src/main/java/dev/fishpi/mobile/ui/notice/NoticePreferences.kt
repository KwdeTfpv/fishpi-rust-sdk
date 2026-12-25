package dev.fishpi.mobile.ui.notice

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fishpi.mobile.compat.notice.NoticeEnvironment
import dev.fishpi.mobile.compat.notice.DeliveryPreferences
import dev.fishpi.mobile.realtime.KeepAliveStatus
import dev.fishpi.mobile.realtime.RealtimeNotifier
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.preferences.PrefSection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.launch

@Composable
internal fun NoticePreferencesRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    val platform = remember(context) { NoticeEnvironment(context) }
    var prefs by remember(platform) { mutableStateOf(platform.prefs()) }
    var system by remember(platform) { mutableStateOf(platform.snapshot()) }
    val service by platform.keepAlive.collectAsStateWithLifecycle()
    var requestKeepAlive by rememberSaveable { mutableStateOf(false) }
    var newWord by rememberSaveable { mutableStateOf("") }
    var wordError by rememberSaveable { mutableStateOf<String?>(null) }
    var repair by rememberSaveable { mutableStateOf(false) }
    val host = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun say(value: String) { scope.launch { host.currentSnackbarData?.dismiss(); host.showSnackbar(value) } }
    fun save(value: DeliveryPreferences) { platform.save(value); prefs = platform.prefs() }
    fun reload() { system = platform.snapshot(); prefs = platform.prefs() }
    fun canKeepAlive() = system.enabled && system.permitted && system.channels.any { it.id == RealtimeNotifier.CHANNEL_KEEPALIVE && it.enabled }
    fun openSettings(id: String? = null) { if (!platform.notificationSettings(id)) say("此设备无法打开通知设置") }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, platform) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) reload() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        reload()
        if (requestKeepAlive && granted && canKeepAlive()) save(prefs.copy(keepAlive = true))
        if (!granted || !system.enabled) say("通知权限未开启，可在系统设置授权；站内通知不受影响")
        else if (requestKeepAlive && !canKeepAlive()) say("后台保活渠道已关闭，请在系统通知设置开启")
        requestKeepAlive = false
    }
    fun enableKeepAlive() {
        when {
            !system.permitted && Build.VERSION.SDK_INT >= 33 -> { requestKeepAlive = true; permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
            canKeepAlive() -> save(prefs.copy(keepAlive = true))
            else -> { say("请先允许应用通知并开启后台保活渠道"); openSettings(if (system.enabled) RealtimeNotifier.CHANNEL_KEEPALIVE else null) }
        }
    }
    KitPageBox(background = Kit.colors.bg) {
        Column(Modifier.fillMaxSize()) {
            KitTopBar("通知设置", onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Kit.sizes.page), verticalArrangement = Arrangement.spacedBy(Kit.sizes.section)) {
                PrefSection("接收提醒") {
                    Toggle(Icons.Rounded.ChatBubbleOutline, "聊天室消息", "不在聊天室时，合并提醒普通消息", prefs.chatMessages) {
                        save(prefs.copy(chatMessages = it))
                    }
                    Toggle(Icons.Rounded.AlternateEmail, "聊天室提及", "有人 @我或引用我时单独提醒", prefs.chatMentions) { save(prefs.copy(chatMentions = it)) }
                    Toggle(Icons.Rounded.Tag, "关键词提醒", "聊天室消息命中关键词时单独提醒", prefs.chatKeywordAlerts) { save(prefs.copy(chatKeywordAlerts = it)) }
                    if (prefs.chatKeywordAlerts) {
                        prefs.chatKeywords.forEach { word -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(word, Modifier.weight(1f)); KitTextAction("移除", { save(prefs.copy(chatKeywords = prefs.chatKeywords - word)) }, compact = true)
                        } }
                        KitTextField(
                            value = newWord,
                            onValueChange = { newWord = it; wordError = null },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = "文本或 /正则/",
                            isError = wordError != null,
                            supportingText = wordError ?: "忽略大小写，任一条命中即提醒",
                        )
                        KitButton("添加关键词", {
                            val word = newWord.trim()
                            wordError = when {
                                prefs.chatKeywords.any { it.equals(word, true) } -> "已添加此关键词"
                                word.startsWith('/') && word.endsWith('/') && (word.length < 3 || runCatching { Regex(word.substring(1, word.lastIndex)) }.isFailure) -> "无效的正则表达式"
                                else -> null
                            }
                            if (word.isNotBlank() && wordError == null) { save(prefs.copy(chatKeywords = prefs.chatKeywords + word)); newWord = "" }
                        }, enabled = newWord.isNotBlank(), prominent = false)
                    }
                    Toggle(Icons.Rounded.Mail, "私信", "收到私信消息时提醒", prefs.privateMessages) { save(prefs.copy(privateMessages = it)) }
                    Toggle(Icons.Rounded.Notifications, "社区通知", "回复、关注、积分与系统消息", prefs.notices) { save(prefs.copy(notices = it)) }
                    if (prefs.chatMessages || prefs.chatMentions || prefs.chatKeywordAlerts) {
                        val blocked = when {
                            !system.enabled || !system.permitted -> "请允许应用发送通知"
                            prefs.chatMessages && system.channels.none { it.id == RealtimeNotifier.CHANNEL_CHAT && it.enabled } -> "系统已关闭「聊天室消息」渠道"
                            (prefs.chatMentions || prefs.chatKeywordAlerts) && system.channels.none { it.id == RealtimeNotifier.CHANNEL_CHAT_MENTIONS && it.enabled } -> "系统已关闭「聊天室提及与关键词」渠道"
                            else -> null
                        }
                        if (blocked != null) Text("$blocked，可在下方「系统通知」中开启。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                    }
                }
                PrefSection("后台在线") {
                    Toggle(Icons.Rounded.BatteryFull, "保持后台在线", "关闭后，离开应用不保证实时接收", prefs.keepAlive) { if (it) enableKeepAlive() else save(prefs.copy(keepAlive = false)) }
                    Text("保活服务：" + when (service) {
                        KeepAliveStatus.Stopped -> "已停止"
                        KeepAliveStatus.Starting -> "正在启动"
                        KeepAliveStatus.Running -> "运行中"
                        KeepAliveStatus.StoppedBySystem -> "已被系统停止，关闭后可重新开启"
                        KeepAliveStatus.NoSession -> "未登录"
                        KeepAliveStatus.Error -> "启动失败，请检查权限和渠道"
                    }, style = MaterialTheme.typography.bodyMedium)
                    if (prefs.keepAlive && Build.VERSION.SDK_INT >= 35) {
                        Text("设备重启或系统暂停后台服务后，需打开应用恢复。允许社区通知后可收到恢复提示。",
                            style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                    }
                    if (prefs.keepAlive && service in setOf(KeepAliveStatus.Stopped, KeepAliveStatus.StoppedBySystem, KeepAliveStatus.Error)) {
                        KitTextAction("重新启动服务", { dev.fishpi.mobile.realtime.RealtimeLifecycleController.onKeepAlivePrefChanged() })
                    }
                    Action(Icons.Rounded.BatterySaver, "电池优化", if (system.exempt) "当前已豁免" else "当前未豁免，系统可能暂停后台服务") { if (!platform.battery(system.exempt)) say("此设备无法打开电池优化设置") }
                }
                PrefSection("系统通知") {
                    Action(Icons.Rounded.NotificationsActive, "应用通知", if (system.enabled && system.permitted) "已允许 · 管理系统设置" else "已关闭 · 打开系统设置") { openSettings() }
                    if (!system.permitted && Build.VERSION.SDK_INT >= 33) KitButton("申请通知权限", { requestKeepAlive = false; permission.launch(Manifest.permission.POST_NOTIFICATIONS) }, prominent = false)
                    system.channels.forEach { channel -> Action(Icons.Rounded.NotificationsNone, channel.label, if (channel.enabled) "渠道已开启" else "渠道已关闭") { openSettings(channel.id) } }
                    Action(Icons.AutoMirrored.Rounded.Send, "测试社区通知", "发送到本机，以实际系统通知为准") { if (platform.test()) say("测试通知已发送") else say("未能发送，请检查系统权限与社区通知渠道") }
                    Action(Icons.Rounded.Refresh, "修复通知渠道", "重新注册默认渠道，系统可能保留你修改过的设置") { repair = true }
                }
            }
        }
        SnackbarHost(host, Modifier.align(Alignment.BottomCenter))
    }
    if (repair) KitDialog(onDismissRequest = { repair = false }, title = "重新注册通知渠道？", actions = {
        KitTextAction("取消", { repair = false }, compact = true)
        KitTextAction("修复", { repair = false; runCatching { platform.repair(); reload() }.onSuccess { say("已重新注册渠道") }.onFailure { say("渠道修复失败：${it.message.orEmpty()}") } }, compact = true)
    }) { Text("聊天室、私信、系统和保活渠道将重新注册。需要更改系统授权时，请单独打开渠道设置。") }
}

@Composable
private fun Toggle(icon: ImageVector, title: String, subtitle: String, checked: Boolean, change: (Boolean) -> Unit) {
    KitSwitchRow(icon, title, checked, change, detail = subtitle)
}

@Composable
private fun Action(icon: ImageVector, title: String, subtitle: String, click: () -> Unit) {
    KitActionRow(icon, title, subtitle, click)
}
