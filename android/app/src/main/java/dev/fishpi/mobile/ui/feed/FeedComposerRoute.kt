package dev.fishpi.mobile.ui.feed

import dev.fishpi.mobile.ui.kit.KitPageColumn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.fishpi.mobile.compat.feed.FeedImage
import dev.fishpi.mobile.compat.feed.rememberFeedMediaPicker
import dev.fishpi.mobile.compat.feed.rememberFeedMediaPreview
import dev.fishpi.mobile.domain.feed.FeedAction
import dev.fishpi.mobile.domain.feed.FeedAttachment
import dev.fishpi.mobile.domain.feed.FeedController
import dev.fishpi.mobile.domain.feed.FeedPublishStatus
import dev.fishpi.mobile.ui.kit.Kit
import dev.fishpi.mobile.ui.kit.KitButton
import dev.fishpi.mobile.ui.kit.KitChip
import dev.fishpi.mobile.ui.kit.KitDialog
import dev.fishpi.mobile.ui.kit.KitEmpty
import dev.fishpi.mobile.ui.kit.KitHairline
import dev.fishpi.mobile.ui.kit.KitPanel
import dev.fishpi.mobile.ui.kit.KitProgressBar
import dev.fishpi.mobile.ui.kit.KitSpacing
import dev.fishpi.mobile.ui.kit.KitTextField
import dev.fishpi.mobile.ui.kit.KitTextAction
import dev.fishpi.mobile.ui.kit.KitTopBar
import dev.fishpi.mobile.ui.nav.RouteBackEffect

@Composable
internal fun FeedComposerRoute(
    controller: FeedController,
    onBack: () -> Unit,
    onPublished: () -> Unit,
) {
    val draft by controller.draft.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val preview = rememberFeedMediaPreview()
    var showEmoji by rememberSaveable { mutableStateOf(false) }
    var confirmExit by rememberSaveable { mutableStateOf(false) }
    val picker = rememberFeedMediaPicker(
        onPicked = { uri, video -> controller.dispatch(FeedAction.PickAttachment(uri, video)) },
        onError = { controller.dispatch(FeedAction.PickerError(it)) },
    )
    LaunchedEffect(controller, draft.published) {
        if (draft.published) {
            controller.dispatch(FeedAction.ConsumePublication)
            onPublished()
        }
    }
    val leave: () -> Unit = {
        when {
            showEmoji -> showEmoji = false
            draft.editable && draft.hasDraft -> {
                focus.clearFocus()
                confirmExit = true
            }
            else -> onBack()
        }
    }
    RouteBackEffect(enabled = showEmoji || (draft.editable && draft.hasDraft), onBack = leave)
    KitPageColumn {
        KitTopBar(title = "发布清风明月", onBack = leave)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(Kit.sizes.page),
            verticalArrangement = Arrangement.spacedBy(Kit.sizes.item),
        ) {
            KitTextField(
                value = draft.text,
                onValueChange = { controller.dispatch(FeedAction.Edit(it)) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
                label = "记录此刻",
                enabled = draft.editable,
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) {
                item {
                    KitChip("相册 · 图片与视频", false, { focus.clearFocus(); picker.gallery() }, enabled = draft.editable)
                }
                item {
                    KitChip("拍照", false, { focus.clearFocus(); picker.camera() }, enabled = draft.editable)
                }
                item {
                    KitChip(
                        if (showEmoji) "收起表情" else "收藏表情",
                        false,
                        {
                            focus.clearFocus()
                            showEmoji = !showEmoji

                        },
                        enabled = draft.editable,
                    )
                }
            }
            if (showEmoji && draft.editable) FeedEmojiSelector(controller)
            draft.attachments.forEachIndexed { index, attachment ->
                FeedAttachmentCard(
                    attachment,
                    enabled = draft.editable,
                    preview = { focus.clearFocus(); preview(attachment.uri.toString(), attachment.video) },
                    retry = { controller.dispatch(FeedAction.RetryAttachment(attachment.id)) },
                    remove = { controller.dispatch(FeedAction.RemoveAttachment(attachment.id)) },
                )
                if (index != draft.attachments.lastIndex) KitHairline()
            }
            draft.error?.let { error ->
                Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            when (draft.status) {
                FeedPublishStatus.WaitingForUploads -> PublishProgress("正在等待附件上传…")
                FeedPublishStatus.Sending -> PublishProgress("正在发布…")
                FeedPublishStatus.Restoring, FeedPublishStatus.Checking -> PublishProgress("正在核对个人动态，避免重复发布…")
                FeedPublishStatus.Unconfirmed, FeedPublishStatus.RecoveryFailed -> Column(Modifier.fillMaxWidth()) {
                    KitEmpty("发布结果未知", "可以返回，稍后在当前会话重新打开并核对草稿。")
                    KitTextAction(
                        "重新核对",
                        {
                            controller.dispatch(
                                if (draft.status == FeedPublishStatus.RecoveryFailed) FeedAction.RestorePublication else FeedAction.CheckPublication,
                            )
                        },
                        compact = true,
                    )
                }
                FeedPublishStatus.Idle -> Unit
            }
        }
        KitButton(
            label = "发布动态",
            onClick = { focus.clearFocus(); showEmoji = false; controller.dispatch(FeedAction.Publish) },
            enabled = draft.editable && draft.text.isNotBlank() && !draft.published,
            modifier = Modifier.fillMaxWidth().padding(Kit.sizes.page),
        )
    }
    if (confirmExit) {
        KitDialog(
            onDismissRequest = { confirmExit = false },
            title = "离开编辑？",
            confirmLabel = "放弃草稿",
            dismissLabel = "保留草稿",
            onConfirm = { confirmExit = false; controller.dispatch(FeedAction.Discard); onBack() },
            actions = {
                KitTextAction("保留草稿", { confirmExit = false; onBack() })
                KitTextAction("放弃草稿", { confirmExit = false; controller.dispatch(FeedAction.Discard); onBack() })
            },
        ) {
            Text("草稿仅保留在当前登录会话；切换账号或关闭应用会丢失。", style = MaterialTheme.typography.bodyMedium, color = Kit.colors.muted)
        }
    }
}

@Composable
private fun PublishProgress(label: String) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = Kit.colors.muted)
}

