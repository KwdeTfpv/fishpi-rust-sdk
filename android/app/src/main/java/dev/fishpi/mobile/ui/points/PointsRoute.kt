package dev.fishpi.mobile.ui.points

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fishpi.mobile.data.InvitationQuote
import dev.fishpi.mobile.data.InvitationReceipt
import dev.fishpi.mobile.data.InvitationStatusView
import dev.fishpi.mobile.data.RenameQuote
import dev.fishpi.mobile.data.RenameReceipt
import dev.fishpi.mobile.domain.points.PendingRename
import dev.fishpi.mobile.domain.points.PointsState
import dev.fishpi.mobile.domain.points.rememberPointsController
import dev.fishpi.mobile.ui.components.LedgerEntryRow
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitActionRow
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitBadge
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitButton
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitCard
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitChip
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitDismissibleMessage
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitErrorCard
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitFieldRow
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitInlineErrorCard
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitInlineLoading
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitListPaging
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitPageLoading
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitPanel
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitReviewLine
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSectionHeader
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitStatPill
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitTextField
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitTopBar
import dev.fishpi.mobile.ui.shell.HomeLayout
import dev.fishpi.mobile.ui.shell.LocalHomeLayout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.filter

@Composable
internal fun PointsRoute(handle: Long, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val controller = rememberPointsController(handle)
    val state by controller.state.collectAsStateWithLifecycle()
    val layout = LocalHomeLayout.current
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var invitationOpen by remember { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }
    var invitationQuery by rememberSaveable { mutableStateOf("") }
    var renameName by rememberSaveable { mutableStateOf("") }
    var renameUseCard by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(controller) { controller.load() }
    LaunchedEffect(state.donationUrl) {
        val url = state.donationUrl ?: return@LaunchedEffect
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (error: ActivityNotFoundException) {
            controller.note("未找到可以打开捐助页面的应用。")
        } finally {
            controller.clearDonation()
        }
    }
    KitListPaging(
        listState = listState,
        enabled = state.loaded && !state.ledgerLoading && state.more,
        revision = state.rows.size,
        onLoadMore = controller::loadMore,
    )
    Column(
        Modifier
            .fillMaxSize()
            .background(Kit.pageBackground)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        KitTopBar(
            "积分",
            onBack = onBack,
            actions = {
                KitTextAction(
                    "刷新",
                    onClick = { controller.load(refresh = true) },
                    enabled = !state.loading && !state.refreshing && !state.busy,
                )
            },
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Kit.sizes.page,
                end = Kit.sizes.page,
                top = KitSpacing.sm,
                bottom = KitSpacing.xl,
            ),
            verticalArrangement = Arrangement.spacedBy(if (layout == HomeLayout.A) KitSpacing.md else KitSpacing.sm),
        ) {
            val message = state.message
            if (message != null) {
                item(key = "message") {
                    KitDismissibleMessage(message, onClose = controller::clearMessage)
                }
            }
            when {
                state.loading && !state.loaded -> item(key = "loading") {
                    Box(Modifier.fillParentMaxHeight(0.7f).fillMaxWidth()) { KitSkeletonList(rows = 4) }
                }
                state.error != null && !state.loaded -> item(key = "error") {
                    val error = state.error
                    KitErrorCard("积分概览读取失败", error, onRetry = { controller.load() })
                }
                else -> {
                    item(key = "hero") {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("积分余额", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                                Text(
                                    state.balance?.toString() ?: "—",
                                    style = MaterialTheme.typography.displaySmall.copy(fontSize = 36.sp, lineHeight = 40.sp),
                                    fontWeight = FontWeight.Bold,
                                )
                                Text("分", Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                            }
                        }
                    }
                    item(key = "tools") {
                        Column(verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
                            Text("积分工具", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                            Column {
                                KitActionRow(
                                    KitIcons.CardGiftcard,
                                    "邀请码",
                                    "生成邀请码或查询邀请码状态",
                                    onClick = { invitationOpen = true },
                                    enabled = !state.busy && !state.invitationChecking,
                                )
                                KitActionRow(
                                    KitIcons.Edit,
                                    "修改昵称",
                                    "使用积分或改名卡修改昵称",
                                    onClick = { renameOpen = true },
                                    enabled = !state.busy,
                                )
                                KitActionRow(
                                    KitIcons.HandHeart,
                                    "捐助摸鱼派",
                                    "前往捐助页面",
                                    onClick = controller::requestDonation,
                                    enabled = !state.busy,
                                    showDivider = false,
                                )
                            }
                        }
                    }
                    item(key = "ledger-header") { Text("积分明细", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted) }
                    if (state.rows.isEmpty() && !state.ledgerLoading) {
                        item(key = "ledger-empty") {
                            KitEmpty("暂无积分明细", "积分获取与消费记录会显示在这里。")
                        }
                    } else {
                        items(state.rows, key = { row -> "p-${row.time}-${row.type}-${row.balance}-${row.amount}" }) { row ->
                            LedgerEntryRow(row)
                        }
                    }
                    if (state.ledgerLoading) item(key = "ledger-loading") { KitSkeletonList(rows = 1, avatar = false) }
                    val ledgerError = state.ledgerError
                    if (ledgerError != null) item(key = "ledger-error") {
                        KitInlineErrorCard(ledgerError, onRetry = controller::loadMore)
                    }
                }
            }
        }
    }
    if (invitationOpen) {
        InvitationDialog(
            state = state,
            query = invitationQuery,
            onQueryChange = { invitationQuery = it },
            onCheck = { controller.checkInvitation(invitationQuery) },
            onGenerate = {
                invitationOpen = false
                controller.requestInvitationQuote()
            },
            onClearStatus = { controller.clearInvitationStatus() },
            onClose = { invitationOpen = false },
        )
    }
    state.invitationQuote?.let { quote ->
        InvitationQuoteDialog(
            quote = quote,
            busy = state.busy,
            onCancel = controller::cancelInvitationQuote,
            onConfirm = controller::purchaseInvitation,
        )
    }
    state.invitationReceipt?.let { receipt ->
        InvitationReceiptDialog(receipt, onDismiss = controller::clearInvitationReceipt)
    }
    if (renameOpen && state.rename == null && state.renameReceipt == null) {
        RenameDialog(
            name = renameName,
            useCard = renameUseCard,
            busy = state.busy,
            onNameChange = { renameName = it },
            onUseCardChange = { renameUseCard = it },
            onNext = {
                renameOpen = false
                controller.requestRenameQuote(renameName, renameUseCard)
            },
            onClose = { renameOpen = false },
        )
    }
    state.rename?.let { pending ->
        RenameQuoteDialog(
            pending = pending,
            busy = state.busy,
            onCancel = controller::cancelRename,
            onConfirm = controller::confirmRename,
        )
    }
    state.renameReceipt?.let { receipt ->
        RenameReceiptDialog(receipt, onDismiss = controller::clearRenameReceipt)
    }
}

