package dev.fishpi.mobile.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

internal sealed interface Destination {
    sealed class Root(val entryNumber: Int) : Destination
    data object Home : Root(0)
    data object Articles : Root(1)
    data object Me : Root(2)
    data object Chats : Root(3)
    data object Dashboard : Destination
    data object Market : Destination
    data object Feed : Destination
    data object HotComments : Destination
    data object ComposeFeed : Destination
    data object Settings : Destination
    data object Skins : Destination
    data object Accounts : Destination
    data object WebAuth : Destination
    data object Plugins : Destination
    data object About : Destination
    data object NoticePreferences : Destination
    data object Notifications : Destination
    data object AccountSecurity : Destination
    data object Membership : Destination
    data object Points : Destination
    data object Bag : Destination
    data object Milestones : Destination
    data object Admin : Destination
    data object DisplayPreferences : Destination
    data class Room(val messageId: String? = null, val request: Int = 0) : Destination
    data class Private(val peer: String? = null) : Destination
    data class Article(val id: String, val commentId: String? = null) : Destination
    data class User(val username: String) : Destination
    data class Relations(val username: String, val following: Boolean) : Destination
}

internal data class NavEntry(val number: Int, val destination: Destination) {
    val key: String get() = "route:$number"
}

internal class Navigation private constructor(root: Destination.Root, pages: List<NavEntry>, private var sequence: Int) {
    constructor() : this(Destination.Home, emptyList(), Destination.Chats.entryNumber)

    var root by mutableStateOf(root)
        private set
    private var pages by mutableStateOf(pages)
    val isAtRoot get() = pages.isEmpty()
    val current: NavEntry
        get() = pages.lastOrNull() ?: NavEntry(root.entryNumber, root)

    fun show(target: Destination, preserveSource: Boolean = false): List<NavEntry> {
        val destination = if (target is Destination.Room && !target.messageId.isNullOrBlank()) {
            target.copy(request = ++sequence)
        } else target
        if (destination is Destination.Root) {
            val removed = pages
            pages = emptyList()
            root = destination
            return removed
        }
        val top = pages.lastOrNull()
        if (top != null && top.destination.routeKey() == destination.routeKey()) {
            if (top.destination != destination) pages = pages.dropLast(1) + top.copy(destination = destination)
            return emptyList()
        }
        if (!preserveSource && destination.reusableWhenOpen()) {
            val existing = pages.indexOfLast { it.destination.routeKey() == destination.routeKey() }
            if (existing >= 0) {
                val kept = pages[existing]
                val removed = pages.drop(existing + 1) + pages.take(existing).filter { it.destination.routeKey() == destination.routeKey() }
                pages = pages.take(existing).filterNot { it.destination.routeKey() == destination.routeKey() } + kept.copy(destination = destination)
                return removed
            }
        }
        val next = pages + NavEntry(++sequence, destination)
        pages = next.takeLast(MaxPages)
        return next.dropLast(pages.size)
    }

    fun finishLocation(entry: NavEntry) {
        val room = entry.destination as? Destination.Room ?: return
        if (current == entry) pages = pages.dropLast(1) + entry.copy(destination = room.copy(messageId = null))
    }

    fun pop(): NavEntry? = pages.lastOrNull()?.also { pages = pages.dropLast(1) }

