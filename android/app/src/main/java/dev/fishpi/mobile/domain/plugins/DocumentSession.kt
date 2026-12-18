package dev.fishpi.mobile.domain.plugins

import dev.fishpi.mobile.feature.pluginui.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

internal class DocumentSession {
    private var serial = 0L
    private data class Frame(val token: Long, var doc: PluginUiDocument, var form: PluginFormState, val cells: MutableMap<String, PluginStreamCell>)
    private val frames = mutableListOf<Frame>()
    private val mutableState = MutableStateFlow(PluginUiState())
    val state = mutableState.asStateFlow()
    private val events = MutableSharedFlow<PluginUiEffect>(extraBufferCapacity = 16)
    val effects = events.asSharedFlow()
    private var owner: String? = null
    @Volatile var handler: ((String, String, JSONObject) -> Unit)? = null

    @Synchronized fun attach(id: String) {
        require(id.isNotBlank())
        if (owner != id) {
            if (owner != null) frames.clear()
            owner = id
            emit()
        }
    }

    @Synchronized fun detach(id: String) {
        if (owner == id) { owner = null; frames.clear(); emit() }
    }

    @Synchronized fun retire(plugin: String) {
        frames.removeAll { it.doc.pluginId == plugin }; emit()
    }

    @Synchronized fun cell(id: String): PluginStreamCell = frames.lastOrNull()?.cells?.get(id) ?: PluginStreamCell()

    fun run(action: PluginUiAction): JSONObject = try {
        if (action is PluginUiAction.TriggerAction) {
            val (plugin, values) = synchronized(this) {
                val frame = checkNotNull(frames.lastOrNull()) { "没有打开的插件文档" }
                require(action.actionId.isNotBlank()) { "缺少插件动作" }
                val json = JSONObject()
                (frame.form.values + action.values).forEach { (name, field) ->
                    json.put(name, when (field) {
                        is PluginFormValue.Text -> field.value
                        is PluginFormValue.Bool -> field.value
                        is PluginFormValue.Number -> field.value
                        is PluginFormValue.Strings -> JSONArray(field.value)
                    })
                }
                frame.doc.pluginId to JSONObject().put("nodeId", action.nodeId).put("values", json)
            }
            checkNotNull(handler) { "插件尚未就绪" }.invoke(plugin, action.actionId, values)
        } else applyAction(action)
        JSONObject().put("ok", true)
    } catch (e: Exception) {
        val reason = e.message ?: "插件文档请求失败"
        if (action is PluginUiAction.TriggerAction) {
            synchronized(this) { mutableState.value = mutableState.value.copy(lastError = reason) }
            events.tryEmit(PluginUiEffect.ShowError(reason))
        }
        JSONObject().put("ok", false).put("error", reason)
    }

