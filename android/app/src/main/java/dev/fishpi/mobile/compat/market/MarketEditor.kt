package dev.fishpi.mobile.compat.market

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.plugin.PluginHeaderParser
import dev.fishpi.mobile.ui.kit.*
import dev.fishpi.mobile.ui.market.MarketConfirm
import org.json.JSONObject

@Composable
internal fun MarketEditor(initial: ExtensionStoreItem?, tab: String, busy: Boolean, submit: (ExtensionStoreUploadRequest) -> Unit, back: () -> Unit) {
    val theme = ExtensionStoreClient.TypeAppTheme; val plugin = ExtensionStoreClient.TypeAppExtension
    var type by rememberSaveable { mutableStateOf(initial?.type ?: if (tab == "主题") theme else plugin) }
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }; var description by rememberSaveable { mutableStateOf(initial?.description.orEmpty()) }
    var id by rememberSaveable { mutableStateOf(initial?.identifier.orEmpty()) }; var price by rememberSaveable { mutableStateOf(initial?.price ?: "0") }
    var language by rememberSaveable { mutableStateOf(initial?.language?.ifBlank { null } ?: if (type == theme) "json" else "javascript") }
    var source by remember { mutableStateOf(initial?.code.orEmpty()) }; var upgrade by rememberSaveable { mutableStateOf(initial?.upgradeFromId?.toString().orEmpty()) }
    var confirm by remember { mutableStateOf("") }; var error by remember { mutableStateOf("") }; var dirty by remember { mutableStateOf(false) }
    val close = { if (!busy) { if (dirty) confirm = "离开" else back() } }
    BackHandler(true, close)
    fun send(draft: Boolean) {
        error = when {
            name.isBlank() -> "请填写名称"
            !Regex("[A-Za-z0-9_.-]{3,100}").matches(id.trim()) -> "标识应为 3–100 位字母、数字、点、连字符或下划线"
            price.trim().toIntOrNull()?.let { it >= 0 } != true -> "请填写非负整数标价"
            language.isBlank() -> "请填写源码语言"
            upgrade.isNotBlank() && upgrade.trim().toLongOrNull()?.let { it > 0 } != true -> "升级来源必须是正整数项目 ID"
            !draft && source.isBlank() -> "请填写源码"
            !draft && type == theme && runCatching { JSONObject(source) }.isFailure -> "主题源码必须是有效 JSON 对象"
            !draft && type == plugin && PluginHeaderParser.parse(source) == null -> "未能读取 FishPiPlugin 元信息"
            else -> ""
        }
        if (error.isBlank()) submit(ExtensionStoreUploadRequest(name.trim(),description.trim(),id.trim(),price.trim(),type,source,language.trim(),upgrade.trim().toLongOrNull(),draft,initial?.id))
    }
    KitPageColumn {
        KitTopBar(if (initial == null) "新投稿" else "编辑草稿",close)
        LazyColumn(contentPadding = PaddingValues(Kit.sizes.page),verticalArrangement = Arrangement.spacedBy(Kit.sizes.item)) {
            item { Row(horizontalArrangement = Arrangement.spacedBy(KitSpacing.sm)) { listOf(theme to "主题", plugin to "插件").forEach { (value,title) -> KitChip(title, type == value, { type = value; language = if (type == theme) "json" else "javascript"; dirty = true }, enabled = !busy) } } }
            item { EditField("名称",name,busy) { name = it; dirty = true } }; item { EditField("说明",description,busy) { description = it; dirty = true } }
            item { EditField("标识",id,busy) { id = it; dirty = true } }; item { EditField("标价（积分）",price,busy) { price = it; dirty = true } }
            item { EditField("语言",language,busy) { language = it; dirty = true } }; item { EditField("升级来源项目 ID（选填）",upgrade,busy) { upgrade = it; dirty = true } }
            item { KitTextField(value = source, onValueChange = { source = it; dirty = true }, modifier = Modifier.fillMaxWidth(), enabled = !busy, label = "源码", minLines = 6, maxLines = 18, singleLine = false) }
            if (error.isNotBlank()) item { Text(error,color = Kit.colors.link) }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = KitSpacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(KitSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KitTextAction("保存草稿", { send(true) }, enabled = !busy)
                    Box(Modifier.weight(1f))
                    KitButton(if (busy) "正在提交…" else "发布投稿", { confirm = "发布" }, enabled = !busy)
                }
            }
        }
    }
    if (confirm.isNotEmpty()) MarketConfirm(if (confirm == "发布") "发布投稿？" else "放弃未保存修改？", if (confirm == "发布") "$name · $price 积分" else "未保存的字段将不会提交。",confirm,{ confirm = "" },{ val intent = confirm; confirm = ""; if (intent == "发布") send(false) else back() })
}

@Composable
private fun EditField(label: String, value: String, busy: Boolean, change: (String) -> Unit) { KitTextField(value = value, onValueChange = change, modifier = Modifier.fillMaxWidth(), enabled = !busy, label = label) }
