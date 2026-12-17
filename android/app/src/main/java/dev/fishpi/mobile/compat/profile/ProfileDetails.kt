package dev.fishpi.mobile.compat.profile

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fishpi.mobile.compat.feed.FeedRichContent
import dev.fishpi.mobile.data.MemberPost
import dev.fishpi.mobile.data.MoonRow
import dev.fishpi.mobile.feature.profile.ProfileAction
import dev.fishpi.mobile.feature.profile.ProfileMedalImages
import dev.fishpi.mobile.feature.profile.ProfileState
import dev.fishpi.mobile.ui.components.FishPiAsyncImage
import dev.fishpi.mobile.ui.components.FishPiAvatar
import dev.fishpi.mobile.ui.components.FishPiRoleBadge
import dev.fishpi.mobile.ui.components.ProfileHero
import dev.fishpi.mobile.ui.components.ProfileOverlayBar
import dev.fishpi.mobile.ui.components.ProfileStatBar
import dev.fishpi.mobile.ui.components.ProfileStatCell
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.me.MedalWall
import dev.fishpi.mobile.ui.nav.Destination
import dev.fishpi.mobile.ui.shell.HomeLayout
import java.text.DateFormat
import java.util.Date




@Composable
internal fun ProfileContent(state: ProfileState, posts: Boolean, close: () -> Unit, send: (ProfileAction) -> Unit, article: (String, String?) -> Unit, user: (String) -> Unit) {
    val page = if (posts) state.posts else state.moons
    val more = if (posts) ProfileAction.MorePosts else ProfileAction.MoreMoons
    val postsList = remember { LazyListState() }
    val moonsList = remember { LazyListState() }
    LaunchedEffect(posts, state.user) {
        if (state.user != null && page.next == 1 && page.error == null) send(more)
    }
    Column(Modifier.fillMaxSize()) {
        KitTopBar(if (posts) "我的帖子" else "我的清风明月", close)
        KitHairline()
        key(posts) {
            LazyColumn(
                state = if (posts) postsList else moonsList,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = Kit.sizes.page, end = Kit.sizes.page, top = KitSpacing.md, bottom = 96.dp),
            ) {
                if (posts) items(state.posts.rows, key = { it.id }) { a -> PostContentRow(a) { article(a.id, a.title) } } else items(state.moons.rows, key = { it.id }) { m -> MoonContentRow(m, user) }
                item { when {
                    page.loading || state.loading -> KitSkeletonList(rows = 2, modifier = Modifier.padding(vertical = Kit.sizes.item))
                    page.denied -> KitEmpty("内容不可见", "对方设置了隐私权限，只能查看公开资料。")
                    page.error != null -> KitEmpty("内容未能完整加载", page.error, "重试", { send(ProfileAction.Refresh) })
                    page.rows.isEmpty() -> KitEmpty(if (posts) "暂无帖子" else "暂无清风明月")
                    page.next != null -> KitTextAction(if (posts) "加载更多帖子" else "加载更多动态", { send(more) }, modifier = Modifier.padding(top = Kit.sizes.item))
                } }
            }
        }
    }
}

@Composable
private fun PostContentRow(a: MemberPost, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = "阅读帖子", onClick = onOpen)
                .padding(vertical = KitSpacing.md),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (a.stick || a.perfect || a.anonymous) Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                if (a.stick) KitBadge("置顶")
                if (a.perfect) Icon(KitIcons.StarOutline, "精选", tint = Kit.colors.accent, modifier = Modifier.size(16.dp))
                if (a.anonymous) KitBadge("匿名")
            }
            Text(a.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (a.preview.isNotBlank()) Text(a.preview, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(memberTime(a.createdAt), a.tags, "${a.comments} 回复", "${a.viewCount} 浏览").filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        KitHairline()
    }
}

@Composable
private fun MoonContentRow(m: MoonRow, user: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(vertical = KitSpacing.md)) {
            Text(listOf(m.nickname.ifBlank { m.author }, memberTime(m.createdAt)).filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(KitSpacing.xs))
            if (m.html.isNotBlank()) FeedRichContent(m.html, user) else Text(m.source, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
        }
        KitHairline()
    }
}


@Composable
private fun SectionHeader(title: String, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(top = KitSpacing.xl, bottom = KitSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            trailing()
        }
    }
}

@Composable
private fun ContentLinkRow(icon: ImageVector, label: String, showDivider: Boolean = true, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        ) {
            Icon(icon, "", tint = Kit.colors.muted, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(KitIcons.KeyboardArrowRight, "", tint = Kit.colors.muted, modifier = Modifier.size(16.dp))
        }
        if (showDivider) KitHairline()
    }
}

