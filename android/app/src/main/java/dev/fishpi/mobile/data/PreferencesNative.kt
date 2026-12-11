package dev.fishpi.mobile.data

import dev.fishpi.mobile.data.account.accountData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

import dev.fishpi.mobile.domain.preferences.DisplaySettings
import dev.fishpi.mobile.domain.preferences.FunctionSettings
import dev.fishpi.mobile.domain.preferences.LocaleOptions
import dev.fishpi.mobile.domain.preferences.LocaleSettings
import dev.fishpi.mobile.domain.preferences.PersonalityOptions
import dev.fishpi.mobile.domain.preferences.PersonalitySettings
import dev.fishpi.mobile.domain.preferences.PrivacySettings
import dev.fishpi.mobile.domain.preferences.ProfileSettings
import dev.fishpi.mobile.domain.preferences.SkinOption
import dev.fishpi.mobile.domain.preferences.TimezoneOption

internal object PreferencesNative {
    init { System.loadLibrary("fishpi_sdk") }
    external fun overview(owner: Long): String
    external fun profile(owner: Long): String
    external fun updateProfile(owner: Long, key: String, changes: String): String
    external fun tags(owner: Long): String
    external fun replaceTags(owner: Long, key: String, tags: String): String
    external fun qq(owner: Long): String
    external fun replaceQq(owner: Long, key: String, qq: String): String
    external fun privacy(owner: Long): String
    external fun updatePrivacy(owner: Long, key: String, changes: String): String
    external fun location(owner: Long): String
    external fun setLocation(owner: Long, key: String, visible: Boolean): String
    external fun display(owner: Long): String
    external fun skins(owner: Long): String
    external fun updateDisplay(owner: Long, key: String, changes: String): String
    external fun functions(owner: Long): String
    external fun updateFunctions(owner: Long, key: String, changes: String): String
    external fun locale(owner: Long): String
    external fun localeOptions(owner: Long): String
    external fun updateLocale(owner: Long, key: String, changes: String): String
    external fun personality(owner: Long): String
    external fun personalityOptions(owner: Long): String
    external fun setPersonality(owner: Long, key: String, mbti: String): String
    external fun avatar(owner: Long): String
    external fun setAvatar(owner: Long, key: String, url: String): String
    external fun cardBackground(owner: Long): String
    external fun setCardBackground(owner: Long, key: String, url: String): String
}


internal data class ProfileUpdate(val nickname: String? = null, val intro: String? = null, val url: String? = null) {
    fun json(): String = JSONObject().apply {
        nickname?.let { put("userNickname", it) }
        intro?.let { put("userIntro", it) }
        url?.let { put("userURL", it) }
    }.toString()
}

internal data class PrivacyUpdate(
    val articles: Boolean? = null,
    val comments: Boolean? = null,
    val breezemoons: Boolean? = null,
    val points: Boolean? = null,
    val followers: Boolean? = null,
    val followingUsers: Boolean? = null,
    val followingTags: Boolean? = null,
    val followingArticles: Boolean? = null,
    val watchingArticles: Boolean? = null,
    val online: Boolean? = null,
    val userAgent: Boolean? = null,
    val joinPointRank: Boolean? = null,
    val joinUsedPointRank: Boolean? = null,
) {
    fun json(): String = JSONObject().apply {
        articles?.let { put("articles", it) }
        comments?.let { put("comments", it) }
        breezemoons?.let { put("breezemoons", it) }
        points?.let { put("points", it) }
        followers?.let { put("followers", it) }
        followingUsers?.let { put("followingUsers", it) }
        followingTags?.let { put("followingTags", it) }
        followingArticles?.let { put("followingArticles", it) }
        watchingArticles?.let { put("watchingArticles", it) }
        online?.let { put("online", it) }
        userAgent?.let { put("userAgent", it) }
        joinPointRank?.let { put("joinPointRank", it) }
        joinUsedPointRank?.let { put("joinUsedPointRank", it) }
    }.toString()
}

internal data class DisplayUpdate(
    val commentViewMode: Int? = null,
    val avatarViewMode: Int? = null,
    val skin: String? = null,
    val mobileSkin: String? = null,
) {
    fun json(): String = JSONObject().apply {
        commentViewMode?.let { put("commentViewMode", it) }
        avatarViewMode?.let { put("avatarViewMode", it) }
        skin?.let { put("skin", it) }
        mobileSkin?.let { put("mobileSkin", it) }
    }.toString()
}

internal data class FunctionsUpdate(
    val listPageSize: Int? = null,
    val listViewMode: Int? = null,
    val notifications: Boolean? = null,
    val subscriptionEmail: Boolean? = null,
    val keyboardShortcuts: Boolean? = null,
    val autoSubscribeOnReply: Boolean? = null,
    val externalLinkConfirmation: Boolean? = null,
    val chatImageBlur: Boolean? = null,
    val indexRedirectURL: String? = null,
) {
    fun json(): String = JSONObject().apply {
        listPageSize?.let { put("listPageSize", it) }
        listViewMode?.let { put("listViewMode", it) }
        notifications?.let { put("notifications", it) }
        subscriptionEmail?.let { put("subscriptionEmail", it) }
        keyboardShortcuts?.let { put("keyboardShortcuts", it) }
        autoSubscribeOnReply?.let { put("autoSubscribeOnReply", it) }
        externalLinkConfirmation?.let { put("externalLinkConfirmation", it) }
        chatImageBlur?.let { put("chatImageBlur", it) }
        indexRedirectURL?.let { put("indexRedirectURL", it) }
    }.toString()
}

