package dev.fishpi.mobile.compat.skins

import dev.fishpi.mobile.ui.content.WallpaperCropper
import dev.fishpi.mobile.ui.content.WallpaperTarget
import android.net.Uri
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.ui.kit.KitSkeletonBlock
import dev.fishpi.mobile.ui.kit.KitIcons

import android.content.Intent
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import dev.fishpi.mobile.FishPiThemeColorScheme
import dev.fishpi.mobile.FishPiThemeOption
import dev.fishpi.mobile.FishPiThemeTokens
import dev.fishpi.mobile.apphost.AppearanceHost
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.kit.KitSkeletonBlock
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.shell.LayoutPicker
import dev.fishpi.mobile.ui.skins.SkinEditor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SkinLibraryRoute(appearance: AppearanceHost, onBack: () -> Unit, onMarket: () -> Unit) {
    var edit by rememberSaveable { mutableStateOf<String?>(null) }
    var copy by rememberSaveable { mutableStateOf(false) }
    var preview by rememberSaveable { mutableStateOf<String?>(null) }
    var remove by rememberSaveable { mutableStateOf<String?>(null) }
    var paste by rememberSaveable { mutableStateOf(false) }
    var pasted by rememberSaveable { mutableStateOf("") }
    var pasteError by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var overwrite by remember { mutableStateOf<Pair<String, kotlinx.coroutines.CompletableDeferred<Boolean>>?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) scope.launch {
            busy = true
            try {
                appearance.importPackage(uri.toString()) { label ->
                    val decision = kotlinx.coroutines.CompletableDeferred<Boolean>()
                    overwrite = label to decision
                    decision.await()
                }.onSuccess { it?.let { label -> FishPiNotifier.success("已导入并应用：$label") } }
                    .onFailure { FishPiNotifier.error(it.message ?: "导入失败") }
            } finally {
                overwrite = null
                busy = false
            }
        }
    }
    overwrite?.let { (label, decision) ->
        KitDialog(onDismissRequest = { decision.complete(false) }, title = "覆盖「$label」？", actions = {
            SkinPill("取消", { decision.complete(false) })
            SkinPill("覆盖并应用", { decision.complete(true) }, danger = true)
        }) { Text("已导入相同标识的主题包。覆盖会替换该皮肤的设置和资源。") }
    }
    var cropSource by remember { mutableStateOf<Uri?>(null) }
    var cropTarget by remember { mutableStateOf(WallpaperTarget.Room) }
    var pickTarget by remember { mutableStateOf(WallpaperTarget.Room) }
    val wallpaper = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    val resolver = context.contentResolver
                    val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, info) }
                    require(info.outWidth > 0 && info.outHeight > 0) { "无法读取这张图片，原壁纸未改变" }
                    resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                cropTarget = pickTarget
                cropSource = uri
            } catch (cancel: CancellationException) { throw cancel }
            catch (e: Exception) { FishPiNotifier.error(e.message ?: "无法使用该壁纸") }
            finally { busy = false }
        }
    }
    val selected = appearance.options.firstOrNull { it.key == appearance.key }
    val editing = appearance.options.firstOrNull { it.key == edit }
    if (editing != null) { SkinEditor(editing, copy, appearance::saveEdited) { edit = null }; return }
    val showing = appearance.options.firstOrNull { it.key == preview }
    if (showing != null) { SkinDetails(showing) { preview = null }; return }
    cropSource?.let { uri ->
        WallpaperCropper(uri, cropTarget, onCancel = { cropSource = null }) { path ->
            val target = cropTarget
            cropSource = null
            when (target) {
                WallpaperTarget.Room -> {
                    appearance.changeWallpaper(path)
                    FishPiNotifier.success("已设置聊天室个人壁纸")
                }
                WallpaperTarget.App -> {
                    appearance.changeAppWallpaper(path)
                    FishPiNotifier.success("已设置全局背景")
                }
            }
        }
        return
    }
    BackHandler(onBack = onBack)
    if (paste) KitDialog(onDismissRequest = { paste = false }, title = "导入视觉 JSON", actions = {
        SkinPill("取消", { paste = false })
        SkinPill("导入并应用", {
            runCatching { importVisualJson(pasted) }.mapCatching { appearance.importAndApply(it).getOrThrow() }.onSuccess { FishPiNotifier.success("已导入：$it"); paste = false; pasted = "" }.onFailure { pasteError = it.message ?: "JSON 无效" }
        }, enabled = pasted.isNotBlank(), prominent = true)
    }) {
        Text("创建独立皮肤，不导入包资源，保留当前布局。")
        KitTextField(
            value = pasted,
            onValueChange = { pasted = it; pasteError = "" },
            label = "粘贴 JSON",
            minLines = 4,
            maxLines = 8,
            singleLine = false,
            isError = pasteError.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        )
        if (pasteError.isNotEmpty()) Text(pasteError, color = Kit.colors.danger)
    }
    appearance.options.firstOrNull { it.key == remove }?.let { option ->
        KitDialog(onDismissRequest = { remove = null }, title = "删除「${option.label}」？", actions = {
            SkinPill("取消", { remove = null })
            SkinPill("删除", { val deleted = appearance.delete(option.key); if (deleted) FishPiNotifier.success("已删除皮肤") else FishPiNotifier.error("未能删除"); remove = null }, danger = true)
        }) { Text("删除后无法撤销，当前布局不会改变。") }
    }
    KitPageColumn(background = Kit.colors.bg) {
        SkinTopBar("皮肤库", onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("current") {
                CurrentLookCard(
                    appearance = appearance,
                    selected = selected,
                    busy = busy,
                    onRestoreDesign = { appearance.useDesign(); FishPiNotifier.success("已恢复布局设计配色") },
                    onPickWallpaper = { pickTarget = WallpaperTarget.Room; wallpaper.launch(arrayOf("image/*")) },
                    onClearWallpaper = { appearance.changeWallpaper(""); FishPiNotifier.success("已恢复皮肤默认壁纸") },
                    onPickApp = { pickTarget = WallpaperTarget.App; wallpaper.launch(arrayOf("image/*")) },
                    onClearApp = { appearance.changeAppWallpaper(""); FishPiNotifier.success("已恢复全局主题背景") },
                )
            }
            item("intake") {
                SkinIntakeCard(
                    busy = busy,
                    onImport = { picker.launch(arrayOf("*/*")) },
                    onPaste = { pasteError = ""; paste = true },
                    onMarket = onMarket,
                )
            }
            item("heading") {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("我的皮肤", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("${appearance.options.size} 款", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
                }
            }
            items(appearance.options, key = { it.key }) { option ->
                SkinOptionCard(
                    option = option,
                    applied = !appearance.designMode && option.key == appearance.key,
                    busy = busy,
                    onApply = { appearance.select(option.key); FishPiNotifier.success("已应用：${option.label}") },
                    onPreview = { preview = option.key },
                    onEdit = { copy = false; edit = option.key },
                    onCopy = { copy = true; edit = option.key },
                    onDelete = { remove = option.key },
                )
            }
        }
    }
}

