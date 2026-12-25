package dev.fishpi.mobile.realtime

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

object PendingRealtimeNavigation {
    private val queue = ArrayDeque<NavigationRequest>()
    private val head = MutableStateFlow<NavigationRequest?>(null)
    internal val requests = head.asStateFlow()

    internal fun open(context: Context, owner: String, target: RealtimeNavTarget) {
        submit(NavigationRequest(UUID.randomUUID().toString(), null, owner, target, context.applicationContext))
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
