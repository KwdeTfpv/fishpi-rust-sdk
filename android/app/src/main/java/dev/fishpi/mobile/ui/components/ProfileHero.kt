package dev.fishpi.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitSpacing

internal data class ProfileStatCell(val label: String, val unit: String, val value: String, val onClick: (() -> Unit)? = null)

@Composable
internal fun ProfileHero(
    backdrop: String,
    height: Dp,
    avatar: @Composable () -> Unit,
    title: String,
    subtitle: String,
    badge: (@Composable () -> Unit)? = null,
) {
    val heroShadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.45f), offset = androidx.compose.ui.geometry.Offset(0f, 1.5f), blurRadius = 4f)
    Box(Modifier.fillMaxWidth().height(height)) {
        ProfileBackdrop(backdrop)
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0f to Color.Transparent, 0.62f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.58f))),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(72.dp)
                .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.34f), 1f to Color.Transparent)),
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = Kit.sizes.page, vertical = KitSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(KitSpacing.xs),
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(KitSpacing.md)) {
                Box(
                    Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(Kit.colors.surface)
                        .padding(2.dp),
                ) {
                    Box(Modifier.fillMaxSize().clip(CircleShape)) { avatar() }
                }
                Column(Modifier.weight(1f).padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
                        Text(
                            title,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontSize = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                shadow = heroShadow,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        badge?.invoke()
                    }
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, color = Color.White.copy(alpha = 0.92f), shadow = heroShadow),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ProfileOverlayBar(
    title: String,
    background: Color,
    contentColor: Color,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).background(background).padding(horizontal = KitSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "返回", onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KitIcons.ChevronLeft, contentDescription = "返回", tint = contentColor)
            }
        } else {
            Spacer(Modifier.width(KitSpacing.sm))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}

@Composable
internal fun ProfileStatBar(cells: List<ProfileStatCell>) {
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cells.forEachIndexed { index, cell ->
            if (index > 0) {
                Box(Modifier.width(1.dp).fillMaxHeight().background(Kit.colors.outline))
            }
            val target = if (cell.onClick != null) {
                Modifier.clickable(role = Role.Button, onClickLabel = "查看${cell.label}", onClick = cell.onClick)
            } else {
                Modifier
            }
            Column(
                Modifier
                    .weight(1f)
                    .then(target)
                    .padding(vertical = KitSpacing.md, horizontal = KitSpacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        cell.value,
                        fontSize = if (cell.value.length > 8) 14.sp else 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (cell.unit.isNotBlank()) {
                        Text(
                            cell.unit,
                            fontSize = 11.sp,
                            color = Kit.colors.muted,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 2.dp, bottom = 2.dp),
                        )
                    }
                }
                Text(
                    cell.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = Kit.colors.muted,
                    maxLines = 1,
                )
            }
        }
    }
    KitHairline()
}

@Composable
private fun ProfileBackdrop(value: String) {
    when {
        value.startsWith("http") -> FishPiAsyncImage(value, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        value.isNotBlank() -> Box(
            Modifier.fillMaxSize().background(
                Color(remember(value) { runCatching { android.graphics.Color.parseColor(value) }.getOrDefault(0) }),
            ),
        )
        else -> Box(Modifier.fillMaxSize().background(Kit.colors.soft))
    }
}
