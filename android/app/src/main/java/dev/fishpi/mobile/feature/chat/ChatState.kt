package dev.fishpi.mobile.feature.chat

import dev.fishpi.mobile.feature.chat.model.ChatConnectionState
import dev.fishpi.mobile.feature.chat.barrage.ChatBarrageComposerState
import dev.fishpi.mobile.feature.chat.barrage.ChatBarrageUiModel
import dev.fishpi.mobile.feature.chat.appearance.AppearanceShopUiState
import dev.fishpi.mobile.data.ChatAppearanceSnapshot

internal const val ChatLivenessSyncIntervalMs = 60 * 1000L

enum class ChatAppearancePhase {
    Loading,
    Editing,
    Submitting,
    Verifying,
    Synced,
}

data class ChatAppearanceUiState(
    val current: ChatAppearanceSnapshot? = null,
    val bubbleId: String = "classic",
    val frameId: String = "none",
    val phase: ChatAppearancePhase = ChatAppearancePhase.Loading,
    val error: String? = null,
    val hint: String? = null,
    val pendingIdempotencyKey: String? = null,
    val isLoading: Boolean = phase == ChatAppearancePhase.Loading,
    val isSaving: Boolean = phase == ChatAppearancePhase.Submitting || phase == ChatAppearancePhase.Verifying,
)

data class RoomWritePrompt(val id: String, val title: String, val detail: String, val action: String?)

data class RoomLocation(
    val messageId: String,
    val request: Int,
    val ready: Boolean = false,
    val failure: String? = null,
    val retryable: Boolean = false,
)

data class ChatState(
    val pendingWrite: RoomWritePrompt? = null,
    val connection: ChatConnectionState = ChatConnectionState(),
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val loadingLater: Boolean = false,
    val hasMoreHistory: Boolean = true,
    val historyLoaded: Boolean = false,
    val hasLaterHistory: Boolean = false,
    val contextWindow: Boolean = false,
    val windowRevision: Long = 0L,
    val error: String? = null,
    val scrollToBottomRequest: Int = 0,
    val scrollToBottomMinItems: Int = 0,
    val redPacketJumpTargetId: String? = null,
    val location: RoomLocation? = null,
    val unreadNewMessages: Int = 0,
    val shouldFollowBottom: Boolean = true,
    val liveness: Double? = null,
    val barrages: List<ChatBarrageUiModel> = emptyList(),
    val barrageComposer: ChatBarrageComposerState = ChatBarrageComposerState(),
    val chatAppearance: ChatAppearanceUiState = ChatAppearanceUiState(),
    val appearanceShop: AppearanceShopUiState = AppearanceShopUiState(),
)
