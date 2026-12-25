package dev.fishpi.mobile.ui.preferences

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fishpi.mobile.domain.preferences.LocaleOptions
import dev.fishpi.mobile.domain.preferences.PrivacySettings
import dev.fishpi.mobile.domain.preferences.ProfileSettings
import dev.fishpi.mobile.domain.preferences.SkinOption
import dev.fishpi.mobile.domain.preferences.PreferencesController
import dev.fishpi.mobile.domain.preferences.PreferencesState
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTextField
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.kit.KitSkeletonList

@Composable
internal fun DisplayPreferencesRoute(handle: Long, onBack: () -> Unit) {
    val controller = remember(handle) { PreferencesController(handle) }
    DisposableEffect(controller) { onDispose { controller.close() } }
    val state by controller.state.collectAsStateWithLifecycle()
    when {
        state.loading && state.profile == null -> PreferencePage("社区显示与偏好", onBack) {
            item {
                Box(Modifier.fillMaxWidth().padding(KitSpacing.xl), contentAlignment = Alignment.Center) {
                    KitSkeletonList(rows = 2, avatar = false)
                }
            }
        }

        state.error != null && state.profile == null -> PreferencePage("社区显示与偏好", onBack) {
            item {
                KitEmpty(
                    title = "暂时无法读取偏好",
                    detail = state.error,
                    actionLabel = "重试",
                    onAction = controller::load,
                )
            }
        }

        else -> PreferencesContent(controller, state, onBack)
    }
}

@Composable
private fun PreferencesContent(controller: PreferencesController, state: PreferencesState, onBack: () -> Unit) {
    PreferencePage("社区显示与偏好", onBack) {
        if (state.loading || state.error != null || state.saving != null || state.saveError != null || state.notice != null) {
            item(key = "status") {
                when {
                    state.loading -> Text("正在核对偏好设置…", color = Kit.colors.muted)
                    state.error != null -> Column(Modifier.fillMaxWidth()) {
                        Text(state.error, color = Kit.colors.danger)
                        KitTextAction("重新核对", controller::load, compact = true)
                    }
                    state.saving != null -> Column(Modifier.fillMaxWidth()) {
                        Text("正在保存${state.saving}…", color = Kit.colors.muted)
                    }

                    state.saveError != null && state.saveUnknown -> Column(Modifier.fillMaxWidth()) {
                        Text(state.saveError, color = Kit.colors.warm)
                        KitTextAction("重新加载核对", controller::load, compact = true)
                        KitTextAction("知道了", controller::dismissError, compact = true)
                    }

                    state.saveError != null -> Column(Modifier.fillMaxWidth()) {
                        Text(state.saveError, color = Kit.colors.danger)
                        KitTextAction("知道了", controller::dismissError, compact = true)
                    }

                    else -> Column(Modifier.fillMaxWidth()) {
                        Text(state.notice.orEmpty(), color = Kit.colors.success)
                        KitTextAction("知道了", controller::dismissNotice, compact = true)
                    }
                }
            }
        }
        state.profile?.let { profile ->
            item(key = "profile") {
                ProfileGroup(controller, profile, state)
            }
        }
        state.privacy?.let { privacy ->
            item(key = "privacy") {
                PrivacyGroup(controller, privacy, state.publicLocation)
            }
        }
        state.display?.let { display ->
            item(key = "display") {
                DisplayGroup(controller, state)
            }
        }
        item(key = "images") {
            ImageGroup(controller, state)
        }
        if (state.locale != null || state.localeOptions != null) {
            item(key = "locale") {
                LocaleGroup(controller, state)
            }
        }
        if (state.personalityOptions != null) {
            item(key = "personality") {
                PersonalityGroup(controller, state)
            }
        }
        if (state.functions != null) {
            item(key = "functions") {
                FunctionsGroup(controller, state)
            }
        }
    }
}

@Composable
private fun ProfileGroup(controller: PreferencesController, profile: ProfileSettings, state: PreferencesState) {
    PrefGroup("资料") {
        TextEditRow(
            title = "昵称",
            value = profile.nickname,
            label = "昵称",
            onSave = { controller.saveProfile(it, profile.intro, profile.url) },
        )
        TextEditRow(
            title = "简介",
            value = profile.intro,
            label = "一句话介绍自己",
            minLines = 3,
            onSave = { controller.saveProfile(profile.nickname, it, profile.url) },
        )
        TextEditRow(
            title = "个人主页",
            value = profile.url,
            label = "https://…",
            onSave = { controller.saveProfile(profile.nickname, profile.intro, it) },
        )
        TextEditRow(
            title = "个人标签",
            value = state.tags,
            label = "用逗号、顿号或分号分隔",
            onSave = controller::saveTags,
        )
        state.qq?.let { qq ->
            TextEditRow(
                title = "QQ",
                value = qq,
                label = "仅自己可见，可留空",
                onSave = controller::saveQq,
            )
        }
    }
}

