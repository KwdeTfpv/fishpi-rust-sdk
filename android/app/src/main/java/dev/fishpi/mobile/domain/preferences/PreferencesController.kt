package dev.fishpi.mobile.domain.preferences

import dev.fishpi.mobile.domain.preferences.DisplaySettings
import dev.fishpi.mobile.data.DisplayUpdate
import dev.fishpi.mobile.domain.preferences.FunctionSettings
import dev.fishpi.mobile.data.FunctionsUpdate
import dev.fishpi.mobile.domain.preferences.LocaleOptions
import dev.fishpi.mobile.domain.preferences.LocaleSettings
import dev.fishpi.mobile.data.LocaleUpdate
import dev.fishpi.mobile.domain.preferences.PersonalityOptions
import dev.fishpi.mobile.domain.preferences.PersonalitySettings
import dev.fishpi.mobile.data.PreferencesAccount
import dev.fishpi.mobile.domain.preferences.PrivacySettings
import dev.fishpi.mobile.data.PrivacyUpdate
import dev.fishpi.mobile.domain.preferences.ProfileSettings
import dev.fishpi.mobile.data.ProfileUpdate
import dev.fishpi.mobile.domain.preferences.SkinOption
import dev.fishpi.mobile.data.account.AccountFailure
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class PreferencesState(
    val profile: ProfileSettings? = null,
    val privacy: PrivacySettings? = null,
    val publicLocation: Boolean = false,
    val display: DisplaySettings? = null,
    val skins: List<SkinOption> = emptyList(),
    val functions: FunctionSettings? = null,
    val locale: LocaleSettings? = null,
    val localeOptions: LocaleOptions? = null,
    val personality: PersonalitySettings? = null,
    val personalityOptions: PersonalityOptions? = null,
    val tags: String = "",
    val qq: String? = null,
    val avatarUrl: String = "",
    val cardBackground: String = "",
    val loading: Boolean = true,
    val error: String? = null,
    val saving: String? = null,
    val saveError: String? = null,
    val saveUnknown: Boolean = false,
    val notice: String? = null,
)

