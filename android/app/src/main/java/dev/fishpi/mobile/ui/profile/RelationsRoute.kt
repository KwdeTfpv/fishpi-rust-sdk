package dev.fishpi.mobile.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.data.MemberPerson
import dev.fishpi.mobile.data.MemberProfiles
import dev.fishpi.mobile.ui.components.FishPiAvatar
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitCard
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitErrorCard
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitInlineErrorCard
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitInlineLoading
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitListPaging
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitPageCrossfade
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitPageLoading
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitTopBar
import dev.fishpi.mobile.ui.shell.HomeLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun RelationsRoute(
    handle: Long,
    username: String,
    following: Boolean,
    onBack: () -> Unit,
    layout: HomeLayout,
    onOpenUser: (String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val profile = remember(handle) { MemberProfiles(handle) }
    val scope = rememberCoroutineScope()
    var rows by remember(username, following) { mutableStateOf<List<MemberPerson>>(emptyList()) }
    var page by remember(username, following) { mutableIntStateOf(0) }
    var more by remember(username, following) { mutableStateOf(false) }
    var loading by remember(username, following) { mutableStateOf(true) }
    var loadingMore by remember(username, following) { mutableStateOf(false) }
    var error by remember(username, following) { mutableStateOf<String?>(null) }
    var moreError by remember(username, following) { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    fun request(next: Int, append: Boolean) {
        if (append && (loadingMore || loading)) return
        if (append) loadingMore = true
        if (!append) {
            loading = true
            error = null
        }
        moreError = null
        scope.launch {
            try {
                val result = profile.relations(username, !following, next)
                if (append) {
                    rows = rows + result.rows
                } else {
                    rows = result.rows
                }
                page = result.page
                more = result.hasMore
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Throwable) {
                if (append) {
                    moreError = failure.message?.takeIf(String::isNotBlank) ?: "加载失败，请稍后重试。"
                } else {
                    error = failure.message?.takeIf(String::isNotBlank) ?: "读取失败，请稍后重试。"
                }
            } finally {
                if (append) loadingMore = false else loading = false
            }
        }
    }

    LaunchedEffect(username, following) {
        rows = emptyList()
        page = 0
        more = false
        request(1, append = false)
    }
    fun isPrivate(message: String) = listOf("隐私", "权限", "不可见", "不予").any(message::contains)
    KitListPaging(
        listState = listState,
        enabled = more && !loadingMore && !loading,
        revision = rows.size,
        onLoadMore = { request(page + 1, append = true) },
    )
    Column(
        Modifier
            .fillMaxSize()
            .background(Kit.pageBackground)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        KitTopBar(if (following) "关注" else "粉丝", onBack)
        Box(Modifier.weight(1f).fillMaxWidth()) {
        KitPageCrossfade(loading && rows.isEmpty(), "正在读取列表") {
        when {
            error != null && rows.isEmpty() && isPrivate(error.orEmpty()) -> KitEmpty(if (following) "关注列表不可见" else "粉丝列表不可见", "对方设置了隐私权限。")
            error != null && rows.isEmpty() -> KitErrorCard("读取失败", error.orEmpty(), onRetry = { request(1, append = false) })
            rows.isEmpty() -> KitEmpty(if (following) "还没有关注任何人" else "还没有粉丝", "这里会显示社区用户。")
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Kit.sizes.page,
                    end = Kit.sizes.page,
                    top = KitSpacing.sm,
                    bottom = KitSpacing.xl,
                ),
                verticalArrangement = Arrangement.spacedBy(Kit.sizes.item),
            ) {
                itemsIndexed(rows, key = { _, person -> person.id.ifBlank { person.name } }) { index, person ->
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(onClickLabel = "查看 ${person.label}", role = Role.Button) { onOpenUser(person.name) }
                                .padding(vertical = KitSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(KitSpacing.md),
                        ) {
                            FishPiAvatar(person.avatar, person.label, "头像", size = 40.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(person.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("@${person.name}", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (index < rows.lastIndex) KitHairline()
                    }
                }
                if (loadingMore) item(key = "loading-more") { KitSkeletonList(rows = 1, avatar = false) }
                moreError?.let { message ->
                    item(key = "more-error") { KitInlineErrorCard(message, onRetry = { request(page + 1, append = true) }) }
                }
                if (layout == HomeLayout.A && !more && rows.isNotEmpty()) item(key = "end") {
                    Text("没有更多了", modifier = Modifier.padding(vertical = KitSpacing.sm), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                }
            }
        }
        }
        }
    }
}