internal data class LocaleUpdate(val language: String? = null, val timezone: String? = null) {
    fun json(): String = JSONObject().apply {
        language?.let { put("language", it) }
        timezone?.let { put("timezone", it) }
    }.toString()
}

private fun JSONObject.profile() = ProfileSettings(getString("userNickname"), optString("userIntro"), optString("userURL"))

private fun JSONObject.privacy() = PrivacySettings(
    getBoolean("articles"),
    getBoolean("comments"),
    getBoolean("breezemoons"),
    getBoolean("points"),
    getBoolean("followers"),
    getBoolean("followingUsers"),
    getBoolean("followingTags"),
    getBoolean("followingArticles"),
    getBoolean("watchingArticles"),
    getBoolean("online"),
    getBoolean("userAgent"),
    getBoolean("joinPointRank"),
    getBoolean("joinUsedPointRank"),
)

private fun JSONObject.display() = DisplaySettings(
    getInt("commentViewMode"),
    getInt("avatarViewMode"),
    getString("skin"),
    getString("mobileSkin"),
)

private fun JSONObject.functions() = FunctionSettings(
    getInt("listPageSize"),
    getInt("listViewMode"),
    getBoolean("notifications"),
    getBoolean("subscriptionEmail"),
    getBoolean("keyboardShortcuts"),
    getBoolean("autoSubscribeOnReply"),
    getBoolean("externalLinkConfirmation"),
    getBoolean("chatImageBlur"),
    optString("indexRedirectURL"),
)

private fun JSONObject.locale() = LocaleSettings(getString("language"), getString("timezone"))

private fun JSONObject.personality() = PersonalitySettings(optString("mbti"))

internal class PreferencesAccount(private val handle: Long) {
    suspend fun profile(): ProfileSettings = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.profile(handle)).profile()
    }

    suspend fun updateProfile(key: String, update: ProfileUpdate): ProfileSettings = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.updateProfile(handle, key, update.json())).profile()
    }

    suspend fun tags(): String = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.tags(handle)).optString("tags")
    }

    suspend fun replaceTags(key: String, tags: String): String = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.replaceTags(handle, key, tags)).optString("tags")
    }

    suspend fun qq(): String = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.qq(handle)).optString("qq")
    }

    suspend fun replaceQq(key: String, qq: String): String = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.replaceQq(handle, key, qq)).optString("qq")
    }

    suspend fun privacy(): PrivacySettings = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.privacy(handle)).privacy()
    }

    suspend fun updatePrivacy(key: String, update: PrivacyUpdate): PrivacySettings = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.updatePrivacy(handle, key, update.json())).privacy()
    }

    suspend fun publicLocation(): Boolean = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.location(handle)).getBoolean("publicLocation")
    }

    suspend fun setPublicLocation(key: String, visible: Boolean): Boolean = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.setLocation(handle, key, visible)).getBoolean("publicLocation")
    }

    suspend fun display(): DisplaySettings = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.display(handle)).display()
    }

    suspend fun skins(): List<SkinOption> = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.skins(handle)).getJSONArray("list").mapObjects {
            it.run {
                SkinOption(
                    getString("id"),
                    getString("device"),
                    getString("name"),
                    optString("description"),
                    optString("previewURL"),
                    getLong("order"),
                )
            }
        }.sortedBy { it.order }
    }

    suspend fun updateDisplay(key: String, update: DisplayUpdate): DisplaySettings = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.updateDisplay(handle, key, update.json())).display()
    }

    suspend fun functions(): FunctionSettings = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.functions(handle)).functions()
    }

    suspend fun updateFunctions(key: String, update: FunctionsUpdate): FunctionSettings = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.updateFunctions(handle, key, update.json())).functions()
    }

    suspend fun locale(): LocaleSettings = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.locale(handle)).locale()
    }

    suspend fun localeOptions(): LocaleOptions = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.localeOptions(handle)).run {
            val languages = getJSONArray("languages")
            val zones = getJSONArray("timezones")
            LocaleOptions(
                List(languages.length()) { languages.getString(it) },
                List(zones.length()) {
                    zones.getJSONObject(it).run {
                        TimezoneOption(getString("id"), if (isNull("name")) null else getString("name"))
                    }
                },
            )
        }
    }

    suspend fun updateLocale(key: String, update: LocaleUpdate): LocaleSettings = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.updateLocale(handle, key, update.json())).locale()
    }

    suspend fun personality(): PersonalitySettings = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.personality(handle)).personality()
    }

    suspend fun personalityOptions(): PersonalityOptions = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.personalityOptions(handle)).run {
            val types = getJSONArray("types")
            val variants = getJSONArray("variants")
            PersonalityOptions(
                List(types.length()) { types.getString(it) },
                List(variants.length()) { variants.getString(it) },
            )
        }
    }

    suspend fun setPersonality(key: String, mbti: String): PersonalitySettings = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.setPersonality(handle, key, mbti)).personality()
    }

    suspend fun avatar(): String = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.avatar(handle)).optString("url")
    }

    suspend fun setAvatar(key: String, url: String): String = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.setAvatar(handle, key, url)).optString("url")
    }

    suspend fun cardBackground(): String = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.cardBackground(handle)).optString("url")
    }

    suspend fun setCardBackground(key: String, url: String): String = withContext(Dispatchers.IO) {
        accountData(PreferencesNative.setCardBackground(handle, key, url)).optString("url")
    }
}
