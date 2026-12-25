package dev.fishpi.mobile.feature.redpacket

sealed interface RedPacketAction {
    data class ConfirmSend(val form: RedPacketFormState, val acceptLoss: Boolean, val hideNextTime: Boolean = false) : RedPacketAction
    data object RestoreGestureReminder : RedPacketAction
    data class SearchReceivers(val query: String) : RedPacketAction
    data object RetryCatalog : RedPacketAction
    data object Dismiss : RedPacketAction
    data class GesturePicked(val value: Int) : RedPacketAction
    data class TypeChanged(val value: String) : RedPacketAction
    data class MoneyChanged(val value: String) : RedPacketAction
    data class CountChanged(val value: String) : RedPacketAction
    data class MessageChanged(val value: String) : RedPacketAction
    data class ToggleReceiver(val id: String) : RedPacketAction
}
