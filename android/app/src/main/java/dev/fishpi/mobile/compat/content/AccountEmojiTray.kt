package dev.fishpi.mobile.compat.content

import dev.fishpi.mobile.ui.content.EmojiChoice
import dev.fishpi.mobile.ui.content.EmojiLibrary

import androidx.compose.runtime.*
import androidx.compose.ui.unit.Dp
import dev.fishpi.mobile.compat.content.rememberLibraryController
import dev.fishpi.mobile.ui.room.composer.EmojiChoiceTray

@Composable
internal fun AccountEmojiTray(handle: Long, maxHeight: Dp, onPick: (EmojiChoice) -> Unit) {
    val state = rememberLibraryController(handle)
    val available = state.items.filter { it.url.isNotEmpty() }
    var managing by remember(state) { mutableStateOf(false) }
    LaunchedEffect(state) { state.refresh() }
    EmojiChoiceTray(state.groups, available, state.selectedGroupId, state.loading, state.error,
        state::select, onPick, { if (state.selectedGroupId.isEmpty()) state.refresh() else state.select(state.selectedGroupId) }, { managing = true }, maxHeight)
    if (managing) EmojiLibrary(handle) { managing = false; state.refresh() }
}