@Composable
private fun InvitationDialog(
    state: PointsState,
    query: String,
    onQueryChange: (String) -> Unit,
    onCheck: () -> Unit,
    onGenerate: () -> Unit,
    onClearStatus: () -> Unit,
    onClose: () -> Unit,
) {
    KitDialog(
        onDismissRequest = onClose,
        title = "邀请码",
        actions = {
            KitTextAction("关闭", onClose, compact = true)
            KitTextAction("生成邀请码", onGenerate, enabled = !state.busy, compact = true)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                Text(
                    "每个邀请码消耗 100 积分，生成后请妥善保存并发送给朋友。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
                val status = state.invitationStatus
                if (status != null) {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = KitSpacing.xs),
                        verticalArrangement = Arrangement.spacedBy(KitSpacing.xs),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                status.code,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            KitBadge(invitationStatusLabel(status.status), tint = invitationStatusTint(status))
                        }
                        Text(
                            "状态：${invitationStatusLabel(status.status)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Kit.colors.muted,
                        )
                        KitTextAction("清除查询结果", onClick = onClearStatus, compact = true)
                    }
                }
                KitFieldRow("查询邀请码状态") {
                    KitTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !state.invitationChecking && !state.busy,
                        placeholder = "16 位邀请码",
                    )
                }
                KitButton(
                    "查询状态",
                    onClick = onCheck,
                    enabled = query.trim().length == 16 && !state.invitationChecking && !state.busy,
                    prominent = false,
                )
                if (state.invitationChecking) {
                    Text("正在查询…", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                }
        }
    }
}