    @Synchronized private fun applyAction(action: PluginUiAction) {
        if (action is PluginUiAction.ClearError) { emit(); return }
        if (action is PluginUiAction.Close && frames.isEmpty()) { emit(); return }
        if (action is PluginUiAction.Clear && frames.isEmpty()) { emit(); return }
        fun owned(plugin: String, docId: String? = null) = checkNotNull(frames.lastOrNull { it.doc.pluginId == plugin && (docId.isNullOrBlank() || it.doc.id == docId) }) { "插件文档不存在或已关闭" }
        fun stream(plugin: String, id: String) = checkNotNull(frames.asReversed().firstNotNullOfOrNull { frame -> if (frame.doc.pluginId == plugin) frame.cells[id] else null }) { "流不属于该插件的打开文档" }
        fun change(name: String, value: PluginFormValue) {
            val frame = checkNotNull(frames.lastOrNull())
            require(frame.form.values[name]?.javaClass == value.javaClass) { "字段已失效" }
            frame.form = frame.form.put(name, value)
        }
        when (action) {
            is PluginUiAction.Open -> {
                check(owner != null) { "当前没有前台文档宿主" }
                require(action.pluginId.isNotBlank())
                val doc = PluginUiMapper.document(action.pluginId, action.payload).copy(open = true)
                val frame = Frame(++serial, doc, PluginFormState(), mutableMapOf()); bind(frame, doc)
                if (frames.lastOrNull()?.doc?.let { it.pluginId == doc.pluginId && it.id == doc.id } == true) frames.removeAt(frames.lastIndex)
                require(frames.size < 8) { "打开的插件页面过多" }; frames.add(frame)
            }
            is PluginUiAction.Update -> {
                val p = action.payload
                val docId = p.optString("id")
                val frame = owned(action.pluginId, docId)
                val doc = frame.doc
                val nodes = p.optJSONArray("nodes") ?: p.optJSONArray("children")
                bind(frame, doc.copy(title = p.optString("title").ifBlank { doc.title }, nodes = nodes?.let(PluginUiMapper::nodes) ?: doc.nodes, actions = p.optJSONArray("actions")?.let(PluginUiMapper::buttons) ?: doc.actions, error = if (p.has("error")) p.optString("error").takeIf(String::isNotBlank) else doc.error))
            }
            is PluginUiAction.Close -> {
                val target = action.pluginId?.let { owned(it) } ?: checkNotNull(frames.lastOrNull()) { "文档已关闭" }
                frames.removeAt(frames.indexOfLast { it === target })
            }
            is PluginUiAction.Clear -> { val target = owned(action.pluginId); bind(target, target.doc.copy(nodes = emptyList(), error = null)) }
            is PluginUiAction.StreamPush -> {
                val cell = stream(action.pluginId, action.streamId); check(!cell.done) { "流已结束" }
                if (action.replace) cell.set(action.delta) else cell.append(action.delta)
                return
            }
            is PluginUiAction.StreamEnd -> { val cell = stream(action.pluginId, action.streamId); if (!cell.done) cell.finish(action.finalText); return }
            is PluginUiAction.ChangeText -> change(action.name, PluginFormValue.Text(action.value))
            is PluginUiAction.ChangeBool -> change(action.name, PluginFormValue.Bool(action.value))
            is PluginUiAction.ChangeNumber -> { require(action.value.isFinite()); change(action.name, PluginFormValue.Number(action.value)) }
            is PluginUiAction.ChangeStrings -> change(action.name, PluginFormValue.Strings(action.value))
            PluginUiAction.ClearError -> Unit
            is PluginUiAction.TriggerAction -> error("动作需通过插件回传")
        }
        emit()
    }

    private fun bind(frame: Frame, doc: PluginUiDocument) {
        val values = mutableMapOf<String, PluginFormValue>(); val ids = mutableSetOf<String>()
        fun field(name: String, default: PluginFormValue) { values[name] = frame.form.values[name]?.takeIf { it.javaClass == default.javaClass } ?: default }
        fun visit(nodes: List<PluginUiNode>) { nodes.forEach { n -> when (n) {
            is PluginUiNode.Stream -> ids += n.streamId
            is PluginUiNode.Input -> field(n.name, PluginFormValue.Text(n.value))
            is PluginUiNode.Number -> field(n.name, PluginFormValue.Number(n.value))
            is PluginUiNode.Switch -> field(n.name, PluginFormValue.Bool(n.checked))
            is PluginUiNode.Select -> field(n.name, PluginFormValue.Text(n.value))
            is PluginUiNode.Chips -> field(n.name, PluginFormValue.Strings(n.values))
            is PluginUiNode.Slider -> field(n.name, PluginFormValue.Number(n.value.toDouble()))
            is PluginUiNode.Card -> visit(n.children)
            is PluginUiNode.Section -> visit(n.children)
            is PluginUiNode.Row -> visit(n.children)
            is PluginUiNode.Columns -> visit(n.children)
            is PluginUiNode.Tabs -> n.tabs.forEach { visit(it.children) }
            else -> Unit
        } } }
        visit(doc.nodes); frame.cells.keys.retainAll(ids); ids.forEach { frame.cells.getOrPut(it, ::PluginStreamCell) }
        frame.doc = doc; frame.form = PluginFormState(values)
    }

    private fun emit() {
        val current = frames.lastOrNull()
        mutableState.value = PluginUiState(current?.doc, frames.dropLast(1).map { it.doc }, current?.form ?: PluginFormState(), frameToken = current?.token ?: 0)
    }
}
