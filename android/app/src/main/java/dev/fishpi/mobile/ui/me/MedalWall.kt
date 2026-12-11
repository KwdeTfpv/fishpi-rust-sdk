package dev.fishpi.mobile.ui.me

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fishpi.mobile.feature.profile.ProfileMedal
import dev.fishpi.mobile.feature.profile.ProfileMedalImages
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitSkeletonBlock
import dev.fishpi.mobile.ui.kit.KitTextAction
import kotlinx.coroutines.CancellationException

@Composable
internal fun MedalWall(medals: List<ProfileMedal>, images: ProfileMedalImages, loading: Boolean, error: String?, expanded: Boolean, toggle: () -> Unit, more: (() -> Unit)? = null) {
    var detail by remember { mutableStateOf<ProfileMedal?>(null) }
    val visible = if (expanded) medals else medals.take(6)
    LaunchedEffect(images, medals) {
        visible.take(12).forEach { medal ->
            try { images.load(medal) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
        when {
            visible.isNotEmpty() -> {
                visible.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                        row.forEach { medal ->
                            key(medal.id) { MedalTile(medal, images, Modifier.weight(1f)) { detail = medal } }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            loading -> repeat(2) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                    repeat(3) { KitSkeletonBlock(Modifier.weight(1f).height(30.dp)) }
                }
            }
            error != null -> Text("未能读取勋章", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
            else -> Text("暂无勋章", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
        }
        if (!loading && medals.isNotEmpty()) {
            val label = when {
                more != null -> "全部勋章"
                expanded && medals.size > 6 -> "收起"
                medals.size > 6 -> "全部 ${medals.size}"
                else -> null
            }
            if (label != null) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    KitTextAction(label, more ?: toggle, compact = true)
                }
            }
        }
    }
    detail?.let { medal -> MedalDetail(medal) { detail = null } }
}

@Composable
internal fun MedalTile(medal: ProfileMedal, images: ProfileMedalImages, modifier: Modifier = Modifier, fillWidth: Boolean = true, open: (() -> Unit)? = null) {
    if (medal.name.isBlank()) return
    var art by remember(images, medal.id) { mutableStateOf(images.cached(medal)) }
    LaunchedEffect(images, medal.id) {
        if (art == null) try { art = images.load(medal) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { }
    }
    val bar = art?.bar?.takeIf { it != 0 }?.let(::Color) ?: Kit.colors.text.copy(alpha = 0.08f)
    val ink = art?.ink?.takeIf { it != 0 }?.let(::Color) ?: Kit.colors.text
    val icon = art?.icon
    val plateShape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .height(30.dp)
            .then(if (open != null) Modifier.clickable(role = Role.Button, onClickLabel = "查看勋章详情", onClick = open) else Modifier),
    ) {
        Box(
            Modifier
                .padding(start = 12.dp, top = 2.dp)
                .height(21.dp)
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier.wrapContentWidth())
                .clip(plateShape)
                .background(bar)
                .border(Kit.sizes.border, Kit.colors.text.copy(alpha = 0.16f), plateShape)
                .padding(start = 15.dp, end = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                medal.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = ink,
                fontSize = 10.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.Bold,
                style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
            )
        }
        Box(
            Modifier
                .align(Alignment.TopStart)
                .size(25.dp)
                .clip(CircleShape)
                .border(Kit.sizes.border, Kit.colors.text.copy(alpha = 0.22f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) Image(bitmap = icon, contentDescription = medal.name, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(medal.name.take(1), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ink)
        }
    }
}

@Composable
private fun MedalDetail(medal: ProfileMedal, close: () -> Unit) {
    KitDialog(
        onDismissRequest = close,
        title = medal.name,
        actions = { KitTextAction("关闭", close, compact = true) },
    ) {
            Column(verticalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                if (medal.type.isNotBlank()) Text(medal.type, style = MaterialTheme.typography.labelMedium, color = Kit.colors.accent)
                Text(medal.description.ifBlank { "暂无更多说明" }, style = MaterialTheme.typography.bodyMedium)
                Text(if (medal.expiresAt > 0) "有效期至 ${java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT).format(java.util.Date(medal.expiresAt))}" else "永久有效", style = MaterialTheme.typography.labelMedium, color = Kit.colors.muted)
            }
    }
}
