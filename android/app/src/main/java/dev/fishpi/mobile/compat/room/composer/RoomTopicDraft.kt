package dev.fishpi.mobile.compat.room.composer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.fishpi.mobile.feature.chat.ChatAction
import dev.fishpi.mobile.feature.chat.ChatController
import dev.fishpi.mobile.feature.chat.DefaultChatUiBridge
import dev.fishpi.mobile.shared.message.formatTopicReferenceMarkdown
import java.util.WeakHashMap

internal class RoomTopicDraft {
    var selected by mutableStateOf<String?>(null)
        private set
    var requestFocus by mutableStateOf(false)
        private set
    private var attempt = 0L
    private var selectionVersion = 0L

    fun select(topic: String) {
        if (topic.isBlank() || topic == "暂无" || formatTopicReferenceMarkdown(topic).isBlank()) return
        selectionVersion++
        selected = topic.trim()
        requestFocus = true
    }

    fun focused() { requestFocus = false }
    fun cancel() { selectionVersion++; selected = null }

    fun send(text: String, bridge: DefaultChatUiBridge, dispatch: (ChatAction) -> Unit) {
        if (bridge.isSending) return
        val topic = selected
        val reference = topic?.let(::formatTopicReferenceMarkdown).orEmpty()
        val suffix = if (reference.isEmpty() || text.trimEnd().endsWith(reference)) "" else "\n$reference"
        val draft = text + suffix
        if (draft.isBlank() && bridge.attachments.none { it.referenced }) return
        val version = selectionVersion
        val ticket = ++attempt
        if (bridge.input != text) bridge.replaceDraft(text)
        bridge.closeAttachmentPanel()
        dispatch(ChatAction.SendText(draft, ticket) { id, success ->
            if (id == ticket && success && topic != null && selectionVersion == version) cancel()
        })
    }
}

private val roomTopics = WeakHashMap<ChatController, RoomTopicDraft>()

@Composable
internal fun rememberRoomTopicDraft(controller: ChatController): RoomTopicDraft {
    return remember(controller) { roomTopics.getOrPut(controller) { RoomTopicDraft() } }
}
