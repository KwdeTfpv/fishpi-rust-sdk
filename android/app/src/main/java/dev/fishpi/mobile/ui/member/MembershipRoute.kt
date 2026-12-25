package dev.fishpi.mobile.ui.member

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fishpi.mobile.data.MemberBenefits
import dev.fishpi.mobile.data.MemberLevel
import dev.fishpi.mobile.data.MemberStatus
import dev.fishpi.mobile.data.MembershipQuote
import dev.fishpi.mobile.data.MembershipReceipt
import dev.fishpi.mobile.domain.member.MembershipState
import dev.fishpi.mobile.domain.member.rememberMembershipController
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitBadge
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitChip
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitDismissibleMessage
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitErrorCard
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitFieldRow
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitReviewLine
import dev.fishpi.mobile.ui.kit.KitSkeletonList

import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitSkeletonList
import dev.fishpi.mobile.ui.kit.KitSwitchRow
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

@Composable
internal fun MembershipRoute(handle: Long, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val controller = rememberMembershipController(handle)
    val state by controller.state.collectAsStateWithLifecycle()
    val layout = LocalHomeLayout.current
    val listState = rememberLazyListState()
    var selected by remember { mutableStateOf<MemberLevel?>(null) }
    var coupon by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(controller) { controller.load() }
    Column(
        Modifier
            .fillMaxSize()
            .background(Kit.pageBackground)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        KitTopBar(
            "会员",
            onBack = onBack,
            actions = {
                KitTextAction(
                    "刷新",
                    onClick = { controller.load(refresh = true) },
                    enabled = !state.loading && !state.refreshing && !state.quoting && !state.purchasing,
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
            state.pending?.takeUnless { state.purchasing }?.let { pending ->
                item(key = "pending") {
                    var resolving by remember(pending) { mutableStateOf(false) }
                    val enabled = !state.loading && !state.refreshing && !state.quoting && state.quote == null
                    Column {
                        KitTextAction("上次开通待核实 · 核对原请求", controller::recover, enabled = enabled)
                        KitTextAction("已核实，解除记录", { resolving = true }, enabled = enabled)
                    }
                    if (resolving) dev.fishpi.mobile.ui.kit.KitConfirmDialog(
                        title = "确认已核实会员开通结果？",
                        text = "套餐 ${pending.request[1]}，原标价 ${pending.price} 积分。请先核对会员状态和积分流水。解除后无法恢复原请求，再次开通可能重复扣费。",
                        confirmLabel = "已核实，解除",
                        confirmEnabled = enabled,
                        onDismissRequest = { resolving = false },
                        onConfirm = { resolving = false; controller.acknowledge(pending) },
                    )
                }
            }
            if (state.loaded) state.error?.let { detail ->
                item(key = "refresh-error") { KitErrorCard("会员信息未更新", detail, onRetry = { controller.load() }) }
            }
            when {
                !state.loaded && state.error == null -> item(key = "loading") {
                    Box(Modifier.fillParentMaxHeight(0.7f).fillMaxWidth()) { KitSkeletonList(rows = 3) }
                }
                state.error != null && !state.loaded -> item(key = "error") {
                    val error = state.error
                    KitErrorCard("会员状态读取失败", error, onRetry = { controller.load() })
                }
                else -> {
                    item(key = "hero") { MembershipHero(state, layout) }
                    if (state.quoting) item(key = "quoting") { KitSkeletonList(rows = 1, avatar = false) }
                    item(key = "plans") {
                        PlansSection(
                            state = state,
                            onSelect = { level ->
                                coupon = ""
                                selected = level
                            },
                        )
                    }
                    item(key = "style") {
                        StyleSection(state, layout, onEdit = controller::openStyle)
                    }
                }
            }
        }
    }
    selected?.let { level ->
        CouponDialog(
            level = level,
            coupon = coupon,
            busy = state.quoting,
            onChange = { coupon = it },
            onDismiss = { selected = null },
            onNext = {
                selected = null
                controller.requestQuote(level, coupon)
            },
        )
    }
    state.quote?.let { quote ->
        ConfirmDialog(
            quote = quote,
            originalPrice = state.pending?.price,
            purchasing = state.purchasing,
            onCancel = controller::cancelQuote,
            onConfirm = controller::purchase,
        )
    }
    state.receipt?.let { receipt ->
        ReceiptDialog(receipt = receipt, levels = state.levels, onDismiss = controller::clearReceipt)
    }
    if (state.styleOpen) {
        StyleDialog(
            config = state.status?.config,
            vip4 = state.currentLevel?.code?.startsWith("VIP4") == true,
            saving = state.styleSaving,
            onDismiss = controller::closeStyle,
            onSubmit = controller::saveStyle,
        )
    }
}

@Composable
private fun StyleSection(state: MembershipState, layout: HomeLayout, onEdit: () -> Unit) {
    val active = state.status?.active == true
    val config = state.status?.config
    val tokens = buildList {
        if (config?.bold == true) add("加粗")
        if (config?.underline == true) add("下划线")
        config?.color?.takeIf { it.isNotBlank() }?.let { add(it) }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("昵称样式", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    if (active) "会员专属昵称展示，仅影响本人的昵称样式。" else "开通会员后可设置加粗、下划线与昵称颜色。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
            }
            KitTextAction(
                if (active) "编辑" else "暂不可用",
                onClick = onEdit,
                enabled = active,
                compact = true,
            )
        }
        if (active) {
            when (layout) {
                HomeLayout.A -> Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                    if (tokens.isEmpty()) {
                        Text("当前为默认样式", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
                    } else {
                        tokens.forEach { token ->
                            Text("· $token", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
                        }
                    }
                }
                HomeLayout.B -> Text(
                    if (tokens.isEmpty()) "当前为默认样式" else tokens.joinToString("、"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (tokens.isEmpty()) Kit.colors.muted else Kit.colors.text,
                )
                HomeLayout.C -> Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                ) {
                    if (tokens.isEmpty()) {
                        KitBadge("默认样式", tint = Kit.colors.muted)
                    } else {
                        tokens.forEach { token -> KitBadge(token, tint = Kit.colors.accent) }
                    }
                }
            }
        }
    }
}

private val styleColors = listOf(
    "红" to "#E74C3C",
    "橙" to "#E67E22",
    "金" to "#F1C40F",
    "绿" to "#2ECC71",
    "青" to "#1ABC9C",
    "蓝" to "#3498DB",
    "紫" to "#9B59B6",
    "粉" to "#E84393",
)

private val styleEffects = listOf(
    "彩虹" to "rainbow",
    "霓虹" to "neon",
    "火焰" to "fire",
    "海洋" to "ocean",
    "森林" to "forest",
    "落日" to "sunset",
    "金属" to "metal",
    "星河" to "galaxy",
)

@Composable
private fun StyleDialog(
    config: MemberBenefits?,
    vip4: Boolean,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (Boolean?, Boolean?, String) -> Unit,
) {
    val initialBold = config?.bold != false
    val initialUnderline = config?.underline == true
    val initialColor = config?.color.orEmpty()
    var bold by rememberSaveable { mutableStateOf(initialBold) }
    var underline by rememberSaveable { mutableStateOf(initialUnderline) }
    var color by rememberSaveable { mutableStateOf(initialColor) }
    KitDialog(
        onDismissRequest = onDismiss,
        title = "昵称样式",
        actions = {
            KitTextAction("取消", onDismiss, enabled = !saving, compact = true)
            KitTextAction(
                if (saving) "保存中…" else "保存",
                onClick = {
                    onSubmit(
                        bold.takeIf { it != initialBold },
                        underline.takeIf { it != initialUnderline },
                        color.takeIf { it != initialColor }.orEmpty(),
                    )
                },
                enabled = !saving,
                compact = true,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                KitSwitchRow(
                    icon = null,
                    title = "加粗",
                    checked = bold,
                    onChange = { bold = it },
                    enabled = !saving,
                )
                KitSwitchRow(
                    icon = null,
                    title = "下划线",
                    checked = underline,
                    onChange = { underline = it },
                    enabled = !saving,
                    showDivider = false,
                )
                Text("昵称颜色", style = MaterialTheme.typography.labelLarge, color = Kit.colors.muted)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                ) {
                    styleColors.forEach { (label, value) ->
                        KitChip(label, color.equals(value, ignoreCase = true), {
                            if (!color.equals(value, ignoreCase = true)) color = value
                        }, enabled = !saving)
                    }
                }
                if (vip4) {
                    Text("VIP4 专属效果", style = MaterialTheme.typography.labelLarge, color = Kit.colors.muted)
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                    ) {
                        styleEffects.forEach { (label, value) ->
                            KitChip(label, color == value, {
                                if (color != value) color = value
                            }, enabled = !saving)
                        }
                    }
                }
                Text(
                    "未修改的项保持原样；保存后立即生效。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
        }
    }
}

@Composable
private fun MembershipHero(state: MembershipState, layout: HomeLayout) {
    val status = state.status
    val active = status?.active == true
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            if (active) "当前会员" else "尚未开通会员",
            style = MaterialTheme.typography.labelMedium,
            color = Kit.colors.muted,
            fontWeight = FontWeight.Medium,
        )
        Text(
            state.currentLevel?.name ?: status?.levelCode?.takeIf { it.isNotBlank() } ?: "未开通",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                expiryLine(status),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = Kit.colors.muted,
            )
            KitBadge(
                when {
                    !active -> "未开通"
                    status.permanent -> "永久"
                    else -> "有效"
                },
                tint = if (active) Kit.colors.success else Kit.colors.muted,
            )
        }
        if (active) {
            KitHairline()
            Text("会员权益", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            val labels = benefitLabels(state.currentLevel?.benefits ?: status.config)
            if (labels.isEmpty()) {
                Text("当前套餐暂无额外权益展示。", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            } else {
                when (layout) {
                    HomeLayout.A -> Column(verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
                        labels.forEach { label ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                                Icon(KitIcons.CheckCircle, null, Modifier.size(14.dp), tint = Kit.colors.accent)
                                Text(label, style = MaterialTheme.typography.bodyMedium, color = Kit.colors.text)
                            }
                        }
                    }
                    HomeLayout.B -> Text(
                        labels.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Kit.colors.text,
                    )
                    HomeLayout.C -> Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
                    ) {
                        labels.forEach { label -> KitBadge(label, tint = Kit.colors.accent) }
                    }
                }
            }
        } else {
            Text(
                "开通后可获得专属标识、自动签到与补签卡等权益，有效期与扣费以服务端复核结果为准。",
                style = MaterialTheme.typography.bodyMedium,
                color = Kit.colors.muted,
            )
        }
    }
}

