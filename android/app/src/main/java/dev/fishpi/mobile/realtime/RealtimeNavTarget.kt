package dev.fishpi.mobile.realtime

import android.content.Context
import android.content.Intent

sealed interface RealtimeNavTarget {
    data class ChatRoom(val messageId: String? = null) : RealtimeNavTarget
    data class PrivateChat(val peer: String) : RealtimeNavTarget
    data class Article(val articleId: String) : RealtimeNavTarget
    data object Notice : RealtimeNavTarget

    companion object {
        const val EXTRA_NAV_TYPE = "fishpi.nav.type"
        const val EXTRA_NAV_ARG = "fishpi.nav.arg"

        internal fun parse(type: String, arg: String): RealtimeNavTarget? {
            val value = arg.trim()
            if (value.length > 256 || value.any { it.isISOControl() || it in "/?#\\" }) return null
            return when (type) {
                "chatroom" -> ChatRoom(value.ifBlank { null })
                "private" -> value.takeIf { it.isNotBlank() }?.let(::PrivateChat)
                "article" -> value.takeIf { it.isNotBlank() }?.let(::Article)
                "notice" -> Notice.takeIf { value.isEmpty() }
                else -> null
            }
        }
    }

    fun writeTo(intent: Intent) {
        val (type, arg) = when (this) {
            is ChatRoom -> "chatroom" to messageId.orEmpty()
            is PrivateChat -> "private" to peer
            is Article -> "article" to articleId
            Notice -> "notice" to ""
        }
        intent.putExtra(EXTRA_NAV_TYPE, type)
        intent.putExtra(EXTRA_NAV_ARG, arg)
    }
}

internal data class NavigationDelivery(val target: RealtimeNavTarget, val warning: String? = null)

internal class NavigationRequest(
    val serial: String,
    val slot: String?,
    val owner: String,
    val target: RealtimeNavTarget?,
    val context: Context,
) {
    fun resolve(activeOwner: String): NavigationDelivery = when {
        target == null -> NavigationDelivery(RealtimeNavTarget.Notice, "通知目标已失效，已打开通知中心")
        (owner.isBlank() || owner != activeOwner) && (target != RealtimeNavTarget.Notice || owner.isNotBlank()) ->
            NavigationDelivery(RealtimeNavTarget.Notice, "这条通知不属于当前账号，已打开本账号的通知中心")
        else -> NavigationDelivery(target)
    }
}
