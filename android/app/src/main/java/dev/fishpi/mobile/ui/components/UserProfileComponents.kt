package dev.fishpi.mobile.ui.components

import dev.fishpi.mobile.ui.kit.KitIcons

import dev.fishpi.mobile.ui.theme.FishPiType
import dev.fishpi.mobile.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage

internal enum class FishPiAvatarFallback {
    Text,
    Icon,
}

@Composable
internal fun FishPiAvatar(
    avatarUrl: String,
    displayName: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    fallback: FishPiAvatarFallback = FishPiAvatarFallback.Text,
    shape: Shape = CircleShape,
    ringColor: Color? = null,
    ringWidth: Dp = 0.dp,
    fallbackBackground: Color? = null,
    fallbackContentColor: Color? = null,
) {
    val surfaceModifier = if (ringColor != null && ringWidth > 0.dp) {
        Modifier
            .border(ringWidth, ringColor, shape)
            .padding(ringWidth)
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(fallbackBackground ?: FishPiTheme.accent.copy(alpha = 0.10f))
            .then(surfaceModifier),
        contentAlignment = Alignment.Center,
    ) {
        val fallbackTint = fallbackContentColor ?: FishPiTheme.accent
        val fallbackContent: @Composable () -> Unit = {
            when (fallback) {
                FishPiAvatarFallback.Text -> Text(
                    text = displayName.fishPiAvatarInitial(),
                    color = fallbackTint,
                    fontWeight = FontWeight.SemiBold,
                )
                FishPiAvatarFallback.Icon -> Icon(
                    imageVector = KitIcons.AccountCircle,
                    contentDescription = contentDescription,
                    tint = fallbackTint,
                    modifier = Modifier.size(size * 0.66f),
                )
            }
        }
        if (avatarUrl.isNotBlank()) {
            SubcomposeAsyncImage(
                model = avatarUrl,
                imageLoader = rememberFishPiImageLoader(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                loading = { fallbackContent() },
                error = { fallbackContent() },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            fallbackContent()
        }
    }
}

@Composable
internal fun FishPiRoleBadge(role: String) {
    val imageUrl = fishPiRoleImageUrl(role)
    if (imageUrl != null) {
        FishPiAsyncImage(
            model = imageUrl,
            contentDescription = role,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .height(20.dp)
                .widthIn(min = 30.dp, max = 68.dp),
        )
    } else {
        Text(
            text = role,
            color = Color.White,
            fontSize = FishPiType.Size.micro,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(FishPiTheme.radiusField * 0.35f))
                .background(FishPiErrorRed)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

private fun String.fishPiAvatarInitial(): String =
    trim().firstOrNull()?.toString().orEmpty().ifBlank { "鱼" }

private fun fishPiRoleImageUrl(role: String): String? {
    val normalized = role.trim().lowercase()
    return when {
        normalized.isBlank() -> null
        normalized == "op" || role.contains("OP", ignoreCase = true) -> "https://file.fishpi.cn/opRole.png"
        normalized.contains("admin") || role.contains("管理员") -> "https://file.fishpi.cn/adminRole.png"
        role.contains("纪律委员") || normalized.contains("police") -> "https://file.fishpi.cn/policeRole.png"
        role.contains("超级会员") || normalized.contains("svip") -> "https://file.fishpi.cn/svipRole.png"
        role.contains("成员") || normalized.contains("member") || role.contains("会员") || normalized.contains("vip") -> "https://file.fishpi.cn/vipRole.png"
        role.contains("新手") || normalized.contains("new") -> "https://file.fishpi.cn/newRole.png"
        else -> null
    }
}