    companion object {
        private const val MaxPages = 12

        val Saver = listSaver<Navigation, String>(
            save = { nav ->
                listOf(nav.root.routeKey(), nav.sequence.toString()) + nav.pages.flatMap { entry ->
                    val dest = entry.destination
                    val key = if (dest is Destination.Room && dest.messageId != null) {
                        "room:${dest.request}:${dest.messageId}"
                    } else dest.routeKey()
                    listOf(entry.number.toString(), key)
                }
            },
            restore = { saved ->
                var root = saved.firstOrNull()?.let(::decode) as? Destination.Root ?: Destination.Home
                val pages = mutableListOf<NavEntry>()
                var sequence = maxOf(saved.getOrNull(1)?.toIntOrNull() ?: 0, Destination.Chats.entryNumber)
                for (pair in saved.drop(2).chunked(2)) {
                    val id = pair.first().toIntOrNull() ?: continue
                    val dest = pair.getOrNull(1)?.let(::decode) ?: continue
                    sequence = maxOf(sequence, id)
                    if (dest is Destination.Root) {
                        root = dest
                        pages.clear()
                    } else {
                        pages.add(NavEntry(id, dest))
                    }
                }
                Navigation(root, pages, sequence)
            },
        )

        private fun decode(key: String): Destination? = when (key.substringBefore(':')) {
            "home" -> Destination.Home
            "articles" -> Destination.Articles
            "me" -> Destination.Me
            "dashboard" -> Destination.Dashboard
            "market" -> Destination.Market
            "feed" -> Destination.Feed
            "hotComments" -> Destination.HotComments
            "compose" -> Destination.ComposeFeed
            "settings" -> Destination.Settings
            "skins" -> Destination.Skins
            "accounts" -> Destination.Accounts
            "webAuth" -> Destination.WebAuth
            "plugins" -> Destination.Plugins
            "about" -> Destination.About
            "noticePrefs" -> Destination.NoticePreferences
            "notifications" -> Destination.Notifications
            "membership" -> Destination.Membership
            "points" -> Destination.Points
            "bag" -> Destination.Bag
            "accountSecurity" -> Destination.AccountSecurity
            "milestones" -> Destination.Milestones
            "admin" -> Destination.Admin
            "displayPreferences" -> Destination.DisplayPreferences
            "chats" -> Destination.Chats
            "room" -> {
                val parts = key.split(':', limit = 3)
                val request = parts.getOrNull(1)?.toIntOrNull()
                if (request != null && parts.size == 3) Destination.Room(parts[2], request) else Destination.Room()
            }
            "private" -> Destination.Private(key.substringAfter(':', "").ifBlank { null })
            "article" -> {
                val parts = key.split(':', limit = 3)
                parts.getOrNull(1)?.takeIf(String::isNotBlank)?.let { Destination.Article(it, parts.getOrNull(2)?.takeIf(String::isNotBlank)) }
            }
            "user" -> key.substringAfter(':', "").takeIf { it.isNotBlank() }?.let(Destination::User)
            "relations" -> {
                val parts = key.split(':', limit = 3)
                if (parts.size == 3 && parts[1].isNotBlank()) Destination.Relations(parts[1], parts[2] == "1") else null
            }
            else -> null
        }
    }
}

private fun Destination.reusableWhenOpen() = this is Destination.Room || this is Destination.Private

private fun Destination.routeKey(): String = when (this) {
    Destination.Home -> "home"
    Destination.Articles -> "articles"
    Destination.Me -> "me"
    Destination.Dashboard -> "dashboard"
    Destination.Market -> "market"
    Destination.Feed -> "feed"
    Destination.HotComments -> "hotComments"
    Destination.ComposeFeed -> "compose"
    Destination.Settings -> "settings"
    Destination.Skins -> "skins"
    Destination.Accounts -> "accounts"
    Destination.WebAuth -> "webAuth"
    Destination.Plugins -> "plugins"
    Destination.About -> "about"
    Destination.NoticePreferences -> "noticePrefs"
    Destination.Notifications -> "notifications"
    Destination.AccountSecurity -> "accountSecurity"
    Destination.Membership -> "membership"
    Destination.Points -> "points"
    Destination.Bag -> "bag"
    Destination.Milestones -> "milestones"
    Destination.Admin -> "admin"
    Destination.DisplayPreferences -> "displayPreferences"
    Destination.Chats -> "chats"
    is Destination.Room -> "room"
    is Destination.Private -> "private:${peer.orEmpty()}"
    is Destination.Article -> if (commentId == null) "article:$id" else "article:$id:$commentId"
    is Destination.User -> "user:$username"
    is Destination.Relations -> "relations:$username:${if (following) 1 else 0}"
}

internal class RouteBack {
    private val actions = linkedMapOf<Any, () -> Unit>()

    fun put(key: Any, action: () -> Unit) { actions[key] = action }
    fun remove(key: Any) { actions.remove(key) }
    fun consume(): Boolean {
        val action = actions.values.lastOrNull() ?: return false
        action()
        return true
    }
}

internal val LocalRouteBack = staticCompositionLocalOf<RouteBack?> { null }

@Composable
internal fun RouteBackEffect(enabled: Boolean, onBack: () -> Unit) {
    val scope = LocalRouteBack.current
    val action by rememberUpdatedState(onBack)
    DisposableEffect(scope, enabled) {
        val key = Any()
        if (enabled) scope?.put(key) { action() }
        onDispose { scope?.remove(key) }
    }
}

