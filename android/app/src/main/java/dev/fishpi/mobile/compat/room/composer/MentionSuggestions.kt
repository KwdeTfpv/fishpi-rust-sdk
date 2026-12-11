package dev.fishpi.mobile.compat.room.composer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.fishpi.mobile.feature.chat.model.ChatMentionCandidateUiModel
import dev.fishpi.mobile.ui.components.FishPiAvatar
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitIcons
import dev.fishpi.mobile.ui.kit.KitRadius
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitSurface
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.motion.FishPiMotion

@Composable
internal fun MentionSuggestions(
    candidates: List<ChatMentionCandidateUiModel>,
    query: String?,
    loading: Boolean,
    error: String?,
    onPick: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!loading && error == null && candidates.isEmpty()) return
    val colors = Kit.colors
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val enter by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = FishPiMotion.tweenFast(FishPiMotion.easingDecelerate),
        label = "mention-suggestions-enter",
    )
    KitSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = KitSpacing.sm, vertical = KitSpacing.xs)
            .graphicsLayer {
                alpha = enter
                translationY = (1f - enter) * 6.dp.toPx()
            },
        shape = RoundedCornerShape(KitRadius.control),
        color = colors.raised,
        contentColor = colors.text,
        border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.5f)),
    ) {
        Column(
            Modifier.semantics {
                contentDescription = "提及用户建议"
                liveRegion = LiveRegionMode.Polite
            },
        ) {
            if (loading && candidates.isNotEmpty()) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = colors.link,
                    trackColor = colors.raised,
                )
            }
            when {
                candidates.isNotEmpty() -> Column(
                    Modifier
                        .heightIn(max = KitSpacing.touch * 5)
                        .verticalScroll(rememberScrollState()),
                ) {
                    candidates.forEachIndexed { index, user ->
                        if (index > 0) {
                            KitHairline(startIndent = 56.dp)
                        }
                        MentionRow(user, query, colors.link, onPick)
                    }
                }
                loading -> MentionStatusRow(loading = true, text = "正在搜索用户…")
                error != null -> MentionErrorRow(error, onRetry)
                else -> MentionStatusRow(loading = false, text = "没有找到匹配的用户")
            }
        }
    }
}

@Composable
private fun MentionRow(
    user: ChatMentionCandidateUiModel,
    query: String?,
    accent: Color,
    onPick: (String) -> Unit,
) {
    val colors = Kit.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClickLabel = "提及 ${user.displayName}") { onPick(user.username) }
            .padding(horizontal = KitSpacing.md, vertical = KitSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        FishPiAvatar(
            avatarUrl = user.avatarUrl,
            displayName = user.displayName,
            contentDescription = user.displayName,
            size = 32.dp,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = highlightMatch(user.displayName, query, accent),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (user.displayName != user.username) {
                Text(
                    text = highlightMatch("@${user.username}", query, accent),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MentionStatusRow(loading: Boolean, text: String) {
    val colors = Kit.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = KitSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.link)
        } else {
            Icon(KitIcons.Search, contentDescription = null, tint = colors.muted, modifier = Modifier.size(18.dp))
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
    }
}

@Composable
private fun MentionErrorRow(error: String, onRetry: () -> Unit) {
    val colors = Kit.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(start = KitSpacing.md, end = KitSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
    ) {
        Icon(KitIcons.ErrorOutline, contentDescription = null, tint = colors.danger, modifier = Modifier.size(18.dp))
        Text(
            text = error,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.text,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        KitTextAction("重试", onRetry, compact = true)
    }
}

private fun highlightMatch(text: String, query: String?, accent: Color): AnnotatedString {
    val prefix = query.orEmpty()
    if (prefix.isBlank()) return AnnotatedString(text)
    val start = text.indexOf(prefix, ignoreCase = true)
    if (start < 0) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        addStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold), start, start + prefix.length)
    }
}
