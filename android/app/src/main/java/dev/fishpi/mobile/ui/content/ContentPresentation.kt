package dev.fishpi.mobile.ui.content

internal data class EmojiGroupChoice(val id: String, val name: String, val isDefault: Boolean)
internal data class EmojiChoice(val id: String, val name: String, val url: String) {
    val markdown: String get() = "![表情]($url)"
}
internal data class DraftThumbnail(val index: Int, val uploadId: Long, val uri: String, val isVideo: Boolean, val statusLabel: String, val canRetry: Boolean)
