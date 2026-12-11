package dev.fishpi.mobile.shared.message.native

import androidx.annotation.DrawableRes
import dev.fishpi.mobile.R
import dev.fishpi.mobile.apphost.AppClientTag
import dev.fishpi.mobile.shared.message.ChatListItem
import dev.fishpi.mobile.utils.WhitespaceRegex

private val ClientNameNonAlnumRegex = Regex("[^a-z0-9]")

internal data class MessageMeta(
    val time: String,
    val client: String,
) {
    val isEmpty: Boolean
        get() = time.isBlank() && client.isBlank()
}

internal fun metaOf(item: ChatListItem, isMine: Boolean): MessageMeta {
    val time = item.renderHints.timeLabel.trim()
    val client = if (item.message.redPacket != null && isMine) {
        AppClientTag
    } else {
        item.renderHints.clientLabel.trim()
    }
    return MessageMeta(time = time, client = client)
}

@DrawableRes
internal fun clientResFor(raw: String): Int? {
    val key = raw.trim().lowercase()
    if (key.isBlank() || key == "system") return null
    val clientName = key
        .substringBefore('/')
        .substringBefore(' ')
        .replace(ClientNameNonAlnumRegex, "")
        .trim()
    return when {
        clientName == "web" -> R.drawable.ic_client_fish
        clientName == "pc" -> R.drawable.ic_client_pc
        clientName == "mobile" -> R.drawable.ic_client_mobile
        clientName == "windows" || clientName == "win" -> R.drawable.ic_client_windows
        clientName == "macos" || clientName == "mac" -> R.drawable.ic_client_apple
        clientName == "linux" -> R.drawable.ic_client_linux
        clientName == "ios" || clientName == "iphone" || clientName == "ipad" -> R.drawable.ic_client_apple
        clientName == "android" -> R.drawable.ic_client_android
        clientName == "idea" -> R.drawable.ic_client_idea
        clientName == "chrome" -> R.drawable.ic_client_chrome
        clientName == "edge" -> R.drawable.ic_client_edge
        clientName == "utools" -> R.drawable.ic_client_utools
        clientName == "vscode" -> R.drawable.ic_client_vscode
        clientName == "python" -> R.drawable.ic_client_python
        clientName == "golang" || clientName == "go" -> R.drawable.ic_client_golang
        clientName == "rust" -> R.drawable.ic_client_rust
        clientName == "harmony" || clientName == "harmonyos" -> R.drawable.ic_client_harmony
        clientName == "cli" -> R.drawable.ic_client_cli
        clientName == "bird" -> R.drawable.ic_client_bird
        clientName == "icenet" -> R.drawable.ic_client_icenet
        clientName == "elvesonline" -> R.drawable.ic_client_other
        clientName == "other" -> R.drawable.ic_client_other
        key.contains("safari") -> R.drawable.ic_client_safari
        key.contains("firefox") -> R.drawable.ic_client_firefox
        key.contains("私聊") || key.contains("chat") -> R.drawable.ic_client_chat
        key.contains("barrager") || key.contains("弹幕") || key.contains("danmu") -> R.drawable.ic_client_danmu
        else -> R.drawable.ic_client_other
    }
}

internal fun String.toClientSourceText(): String {
    val source = trim()
        .removePrefix("client:")
        .removePrefix("Client:")
        .replace('_', ' ')
        .replace('/', ' ')
        .replace(WhitespaceRegex, " ")
        .trim()
    return source.ifBlank { "未知来源" }
}
