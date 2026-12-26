package dev.fishpi.mobile.ui.content

import dev.fishpi.mobile.ui.kit.KitSurface

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitIconAction
import dev.fishpi.mobile.ui.kit.KitRadius
import dev.fishpi.mobile.ui.kit.KitSlider
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import coil3.BitmapImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.memory.MemoryCache
import dev.fishpi.mobile.FishPiImageUrls
import coil3.request.ImageRequest
import coil3.size.Precision
import dev.fishpi.mobile.FishPiOriginalImage
import dev.fishpi.mobile.FishPiNotifier
import dev.fishpi.mobile.compat.content.LocalContentSources
import dev.fishpi.mobile.rememberFishPiImageLoader
import dev.fishpi.mobile.ui.kit.KitProgressBar
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.media.withSharedImage
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.fishpi.mobile.ui.overlay.MediaOverlayRequest
import dev.fishpi.mobile.ui.overlay.PlaybackSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.fishpi.mobile.ui.kit.KitBrandLoading
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.media.saveImageToGallery
import dev.fishpi.mobile.ui.motion.FishPiMotion
import dev.fishpi.mobile.ui.motion.fishClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun MediaDeck(request: MediaOverlayRequest, dismiss: () -> Unit) {
    val sources = LocalContentSources.current
    KitSurface(modifier = Modifier.fillMaxSize()) {
        when (request) {
            is MediaOverlayRequest.Image -> {
                val entries = request.request.images
                val safe = remember(request) { entries.mapIndexedNotNull { i, src -> sources.resolve(src)?.let { i to it } } }
                if (safe.isNotEmpty() && safe.any { it.first == request.request.startIndex }) {
                    ImageDeck(safe.map { it.second }, safe.indexOfFirst { it.first == request.request.startIndex }, request.request.preview, dismiss)
                } else RejectedMedia(dismiss)
            }
            is MediaOverlayRequest.Video -> sources.resolve(request.url)?.let { VideoDeck(it, request.session, dismiss) } ?: RejectedMedia(dismiss)
        }
    }
}

@Composable
private fun RejectedMedia(dismiss: () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("不支持此媒体地址"); KitTextAction("返回", dismiss)
    }
}

