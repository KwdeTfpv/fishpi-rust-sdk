package dev.fishpi.mobile.ui.posts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitTextAction

@Composable
internal fun PostsDrafts(
    drafts: List<PostDraft>,
    loading: Boolean,
    more: Boolean,
    onMore: () -> Unit,
    error: String?,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val candidate = drafts.firstOrNull { it.id == deleteId }
    if (candidate != null) {
        KitDialog(
            onDismissRequest = { deleteId = null },
            title = "删除草稿？",
            actions = {
                KitTextAction("取消", { deleteId = null }, compact = true)
                KitTextAction("删除", {
                    deleteId = null
                    onDelete(candidate.id)
                }, compact = true)
            },
        ) { Text(candidate.title.ifBlank { "未命名草稿" }) }
    } else {
        KitDialog(
            onDismissRequest = onDismiss,
            title = "草稿箱",
            actions = { KitTextAction("关闭", onDismiss, compact = true) },
        ) {
                when {
                    drafts.isEmpty() && loading -> KitSkeletonList(rows = 2)
                    drafts.isEmpty() && error != null -> KitEmpty("加载草稿失败", error, "重试", onRetry)
                    drafts.isEmpty() && !more -> KitEmpty("暂无草稿")
                    else -> LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = LocalConfiguration.current.screenHeightDp.dp / 2),
                        verticalArrangement = Arrangement.spacedBy(Kit.sizes.item),
                    ) {
                        items(drafts, key = { it.id }) { draft ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    Modifier.weight(1f).heightIn(min = KitSpacing.touch).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                                        .clickable(enabled = !loading, role = Role.Button, onClickLabel = "编辑草稿") { onOpen(draft.id) }
                                        .padding(horizontal = KitSpacing.sm, vertical = KitSpacing.xs),
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(draft.title.ifBlank { "未命名草稿" }, style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val description = draft.summary.ifBlank { draft.tags }
                                    if (description.isNotBlank()) Text(description, color = Kit.colors.muted,
                                        style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                KitTextAction("删除", { deleteId = draft.id }, enabled = !loading, compact = true)
                            }
                        }
                        item {
                            when {
                                loading -> KitSkeletonList(rows = 1)
                                error != null -> KitEmpty("草稿箱未更新", error, "重新加载", onRetry)
                                more -> KitTextAction("加载更多草稿", onMore, compact = true)
                            }
                        }
                    }
                }
            }
        }
    }
