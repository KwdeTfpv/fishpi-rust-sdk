package dev.fishpi.mobile.realtime

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.UUID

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

internal object NavigationReceipts {
    private const val SLOT = "fishpi.nav.slot"
    private const val SERIAL = "fishpi.nav.serial"
    private const val STORE = "fishpi.android.notification.receipts"
    private const val ROOM_HISTORY = "room.recent"
    private const val ROOM_OPEN = "room.open"

    fun tag(owner: String, target: RealtimeNavTarget): String? = when (target) {
        is RealtimeNavTarget.PrivateChat -> "private:${owner.length}:$owner:${target.peer}"
        else -> null
    }

    @Synchronized
    fun attach(context: Context, intent: Intent, requestCode: Int, owner: String, target: RealtimeNavTarget) {
        val prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        val edit = prefs.edit()
        val slot = if (requestCode == RealtimeNotifier.ROOM_SUMMARY_ID) {
            val index = (prefs.getInt(ROOM_HISTORY, -1) + 1) % 8
            edit.putInt(ROOM_HISTORY, index)
            "$ROOM_HISTORY.$index"
        } else tag(owner, target) ?: requestCode.toString()
        target.writeTo(intent)
        val serial = UUID.randomUUID().toString()
        val receipt = JSONObject().put("serial", serial).put("owner", owner)
            .put("type", intent.getStringExtra(RealtimeNavTarget.EXTRA_NAV_TYPE))
            .put("arg", intent.getStringExtra(RealtimeNavTarget.EXTRA_NAV_ARG))
        edit.putString(slot, receipt.toString()).apply()
        intent.putExtra(SLOT, slot).putExtra(SERIAL, serial)
        intent.action = "${context.packageName}.notification.$serial"
    }

    @Synchronized
    fun read(context: Context, intent: Intent, restored: Boolean): NavigationRequest? {
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        val app = context.applicationContext
        val type = intent.getStringExtra(RealtimeNavTarget.EXTRA_NAV_TYPE) ?: return null
        val slot = intent.getStringExtra(SLOT)
        val serial = intent.getStringExtra(SERIAL)
        if (slot == null && serial == null) {
            if (restored) return null
            intent.removeExtra(RealtimeNavTarget.EXTRA_NAV_TYPE)
            val safe = if (type == "notice") RealtimeNavTarget.Notice else null
            return NavigationRequest(UUID.randomUUID().toString(), null, "", safe, app)
        }
        if (slot == null || serial == null) return null
        val prefs = app.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        fun verified(key: String) = prefs.getString(key, null)?.let { JSONObject(it) }
            ?.takeIf { it.optString("serial") == serial }
        val claimed = if (slot.startsWith("$ROOM_HISTORY.")) "$ROOM_OPEN.$slot" else slot
        val receipt = verified(slot)?.also {
            if (claimed != slot) prefs.edit().remove(slot).putString(claimed, it.toString()).apply()
        } ?: verified(claimed) ?: return null
        return NavigationRequest(serial, claimed, receipt.optString("owner"),
            RealtimeNavTarget.parse(receipt.optString("type"), receipt.optString("arg")), app)
    }

    @Synchronized
    fun retire(request: NavigationRequest): Boolean {
        val slot = request.slot ?: return true
        val prefs = request.context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        val current = prefs.getString(slot, null) ?: return false
        if (JSONObject(current).optString("serial") != request.serial) return false
        return prefs.edit().remove(slot).commit()
    }

    @Synchronized
    fun clear(context: Context) {
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().clear().apply()
    }
}

object PendingRealtimeNavigation {
    private val queue = ArrayDeque<NavigationRequest>()
    private val head = MutableStateFlow<NavigationRequest?>(null)
    internal val requests = head.asStateFlow()

    internal fun openRoom(context: Context, owner: String, messageId: String) {
        submit(NavigationRequest(UUID.randomUUID().toString(), null, owner, RealtimeNavTarget.ChatRoom(messageId), context.applicationContext))
    }

    @Synchronized
    internal fun submit(request: NavigationRequest) {
        if (queue.any { it.serial == request.serial }) return
        queue.addLast(request)
        head.value = queue.first()
    }

    @Synchronized
    internal fun take(request: NavigationRequest, owner: String): NavigationDelivery? {
        if (queue.firstOrNull() !== request) return null
        queue.removeFirst()
        head.value = queue.firstOrNull()
        return request.resolve(owner).takeIf { NavigationReceipts.retire(request) }
    }

    @Synchronized
    fun consume() {
        queue.forEach { NavigationReceipts.retire(it) }
        queue.clear()
        head.value = null
    }
}
