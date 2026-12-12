package dev.fishpi.mobile.ui.me

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.feature.profile.ProfileMedal
import dev.fishpi.mobile.feature.profile.ProfileMedalImages
import dev.fishpi.mobile.ui.bottomBarContentPadding
import dev.fishpi.mobile.ui.components.FishPiRoleBadge
import dev.fishpi.mobile.ui.components.ProfileHero
import dev.fishpi.mobile.ui.components.ProfileOverlayBar
import dev.fishpi.mobile.ui.components.ProfileStatBar
import dev.fishpi.mobile.ui.components.ProfileStatCell
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitActionRow
import dev.fishpi.mobile.ui.kit.KitBadge
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitIconAction
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTopBar
import dev.fishpi.mobile.ui.shell.HomeLayout
import dev.fishpi.mobile.ui.shell.NoticeAction
import java.text.DateFormat
import java.util.Date




internal enum class MeAction(val label: String, val icon: ImageVector) {
    Posts("帖子", KitIcons.Article),
    Moments("清风明月", KitIcons.Air),
    Career("职业", KitIcons.WorkOutline),
    Membership("会员", KitIcons.StarOutline),
    Bag("背包", KitIcons.CardGiftcard),
    Transfer("转账", KitIcons.Payments),
    Emoji("收藏表情", KitIcons.EmojiEmotions),
    DisplayPreferences("社区显示与偏好", KitIcons.Palette),
    Settings("设置", KitIcons.Settings),
    Market("扩展集市", KitIcons.Storefront),
    Admin("管理后台", KitIcons.Inbox),
}

internal data class MeIdentity(
    val name: String,
    val handle: String,
    val role: String,
    val intro: String,
    val meta: String,
    val points: Long?,
    val following: Long?,
    val followers: Long?,
    val number: String = "",
    val onlineMinutes: Long? = null,
    val latestLogin: Long? = null,
    val homepage: String = "",
    val isAdmin: Boolean = false,
    val cardBg: String = "",
)

private val RowActions = MeAction.entries.filterNot {
    it == MeAction.Posts || it == MeAction.Moments || it == MeAction.Career || it == MeAction.Settings
}

@Composable
internal fun MePage(
    identity: MeIdentity,
    listState: LazyListState,
    noticeUnread: Long,
    onNotices: () -> Unit,
    onAction: (MeAction) -> Unit,
    onPoints: () -> Unit,
    onFollowing: () -> Unit,
    onFollowers: () -> Unit,
    error: String?,
    retry: () -> Unit,
    medals: List<ProfileMedal>,
    medalImages: ProfileMedalImages,
    medalsLoading: Boolean,
    medalsError: String?,
    medalsExpanded: Boolean,
    toggleMedals: () -> Unit,
    moreMedals: (() -> Unit)?,
    avatar: @Composable () -> Unit,
    hasCareer: Boolean,
    admin: Boolean = false,
) {
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 8 } }
    val barAlpha by animateFloatAsState(if (scrolled) 1f else 0f, tween(180), label = "meBar")
    val barColor = Kit.colors.surface.copy(alpha = barAlpha)
    val barContent = if (barAlpha > 0.55f) Kit.colors.text else Color.White
    val unreadLabel = if (noticeUnread > 0) "通知，$noticeUnread 条未读" else "通知"
    Box(Modifier.fillMaxWidth()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(bottom = KitSpacing.sm + bottomBarContentPadding()),
            verticalArrangement = Arrangement.spacedBy(Kit.sizes.item),
        ) {
            item(key = "identity") {
                IdentityHeader(identity, avatar, onPoints, onFollowing, onFollowers)
            }
            error?.let { message ->
                item(key = "error") {
                    Box(Modifier.padding(horizontal = Kit.sizes.page)) { KitEmpty("资料未能完整加载", message, "重试", retry) }
                }
            }
            item(key = "medals") {
                Box(Modifier.padding(horizontal = Kit.sizes.page)) { MedalWall(medals, medalImages, medalsLoading, medalsError, medalsExpanded, toggleMedals, moreMedals) }
            }
            item(key = "content") {
                Box(Modifier.padding(horizontal = Kit.sizes.page)) {
                    val rows = if (hasCareer) listOf(MeAction.Posts, MeAction.Moments, MeAction.Career) else listOf(MeAction.Posts, MeAction.Moments)
                    SectionList("内容", rows, onAction)
                }
            }
            item(key = "actions") {
                Box(Modifier.padding(horizontal = Kit.sizes.page)) {
                    val rows = if (admin) RowActions else RowActions.filterNot { it == MeAction.Admin }
                    SectionList("更多", rows, onAction)
                }
            }
        }
        ProfileOverlayBar("我的", background = barColor, contentColor = barContent) {
            KitIconAction(KitIcons.Settings, "设置", onClick = { onAction(MeAction.Settings) }, tint = barContent)
            Box(contentAlignment = Alignment.TopEnd) {
                KitIconAction(KitIcons.Notifications, unreadLabel, onClick = onNotices, tint = barContent)
                if (noticeUnread > 0) {
                    Box(
                        Modifier.padding(top = 10.dp, end = 10.dp).size(8.dp)
                            .clip(CircleShape)
                            .background(Kit.colors.danger),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionList(title: String, rows: List<MeAction>, onAction: (MeAction) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
        rows.forEachIndexed { index, action ->
            KitActionRow(action.icon, action.label, null, { onAction(action) }, showDivider = index < rows.lastIndex)
        }
    }
}

@Composable
private fun IdentityHeader(
    identity: MeIdentity,
    avatar: @Composable () -> Unit,
    onPoints: () -> Unit,
    onFollowing: () -> Unit,
    onFollowers: () -> Unit,
) {
    val context = LocalContext.current
    val meta = listOf(
        identity.meta,
        identity.number.takeIf(String::isNotBlank)?.let { "第 $it 号" }.orEmpty(),
        identity.latestLogin?.takeIf { it > 0 }?.let { "最近登录 ${loginTime(it)}" }.orEmpty(),
    ).filter(String::isNotBlank).joinToString(" · ")
    Column(Modifier.fillMaxWidth()) {
        ProfileHero(
            backdrop = identity.cardBg,
            height = 196.dp,
            avatar = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { avatar() } },
            title = identity.name,
            subtitle = identity.handle.takeIf(String::isNotBlank)?.let { "@$it" } ?: "",
            badge = if (identity.role.isNotBlank()) ({ FishPiRoleBadge(identity.role) }) else null,
        )
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        ) {
            if (identity.intro.isNotBlank()) {
                Text(identity.intro, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (meta.isNotBlank()) {
                Text(meta, style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            ProfileStatBar(
                listOf(
                    ProfileStatCell("积分", "", identity.points?.toString() ?: "—", onPoints),
                    ProfileStatCell("关注", "", identity.following?.toString() ?: "—", onFollowing),
                    ProfileStatCell("粉丝", "", identity.followers?.toString() ?: "—", onFollowers),
                    ProfileStatCell("在线", "分钟", identity.onlineMinutes?.toString() ?: "—"),
                ),
            )
            if (identity.homepage.isNotBlank()) {
                KitHairline()
                Text(
                    identity.homepage,
                    Modifier
                        .clip(RoundedCornerShape(Kit.sizes.control))
                        .clickable(onClickLabel = "打开主页", onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(identity.homepage))) }
                        })
                        .padding(vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.link,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun loginTime(ms: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))