@Composable
private fun PrivacyGroup(controller: PreferencesController, privacy: PrivacySettings, publicLocation: Boolean) {
    PrefGroup("可见性") {
        PrivacySwitch("公开我的文章", privacy.articles) { controller.setPrivacy("articles", it) }
        PrivacySwitch("公开我的评论", privacy.comments) { controller.setPrivacy("comments", it) }
        PrivacySwitch("公开我的清风明月", privacy.breezemoons) { controller.setPrivacy("breezemoons", it) }
        PrivacySwitch("公开我的积分", privacy.points) { controller.setPrivacy("points", it) }
        PrivacySwitch("公开我的粉丝", privacy.followers) { controller.setPrivacy("followers", it) }
        PrivacySwitch("公开我关注的用户", privacy.followingUsers) { controller.setPrivacy("followingUsers", it) }
        PrivacySwitch("公开我关注的标签", privacy.followingTags) { controller.setPrivacy("followingTags", it) }
        PrivacySwitch("公开我关注的文章", privacy.followingArticles) { controller.setPrivacy("followingArticles", it) }
        PrivacySwitch("公开我在看的文章", privacy.watchingArticles) { controller.setPrivacy("watchingArticles", it) }
        PrivacySwitch("公开在线状态", privacy.online) { controller.setPrivacy("online", it) }
        PrivacySwitch("公开浏览器信息", privacy.userAgent) { controller.setPrivacy("userAgent", it) }
        PrivacySwitch("公开积分榜排名", privacy.joinPointRank) { controller.setPrivacy("joinPointRank", it) }
        PrivacySwitch("公开消费积分榜排名", privacy.joinUsedPointRank) {
            controller.setPrivacy("joinUsedPointRank", it)
        }
        PrivacySwitch("公开我的位置", publicLocation) { controller.setPublicLocation(it) }
    }
}

@Composable
private fun PrivacySwitch(name: String, value: Boolean, change: (Boolean) -> Unit) {
    PrefSwitch(name, value, change)
}

@Composable
private fun DisplayGroup(controller: PreferencesController, state: PreferencesState) {
    val display = state.display ?: return
    val pcSkins = state.skins.filter { it.device == "pc" }
    val mobileSkins = state.skins.filter { it.device == "mobile" }
    PrefGroup("显示") {
        ChoiceRow(
            title = "评论显示",
            detail = if (display.commentViewMode == 1) "实时" else "传统",
            options = listOf(Setting("0", "传统"), Setting("1", "实时")),
        ) { controller.setCommentViewMode(it.toIntOrNull() ?: 0) }
        ChoiceRow(
            title = "头像显示",
            detail = if (display.avatarViewMode == 1) "静态" else "原图",
            options = listOf(Setting("0", "原图"), Setting("1", "静态")),
        ) { controller.setAvatarViewMode(it.toIntOrNull() ?: 0) }
        ChoiceRow(
            title = "电脑端皮肤",
            detail = skinLabel(pcSkins, display.skin),
            options = pcSkins.map { Setting(it.id, it.name) },
        ) { controller.setSkin("pc", it) }
        ChoiceRow(
            title = "手机端皮肤",
            detail = skinLabel(mobileSkins, display.mobileSkin),
            options = mobileSkins.map { Setting(it.id, it.name) },
        ) { controller.setSkin("mobile", it) }
    }
}

@Composable
private fun ImageGroup(controller: PreferencesController, state: PreferencesState) {
    PrefGroup("图片") {
        TextEditRow(
            title = "头像地址",
            value = state.avatarUrl,
            label = "https://… 图片地址",
            onSave = controller::saveAvatar,
        )
        TextEditRow(
            title = "卡片背景",
            value = state.cardBackground,
            label = "https://… 图片地址，留空恢复默认",
            onSave = controller::saveCardBackground,
        )
    }
}

@Composable
private fun LocaleGroup(controller: PreferencesController, state: PreferencesState) {
    val locale = state.locale
    val options = state.localeOptions
    PrefGroup("语言") {
        if (locale != null) {
            ChoiceRow(
                title = "界面语言",
                detail = languageLabel(locale.language),
                options = (options?.languages ?: emptyList()).map { Setting(it, languageLabel(it)) },
            ) { controller.setLanguage(it) }
            ChoiceRow(
                title = "时区",
                detail = timezoneLabel(options, locale.timezone),
                options = (options?.timezones ?: emptyList()).map { Setting(it.id, it.name ?: it.id) },
                searchable = true,
            ) { controller.setTimezone(it) }
        }
    }
}

@Composable
private fun PersonalityGroup(controller: PreferencesController, state: PreferencesState) {
    val options = state.personalityOptions ?: return
    val current = state.personality?.mbti.orEmpty()
    val base = current.take(4)
    val variant = current.drop(4)
    PrefGroup("人格") {
        Text(
            "MBTI 会显示在个人资料上，可留空不展示。",
            style = MaterialTheme.typography.bodySmall,
            color = Kit.colors.muted,
            modifier = Modifier.padding(horizontal = KitSpacing.md, vertical = KitSpacing.sm),
        )
        ChoiceRow(
            title = "人格类型",
            detail = base.ifBlank { "未设置" },
            options = options.types.map { Setting(it, it) },
        ) { controller.setPersonality(it + variant) }
        ChoiceRow(
            title = "人格变体",
            detail = when (variant) {
                "-A" -> "坚定型 (-A)"
                "-T" -> "谨慎型 (-T)"
                else -> "未设置"
            },
            options = listOf(
                Setting("", "不设置"),
                Setting("-A", "坚定型 (-A)"),
                Setting("-T", "谨慎型 (-T)"),
            ),
        ) { selected -> controller.setPersonality(base + selected) }
    }
}