@Composable
private fun FeedAttachmentCard(attachment: FeedAttachment, enabled: Boolean, preview: () -> Unit, retry: () -> Unit, remove: () -> Unit) {
    val type = if (attachment.video) "视频" else "图片"
    val status = when (attachment.status) {
        FeedAttachment.Status.Uploading -> "上传中"
        FeedAttachment.Status.Uploaded -> "已上传"
        FeedAttachment.Status.Failed -> "上传失败"
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm),
        ) {
            if (!attachment.video) {
                FeedImage(attachment.uri, "附件 ${attachment.number} 图片预览", Modifier.size(KitSpacing.touch).clip(MaterialTheme.shapes.medium))
            }
            Column(Modifier.weight(1f)) {
                Text("附件 ${attachment.number} · $type", style = MaterialTheme.typography.titleSmall)
                Text(if (attachment.referenced) status else "$status · 未引用", style = MaterialTheme.typography.bodySmall)
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(KitSpacing.xs)) {
            item { KitTextAction(if (attachment.video) "预览视频" else "预览图片", preview, compact = true) }
            if (attachment.status == FeedAttachment.Status.Failed) {
                item { KitTextAction("重试", retry, enabled = enabled, compact = true) }
            }
            item { KitTextAction("移除", remove, enabled = enabled, compact = true) }
        }
    }
}

@Composable
private fun FeedEmojiSelector(controller: FeedController) {
    dev.fishpi.mobile.compat.content.AccountEmojiTray(controller.sessionHandle, KitSpacing.touch * 5) { item ->
        controller.dispatch(FeedAction.PickEmoji(item.markdown))
    }
}


