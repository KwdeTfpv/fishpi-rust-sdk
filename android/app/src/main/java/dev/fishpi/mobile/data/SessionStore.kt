package dev.fishpi.mobile.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

enum class SwipeQuote { Off, Left, Right }

data class ChatFilterConfig(
    val blockedUsers: List<String> = DefaultBlockedUsers,
    val blockedKeywords: List<String> = emptyList(),
    val blockedPrefixKeywords: List<String> = DefaultBlockedPrefixKeywords,
    val blockedRegex: List<String> = emptyList(),
    val showAvatars: Boolean = true,
    val sendOnEnter: Boolean = true,
    val swipeQuote: SwipeQuote = SwipeQuote.Off,
    val swipeQuoteTriggerDp: Int = 56,
) {
    private val compiledBlockedRegex: List<Regex> by lazy {
        blockedRegex.mapNotNull { source ->
            val pattern = source.trim()
            if (pattern.isBlank()) {
                null
            } else {
                runCatching { Regex(pattern) }.getOrNull()
            }
        }
    }

    fun matchesBlockedRegex(content: String): Boolean =

        compiledBlockedRegex.any { regex ->
            runCatching { regex.containsMatchIn(content) }.getOrDefault(false)
        }

    companion object {
        val DefaultBlockedUsers = listOf("xiaoIce", "sevenSummer", "b", "xds")
        val DefaultBlockedPrefixKeywords = listOf("冰冰", "鸽", "~", "小斗士")
    }
}

data class HomeWorkSettings(
    val startTime: String = "09:00",
    val endTime: String = "18:00",
    val weekendMode: String = WEEKEND_DOUBLE,
    val customRestDays: Set<Int> = setOf(7),
) {
    fun restDays(): Set<Int> = when (weekendMode) {
        WEEKEND_SINGLE -> setOf(7)
        WEEKEND_CUSTOM -> customRestDays.ifEmpty { setOf(7) }
        else -> setOf(6, 7)
    }

    companion object {
        const val WEEKEND_DOUBLE = "double"
        const val WEEKEND_SINGLE = "single"
        const val WEEKEND_CUSTOM = "custom"
    }
}

