package dev.fishpi.mobile.compat.routes

import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.FishPiThemeOption
import dev.fishpi.mobile.data.ChatFilterConfig
import dev.fishpi.mobile.data.account.StoredAccount
import dev.fishpi.mobile.feature.chat.ChatController

internal data class LegacyRouteBindings(
    val session: AppSession,
    val chatController: ChatController,
    val chatFilters: ChatFilterConfig,
    val onSaveChatFilters: (ChatFilterConfig) -> Unit,
    val noticeUnread: Long,
    val privateUnread: Long,
    val savedAccounts: List<StoredAccount>,
    val themeOptions: List<FishPiThemeOption>,
    val themeKey: String,
    val onThemeChange: (String) -> Unit,
    val onSaveStoreTheme: (String, Long, String) -> Result<String>,
    val storeThemeInstalled: (String, Long) -> Boolean,
    val onCheckUpdate: () -> Unit,
    val onSwitchAccount: (StoredAccount) -> Unit,
    val onAddAccount: () -> Unit,
    val onLogout: () -> Unit,
)