@Composable
private fun PlansSection(state: MembershipState, onSelect: (MemberLevel) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
        Text("可选套餐", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
        if (state.levels.isEmpty()) {
            KitEmpty("暂无可开通套餐", "刷新后再试，或稍后再来查看。")
            return
        }
        val blocked = state.status?.active == true
        val currentCode = state.currentLevel?.code
        state.levels.forEachIndexed { index, level ->
            MemberPlanCard(
                level = level,
                current = currentCode != null && level.code == currentCode,
                blocked = blocked,
                enabled = !blocked && !state.quoting && !state.purchasing && state.pending == null && !state.refreshing,
                onSelect = onSelect,
            )
            if (index != state.levels.lastIndex) KitHairline()
        }
    }
}

@Composable
private fun MemberPlanCard(
    level: MemberLevel,
    current: Boolean,
    blocked: Boolean,
    enabled: Boolean,
    onSelect: (MemberLevel) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(
                enabled = enabled,
                onClickLabel = if (enabled) "开通 ${level.name}" else null,
                role = Role.Button,
            ) { onSelect(level) }
            .padding(vertical = Kit.sizes.item),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                Text(level.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (current) KitBadge("当前", tint = Kit.colors.accent)
            }
            val labels = benefitLabels(level.benefits)
            val detail = listOf(
                if (blocked) "有效期内" else "有效期 ${durationText(level)}",
                if (labels.isEmpty()) "含会员基础权益" else labels.take(3).joinToString("、"),
            ).joinToString(" · ")
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = Kit.colors.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(1.dp)) {
            if (blocked && !current) {
                Text("有效期内", style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
            } else {
                Text(
                    level.price.toString(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled) Kit.colors.accent else Kit.colors.muted,
                )
                Text("积分", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
            }
        }
    }
}