@Composable
private fun SkinTopBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        KitIconAction(KitIcons.ChevronLeft, "返回", onBack)
        Text(
            title,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 26.sp, lineHeight = 32.sp),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurrentLookCard(
    appearance: AppearanceHost,
    selected: FishPiThemeOption?,
    busy: Boolean,
    onRestoreDesign: () -> Unit,
    onPickWallpaper: () -> Unit,
    onClearWallpaper: () -> Unit,
    onPickApp: () -> Unit,
    onClearApp: () -> Unit,
) {
    val wallpaperLabel = when {
        appearance.wallpaper.isNotBlank() -> "聊天室：使用个人壁纸"
        selected?.palette?.wallpaperImageUri != null -> "聊天室：使用皮肤壁纸"
        else -> "聊天室：使用主题底色"
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("当前外观", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                Text(
                    if (appearance.designMode) "布局设计" else selected?.label.orEmpty(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LayoutPicker()
                Text(
                    if (appearance.designMode) "A / B / C 分别使用原型设计配色。" else "布局为全局设置，切换皮肤不会改变布局。",
                    style = MaterialTheme.typography.labelMedium,
                    color = Kit.colors.muted,
                )
                if (!appearance.designMode) SkinPill("恢复布局设计配色", onRestoreDesign, enabled = !busy)
                KitHairline()
                Text("聊天壁纸", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                Text(wallpaperLabel, style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkinPill("选择个人壁纸", onPickWallpaper, enabled = !busy)
                    if (appearance.wallpaper.isNotBlank()) SkinPill("恢复主题壁纸", onClearWallpaper, enabled = !busy)
                }
                KitHairline()
                Text("全局背景", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                Text(
                    if (appearance.appImage != null) "全局：使用个人背景" else "全局：使用主题背景",
                    style = MaterialTheme.typography.labelMedium,
                    color = Kit.colors.muted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkinPill("选择全局背景", onPickApp, enabled = !busy)
                    if (appearance.appImage != null) SkinPill("恢复主题背景", onClearApp, enabled = !busy)
                }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkinIntakeCard(busy: Boolean, onImport: () -> Unit, onPaste: () -> Unit, onMarket: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("添加皮肤", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Kit.colors.muted)
                Text("导入 .fpt 主题包，或粘贴视觉 JSON 创建可编辑皮肤。", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkinPill("导入 .fpt 主题包", onImport, enabled = !busy, prominent = true)
                    SkinPill("粘贴视觉 JSON", onPaste, enabled = !busy)
                    SkinPill("前往扩展集市", onMarket, enabled = !busy)
                }
                if (busy) KitProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkinOptionCard(
    option: FishPiThemeOption,
    applied: Boolean,
    busy: Boolean,
    onApply: () -> Unit,
    onPreview: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val source = if (option.builtinPreset != null) "内置" else "自建"
    val mode = if (option.tokens.colorScheme == FishPiThemeColorScheme.Dark) "暗夜" else "日间"
    Column(Modifier.fillMaxWidth().padding(vertical = KitSpacing.sm), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SkinTiles(option.tokens, Modifier.size(46.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(option.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (applied) AppliedPill()
                }
                Text(option.description, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("$source · $mode", style = MaterialTheme.typography.labelSmall, color = Kit.colors.muted)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SkinPill(if (applied) "已应用" else "应用", onApply, enabled = !busy && !applied, prominent = !applied)
            SkinPill("查看预览", onPreview, enabled = !busy)
            if (option.rawJson != null) SkinPill("编辑", onEdit, enabled = !busy)
            SkinPill("另存副本", onCopy, enabled = !busy)
            if (option.rawJson != null) SkinPill("删除", onDelete, enabled = !busy, danger = true)
        }
        KitHairline()
    }
}

@Composable
private fun SkinTiles(tokens: FishPiThemeTokens, modifier: Modifier = Modifier) {
    val palette = with(tokens.colors) { listOf(base100, base200, accent, messageOutgoing) }
    Column(modifier.clip(RoundedCornerShape(14.dp)).padding(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            SwatchCell(palette[0], Modifier.weight(1f))
            SwatchCell(palette[1], Modifier.weight(1f))
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            SwatchCell(palette[2], Modifier.weight(1f))
            SwatchCell(palette[3], Modifier.weight(1f))
        }
    }
}

@Composable
private fun SwatchCell(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(color))
}

@Composable
private fun AppliedPill() {
    KitSurface(shape = CircleShape, color = Kit.colors.accent.copy(alpha = 0.14f), contentColor = Kit.colors.accent) {
        Text("使用中", Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SkinPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    prominent: Boolean = false,
    danger: Boolean = false,
) {
    val accentFill = prominent && Kit.colors.primaryFill
    val container = when {
        !enabled -> Kit.colors.soft.copy(alpha = 0.5f)
        accentFill -> Kit.colors.accent
        else -> Kit.colors.soft
    }
    val ink = when {
        !enabled -> Kit.colors.muted
        accentFill -> Kit.colors.primaryText
        danger -> Kit.colors.danger
        else -> Kit.colors.accent
    }
    KitSurface(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 38.dp), shape = CircleShape, color = container, contentColor = ink) {
        Box(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}


@Composable
private fun SkinDetails(option: FishPiThemeOption, close: () -> Unit) {
    BackHandler(onBack = close)
    KitPageColumn(background = Kit.colors.bg) {
        SkinTopBar("预览 · ${option.label}", close)
        LazyColumn(
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("hero") { SkinHero(option) }
            val pages = mapOf("chat" to "私信", "chatroom" to "聊天室", "home" to "首页", "article" to "帖子", "profile" to "资料")
            pages.forEach { (key, label) ->
                item(key) {
                    val uri = option.previewImageUris[key]
                    KitSurface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = Kit.colors.surface, contentColor = Kit.colors.text) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            if (uri.isNullOrBlank()) Text("此皮肤没有附带${label}预览", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted) else
                                SubcomposeAsyncImage(
                                    model = uri,
                                    imageLoader = rememberFishPiImageLoader(),
                                    contentDescription = "${label}包预览",
                                    modifier = Modifier.fillMaxWidth().aspectRatio(.8f).clip(RoundedCornerShape(14.dp)),
                                    contentScale = ContentScale.Fit,
                                    loading = { Box(Modifier.fillMaxWidth().aspectRatio(.8f), contentAlignment = Alignment.Center) { KitSkeletonBlock(Modifier.fillMaxSize()) } },
                                    error = { Box(Modifier.fillMaxWidth().aspectRatio(.8f), contentAlignment = Alignment.Center) { Text("预览资源不可用，请重新导入原包", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted) } },
                                )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkinHero(option: FishPiThemeOption) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SkinTiles(option.tokens, Modifier.size(46.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(option.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(option.description, style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                with(option.tokens.colors) { listOf(base100, base200, primary, secondary, accent, messageOutgoing) }.forEach { color ->
                    Box(Modifier.weight(1f).height(26.dp).clip(RoundedCornerShape(6.dp)).background(color))
                }
            }
            KitSurface(color = option.tokens.colors.messageOutgoing, contentColor = option.tokens.colors.baseContent, shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("自己发送的消息", style = MaterialTheme.typography.bodyMedium)
                    Text("配色预览", style = MaterialTheme.typography.labelMedium)
                }
            }
    }
}





