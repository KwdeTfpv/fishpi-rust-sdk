package dev.fishpi.mobile.apphost

import dev.fishpi.mobile.ui.kit.KitSurface
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.AccountNative
import dev.fishpi.mobile.data.account.accountData
import dev.fishpi.mobile.data.account.accountWebsiteCookies
import dev.fishpi.mobile.data.account.accountWebsiteRefresh
import dev.fishpi.mobile.platform.WebCookie
import dev.fishpi.mobile.platform.WebsiteAuthBridge
import dev.fishpi.mobile.platform.WebsiteCookies
import dev.fishpi.mobile.platform.WebsiteLogoutOutcome
import dev.fishpi.mobile.platform.WebsiteRefreshOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import android.app.Activity
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import dev.fishpi.mobile.compat.routes.LegacyArticleListHost
import dev.fishpi.mobile.compat.routes.LegacyArticleList
import dev.fishpi.mobile.compat.routes.legacySelectRecentArticles
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.FishPiApplication
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.ui.FloatingBottomBarClearance
import dev.fishpi.mobile.ui.LocalBottomBarClearance
import dev.fishpi.mobile.compat.routes.LegacyHomeSnapshot
import dev.fishpi.mobile.ui.plugins.PluginDocumentHost
import kotlinx.coroutines.launch
import dev.fishpi.mobile.compat.routes.LegacyPrivateChatHost
import dev.fishpi.mobile.compat.routes.LocalPrivateOwner
import dev.fishpi.mobile.compat.routes.LegacyRouteBindings
import dev.fishpi.mobile.compat.routes.LegacySurface
import dev.fishpi.mobile.data.account.StoredAccount
import dev.fishpi.mobile.data.SessionStore
import dev.fishpi.mobile.domain.feed.FeedController
import dev.fishpi.mobile.feature.chat.ChatController
import dev.fishpi.mobile.feature.chat.ChatRealtimeRouteLifecycle
import dev.fishpi.mobile.feature.chat.model.ChatConnectionStatus
import dev.fishpi.mobile.ui.shell.ChatTab
import dev.fishpi.mobile.ui.shell.HomeChat
import dev.fishpi.mobile.feature.home.HomeAction
import dev.fishpi.mobile.feature.home.HomeController
import dev.fishpi.mobile.feature.home.HomeEffect
import dev.fishpi.mobile.realtime.PendingRealtimeNavigation
import dev.fishpi.mobile.realtime.RealtimeNavTarget
import dev.fishpi.mobile.ui.feed.FeedComposerRoute
import dev.fishpi.mobile.ui.feed.FeedHomeSection
import dev.fishpi.mobile.ui.feed.FeedTimelineRoute
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitTheme
import dev.fishpi.mobile.ui.kit.rememberReducedMotion
import dev.fishpi.mobile.ui.nav.Destination
import dev.fishpi.mobile.ui.nav.Navigation
import dev.fishpi.mobile.ui.shell.HomePage
import dev.fishpi.mobile.ui.shell.RootBar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import dev.fishpi.mobile.shared.message.toPlainSummary

