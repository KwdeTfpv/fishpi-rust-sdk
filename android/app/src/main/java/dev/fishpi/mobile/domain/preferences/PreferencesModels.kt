package dev.fishpi.mobile.domain.preferences

internal data class ProfileSettings(val nickname: String, val intro: String, val url: String)

internal data class PrivacySettings(
    val articles: Boolean,
    val comments: Boolean,
    val breezemoons: Boolean,
    val points: Boolean,
    val followers: Boolean,
    val followingUsers: Boolean,
    val followingTags: Boolean,
    val followingArticles: Boolean,
    val watchingArticles: Boolean,
    val online: Boolean,
    val userAgent: Boolean,
    val joinPointRank: Boolean,
    val joinUsedPointRank: Boolean,
)

internal data class DisplaySettings(
    val commentViewMode: Int,
    val avatarViewMode: Int,
    val skin: String,
    val mobileSkin: String,
)

internal data class SkinOption(
    val id: String,
    val device: String,
    val name: String,
    val description: String,
    val previewURL: String,
    val order: Long,
)

internal data class FunctionSettings(
    val listPageSize: Int,
    val listViewMode: Int,
    val notifications: Boolean,
    val subscriptionEmail: Boolean,
    val keyboardShortcuts: Boolean,
    val autoSubscribeOnReply: Boolean,
    val externalLinkConfirmation: Boolean,
    val chatImageBlur: Boolean,
    val indexRedirectURL: String,
)

internal data class LocaleSettings(val language: String, val timezone: String)
internal data class TimezoneOption(val id: String, val name: String?)
internal data class LocaleOptions(val languages: List<String>, val timezones: List<TimezoneOption>)
internal data class PersonalitySettings(val mbti: String)
internal data class PersonalityOptions(val types: List<String>, val variants: List<String>)
