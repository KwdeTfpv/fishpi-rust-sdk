package dev.fishpi.mobile.feature.chat

import dev.fishpi.mobile.data.AtUserCandidate
import dev.fishpi.mobile.data.ComposerAttachments
import dev.fishpi.mobile.data.EmojiGroupView
import dev.fishpi.mobile.data.EmojiItemView
import dev.fishpi.mobile.shared.message.ChatQuote

internal data class ChatLegacyComposerState(
    val input: String = "",
    val cursorPosition: Int = 0,
    val cursorRequest: Int? = null,
    val quote: ChatQuote? = null,
    val focusInputAfterQuote: Boolean = false,
    val inputResetKey: Int = 0,
    val isSending: Boolean = false,
    val attachments: ComposerAttachments = ComposerAttachments(),
    val attachmentPanelOpen: Boolean = false,
    val emojiPanelOpen: Boolean = false,
    val emojiGroups: List<EmojiGroupView> = emptyList(),
    val emojiItems: List<EmojiItemView> = emptyList(),
    val selectedEmojiGroupId: String = "",
    val isLoadingEmojiPack: Boolean = false,
    val emojiPackError: String? = null,
    val favoriteEmojiUrl: String? = null,
    val isFavoritingEmoji: Boolean = false,
    val atAnchor: Int? = null,
    val atQuery: String? = null,
    val atCandidates: List<AtUserCandidate> = emptyList(),
    val atLoading: Boolean = false,
    val atError: String? = null,
    val error: String? = null,
)