@Composable
internal fun AccountHost(
    session: AppSession,
    store: SessionStore,
    appearance: AppearanceHost,
    accounts: List<StoredAccount>,
    busy: Boolean,
    onSwitchAccount: (StoredAccount) -> Unit,
    onAddAccount: () -> Unit,
    onLogout: () -> Unit,
    auth: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val application = context.applicationContext
    val plugins = remember(application) { dev.fishpi.mobile.plugin.PluginManager.init(application) }
    var bound by remember(plugins, session.handle) { mutableStateOf(false) }
    DisposableEffect(plugins, session.handle) {
        plugins.bindAccount(session.handle, session.slotId)
        bound = true
        onDispose { plugins.unbindAccount(session.handle) }
    }
    if (!bound) return
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val states = rememberSaveableStateHolder()
    val nav = rememberSaveable(saver = Navigation.Saver) { Navigation() }
    val entry = nav.current
    val visible = auth == null
    val layout = appearance.layouts.layout
    var rootChrome by remember(entry.key) { mutableStateOf(true) }
    val notice = remember(session.handle) { dev.fishpi.mobile.domain.notice.NoticeController(session.handle) }
    val noticeState by notice.state.collectAsStateWithLifecycle()
    val noticeUnread = noticeState.unread
    DisposableEffect(notice) { onDispose { notice.close() } }
    DisposableEffect(session.handle) {
        val handle = session.handle
        val refresh = {
            try {
                val refreshed = accountWebsiteRefresh(handle)
                val cookies = refreshed.cookies
                    .filterNot { it.name == "fp_v3_refresh" }
                    .map { WebCookie(it.name, it.value, it.path, it.secure) }
                WebsiteCookies.current = cookies
                WebsiteRefreshOutcome.Success(refreshed.accessToken, cookies)
            } catch (failure: AccountFailure) {
                if (failure.status == 401 || failure.kind == "expired" || failure.code == "unauthorized" || failure.code == "invalid_grant" || failure.code == "invalid_token") {
                    WebsiteRefreshOutcome.Unauthorized
                } else {
                    WebsiteRefreshOutcome.Unavailable
                }
            } catch (_: RuntimeException) {
                WebsiteRefreshOutcome.Unavailable
            }
        }
        val logout = {
            try {
                accountData(AccountNative.logout(handle))
                WebsiteCookies.current = emptyList()
                WebsiteLogoutOutcome.Done
            } catch (failure: AccountFailure) {
                if (failure.sessionRetained == false || failure.kind == "expired") {
                    WebsiteCookies.current = emptyList()
                    WebsiteLogoutOutcome.Done
                } else {
                    WebsiteLogoutOutcome.Unavailable
                }
            } catch (_: RuntimeException) {
                WebsiteLogoutOutcome.Unavailable
            }
        }
        WebsiteAuthBridge.refresh = refresh
        WebsiteAuthBridge.logout = logout
        onDispose {
            if (WebsiteAuthBridge.refresh === refresh) WebsiteAuthBridge.refresh = null
            if (WebsiteAuthBridge.logout === logout) WebsiteAuthBridge.logout = null
            WebsiteCookies.current = emptyList()
        }
    }
    LaunchedEffect(session.handle) {
        WebsiteCookies.current = withContext(Dispatchers.IO) {
            runCatching { accountWebsiteCookies(session.handle) }
                .getOrDefault(emptyList())
                .filterNot { it.name == "fp_v3_refresh" }
                .map { WebCookie(it.name, it.value, it.path, it.secure) }
        }
    }
    var privateUnread by remember { mutableStateOf(0L) }
    var filters by remember { mutableStateOf(store.getChatFilters()) }
    var lastBackAt by remember { mutableStateOf<Long?>(null) }
    var foreground by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    val roomVisible = visible && foreground && entry.destination is Destination.Room
    val latestRoomVisibility by rememberUpdatedState(roomVisible)
    val homeScope = remember(session.handle) { CoroutineScope(scope.coroutineContext + SupervisorJob()) }
    val home = remember(homeScope) { HomeController(application, session.handle, session.user.displayName, 0L, scope = homeScope) }
    val feed = remember(session.handle) { FeedController(application, session.handle, session.user.userName) }
    val chat = remember(session.handle) {
        ChatController(application, session.handle, session.user.userId, session.user.userName, session.user.userAvatarUrl, session.user.canRevokeOthers, session.user.userNickname)
    }
    val chatState by chat.state.collectAsStateWithLifecycle()
    val chatMessages by chat.legacyMessages.collectAsStateWithLifecycle()
    val chatLine = chatMessages.lastOrNull()?.let(::chatPreview).orEmpty()
    val articles = remember { mutableMapOf<Int, String>() }
    fun evict(removed: List<dev.fishpi.mobile.ui.nav.NavEntry>) = removed.forEach { old ->
        states.removeState(old.key)
        articles.remove(old.number)
    }
    fun move(destination: Destination, preserveSource: Boolean) {
        lastBackAt = null
        focus.clearFocus(force = true)
        keyboard?.hide()
        evict(nav.show(destination, preserveSource))
    }
    fun move(destination: Destination) = move(destination, preserveSource = false)
    fun back() {
        val popped = nav.pop()
        if (popped != null) {
            evict(listOf(popped))
            lastBackAt = null
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (lastBackAt?.let { now - it < 1_800L } == true) {
            lastBackAt = null
            (context as? Activity)?.finish()
        } else {
            lastBackAt = now
            FishPiNotifier.show("再按一次退出摸鱼派")
        }
    }
    fun openArticle(id: String, title: String?) {
        if (id.isBlank()) return
        move(Destination.Article(id))
        if (!title.isNullOrBlank()) articles[nav.current.number] = title
    }
    val moveLatest by rememberUpdatedState<(Destination) -> Unit>(::move)
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            foreground = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (!foreground) {
                lastBackAt = null
                focus.clearFocus(force = true)
                keyboard?.hide()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    DisposableEffect(home, feed, chat) {
        onDispose {
            home.close()
            homeScope.cancel()
            feed.close()
            chat.close()
        }
    }
    LaunchedEffect(home) {
        home.dispatch(HomeAction.Initialize)
        home.effects.collect { effect ->
            when (effect) {
                is HomeEffect.ShowMessage -> FishPiNotifier.success(effect.message)
                is HomeEffect.ShowError -> FishPiNotifier.error(effect.message)
                else -> Unit
            }
        }
    }
    LaunchedEffect(home, entry.destination, foreground, visible) {
        home.setActive(foreground && visible && (entry.destination == Destination.Home || entry.destination == Destination.Dashboard))
    }
    LaunchedEffect(feed, visible, foreground, entry.destination) {
        feed.setActive(visible && foreground && (entry.destination == Destination.Home || entry.destination == Destination.Feed))
    }
    LaunchedEffect(home, noticeUnread) { home.dispatch(HomeAction.UpdateNoticeUnread(noticeUnread)) }
    LaunchedEffect(notice, foreground, visible, entry.destination) { notice.setVisible(foreground && visible, entry.destination == Destination.Notifications) }
    LaunchedEffect(visible, foreground) {
        if (visible && foreground) PendingRealtimeNavigation.requests.collect { request ->
            val delivery = request?.let { PendingRealtimeNavigation.take(it, session.user.userName) } ?: return@collect
            delivery.warning?.let { FishPiNotifier.show(it) }
            val target = delivery.target
            val destination = when (target) {
                is RealtimeNavTarget.ChatRoom -> Destination.Room(target.messageId, if (target.messageId != null) SystemClock.elapsedRealtime().toInt() else 0)
                is RealtimeNavTarget.PrivateChat -> Destination.Private(target.peer)
                is RealtimeNavTarget.Article -> Destination.Article(target.articleId)
                RealtimeNavTarget.Notice -> Destination.Notifications
            }
            if (target is RealtimeNavTarget.ChatRoom) target.messageId?.let(chat::locateMessage)
            moveLatest(destination)
        }
    }
    var locatedRequest by remember(chat) { mutableStateOf<Pair<Int, Destination.Room>?>(null) }
    LaunchedEffect(chat, entry, roomVisible) {
        if (!roomVisible) return@LaunchedEffect
        val room = entry.destination as? Destination.Room ?: return@LaunchedEffect
        val target = room.messageId?.takeIf(String::isNotBlank)
        if (target == null) {
            chat.resumeLatest()
            return@LaunchedEffect
        }
        val request = entry.number to room
        if (locatedRequest == request) return@LaunchedEffect
        locatedRequest = request
        chat.locateMessage(target)
    }
    DisposableEffect(application, roomVisible) {
        val dispatcher = (application as? FishPiApplication)?.notificationDispatcher
        dispatcher?.chatRoomVisible = roomVisible
        onDispose { dispatcher?.chatRoomVisible = false }
    }
    var presenceOn by remember(chat) { mutableStateOf(false) }
    LaunchedEffect(chat, visible, foreground, roomVisible) {
        if (roomVisible) presenceOn = true
        if (!visible || !foreground) presenceOn = false
        chat.setPresence(presenceOn)
    }
    LaunchedEffect(chat, roomVisible) { chat.setPollingActive(roomVisible) }
    ChatRealtimeRouteLifecycle(chat, roomVisible, filters, { latestRoomVisibility }, { chat.state.value.shouldFollowBottom })
    LegacyArticleListHost(session) {
    LegacyPrivateChatHost(session, foreground && visible, onPrivateUnreadChange = { privateUnread = it }) {
        if (auth != null) {
            auth()
        } else {
            val backdrop = if (entry.destination is Destination.Room) SceneBackdrop.Room else SceneBackdrop.Global
            SceneHost(appearance, backdrop) {
                UpdateHost(store) { checkUpdate ->
                    LegacySurface(
                        owner = entry.key,
                        onBack = ::back,
                        onOpenUser = { move(Destination.User(it)) },
                        onOpenArticle = { openArticle(it, null) },
                        onLocateRoomMessage = { move(Destination.Room(it, SystemClock.elapsedRealtime().toInt()), preserveSource = true) },
                    ) { layeredBack ->
                        val bindings = LegacyRouteBindings(
                            session, chat, filters,
                            { filters = it; store.saveChatFilters(it) },
                            noticeUnread, privateUnread, accounts,
                            appearance.options, appearance.key, appearance::select, appearance::saveFromMarket,
                            appearance::installed, checkUpdate,
                            onSwitchAccount, onAddAccount, onLogout,
                        )
                        val selectRecent = legacySelectRecentArticles()
                        val showingRootBar = nav.isAtRoot && rootChrome
                        val reducedMotion = rememberReducedMotion()
                        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                            Box(
                                Modifier.fillMaxSize().then(
                                    when {
                                        showingRootBar -> Modifier
                                        entry.destination is Destination.Room || entry.destination is Destination.Private -> Modifier
                                        else -> Modifier.navigationBarsPadding()
                                    },
                                ),
                            ) {
                                CompositionLocalProvider(
                                    LocalBottomBarClearance provides if (showingRootBar) FloatingBottomBarClearance else 0.dp,
                                ) {
                                states.SaveableStateProvider(entry.key) {
                                    val openFeed = { move(Destination.Feed) }
                                    val compose = { move(Destination.ComposeFeed) }
                                    val openUser: (String) -> Unit = { move(Destination.User(it)) }
                                    val notices = { move(Destination.Notifications) }
                                    val articleIndex = entry.number
                                    AnimatedContent(
                                        targetState = entry.destination,
                                        transitionSpec = {
                                            if (reducedMotion || initialState::class == targetState::class) {
                                                EnterTransition.None togetherWith ExitTransition.None
                                            } else {
                                                (fadeIn(tween(180)) + slideInHorizontally(tween(220)) { it / 14 }) togetherWith fadeOut(tween(120))
                                            }
                                        },
                                        label = "screen",
                                    ) { destination ->
                                    when (destination) {
                                        Destination.Home -> HomePage(
                                            state = LegacyHomeSnapshot(home, foreground), layout, noticeUnread,
                                            chat = HomeChat(
                                                node = chatState.connection.nodeName,
                                                topic = chatState.connection.topic,
                                                preview = chatLine,
                                                online = chatState.connection.onlineCount,
                                                connected = chatState.connection.status == ChatConnectionStatus.Connected,
                                                unread = chatState.unreadNewMessages.toLong(),
                                                privateUnread = privateUnread,
                                            ),
                                            onNotices = notices, onPublish = compose,
                                            onOpenDashboard = { move(Destination.Dashboard) },
                                            onAdjustHours = {
                                                home.dispatch(HomeAction.OpenWorkSettings)
                                                move(Destination.Dashboard)
                                            },
                                            onOpenMarket = { move(Destination.Market) },
                                            onOpenPosts = { move(Destination.Articles) },
                                            onOpenHot = { selectRecent(); move(Destination.Articles) },
                                            onOpenRoom = { move(Destination.Room()) },
                                            onOpenPrivate = { move(Destination.Private()) },
                                            onOpenArticle = { openArticle(it, null) },
                                            feed = { FeedHomeSection(feed, openFeed, openUser) },
                                        )
                                        Destination.Chats -> {
                                            val owner = LocalPrivateOwner.current
                                            val inbox by owner.inbox.state.collectAsState()
                                            ChatTab(
                                                chat = HomeChat(
                                                    node = chatState.connection.nodeName,
                                                    topic = chatState.connection.topic,
                                                    preview = chatLine,
                                                    online = chatState.connection.onlineCount,
                                                    connected = chatState.connection.status == ChatConnectionStatus.Connected,
                                                    unread = chatState.unreadNewMessages.toLong(),
                                                    privateUnread = privateUnread,
                                                ),
                                                inbox = inbox,
                                                noticeUnread = noticeUnread,
                                                onNotices = notices,
                                                onRoom = { move(Destination.Room()) },
                                                onOpenPeer = { move(Destination.Private(it)) },
                                                onRefresh = owner.inbox::refresh,
                                            )
                                        }
                                        Destination.Feed -> FeedTimelineRoute(feed, layeredBack, compose, openUser)
                                        Destination.ComposeFeed -> FeedComposerRoute(feed, ::back, ::back)
                                        Destination.Articles -> Box(Modifier.fillMaxSize().statusBarsPadding()) {
                                            LegacyArticleList(
                                                active = foreground,
                                                onOpenArticle = ::openArticle,
                                                onRootChromeVisible = { rootChrome = it },
                                                onNotice = notices,
                                                layout = layout,
                                                noticeUnread = noticeUnread,
                                            )
                                        }
                                        Destination.Notifications -> dev.fishpi.mobile.ui.notice.NoticeCenterRoute(notice, layeredBack, { move(Destination.NoticePreferences) }, { move(Destination.Room(it)) }, { openArticle(it, null) }, { move(Destination.User(it)) }, { move(Destination.Points) })
                                        Destination.NoticePreferences -> dev.fishpi.mobile.ui.notice.NoticePreferencesRoute(layeredBack)
                                        Destination.Me -> dev.fishpi.mobile.compat.profile.MeRoute(bindings, layout, foreground, ::move, ::openArticle) { rootChrome = it }
                                        is Destination.User -> dev.fishpi.mobile.compat.profile.UserRoute(bindings, destination.username, foreground, ::back, ::move, ::openArticle)
                                        is Destination.Relations -> dev.fishpi.mobile.ui.profile.RelationsRoute(session.handle, destination.username, destination.following, ::back, layout) { move(Destination.User(it)) }
                                        is Destination.Article -> dev.fishpi.mobile.compat.article.ArticleReaderRoute(session, destination.id, articles[articleIndex], foreground, openUser, ::back, layout)
                                        Destination.Dashboard -> dev.fishpi.mobile.compat.routes.DashboardRoute(home, foreground, layeredBack, ::move) { openArticle(it, null) }
                                        Destination.Market -> dev.fishpi.mobile.compat.market.MarketRoute(bindings, { move(Destination.Plugins) }, ::back)
                                        Destination.Skins -> dev.fishpi.mobile.compat.skins.SkinLibraryRoute(appearance, ::back) { move(Destination.Market) }
                                        Destination.Settings -> dev.fishpi.mobile.compat.preferences.SettingsRoute(bindings, ::back, ::move)
                                        Destination.About -> dev.fishpi.mobile.compat.preferences.AboutRoute(bindings, ::back, ::move)
                                        Destination.Accounts -> dev.fishpi.mobile.ui.auth.AccountRoute(::back)
                                        Destination.WebAuth -> dev.fishpi.mobile.ui.auth.WebAuthorizationRoute(::back)
                                        Destination.Plugins -> dev.fishpi.mobile.compat.plugins.PluginLibraryRoute(session.handle, ::back)
                                        Destination.AccountSecurity -> dev.fishpi.mobile.ui.security.AccountSecurityRoute(session.handle, ::back)
                                        Destination.Membership -> dev.fishpi.mobile.ui.member.MembershipRoute(session.handle, ::back)
                                        Destination.Points -> dev.fishpi.mobile.ui.points.PointsRoute(session.handle, ::back)
                                        Destination.Bag -> dev.fishpi.mobile.ui.bag.BagRoute(session.handle, ::back)
                                        Destination.Milestones -> dev.fishpi.mobile.ui.milestone.MilestoneRoute(session.handle, ::back, openUser)
                                        Destination.Admin -> dev.fishpi.mobile.ui.admin.AdminRoute(session.handle, ::back)
                                        Destination.DisplayPreferences -> dev.fishpi.mobile.ui.preferences.DisplayPreferencesRoute(session.handle, ::back)
                                        is Destination.Private -> dev.fishpi.mobile.compat.routes.LegacyPrivateRoute(destination.peer, session, foreground, { move(Destination.Private(it)) }, openUser, ::back)
                                        is Destination.Room -> dev.fishpi.mobile.compat.room.LegacyRoomRoute(filters, bindings.onSaveChatFilters, foreground, chat, privateUnread, noticeUnread, { move(Destination.Private()) }, notices, openUser, ::back)
                                    }
                                    }
                                }
                                }
                            }
                            if (showingRootBar) Box(Modifier.align(Alignment.BottomCenter)) {
                                RootBar(entry.destination, ::move)
                            }
                        }
                        PluginDocumentHost(session.user.userId.ifBlank { session.user.userName }, { move(Destination.User(it)) }, { openArticle(it, null) })
                        if (busy) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            KitSurface(shape = androidx.compose.material3.MaterialTheme.shapes.large, color = Kit.colors.surface) {
                                dev.fishpi.mobile.ui.kit.KitBrandLoading("正在读取账号", modifier = Modifier.padding(dev.fishpi.mobile.ui.kit.KitSpacing.lg))
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

private fun chatPreview(message: dev.fishpi.mobile.data.ChatRoomMessage): String {
    val body = message.content.toPlainSummary(fromHtml = true)
    if (body.isBlank()) return ""
    val name = message.userNickname.ifBlank { message.userName }
    return if (name.isBlank()) body else "$name：$body"
}