@Composable
private fun ImageDeck(images: List<String>, initial: Int, initialPreview: Bitmap?, dismiss: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.roundToPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.roundToPx() }
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = initial) { images.size }
    val src = images[pager.currentPage]
    var zoomed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var actions by remember { mutableStateOf(false) }
    fun perform(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch { try { block() } catch (e: java.util.concurrent.CancellationException) { throw e } catch (e: Exception) { FishPiNotifier.error(e.message ?: "操作失败") } finally { busy = false } }
    }
    fun shareImage() = perform {
        context.withSharedImage(src) { uri ->
            val share = Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(share, "分享原图"))
        }
    }
    fun saveImage() = perform {
        withContext(Dispatchers.IO) { context.saveImageToGallery(src) }
        FishPiNotifier.success("已保存到相册")
    }
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) saveImage() else FishPiNotifier.error("没有存储权限，无法保存图片")
    }
    fun saveImageWithPermission() {
        val granted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        if (granted) saveImage() else storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }
    fun copyImageLink() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("图片链接", src))
        FishPiNotifier.success("已复制图片链接")
    }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = KitSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
            KitIconAction(KitIcons.Close, "关闭", dismiss, tint = Color.White)
            Text(
                "${pager.currentPage + 1} / ${images.size}",
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.72f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            KitIconAction(KitIcons.Share, "分享", onClick = { shareImage() }, tint = Color.White, enabled = !busy)
        }
        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().weight(1f), userScrollEnabled = !zoomed) { page ->
            var scale by remember(page) { mutableFloatStateOf(1f) }; var offset by remember(page) { mutableStateOf(Offset.Zero) }
            LaunchedEffect(scale, pager.currentPage) { if (page == pager.currentPage) zoomed = scale > 1f else { scale = 1f; offset = Offset.Zero } }
            BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
                val width = constraints.maxWidth.toFloat(); val height = constraints.maxHeight.toFloat()
                fun focus(position: Offset) = Offset(position.x - width / 2f, position.y - height / 2f)
                fun apply(zoom: Float, pan: Offset, pivot: Offset) {
                    val next = (scale * zoom).coerceIn(1f, 6f)
                    if (next <= 1.001f) { scale = 1f; offset = Offset.Zero; return }
                    val ratio = next / scale
                    val moved = (offset - pivot) * ratio + pivot + pan
                    val maxX = width * (next - 1f) / 2f; val maxY = height * (next - 1f) / 2f
                    scale = next
                    offset = Offset(moved.x.coerceIn(-maxX, maxX), moved.y.coerceIn(-maxY, maxY))
                }
                val loader = rememberFishPiImageLoader()
                val url = images[page]
                val preview = remember(url, loader, page, initial, initialPreview) {
                    fun cachedBitmap(key: String) = (loader.memoryCache?.get(MemoryCache.Key(key))?.image as? BitmapImage)
                        ?.bitmap?.takeUnless { it.isRecycled }
                    val frame = if (page == initial) initialPreview else null
                    (frame ?: cachedBitmap(url) ?: cachedBitmap(FishPiImageUrls.preview(url)))?.asImageBitmap()
                }
                val original = remember(context, url, screenWidthPx, screenHeightPx) {
                    ImageRequest.Builder(context)
                        .data(url)
                        .size(screenWidthPx, screenHeightPx)
                        .precision(Precision.INEXACT)
                        .apply { extras.set(FishPiOriginalImage, true) }
                        .build()
                }
                val painter = rememberAsyncImagePainter(original, loader, contentScale = ContentScale.Fit)
                val state by painter.state.collectAsState()
                val transform = Modifier.fillMaxSize().zoomable(
                    canPan = { scale > 1.001f },
                    onLongPress = { actions = true },
                    onTransform = { zoom, pan, centroid -> apply(zoom, pan, focus(centroid)) },
                    onDoubleTap = { position ->
                        if (scale > 1.001f) { scale = 1f; offset = Offset.Zero } else apply(2.5f, Offset.Zero, focus(position))
                    },
                ).graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y }
                Box(transform) {
                    if (state is AsyncImagePainter.State.Success) {
                        Image(painter, "原图 ${page + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    } else if (preview != null) {
                        Image(preview, "预览图 ${page + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                }
                if (state is AsyncImagePainter.State.Error) {
                    KitTextAction(
                        if (preview == null) "图片加载失败 · 重试" else "原图加载失败 · 重试",
                        onClick = painter::restart,
                        modifier = Modifier.align(if (preview == null) Alignment.Center else Alignment.BottomCenter).padding(KitSpacing.md),
                    )
                } else if (preview == null && state is AsyncImagePainter.State.Loading) {
                    KitBrandLoading("正在加载图片")
                }
            }
        }
        if (busy) KitProgressBar(progress = null, modifier = Modifier.fillMaxWidth())
    }
    AnimatedVisibility(
        visible = actions,
        enter = FishPiMotion.enterBottomSheet,
        exit = FishPiMotion.exitBottomSheet,
    ) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "关闭图片操作",
            ) { actions = false },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = KitRadius.hero, topEnd = KitRadius.hero))
                    .background(Kit.colors.raised).navigationBarsPadding().padding(top = KitSpacing.sm, bottom = KitSpacing.sm),
            ) {
                Text("图片操作", Modifier.semantics { heading() }.padding(horizontal = KitSpacing.xl, vertical = KitSpacing.sm), style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
                ImageAction("保存图片", Kit.colors.onRaised) { actions = false; saveImageWithPermission() }
                ImageAction("分享", Kit.colors.onRaised) { actions = false; shareImage() }
                ImageAction("复制链接", Kit.colors.onRaised) { actions = false; copyImageLink() }
                HorizontalDivider(color = Kit.colors.outline, modifier = Modifier.padding(horizontal = KitSpacing.xl))
                ImageAction("取消", Kit.colors.muted) { actions = false }
            }
        }
    }
    }
}

@Composable
private fun ImageAction(label: String, contentColor: Color, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).fishClickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.CenterStart) {
        Text(label, Modifier.padding(horizontal = KitSpacing.xl), style = MaterialTheme.typography.bodyLarge, color = contentColor)
    }
}

