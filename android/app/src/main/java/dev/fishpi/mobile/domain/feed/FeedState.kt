package dev.fishpi.mobile.domain.feed

import android.net.Uri

internal data class FeedEntry(
    val key: String,
    val author: String,
    val nickname: String,
    val avatar: String,
    val timestamp: String,
    val source: String,
    val html: String,
)

internal data class FeedTimeline(
    val entries: List<FeedEntry> = emptyList(),
    val nextPage: Int = 1,
    val hasMore: Boolean = false,
    val refreshing: Boolean = false,
    val loadingOlder: Boolean = false,
    val refreshError: String? = null,
    val olderError: String? = null,
    val streamError: String? = null,
)

internal data class FeedAttachment(
    val id: Long,
    val number: Int,
    val uri: Uri,
    val video: Boolean,
    val referenced: Boolean,
    val status: Status,
    val statusLabel: String,
    val canRetry: Boolean,
) {
    enum class Status { Uploading, Uploaded, Failed }
}

internal enum class FeedPublishStatus { Idle, Restoring, RecoveryFailed, WaitingForUploads, Sending, Checking, Unconfirmed }

internal data class FeedDraft(
    val text: String = "",
    val attachments: List<FeedAttachment> = emptyList(),
    val status: FeedPublishStatus = FeedPublishStatus.Idle,
    val error: String? = null,
    val published: Boolean = false,
) {
    val hasDraft: Boolean get() = text.isNotBlank() || attachments.isNotEmpty()
    val editable: Boolean get() = status == FeedPublishStatus.Idle
}

internal sealed interface FeedAction {
    data object Refresh : FeedAction
    data object Older : FeedAction
    data object Reconnect : FeedAction
    data class Edit(val text: String) : FeedAction
    data class PickAttachment(val uri: Uri, val video: Boolean) : FeedAction
    data class RemoveAttachment(val id: Long) : FeedAction
    data class RetryAttachment(val id: Long) : FeedAction
    data class PickerError(val message: String) : FeedAction
    data class PickEmoji(val markdown: String) : FeedAction
    data object RestorePublication : FeedAction
    data object Publish : FeedAction
    data object CheckPublication : FeedAction
    data object Discard : FeedAction
    data object ConsumePublication : FeedAction
}
