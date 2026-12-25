package dev.fishpi.mobile.domain.privatechat

import dev.fishpi.mobile.data.ChatRoomMessage
import java.util.UUID

internal data class PrivateLine(
    val key: String,
    val message: ChatRoomMessage,
    val revoked: Boolean = false,
    val pending: Boolean = false,
)

internal class PrivateLedger(private val self: String) {
    private val server = LinkedHashMap<String, PrivateLine>()
    private val awaiting = LinkedHashMap<String, PrivateLine>()
    private val revoked = mutableSetOf<String>()
    val lastServerKey get() = server.keys.lastOrNull()
    val knownKeys get() = server.keys.toSet()
    fun lines(): List<PrivateLine> = server.values + awaiting.values

    fun submit(content: String, avatar: String): String {
        val key = "local:${UUID.randomUUID()}"
        awaiting[key] = PrivateLine(key, ChatRoomMessage(oId = key, userName = self, userAvatarURL = avatar,
            content = content, time = System.currentTimeMillis().toString()), pending = true)
        return key
    }

    fun reject(key: String) { awaiting.remove(key) }

    fun confirm(key: String, id: String, sentAt: String) {
        val line = awaiting[key] ?: return
        if (id in server) awaiting.remove(key)
        else awaiting[key] = line.copy(pending = false, message = line.message.copy(oId = id, time = sentAt))
    }

    fun revoke(id: String) {
        revoked += id
        server[id]?.let { server[id] = it.copy(revoked = true) }
        awaiting.values.firstOrNull { it.message.oId == id }?.let { awaiting[it.key] = it.copy(revoked = true) }
    }

    fun head(messages: List<ChatRoomMessage>, fence: Set<String>, exhausted: Boolean) {
        val window = messages.distinctBy(::key)
        val ids = window.mapTo(LinkedHashSet(), ::key)
        val prior = server.toMap()
        val firstKnown = window.indexOfFirst { key(it) in fence }
        val lastKnown = window.indexOfLast { key(it) in fence }
        val overlap = window.getOrNull(firstKnown)?.let(::key)
        val firstCovered = if (exhausted) 0 else prior.keys.indexOf(overlap).takeIf { it >= 0 } ?: prior.size
        val past = prior.entries.take(firstCovered).filter { it.key in fence && it.key !in ids }
        val removed = prior.entries.drop(firstCovered).filter { it.key in fence && it.key !in ids }
        val newer = prior.filterKeys { it !in fence && it !in ids }
        val batch = window.mapIndexed { index, msg ->
            key(msg) to project(msg, canClaim = index > lastKnown && (lastKnown >= 0 || fence.isEmpty()))
        }
        awaiting.values.removeAll { it.message.oId in ids }
        removed.forEach { revoked += it.key }
        val middle = batch.toMutableList()
        for ((id, line) in removed.asReversed()) {
            val following = prior.keys.dropWhile { it != id }.drop(1).firstOrNull { it in ids || it in revoked }
            val at = middle.indexOfFirst { it.first == following }.takeIf { it >= 0 } ?: middle.size
            middle.add(at, id to line.copy(revoked = true))
        }
        server.clear()
        past.forEach { server[it.key] = it.value }
        middle.forEach { (id, line) -> server[id] = line }
        server.putAll(newer)
    }

    fun prepend(messages: List<ChatRoomMessage>) {
        val prefix = LinkedHashMap<String, PrivateLine>()
        messages.forEach { msg -> val id = key(msg); if (id !in server) prefix[id] = project(msg, false) }
        if (prefix.isEmpty()) return
        prefix.putAll(server); server.clear(); server.putAll(prefix)
    }

    private fun project(message: ChatRoomMessage, canClaim: Boolean): PrivateLine {
        val id = key(message)
        val existing = server[id]
        val local = if (existing == null && canClaim && message.userName.equals(self, true)) {
            awaiting.values.firstOrNull { it.message.oId == message.oId }
        } else null
        local?.let { awaiting.remove(it.key) }
        return PrivateLine(existing?.key ?: local?.key ?: id, message, id in revoked)
    }

    companion object {
        fun key(message: ChatRoomMessage) = message.oId.ifBlank { "${message.userName}\u0000${message.time}\u0000${message.content}" }
    }
}