@Composable
internal fun PeerProfile(state: ProfileState, target: String, handle: Long, own: Boolean, layout: HomeLayout, back: () -> Unit, expanded: Boolean, toggle: () -> Unit, open: (String) -> Unit, send: (ProfileAction) -> Unit, navigate: (Destination) -> Unit, list: LazyListState, onReport: () -> Unit = {}) {
    val u = state.user
    val medals = remember(state.medals.rows) { state.medals.rows.filter { it.displayed != false } }
    val images = remember(handle, u?.id, u?.name) { ProfileMedalImages(handle, u) }
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 8 } }
    val barAlpha by animateFloatAsState(if (scrolled) 1f else 0f, tween(180), label = "profileBar")
    val barColor = Kit.colors.surface.copy(alpha = barAlpha)
    val barContent = if (barAlpha > 0.55f) Kit.colors.text else Color.White
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            if (state.error != null && u == null) item { KitEmpty("资料未能完整加载", state.error, "重试", { send(ProfileAction.Refresh) }) }
            if (u == null) {
                if (state.error == null) item { Box(Modifier.fillMaxWidth().padding(top = KitSpacing.xl).height(220.dp)) { KitSkeletonList(rows = 3) } }
                return@LazyColumn
            }
            item {
                val context = LocalContext.current
                Column(Modifier.fillMaxWidth()) {
                    ProfileHero(
                        backdrop = u.cardBg,
                        height = when (layout) {
                            HomeLayout.A -> 200.dp
                            HomeLayout.B -> 192.dp
                            HomeLayout.C -> 212.dp
                        },
                        avatar = { FishPiAvatar(u.avatar, u.displayName, "头像", size = 76.dp) },
                        title = u.displayName.ifBlank { target },
                        subtitle = "@$target",
                        badge = if (u.role.isNotBlank()) ({ FishPiRoleBadge(u.role) }) else null,
                    )
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                    ) {
                        if (u.intro.isNotBlank()) Text(u.intro, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        val meta = listOf(
                            u.city,
                            u.number.takeIf(String::isNotBlank)?.let { "第 $it 号成员" }.orEmpty(),
                            u.latestLoginTime?.takeIf { it > 0 }?.let { "最近登录 ${memberTime(it)}" }.orEmpty(),
                        ).filter(String::isNotBlank).joinToString(" · ")
                        if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        ProfileStatBar(
                            listOf(
                                ProfileStatCell("积分", "", u.points?.toString() ?: "—", if (own) ({ navigate(Destination.Points) }) else null),
                                ProfileStatCell("关注", "", state.followingCount?.toString() ?: "—") { navigate(Destination.Relations(target, true)) },
                                ProfileStatCell("粉丝", "", state.followersCount?.toString() ?: "—") { navigate(Destination.Relations(target, false)) },
                                ProfileStatCell("在线", "分钟", u.onlineMinutes?.toString() ?: "—"),
                            ),
                        )
                        if (u.homepage.isNotBlank()) {
                            KitActionRow(KitIcons.Globe, "主页", u.homepage, {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u.homepage))) }
                            }, showDivider = false)
                        }
                    }
                }
            }
            if (!own) item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.md)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                        KitButton(if (state.following == true) "取消关注" else "关注", { send(if (state.following == null) ProfileAction.ReadFollow else ProfileAction.ToggleFollow) }, modifier = Modifier.weight(1f), enabled = !state.followBusy, prominent = state.following != true)
                        KitIconAction(KitIcons.ChatBubbleOutline, "私信", { navigate(Destination.Private(target)) })
                        KitIconAction(KitIcons.Payments, "转账", { send(ProfileAction.OpenTransfer) })
                    }
                    state.followError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted) }
                }
            }

            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page)) {
                    SectionHeader("内容")
                    ContentLinkRow(KitIcons.Article, "帖子") { open("Posts") }
                    ContentLinkRow(KitIcons.Photo, "清风明月", showDivider = false) { open("Moments") }
                }
            }

            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page).padding(top = KitSpacing.xl)) {
                    MedalWall(
                        medals = medals,
                        images = images,
                        loading = state.medals.loading,
                        error = state.medals.error,
                        expanded = expanded,
                        toggle = toggle,
                        more = state.medals.next?.let { { send(ProfileAction.MoreMedals) } },
                    )
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page)) {
                    SectionHeader("职业")
                    PublicProfession(handle, target, own)
                }
            }
        }
        ProfileOverlayBar("用户资料", background = barColor, contentColor = barContent, onBack = back) {
            if (!own && !u?.id.isNullOrBlank()) {
                var more by remember { mutableStateOf(false) }
                Box {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "更多", onClick = { more = true }),
                        contentAlignment = Alignment.Center,
                    ) { Icon(KitIcons.MoreHoriz, "更多", tint = barContent) }
                    KitDropdownMenu(more, { more = false }) {
                        KitDropdownItem("举报用户", { more = false; onReport() }, leadingIcon = KitIcons.Info)
                    }
                }
            }
        }
    }
}

private fun memberTime(ms: Long) = if (ms <= 0) "" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))