package dev.fishpi.mobile.feature.pluginui

import dev.fishpi.mobile.core.ui.UiController
import dev.fishpi.mobile.domain.plugins.DocumentSession
import org.json.JSONObject

class PluginUiController private constructor() : UiController<PluginUiState, PluginUiAction> {
    private val session = DocumentSession()
    override val state = session.state
    val effects = session.effects
    override fun dispatch(action: PluginUiAction) { session.run(action) }
    fun attachOwner(owner: String) = session.attach(owner)
    fun detachOwner(owner: String) = session.detach(owner)
    fun retirePlugin(pluginId: String) = session.retire(pluginId)
    fun dispatchFrame(token: Long, action: PluginUiAction) { if (state.value.frameToken == token) dispatch(action) }
    fun streamCell(streamId: String): PluginStreamCell = session.cell(streamId)
    fun setActionHandler(handler: (pluginId: String, actionId: String, values: JSONObject) -> Unit) { session.handler = handler }
    fun open(pluginId: String, payload: JSONObject): JSONObject = session.run(PluginUiAction.Open(pluginId, payload))
    fun update(pluginId: String, payload: JSONObject): JSONObject = session.run(PluginUiAction.Update(pluginId, payload))
    fun close(pluginId: String? = null): JSONObject = session.run(PluginUiAction.Close(pluginId))
    fun clear(pluginId: String): JSONObject = session.run(PluginUiAction.Clear(pluginId))
    fun streamPush(pluginId: String, payload: JSONObject): JSONObject = session.run(PluginUiAction.StreamPush(pluginId, payload.optString("streamId"), payload.optString("delta"), payload.optBoolean("replace")))
    fun streamEnd(pluginId: String, payload: JSONObject): JSONObject = session.run(PluginUiAction.StreamEnd(pluginId, payload.optString("streamId"), payload.optString("finalText").takeIf { payload.has("finalText") }))
    companion object { private val instance = PluginUiController(); fun get(): PluginUiController = instance }
}