private fun Modifier.zoomable(
    canPan: () -> Boolean,
    onLongPress: () -> Unit,
    onTransform: (zoom: Float, pan: Offset, centroid: Offset) -> Unit,
    onDoubleTap: (Offset) -> Unit,
): Modifier = pointerInput(Unit) {
    var lastTapTime = 0L
    var lastTapPos = Offset.Zero
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val downTime = down.uptimeMillis
        var multi = false
        var moved = false
        var longPressed = false
        var upChange: PointerInputChange? = null
        while (true) {
            val remaining = viewConfiguration.longPressTimeoutMillis - (SystemClock.uptimeMillis() - downTime)
            val event = if (!longPressed && !multi && !moved && remaining > 0L) withTimeoutOrNull(remaining) { awaitPointerEvent() } else awaitPointerEvent()
            if (event == null) {
                longPressed = true
                onLongPress()
                continue
            }
            if (event.changes.count { it.pressed } >= 2) {
                multi = true
                val zoom = event.calculateZoom()
                val pan = event.calculatePan()
                if (zoom != 1f || pan != Offset.Zero) {
                    onTransform(zoom, pan, event.calculateCentroid())
                    event.changes.forEach { it.consume() }
                }
            } else {
                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                if (change != null) {
                    if (change.pressed) {
                        val delta = change.position - change.previousPosition
                        if (delta.getDistance() > viewConfiguration.touchSlop) moved = true
                        if (!longPressed && canPan() && delta.getDistance() > 0f) {
                            onTransform(1f, delta, change.position)
                            change.consume()
                        }
                    } else upChange = change
                }
            }
            if (!event.changes.any { it.pressed }) break
        }
        val up = upChange ?: return@awaitEachGesture
        if (multi || moved || longPressed) return@awaitEachGesture
        val duration = up.uptimeMillis - downTime
        val distance = (up.position - down.position).getDistance()
        if (duration > viewConfiguration.doubleTapTimeoutMillis || distance > viewConfiguration.touchSlop) return@awaitEachGesture
        val gap = up.uptimeMillis - lastTapTime
        val near = (up.position - lastTapPos).getDistance() <= viewConfiguration.touchSlop * 4f
        if (gap in 1L..viewConfiguration.doubleTapTimeoutMillis && near) {
            lastTapTime = 0L
            onDoubleTap(up.position)
        } else {
            lastTapTime = up.uptimeMillis
            lastTapPos = up.position
        }
    }
}

@Composable
private fun VideoDeck(src: String, borrowed: PlaybackSession?, dismiss: () -> Unit) {
    val context = LocalContext.current
    var revision by remember(src, borrowed) { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val active = remember(src, borrowed, revision, lifecycle) {
        runCatching { borrowed?.takeUnless { it.isReleased } ?: PlaybackSession(context) }.getOrNull()
    }
    if (active == null) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("播放器初始化失败")
            KitTextAction("重试", { revision++ })
            KitTextAction("返回", dismiss)
        }
        return
    }
    key(active, revision, lifecycle) {
        FullscreenPlayer(src, active, active !== borrowed, lifecycle, dismiss) { revision++ }
    }
}