internal class PreferencesController(private val handle: Long) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val api = PreferencesAccount(handle)
    private var loadingJob: Job? = null
    private var generation = 0L

    private val _state = MutableStateFlow(PreferencesState())
    val state: StateFlow<PreferencesState> = _state.asStateFlow()

    init {
        load()
    }

    fun close() {
        scope.cancel()
    }

    fun load() {
        if (loadingJob?.isActive == true || _state.value.saving != null) return
        val revision = ++generation
        _state.update { it.copy(loading = true, error = null) }
        loadingJob = scope.launch {
            runCatching {
                coroutineScope {
                    val profile = async { api.profile() }
                    val privacy = async { api.privacy() }
                    val location = async { api.publicLocation() }
                    val display = async { api.display() }
                    val skins = async { api.skins() }
                    val functions = async { api.functions() }
                    val locale = async { api.locale() }
                    val localeOptions = async { api.localeOptions() }
                    val personality = async { api.personality() }
                    val personalityOptions = async { api.personalityOptions() }
                    val tags = async { api.tags() }
                    val qq = async { runCatching { api.qq() }.getOrNull() }
                    val avatar = async { api.avatar() }
                    val cardBackground = async { api.cardBackground() }
                    PreferencesState(
                        profile = profile.await(),
                        privacy = privacy.await(),
                        publicLocation = location.await(),
                        display = display.await(),
                        skins = skins.await(),
                        functions = functions.await(),
                        locale = locale.await(),
                        localeOptions = localeOptions.await(),
                        personality = personality.await(),
                        personalityOptions = personalityOptions.await(),
                        tags = tags.await(),
                        qq = qq.await(),
                        avatarUrl = avatar.await(),
                        cardBackground = cardBackground.await(),
                        loading = false,
                    )
                }
            }.onSuccess { loaded ->
                if (revision == generation) _state.value = loaded
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                if (revision != generation) return@onFailure
                _state.update {
                    it.copy(loading = false, error = preferenceFailure(error, "无法读取偏好设置"))
                }
            }
        }
    }

    fun dismissNotice() = _state.update { it.copy(notice = null) }
    fun dismissError() = _state.update { it.copy(saveError = null, saveUnknown = false) }

    fun setPrivacy(key: String, value: Boolean) {
        val update = privacyUpdate(key, value) ?: return
        save("可见性") {
            val privacy = api.updatePrivacy(UUID.randomUUID().toString(), update)
            _state.update { it.copy(privacy = privacy) }
        }
    }

    fun setPublicLocation(value: Boolean) {
        save("位置") {
            val visible = api.setPublicLocation(UUID.randomUUID().toString(), value)
            _state.update { it.copy(publicLocation = visible) }
        }
    }

    fun setCommentViewMode(value: Int) {
        save("显示") {
            val display = api.updateDisplay(UUID.randomUUID().toString(), DisplayUpdate(commentViewMode = value))
            _state.update { it.copy(display = display) }
        }
    }

    fun setAvatarViewMode(value: Int) {
        save("显示") {
            val display = api.updateDisplay(UUID.randomUUID().toString(), DisplayUpdate(avatarViewMode = value))
            _state.update { it.copy(display = display) }
        }
    }

    fun setSkin(device: String, id: String) {
        save("显示") {
            val update = if (device == "pc") DisplayUpdate(skin = id) else DisplayUpdate(mobileSkin = id)
            val display = api.updateDisplay(UUID.randomUUID().toString(), update)
            _state.update { it.copy(display = display) }
        }
    }

    fun setFunction(key: String, value: Boolean) {
        val update = functionUpdate(key, value) ?: return
        save("功能") {
            val functions = api.updateFunctions(UUID.randomUUID().toString(), update)
            _state.update { it.copy(functions = functions) }
        }
    }

    fun setListPageSize(size: Int) {
        if (size !in 10..96) {
            _state.update { it.copy(saveError = "每页条数需要在 10 到 96 之间") }
            return
        }
        save("功能") {
            val functions = api.updateFunctions(UUID.randomUUID().toString(), FunctionsUpdate(listPageSize = size))
            _state.update { it.copy(functions = functions) }
        }
    }

    fun setListViewMode(mode: Int) {
        save("功能") {
            val functions = api.updateFunctions(UUID.randomUUID().toString(), FunctionsUpdate(listViewMode = mode))
            _state.update { it.copy(functions = functions) }
        }
    }

    fun setIndexRedirect(url: String) {
        if (url.isNotEmpty() && ((!url.startsWith("https://") && !url.startsWith("http://")) || url.length > 255)) {
            _state.update { it.copy(saveError = "首页跳转需要是不超过 255 个字符的 http(s):// 地址") }
            return
        }
        save("功能") {
            val functions = api.updateFunctions(UUID.randomUUID().toString(), FunctionsUpdate(indexRedirectURL = url))
            _state.update { it.copy(functions = functions) }
        }
    }

    fun setLanguage(language: String) {
        save("语言") {
            val locale = api.updateLocale(UUID.randomUUID().toString(), LocaleUpdate(language = language))
            _state.update { it.copy(locale = locale) }
        }
    }

    fun setTimezone(timezone: String) {
        save("语言") {
            val locale = api.updateLocale(UUID.randomUUID().toString(), LocaleUpdate(timezone = timezone))
            _state.update { it.copy(locale = locale) }
        }
    }

    fun setPersonality(mbti: String) {
        val value = mbti.trim().uppercase()
        if (value.isNotEmpty() && !Regex("""[EI][SN][TF][JP](-[AT])?""").matches(value)) {
            _state.update { it.copy(saveError = "人格类型需要是四个字母，可带 -A 或 -T") }
            return
        }
        save("人格") {
            val personality = api.setPersonality(UUID.randomUUID().toString(), value)
            _state.update { it.copy(personality = personality) }
        }
    }

    fun saveProfile(nickname: String, intro: String, url: String) {
        if (nickname.isNotBlank() && nickname.length > 20) {
            _state.update { it.copy(saveError = "昵称不能超过 20 个字符") }
            return
        }
        if (intro.length > 255) {
            _state.update { it.copy(saveError = "简介不能超过 255 个字符") }
            return
        }
        if (url.length > 100) {
            _state.update { it.copy(saveError = "个人主页地址过长") }
            return
        }
        if (url.isNotEmpty() && !url.startsWith("http://") && !url.startsWith("https://")) {
            _state.update { it.copy(saveError = "个人主页需要以 http(s):// 开头") }
            return
        }
        save("资料") {
            val profile = api.updateProfile(
                UUID.randomUUID().toString(),
                ProfileUpdate(nickname = nickname.ifBlank { "" }, intro = intro, url = url),
            )
            if (nickname.isBlank() && profile.nickname.isNotEmpty()) throw AccountFailure("protocol")
            _state.update { it.copy(profile = profile) }
        }
    }

    fun saveTags(tags: String) {
        if (tags.length > 128) {
            _state.update { it.copy(saveError = "标签不能超过 128 个字符") }
            return
        }
        save("标签") {
            val saved = api.replaceTags(UUID.randomUUID().toString(), tags)
            _state.update { it.copy(tags = saved) }
        }
    }

    fun saveQq(qq: String) {
        if (qq.isNotEmpty() && (qq.length > 12 || !qq.all(Char::isDigit))) {
            _state.update { it.copy(saveError = "QQ 需要是 12 位以内的数字") }
            return
        }
        save("QQ") {
            val saved = api.replaceQq(UUID.randomUUID().toString(), qq)
            _state.update { it.copy(qq = saved) }
        }
    }

    fun saveAvatar(url: String) {
        if (url.isBlank()) {
            _state.update { it.copy(saveError = "头像需要填写 https 图片地址") }
            return
        }
        if (!url.startsWith("https://") || url.length > 255) {
            _state.update { it.copy(saveError = "头像需要是不超过 255 个字符的 https 图片地址") }
            return
        }
        save("头像") {
            val saved = api.setAvatar(UUID.randomUUID().toString(), url.trim())
            _state.update { it.copy(avatarUrl = saved) }
        }
    }

    fun saveCardBackground(url: String) {
        if (url.isNotBlank() && (!url.startsWith("https://") || url.length > 2048)) {
            _state.update { it.copy(saveError = "卡片背景需要是不超过 2048 个字符的 https 图片地址") }
            return
        }
        save("卡片背景") {
            val saved = api.setCardBackground(UUID.randomUUID().toString(), url.trim())
            _state.update { it.copy(cardBackground = saved) }
        }
    }

    private fun save(section: String, action: suspend () -> Unit) {
        if (_state.value.saving != null) {
            _state.update { it.copy(saveError = "正在保存上一项设置，请稍候") }
            return
        }
        generation++
        loadingJob?.cancel()
        loadingJob = null
        _state.update { it.copy(loading = false, error = null, saving = section, saveError = null, notice = null) }
        scope.launch {
            runCatching { action() }
                .onSuccess {
                    _state.update {
                        it.copy(saving = null, notice = "$section 已保存", saveError = null, saveUnknown = false)
                    }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            saving = null,
                            saveError = preferenceFailure(error, "$section 保存失败"),
                            saveUnknown = error.isUnconfirmed(),
                        )
                    }
                }
        }
    }
}

