package dev.fishpi.mobile.compat.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import dev.fishpi.mobile.compat.content.ReportDialog
import dev.fishpi.mobile.compat.routes.LegacyRouteBindings
import dev.fishpi.mobile.data.AdminAccount
import dev.fishpi.mobile.data.PreferencesAccount
import dev.fishpi.mobile.feature.profile.*
import dev.fishpi.mobile.ui.components.FishPiAvatar
import dev.fishpi.mobile.ui.content.EmojiLibrary
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.me.*
import dev.fishpi.mobile.ui.nav.Destination
import dev.fishpi.mobile.ui.shell.HomeLayout
import dev.fishpi.mobile.ui.shell.LocalHomeLayout

@Composable
internal fun MeRoute(bindings: LegacyRouteBindings, layout: HomeLayout, active: Boolean, onNavigate: (Destination) -> Unit, onOpenArticle: (String, String?) -> Unit, onRootChromeVisible: (Boolean) -> Unit) {
    ProfileSurface(bindings, null, layout, active, onNavigate, onOpenArticle, onRootChromeVisible, null)
}

@Composable
internal fun UserRoute(bindings: LegacyRouteBindings, username: String, active: Boolean, onBack: () -> Unit, onNavigate: (Destination) -> Unit, onOpenArticle: (String, String?) -> Unit) {
    ProfileSurface(bindings, username.trim(), LocalHomeLayout.current, active, onNavigate, onOpenArticle, {}, onBack)
}

@Composable
private fun ProfileSurface(b: LegacyRouteBindings, target: String?, layout: HomeLayout, active: Boolean, navigate: (Destination) -> Unit, article: (String, String?) -> Unit, onChrome: (Boolean) -> Unit, onBack: (() -> Unit)?) {
    val session = b.session
    key(session.handle, session.user.userId, target) {
        val controller = remember { ProfileController(session, target) }
        val adminAccount = remember(session.handle) { AdminAccount(session.handle) }
        var canAdmin by remember(session.handle, target) { mutableStateOf(false) }
        LaunchedEffect(session.handle, target) {
            if (target == null) {
                canAdmin = runCatching { adminAccount.capabilities().canEnterConsole }.getOrDefault(false)
            }
        }
        val state by controller.state.collectAsState()
        var selfCardBg by remember(session.handle) { mutableStateOf("") }
        LaunchedEffect(session.handle, target) {
            if (target == null) {
                selfCardBg = runCatching { PreferencesAccount(session.handle).cardBackground() }.getOrDefault("")
            }
        }
        val send = controller::dispatch
        val navigateNow by rememberUpdatedState(navigate)
        val articleNow by rememberUpdatedState(article)
        val chrome by rememberUpdatedState(onChrome)
        var page by rememberSaveable(target) { mutableStateOf("") }
        var expanded by rememberSaveable(target) { mutableStateOf(false) }
        var reportUser by remember { mutableStateOf<String?>(null) }
        val list = rememberLazyListState()
        val close = { page = "" }
        LaunchedEffect(active) { if (active && target?.isBlank() != true) controller.refresh() }
        DisposableEffect(controller) { onDispose { controller.close(); chrome(true) } }
        SideEffect { chrome(page.isEmpty() && !state.transferOpen) }
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            if (target != null && (target.isBlank() || state.loading && state.user == null)) {
                Column(Modifier.fillMaxSize()) {
                    KitTopBar("用户资料", onBack)
                    if (target.isBlank()) {
                        Box(Modifier.weight(1f).fillMaxWidth().padding(Kit.sizes.page)) {
                            Text("未提供用户名", style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
                        }
                    } else {
                        Box(Modifier.weight(1f).fillMaxWidth()) { KitSkeletonList(rows = 3) }
                    }
                }
                return@Box
            }
            val self = target == null
            val u = state.user
            val ownUser = u != null && u.id == session.user.userId
            when (page) {
                "Career" -> if (self) CareerPage(rememberCareer(session.handle), active, close)
                "Posts", "Moments" -> {
                    BackHandler(active, close)
                    ProfileContent(state, page == "Posts", close, send, articleNow, { navigateNow(Destination.User(it)) })
                }
                else -> if (!self) {
                    PeerProfile(state, target.orEmpty(), session.handle, ownUser, layout, onBack ?: close, expanded, { expanded = !expanded }, { page = it }, send, navigateNow, list, onReport = { reportUser = state.user?.id })
                } else if (u == null) {
                    Column(Modifier.fillMaxSize()) {
                        KitTopBar("我的", actions = {
                            KitIconAction(KitIcons.Settings, "设置", { navigateNow(Destination.Settings) })
                            dev.fishpi.mobile.ui.shell.NoticeAction(b.noticeUnread, { navigateNow(Destination.Notifications) })
                        })
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            KitPageCrossfade(state.loading, "正在读取资料") {
                                Column(Modifier.fillMaxWidth().padding(Kit.sizes.page)) {
                                    KitEmpty("资料未能加载", state.summaryError, "重试", controller::refresh)
                                    KitTextAction("转账与待核对回执", { send(ProfileAction.OpenTransfer) })
                                }
                            }
                        }
                    }
                } else {
                    val moreMedals: (() -> Unit)? = if (state.medals.next != null) { { send(ProfileAction.MoreMedals) } } else null
                    MePage(MeIdentity(u.displayName, u.name, u.role, u.intro, u.city.takeIf(String::isNotBlank).orEmpty(), u.points, state.followingCount, state.followersCount, u.number, u.onlineMinutes, u.latestLoginTime, u.homepage, u.isAdmin, u.cardBg.ifBlank { selfCardBg }), list, b.noticeUnread, { navigateNow(Destination.Notifications) }, { action -> when (action) {
                        MeAction.Market -> navigateNow(Destination.Market)
                        MeAction.Settings -> navigateNow(Destination.Settings)
                        MeAction.DisplayPreferences -> navigateNow(Destination.DisplayPreferences)
                        MeAction.Membership -> navigateNow(Destination.Membership)
                        MeAction.Bag -> navigateNow(Destination.Bag)
                        MeAction.Admin -> navigateNow(Destination.Admin)
                        MeAction.Transfer -> send(ProfileAction.OpenTransfer)
                        else -> page = action.name
                    } }, { navigateNow(Destination.Points) }, { navigateNow(Destination.Relations(u.name, true)) }, { navigateNow(Destination.Relations(u.name, false)) }, state.summaryError, controller::refresh, state.medals.rows, remember(session.handle, u.id, u.name) { ProfileMedalImages(session.handle, u) }, state.medals.loading, state.medals.error, expanded, { expanded = !expanded }, moreMedals, { FishPiAvatar(u.avatar, u.displayName, "头像", size = 76.dp) }, true, admin = canAdmin)
                }
            }
            if (self && page == "Emoji") EmojiLibrary(session.handle, close)
            if (state.transferOpen) {
                val context = LocalContext.current.applicationContext
                val review = remember(controller) { TransferReview(context, session, if (self) null else u) }
                PointTransferDialog(review, { send(ProfileAction.DismissTransfer) }, controller::refresh)
            }
            reportUser?.let { id -> ReportDialog(session.handle, targetType = 2, targetId = id, targetTitle = "用户", onDismiss = { reportUser = null }) }
        }
    }
}