@Composable
private fun FunctionsGroup(controller: PreferencesController, state: PreferencesState) {
    val functions = state.functions ?: return
    PrefGroup("功能") {
        PrefSwitch("接收通知", functions.notifications) { controller.setFunction("notifications", it) }
        PrefSwitch("订阅邮件", functions.subscriptionEmail) { controller.setFunction("subscriptionEmail", it) }
        PrefSwitch("键盘快捷键", functions.keyboardShortcuts) { controller.setFunction("keyboardShortcuts", it) }
        PrefSwitch("回复时自动订阅", functions.autoSubscribeOnReply) {
            controller.setFunction("autoSubscribeOnReply", it)
        }
        PrefSwitch("外部链接二次确认", functions.externalLinkConfirmation) {
            controller.setFunction("externalLinkConfirmation", it)
        }
        PrefSwitch("聊天图片模糊", functions.chatImageBlur) { controller.setFunction("chatImageBlur", it) }
        ChoiceRow(
            title = "列表显示",
            detail = if (functions.listViewMode == 1) "标题与摘要" else "仅标题",
            options = listOf(Setting("0", "仅标题"), Setting("1", "标题与摘要")),
        ) { controller.setListViewMode(it.toIntOrNull() ?: 0) }
        NumberRow(
            title = "列表每页条数",
            value = functions.listPageSize,
            onSave = controller::setListPageSize,
        )
        TextEditRow(
            title = "首页跳转",
            value = functions.indexRedirectURL,
            label = "本站的 http(s):// 地址，留空则不跳转",
            onSave = controller::setIndexRedirect,
        )
    }
}

@Composable
private fun TextEditRow(
    title: String,
    value: String,
    label: String,
    minLines: Int = 1,
    onSave: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    PrefLink(title, value.ifBlank { "未设置" }) { open = true }
    if (open) {
        var draft by remember(value) { mutableStateOf(value) }
        val focus = LocalFocusManager.current
        KitDialog(
            onDismissRequest = { open = false },
            title = title,
            confirmLabel = "保存",
            onConfirm = { focus.clearFocus(); onSave(draft); open = false },
        ) {
            KitTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth(),
                label = label,
                singleLine = minLines == 1,
                minLines = minLines,
            )
        }
    }
}

private data class Setting(val key: String, val label: String)

@Composable
private fun ChoiceRow(
    title: String,
    detail: String,
    options: List<Setting>,
    searchable: Boolean = false,
    onSelect: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    PrefLink(title, detail) { open = true }
    if (open) {
        var query by remember { mutableStateOf("") }
        val visible = if (searchable && query.isNotBlank()) {
            options.filter { it.label.contains(query, ignoreCase = true) || it.key.contains(query, ignoreCase = true) }
        } else {
            options
        }
        KitDialog(
            onDismissRequest = { open = false },
            title = title,
            confirmLabel = null,
            actions = { KitTextAction("取消", { open = false }) },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                if (searchable) {
                    KitTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = "筛选",
                    )
                }
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(visible, key = { it.key }) { option ->
                        PrefLink(option.label, if (option.key == detail || option.label == detail) "已选" else "") {
                            onSelect(option.key)
                            open = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NumberRow(title: String, value: Int, onSave: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    PrefLink(title, "$value 条") { open = true }
    if (open) {
        var draft by remember(value) { mutableStateOf(value.toString()) }
        val focus = LocalFocusManager.current
        KitDialog(
            onDismissRequest = { open = false },
            title = title,
            confirmLabel = "保存",
            onConfirm = { focus.clearFocus(); draft.toIntOrNull()?.let(onSave); open = false },
        ) {
            KitTextField(
                value = draft,
                onValueChange = { draft = it.filter(Char::isDigit).take(3) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = "10 到 96",
            )
        }
    }
}

private fun skinLabel(options: List<SkinOption>, id: String): String =
    options.firstOrNull { it.id == id }?.name ?: id.ifBlank { "默认" }

private fun languageLabel(code: String): String = when (code.lowercase()) {
    "zh-cn", "zh-hans", "zh" -> "简体中文"
    "zh-tw", "zh-hant", "zh-hk" -> "繁體中文"
    "en", "en-us", "en-gb" -> "English"
    "ja", "ja-jp" -> "日本語"
    "ko", "ko-kr" -> "한국어"
    else -> code
}

private fun timezoneLabel(options: LocaleOptions?, id: String): String =
    options?.timezones?.firstOrNull { it.id == id }?.name ?: id.ifBlank { "未设置" }