private fun privacyUpdate(key: String, value: Boolean): PrivacyUpdate? = when (key) {
    "articles" -> PrivacyUpdate(articles = value)
    "comments" -> PrivacyUpdate(comments = value)
    "breezemoons" -> PrivacyUpdate(breezemoons = value)
    "points" -> PrivacyUpdate(points = value)
    "followers" -> PrivacyUpdate(followers = value)
    "followingUsers" -> PrivacyUpdate(followingUsers = value)
    "followingTags" -> PrivacyUpdate(followingTags = value)
    "followingArticles" -> PrivacyUpdate(followingArticles = value)
    "watchingArticles" -> PrivacyUpdate(watchingArticles = value)
    "online" -> PrivacyUpdate(online = value)
    "userAgent" -> PrivacyUpdate(userAgent = value)
    "joinPointRank" -> PrivacyUpdate(joinPointRank = value)
    "joinUsedPointRank" -> PrivacyUpdate(joinUsedPointRank = value)
    else -> null
}

private fun functionUpdate(key: String, value: Boolean): FunctionsUpdate? = when (key) {
    "notifications" -> FunctionsUpdate(notifications = value)
    "subscriptionEmail" -> FunctionsUpdate(subscriptionEmail = value)
    "keyboardShortcuts" -> FunctionsUpdate(keyboardShortcuts = value)
    "autoSubscribeOnReply" -> FunctionsUpdate(autoSubscribeOnReply = value)
    "externalLinkConfirmation" -> FunctionsUpdate(externalLinkConfirmation = value)
    "chatImageBlur" -> FunctionsUpdate(chatImageBlur = value)
    else -> null
}

private fun Throwable.isUnconfirmed(): Boolean {
    val failure = this as? AccountFailure ?: return false
    return when (failure.kind) {
        "network" -> true
        "api" -> failure.status == null || failure.status == 408 || failure.status >= 500
        else -> false
    }
}

private fun preferenceFailure(error: Throwable, fallback: String): String {
    val failure = error as? AccountFailure ?: return fallback
    return when {
        failure.kind == "expired" -> "登录已失效，请重新登录"
        failure.kind == "network" -> "保存结果未确认，请重新加载核对"
        failure.kind == "api" && failure.status == 408 -> "保存结果未确认，请重新加载核对"
        failure.kind == "api" && failure.status != null && failure.status >= 500 -> "保存结果未确认，请重新加载核对"
        failure.kind == "protocol" -> "服务返回异常，请稍后重试"
        failure.kind == "api" && failure.status == 401 -> "登录已失效，请重新登录"
        failure.kind == "api" && failure.status == 403 -> "没有权限修改此项设置"
        failure.kind == "api" && failure.status == 409 -> "设置与当前状态冲突，请刷新后重试"
        failure.kind == "api" && failure.status == 429 -> "操作过于频繁，请稍后再试"
        failure.kind == "api" && failure.status == 422 -> "设置内容不符合要求"
        failure.kind == "invalid" -> "设置内容不符合要求"
        else -> fallback
    }
}