@Composable
private fun InvitationQuoteDialog(
    quote: InvitationQuote,
    busy: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    KitDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = "确认生成邀请码",
        actions = {
            KitTextAction("返回", onCancel, enabled = !busy, compact = true)
            KitTextAction(if (busy) "生成中…" else "确认生成", onConfirm, enabled = !busy, compact = true)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                KitReviewLine("扣除积分", "${quote.costPoints} 积分")
                KitReviewLine("当前余额", quote.balance?.let { "$it 积分" } ?: "未能复核")
                KitHairline()
                Text(
                    "确认后将立即扣除积分并生成邀请码，邀请码生成后不可撤销。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
        }
    }
}

@Composable
private fun InvitationReceiptDialog(receipt: InvitationReceipt, onDismiss: () -> Unit) {
    KitDialog(
        onDismissRequest = onDismiss,
        title = "邀请码已生成",
        dismissLabel = null,
        confirmLabel = "完成",
        onConfirm = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                Text(
                    receipt.code,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Kit.colors.accent,
                )
                KitReviewLine("扣除积分", "${receipt.paidPoints} 积分")
                KitReviewLine("有效期至", if (receipt.expiresAt <= 0L) "长期有效" else pointsDate(receipt.expiresAt))
                KitHairline()
                Text(
                    "请复制并妥善保存邀请码，丢失后无法找回。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
        }
    }
}

@Composable
private fun RenameDialog(
    name: String,
    useCard: Boolean,
    busy: Boolean,
    onNameChange: (String) -> Unit,
    onUseCardChange: (Boolean) -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
) {
    KitDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = "修改昵称",
        actions = {
            KitTextAction("取消", onClose, enabled = !busy, compact = true)
            KitTextAction("下一步", onNext, enabled = !busy, compact = true)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                KitFieldRow("新昵称") {
                    KitTextField(
                        value = name,
                        onValueChange = onNameChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !busy,
                        placeholder = "字母、数字或连字符",
                    )
                }
                KitFieldRow("支付方式") {
                    Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                        KitChip("积分改名", selected = !useCard, onClick = { onUseCardChange(false) }, enabled = !busy)
                        KitChip("改名卡改名", selected = useCard, onClick = { onUseCardChange(true) }, enabled = !busy)
                    }
                }
                Text(
                    if (useCard) "将消耗 1 张改名卡，确认前会复核改名卡数量。" else "将按服务端当前定价扣除积分，确认前会复核余额。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
        }
    }
}

@Composable
private fun RenameQuoteDialog(
    pending: PendingRename,
    busy: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val quote: RenameQuote = pending.quote
    KitDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = "确认改名",
        actions = {
            KitTextAction("返回", onCancel, enabled = !busy, compact = true)
            KitTextAction(if (busy) "提交中…" else "确认改名", onConfirm, enabled = !busy, compact = true)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                KitReviewLine("新昵称", quote.name)
                KitReviewLine("支付方式", if (quote.mode == "card") "改名卡" else "积分")
                if (quote.mode == "card") {
                    KitReviewLine("当前改名卡", "${quote.nameCards} 张")
                } else {
                    KitReviewLine("当前余额", quote.balance?.let { "$it 积分" } ?: "未能复核")
                }
                KitHairline()
                Text(
                    if (quote.mode == "card") "确认后将消耗 1 张改名卡并立即生效。" else "确认后将扣除积分并立即生效。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
        }
    }
}

@Composable
private fun RenameReceiptDialog(receipt: RenameReceipt, onDismiss: () -> Unit) {
    KitDialog(
        onDismissRequest = onDismiss,
        title = "昵称已更新",
        dismissLabel = null,
        confirmLabel = "完成",
        onConfirm = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                KitReviewLine("新昵称", receipt.userName)
                if (receipt.mode == "card") {
                    val cards = receipt.bag.firstOrNull { it.code == "nameCard" }?.count ?: 0
                    KitReviewLine("剩余改名卡", "$cards 张")
                } else {
                    KitReviewLine("扣除积分", "${receipt.paidPoints ?: 0} 积分")
                }
                KitHairline()
                Text(
                    "昵称修改已生效，部分页面可能需要刷新后显示新昵称。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
        }
    }
}

private fun invitationStatusLabel(status: String): String = when (status) {
    "unused" -> "未使用"
    "used" -> "已使用"
    "stopped" -> "已停用"
    else -> status
}

@Composable
private fun invitationStatusTint(status: InvitationStatusView) = when (status.status) {
    "unused" -> Kit.colors.success
    "stopped" -> Kit.colors.danger
    else -> Kit.colors.muted
}

private fun pointsDate(millis: Long): String =
    SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date(millis))