class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("fishpi-session", Context.MODE_PRIVATE)

    fun getChatFilters(): ChatFilterConfig {
        val raw = prefs.getString(KEY_CHAT_FILTERS, "").orEmpty()
        if (raw.isBlank()) {
            return ChatFilterConfig()
        }
        return runCatching {
            val json = JSONObject(raw)
            ChatFilterConfig(
                blockedUsers = json.optJSONArray("blocked_users").toUniqueStringList(ChatFilterConfig.DefaultBlockedUsers),
                blockedKeywords = json.optJSONArray("blocked_keywords").toUniqueStringList(emptyList()),
                blockedPrefixKeywords = json.optJSONArray("blocked_prefix_keywords")
                    .toUniqueStringList(ChatFilterConfig.DefaultBlockedPrefixKeywords),
                blockedRegex = json.optJSONArray("blocked_regex").toUniqueStringList(emptyList(), ignoreCase = false),
                showAvatars = json.optBoolean("show_avatars", true),
                sendOnEnter = json.optBoolean("send_on_enter", true),
                swipeQuote = when (json.optString("swipe_quote", "off").lowercase()) {
                    "left" -> SwipeQuote.Left
                    "right" -> SwipeQuote.Right
                    else -> SwipeQuote.Off
                },
                swipeQuoteTriggerDp = json.optInt("swipe_quote_trigger_dp", 56).coerceIn(24, 120),
            )
        }.getOrDefault(ChatFilterConfig())
    }

    fun saveChatFilters(config: ChatFilterConfig) {
        prefs.edit()
            .putString(
                KEY_CHAT_FILTERS,
                JSONObject()
                    .put("blocked_users", config.blockedUsers.toJsonArray())
                    .put("blocked_keywords", config.blockedKeywords.toJsonArray())
                    .put("blocked_prefix_keywords", config.blockedPrefixKeywords.toJsonArray())
                    .put("blocked_regex", config.blockedRegex.toJsonArray())
                    .put("show_avatars", config.showAvatars)
                    .put("send_on_enter", config.sendOnEnter)
                    .put("swipe_quote", config.swipeQuote.name.lowercase())
                    .put("swipe_quote_trigger_dp", config.swipeQuoteTriggerDp)
                    .toString(),
            )
            .apply()
    }

    fun getThemePresetKey(): String =
        prefs.getString(KEY_THEME_PRESET, "").orEmpty()

    fun saveThemePresetKey(key: String) {
        prefs.edit().putString(KEY_THEME_PRESET, key).apply()
    }

    fun getImportedThemeJsons(): List<String> {
        val raw = prefs.getString(KEY_IMPORTED_THEMES, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val text = array.optString(index).trim()
                    if (text.isNotBlank()) add(text)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveImportedThemeJsons(themes: List<String>) {
        val array = JSONArray()
        themes.forEach { raw -> array.put(raw) }
        prefs.edit().putString(KEY_IMPORTED_THEMES, array.toString()).apply()
    }

    fun getChatWallpaperUri(): String =
        prefs.getString(KEY_CHAT_WALLPAPER_URI, "").orEmpty()

    fun saveChatWallpaperUri(uri: String) {
        prefs.edit().putString(KEY_CHAT_WALLPAPER_URI, uri).apply()
    }

    fun getAppWallpaperUri(): String =
        prefs.getString(KEY_APP_WALLPAPER_URI, "").orEmpty()

    fun saveAppWallpaperUri(uri: String) {
        prefs.edit().putString(KEY_APP_WALLPAPER_URI, uri).apply()
    }

    fun getHomeWorkSettings(): HomeWorkSettings {
        val raw = prefs.getString(KEY_HOME_WORK_SETTINGS, "").orEmpty()
        if (raw.isBlank()) {
            return HomeWorkSettings()
        }
        return runCatching {
            val json = JSONObject(raw)
            HomeWorkSettings(
                startTime = json.optString("start_time", "09:00").takeIf { it.isWorkTimeText() } ?: "09:00",
                endTime = json.optString("end_time", "18:00").takeIf { it.isWorkTimeText() } ?: "18:00",
                weekendMode = json.optString("weekend_mode", HomeWorkSettings.WEEKEND_DOUBLE)
                    .takeIf { it in setOf(HomeWorkSettings.WEEKEND_DOUBLE, HomeWorkSettings.WEEKEND_SINGLE, HomeWorkSettings.WEEKEND_CUSTOM) }
                    ?: HomeWorkSettings.WEEKEND_DOUBLE,
                customRestDays = json.optJSONArray("custom_rest_days")
                    .toIntSet()
                    .filter { it in 1..7 }
                    .toSet()
                    .ifEmpty { setOf(7) },
            )
        }.getOrDefault(HomeWorkSettings())
    }

    fun saveHomeWorkSettings(settings: HomeWorkSettings) {
        prefs.edit()
            .putString(
                KEY_HOME_WORK_SETTINGS,
                JSONObject()
                    .put("start_time", settings.startTime)
                    .put("end_time", settings.endTime)
                    .put("weekend_mode", settings.weekendMode)
                    .put("custom_rest_days", settings.customRestDays.sorted().toIntJsonArray())
                    .toString(),
            )
            .apply()
    }

    fun getUpdateChannel(): UpdateChannel =
        UpdateChannel.fromKey(prefs.getString(KEY_UPDATE_CHANNEL, ""))

    fun saveUpdateChannel(channel: UpdateChannel) {
        if (channel == getUpdateChannel()) return
        prefs.edit().putString(KEY_UPDATE_CHANNEL, channel.key)
            .remove(KEY_UPDATE_CHECK_AT).remove(KEY_UPDATE_CHECK_RESULT).apply()
    }

    fun getUpdateCheckAt(): Long = prefs.getLong(KEY_UPDATE_CHECK_AT, 0L)

    fun saveUpdateCheckAt(value: Long) {
        prefs.edit().putLong(KEY_UPDATE_CHECK_AT, value).apply()
    }

    fun getUpdateCheckResult(): String = prefs.getString(KEY_UPDATE_CHECK_RESULT, "").orEmpty()

    fun saveUpdateCheckResult(value: String) {
        prefs.edit().putString(KEY_UPDATE_CHECK_RESULT, value).apply()
    }

    fun getUpdateDownloadAt(): Long = prefs.getLong(KEY_UPDATE_DOWNLOAD_AT, 0L)

    fun saveUpdateDownloadAt(value: Long) {
        prefs.edit().putLong(KEY_UPDATE_DOWNLOAD_AT, value).apply()
    }

    fun getUpdateDownloadResult(): String =
        prefs.getString(KEY_UPDATE_DOWNLOAD_RESULT, "").orEmpty()

    fun saveUpdateDownloadResult(value: String) {
        prefs.edit().putString(KEY_UPDATE_DOWNLOAD_RESULT, value).apply()
    }

    fun getNotificationPrefs(): NotificationPrefs {
        val raw = prefs.getString(KEY_NOTIFICATION_PREFS, "").orEmpty()
        if (raw.isBlank()) return NotificationPrefs()
        return runCatching {
            val json = JSONObject(raw)
            NotificationPrefs(
                keepAlive = json.optBoolean("keep_alive", false),
                chatMessages = json.optBoolean("chat_messages", false),
                chatMentions = json.optBoolean("chat_mentions", true),
                chatKeywordAlerts = json.optBoolean("chat_keywords_only", false),
                chatKeywords = json.optJSONArray("chat_keywords").toUniqueStringList(emptyList()),
                privateMessages = json.optBoolean("private_messages", true),
                notices = json.optBoolean("notices", true),
            )
        }.getOrDefault(NotificationPrefs())
    }

    fun saveNotificationPrefs(prefs: NotificationPrefs) {
        this.prefs.edit()
            .putString(
                KEY_NOTIFICATION_PREFS,
                JSONObject()
                    .put("keep_alive", prefs.keepAlive)
                    .put("chat_messages", prefs.chatMessages)
                    .put("chat_mentions", prefs.chatMentions)
                    .put("chat_keywords_only", prefs.chatKeywordAlerts)
                    .put("chat_keywords", prefs.chatKeywords.toJsonArray())
                    .put("private_messages", prefs.privateMessages)
                    .put("notices", prefs.notices)
                    .toString(),
            )
            .apply()
    }

    fun gestureSendReminderHidden(userId: String): Boolean =
        userId.isNotBlank() && prefs.getBoolean("gesture_send_reminder_hidden_$userId", false)

    fun setGestureSendReminderHidden(userId: String, hidden: Boolean) {
        if (userId.isBlank()) return
        prefs.edit().putBoolean("gesture_send_reminder_hidden_$userId", hidden).apply()
    }

    fun heartbeatRiskHidden(userId: String): Boolean =
        prefs.getBoolean(heartbeatRiskKey(userId), false)

    fun hideHeartbeatRisk(userId: String) {
        prefs.edit().putBoolean(heartbeatRiskKey(userId), true).apply()
    }

    private fun heartbeatRiskKey(userId: String): String =
        "heartbeat_risk_hidden_${userId.ifBlank { "guest" }}"

    private companion object {
        const val KEY_CHAT_FILTERS = "chat_filters"
        const val KEY_THEME_PRESET = "theme_preset"
        const val KEY_IMPORTED_THEMES = "imported_themes"
        const val KEY_CHAT_WALLPAPER_URI = "chat_wallpaper_uri"
        const val KEY_APP_WALLPAPER_URI = "app_wallpaper_uri"
        const val KEY_HOME_WORK_SETTINGS = "home_work_settings"
        const val KEY_NOTIFICATION_PREFS = "notification_prefs"
        const val KEY_UPDATE_CHANNEL = "update_channel"
        const val KEY_UPDATE_CHECK_AT = "update_check_at"
        const val KEY_UPDATE_CHECK_RESULT = "update_check_result"
        const val KEY_UPDATE_DOWNLOAD_AT = "update_download_at"
        const val KEY_UPDATE_DOWNLOAD_RESULT = "update_download_result"
    }
}

// 通知与保活偏好
data class NotificationPrefs(
    val keepAlive: Boolean = false,
    val chatMessages: Boolean = false,
    val chatMentions: Boolean = true,
    val chatKeywordAlerts: Boolean = false,
    val chatKeywords: List<String> = emptyList(),
    val privateMessages: Boolean = true,
    val notices: Boolean = true,
) {
    private val compiledKeywordRegex: List<Regex> by lazy {
        chatKeywords.mapNotNull { raw ->
            val entry = raw.trim()
            if (entry.length >= 2 && entry.startsWith("/") && entry.endsWith("/")) {
                runCatching { Regex(entry.substring(1, entry.length - 1), RegexOption.IGNORE_CASE) }.getOrNull()
            } else {
                null
            }
        }
    }

    private val plainKeywords: List<String> by lazy {
        chatKeywords.mapNotNull { raw ->
            val entry = raw.trim()
            if (entry.isBlank() || (entry.length >= 2 && entry.startsWith("/") && entry.endsWith("/"))) {
                null
            } else {
                entry
            }
        }
    }

    // 关键词条目：以 /.../ 包裹视为正则，否则按包含匹配（大小写不敏感）
    fun matchedChatKeyword(text: String): String? {
        plainKeywords.firstOrNull { text.contains(it, ignoreCase = true) }?.let { return it }
        compiledKeywordRegex.forEach { regex ->
            runCatching { regex.find(text)?.value }.getOrNull()?.let { return it }
        }
        return null
    }
}

private fun JSONArray?.toUniqueStringList(default: List<String>, ignoreCase: Boolean = true): List<String> {
    if (this == null) {
        return default
    }
    val output = mutableListOf<String>()
    for (index in 0 until length()) {
        val text = optString(index).trim()
        if (text.isNotBlank() && output.none { it.equals(text, ignoreCase = ignoreCase) }) {
            output += text
        }
    }
    return output
}

private fun List<String>.toJsonArray(): JSONArray {
    val array = JSONArray()
    forEach { item -> array.put(item) }
    return array
}

private fun List<Int>.toIntJsonArray(): JSONArray {
    val array = JSONArray()
    forEach { item -> array.put(item) }
    return array
}

private fun JSONArray?.toIntSet(): Set<Int> {
    if (this == null) return emptySet()
    return buildSet {
        for (index in 0 until length()) {
            add(optInt(index))
        }
    }
}

private fun String.isWorkTimeText(): Boolean =
    Regex("""^([01]\d|2[0-3]):[0-5]\d$""").matches(this)