@Composable
private fun FullscreenPlayer(src: String, active: PlaybackSession, owned: Boolean, lifecycle: Lifecycle, dismiss: () -> Unit, retry: () -> Unit) {
    val context = LocalContext.current
    var initialized by remember { mutableStateOf(false) }
    var problem by remember(active) { mutableStateOf<String?>(null) }
    var controls by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var progress by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(active.player.isPlaying) }
    var buffering by remember { mutableStateOf(active.player.playbackState == Player.STATE_BUFFERING) }
    var muted by remember(active) { mutableStateOf(active.player.volume <= 0f) }
    var drag by remember { mutableFloatStateOf(0f) }
    val dismissAt = with(LocalDensity.current) { 120.dp.toPx() }
    val scope = rememberCoroutineScope()
    DisposableEffect(active) {
        fun sync() {
            playing = active.player.isPlaying
            buffering = active.player.playbackState == Player.STATE_BUFFERING && active.player.playWhenReady
            if (!playing && !buffering) controls = true
        }
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { problem = error.localizedMessage ?: "播放器出错"; controls = true }
            override fun onEvents(player: Player, events: Player.Events) = sync()
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                active.player.pause()
                controls = true
            }
        }
        fun detach() {
            lifecycle.removeObserver(observer)
            active.player.removeListener(listener)
            if (owned) active.player.pause()
            active.exitFullscreen()
            if (owned) active.release()
        }
        try {
            active.enterFullscreen()
            active.player.addListener(listener)
            lifecycle.addObserver(observer)
            active.prepare(src, lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
            sync()
            initialized = true
        } catch (_: Exception) {
            detach()
            problem = "播放器初始化失败"
        }
        onDispose { if (initialized) detach() }
    }
    if (!initialized) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            problem?.let { Text(it); KitTextAction("重试", retry) }
            KitTextAction("返回", dismiss)
        }
        return
    }
    LaunchedEffect(active) {
        while (isActive) {
            val total = active.player.duration
            duration = if (total > 0L) total else 0L
            position = active.player.currentPosition.coerceAtLeast(0L)
            progress = if (duration > 0L) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
            playing = active.player.isPlaying
            delay(250)
        }
    }
    LaunchedEffect(controls, playing) {
        if (controls && playing) { delay(3200); controls = false }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).graphicsLayer {
        translationY = drag
        alpha = if (drag > 0f) (1f - drag / (dismissAt * 2f)).coerceIn(0.25f, 1f) else 1f
    }) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    player = active.player
                    keepScreenOn = active.player.isPlaying
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { it.player = null; it.keepScreenOn = false },
            update = { it.player = active.player; it.keepScreenOn = playing },
        )
        Box(
            Modifier.fillMaxSize()
                .pointerInput(active) { detectTapGestures { controls = !controls } }
                .pointerInput(active) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { change, amount -> change.consume(); drag = (drag + amount).coerceAtLeast(0f) },
                        onDragEnd = {
                            if (drag > dismissAt) dismiss()
                            else scope.launch { animate(drag, 0f) { value, _ -> drag = value } }
                        },
                        onDragCancel = { scope.launch { animate(drag, 0f) { value, _ -> drag = value } } },
                    )
                },
        )
        AnimatedVisibility(visible = controls, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = KitSpacing.sm, vertical = KitSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VideoIconButton(KitIcons.Close, "关闭", dismiss)
                    Spacer(Modifier.weight(1f))
                    VideoLabel(if (muted) "取消静音" else "静音") { muted = !muted; active.player.volume = if (muted) 0f else 1f }
                    Spacer(Modifier.width(KitSpacing.xs))
                    VideoLabel("系统播放器") { openWithSystem(context, src) { FishPiNotifier.error(it) } }
                }
                if (!playing && !buffering && problem == null) {
                    Box(
                        Modifier.align(Alignment.Center).size(64.dp).clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f)).clickable { active.play() },
                        contentAlignment = Alignment.Center,
                    ) { Icon(PlayGlyph, contentDescription = "播放", tint = Color.White, modifier = Modifier.size(30.dp)) }
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                        .navigationBarsPadding().padding(horizontal = KitSpacing.sm, vertical = KitSpacing.sm),
                ) {
                    KitSlider(progress.toDouble(), { fraction -> if (duration > 0L) active.player.seekTo((fraction * duration).toLong()) }, 0.0..1.0)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (playing || buffering) {
                            VideoLabel("暂停") { active.player.pause() }
                            Spacer(Modifier.width(KitSpacing.sm))
                        }
                        Text(clockOf(position), color = Color.White, style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.weight(1f))
                        Text(clockOf(duration), color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        if (buffering && problem == null) {
            KitBrandLoading("正在加载视频", modifier = Modifier.align(Alignment.Center))
        }
        problem?.let { message ->
            Column(Modifier.align(Alignment.Center).padding(horizontal = KitSpacing.lg), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(message, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                KitTextAction("应用内重试", { problem = null; active.retry() }, compact = true)
            }
        }
    }
}

private fun openWithSystem(context: Context, src: String, onFailure: (String) -> Unit) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(src), "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }.onFailure { onFailure("没有可用的系统播放器") }
}

@Composable
private fun VideoIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.minimumInteractiveComponentSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun VideoLabel(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        color = Color.White,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.heightIn(min = 32.dp).clip(RoundedCornerShape(KitRadius.control))
            .background(Color.Black.copy(alpha = 0.45f)).clickable(onClick = onClick)
            .padding(horizontal = KitSpacing.sm, vertical = 6.dp),
    )
}

private fun clockOf(millis: Long): String {
    val total = millis.coerceAtLeast(0L) / 1000L
    val hours = total / 3600L
    val minutes = total % 3600L / 60L
    val seconds = total % 60L
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, seconds) else "%02d:%02d".format(minutes, seconds)
}

private val PlayGlyph: ImageVector = ImageVector.Builder("Play", 24.dp, 24.dp, 24f, 24f)
    .addPath(addPathNodes("M8 5v14l11-7z"), fill = SolidColor(Color.White))
    .build()

