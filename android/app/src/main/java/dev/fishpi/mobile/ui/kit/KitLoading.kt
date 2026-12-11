package dev.fishpi.mobile.ui.kit

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.fishpi.mobile.R

@Composable
internal fun KitBrandLoading(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "brand-loading")
    val glow by pulse.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "brand-glow",
    )
    val plate = RoundedCornerShape(Kit.sizes.card)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(
            Modifier
                .size(72.dp)
                .clip(plate)
                .background(Kit.colors.soft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_fishpi_logo),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(46.dp).alpha(glow),
            )
        }
        Spacer(Modifier.height(KitSpacing.md))
        Text(
            title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = Kit.colors.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.alpha(0.55f + glow * 0.45f),
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Kit.colors.muted.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier.alpha(0.75f),
            )
        }
    }
}


@Composable
internal fun KitPageLoading(title: String, subtitle: String? = null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        KitBrandLoading(title, subtitle, Modifier.padding(horizontal = KitSpacing.xl))
    }
}

@Composable
internal fun KitPageCrossfade(loading: Boolean, title: String, subtitle: String? = null, content: @Composable () -> Unit) {
    Crossfade(targetState = loading, animationSpec = tween(220), label = "page-loading", modifier = Modifier.fillMaxSize()) { busy ->
        if (busy) KitPageLoading(title, subtitle) else content()
    }
}

@Composable
internal fun KitSkeletonBlock(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(Kit.sizes.control)) {
    val reduced = rememberReducedMotion()
    val base = Kit.colors.soft
    val sheen = Kit.colors.raised
    val sweep = if (reduced) {
        null
    } else {
        val transition = rememberInfiniteTransition(label = "kit-skeleton")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing)),
            label = "kit-skeleton-sweep",
        )
    }
    Box(
        modifier
            .clip(shape)
            .drawWithCache {
                val band = size.width * 0.6f + 1f
                onDrawBehind {
                    if (sweep == null) {
                        drawRect(base)
                    } else {
                        val center = -band + (size.width + band * 2f) * sweep.value
                        drawRect(Brush.horizontalGradient(listOf(base, sheen, base), startX = center - band, endX = center + band))
                    }
                }
            },
    )
}

@Composable
internal fun KitSkeletonRow(modifier: Modifier = Modifier, avatar: Boolean = true, lines: Int = 2) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = Kit.sizes.item, vertical = KitSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (avatar) KitSkeletonBlock(Modifier.size(38.dp), CircleShape)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(lines.coerceAtLeast(1)) { index ->
                KitSkeletonBlock(Modifier.fillMaxWidth(if (index == 0) 0.7f else 0.42f).height(13.dp))
            }
        }
    }
}

@Composable
internal fun KitSkeletonList(modifier: Modifier = Modifier, rows: Int = 4, avatar: Boolean = true) {
    Column(modifier.fillMaxWidth()) {
        repeat(rows.coerceAtLeast(1)) { KitSkeletonRow(avatar = avatar) }
    }
}