@Composable
private fun CouponDialog(
    level: MemberLevel,
    coupon: String,
    busy: Boolean,
    onChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onNext: () -> Unit,
) {
    KitDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = "开通${level.name}",
        actions = {
            KitTextAction("取消", onDismiss, enabled = !busy, compact = true)
            KitTextAction(if (busy) "复核中…" else "下一步", onNext, enabled = !busy, compact = true)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                KitReviewLine("套餐", level.name)
                KitReviewLine("有效期", durationText(level))
                KitReviewLine("标价", "${level.price} 积分")
                KitHairline()
                KitFieldRow("优惠券码（可选）") {
                    KitTextField(
                        value = coupon,
                        onValueChange = onChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !busy,
                        placeholder = "8 至 32 位优惠券码",
                    )
                }
                Text(
                    "下一步复核套餐标价与余额。优惠券提交时才会核验，确认扣费后才执行开通。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
        }
    }
}

@Composable
private fun ConfirmDialog(
    quote: MembershipQuote,
    originalPrice: Long?,
    purchasing: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val blocked = originalPrice == null && quote.membership?.active != false
    KitDialog(
        onDismissRequest = { if (!purchasing) onCancel() },
        title = "确认开通",
        actions = {
            KitTextAction("返回", onCancel, enabled = !purchasing, compact = true)
            KitTextAction(if (purchasing) "开通中…" else "确认开通", onConfirm, enabled = !purchasing && !blocked, compact = true)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                KitReviewLine("套餐", quote.level.name)
                KitReviewLine("有效期", durationText(quote.level))
                if (originalPrice != null) {
                    KitReviewLine("上次标价", "$originalPrice 积分")
                    Text("原请求待核实。确认后同键重试，已成交将恢复原回执，否则可能按当前标价扣费。", color = Kit.colors.warm)
                }
                KitReviewLine("当前标价", "${quote.costPoints} 积分")
                KitReviewLine("当前余额", quote.balance?.let { "$it 积分" } ?: "未能复核")
                KitReviewLine("免签卡", quote.bag.firstOrNull { it.code == "checkin1day" || it.code == "checkin2days" }
                    ?.let { "${it.code} × ${it.count}" } ?: "无")
                if (quote.coupon.isNotBlank()) KitReviewLine("优惠券码", quote.coupon)
                KitHairline()
                val membershipError = quote.membershipError
                if (membershipError != null) {
                    Text(
                        "会员状态复核失败：${membershipError.message ?: membershipError.kind}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Kit.colors.danger,
                    )
                } else if (blocked) {
                    Text(
                        "复核显示会员仍在有效期内，暂时无法开通新套餐。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Kit.colors.danger,
                    )
                }
                val ledgerError = quote.ledgerError
                if (ledgerError != null) {
                    Text(
                        "积分流水复核失败：${ledgerError.message ?: ledgerError.kind}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Kit.colors.muted,
                    )
                }
                Text(
                    "优惠券在提交时由服务端核验，实付积分与有效期以回执为准。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
        }
    }
}

@Composable
private fun ReceiptDialog(receipt: MembershipReceipt, levels: List<MemberLevel>, onDismiss: () -> Unit) {
    val name = levels.firstOrNull { it.code == receipt.levelCode }?.name ?: receipt.levelCode
    KitDialog(
        onDismissRequest = onDismiss,
        title = "会员开通成功",
        dismissLabel = null,
        confirmLabel = "完成",
        onConfirm = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                KitReviewLine("套餐", name)
                KitReviewLine("扣除积分", "${receipt.paidPoints} 积分")
                KitReviewLine("有效期", if (receipt.expiresAt <= 0L) "永久有效" else membershipDate(receipt.expiresAt))
                KitHairline()
                Text(
                    "回执编号 ${receipt.id}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Kit.colors.muted,
                )
        }
    }
}

