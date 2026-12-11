package dev.fishpi.mobile.compat.room.composer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
    private data class Submitted(val topic: String, val resetKey: Int)
    private var submitted: Submitted? = null

    fun select(topic: String) {
        if (topic.isBlank() || topic == "暂无" || formatTopicReferenceMarkdown(topic).isBlank()) return
        selected = topic.trim()
        requestFocus = true
    }

    fun focused() { requestFocus = false }
    fun cancel() { selected = null }

    fun send(text: String, bridge: DefaultChatUiBridge, dispatch: (ChatAction) -> Unit) {
        if (bridge.isSending || submitted != null) return
        val topic = selected
        val reference = topic?.let(::formatTopicReferenceMarkdown).orEmpty()
        val suffix = if (reference.isEmpty() || text.trimEnd().endsWith(reference)) "" else "\n$reference"
        val draft = text + suffix
        if (draft.isBlank() && bridge.attachments.none { it.referenced }) return
        if (topic != null) {
            submitted = Submitted(topic, bridge.inputResetKey)
            selected = null
        }
        if (bridge.input != text) bridge.replaceDraft(text)
        bridge.closeAttachmentPanel()
        dispatch(ChatAction.SendText(draft.trim()))
    }

    fun reconcile(controller: ChatController) {
        val attempt = submitted ?: return
        val composer = controller.legacyComposerState.value
        if (composer.isSending || composer.inputResetKey == attempt.resetKey) return
        submitted = null
        if (composer.inputResetKey == attempt.resetKey + 2 && selected == null) selected = attempt.topic
    }
}

private val roomTopics = WeakHashMap<ChatController, RoomTopicDraft>()

@Composable
internal fun rememberRoomTopicDraft(controller: ChatController): RoomTopicDraft {
    val draft = remember(controller) { roomTopics.getOrPut(controller) { RoomTopicDraft() } }
    LaunchedEffect(controller) { controller.legacyComposerState.collect { draft.reconcile(controller) } }
    return draft
}
