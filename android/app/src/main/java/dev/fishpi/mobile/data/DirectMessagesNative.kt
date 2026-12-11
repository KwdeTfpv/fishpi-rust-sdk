package dev.fishpi.mobile.data

internal object DirectMessagesNative {
    init { System.loadLibrary("fishpi_sdk") }
    external fun reserve(): Long
    external fun finish(request: Long)
    external fun profile(handle: Long, request: Long, username: String): String
    external fun list(handle: Long, request: Long, page: Long): String
    external fun conversation(handle: Long, request: Long, peer: String): String
    external fun history(handle: Long, request: Long, peer: String, before: String?): String
    external fun message(handle: Long, request: Long, id: String): String
    external fun unread(handle: Long, request: Long): String
    external fun send(handle: Long, request: Long, peer: String, key: String, content: String): String
    external fun withdraw(handle: Long, request: Long, id: String, key: String): String
    external fun markRead(handle: Long, request: Long, peer: String?, key: String): String
}