private fun benefitLabels(benefits: MemberBenefits?): List<String> = buildList {
    if (benefits == null) return@buildList
    if (benefits.bold == true) add("粗体昵称")
    if (benefits.underline == true) add("下划线昵称")
    benefits.color?.let { if (it.isNotBlank()) add("专属颜色 $it") }
    if (benefits.autoCheckin == true) add("自动签到")
    val cards = benefits.checkinCard ?: 0L
    if (cards > 0L) add("补签卡 $cards 张")
    if (benefits.metal == true) add("金属标识")
    if (benefits.jointVip == true) add("联合会员")
}

private fun expiryLine(status: MemberStatus?): String {
    if (status?.active != true) return "开通后可查看有效期与权益"
    if (status.permanent) return "有效期：永久有效"
    if (status.expiresAt <= 0L) return "有效期：以服务端为准"
    return "有效期至 ${membershipDate(status.expiresAt)}"
}

private fun membershipDate(millis: Long): String =
    SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA).format(Date(millis))

private fun durationText(level: MemberLevel): String {
    val unit = when (level.durationType) {
        "day", "days" -> "天"
        "month", "months" -> "个月"
        "year", "years" -> "年"
        else -> return "${level.durationType} ${level.durationValue}"
    }
    return "${level.durationValue}$unit"
}
