package dev.fishpi.mobile.feature.extensionstore

import dev.fishpi.mobile.data.ExtensionStoreItem
import dev.fishpi.mobile.data.ExtensionStoreUploadRequest

internal sealed interface ExtensionStoreAction {
    data object Initialize : ExtensionStoreAction
    data object Refresh : ExtensionStoreAction
    data object RetryAuth : ExtensionStoreAction
    data object LoadMore : ExtensionStoreAction
    data class ChangeFilter(val filter: StoreFilter) : ExtensionStoreAction
    data class ChangeQuery(val query: String) : ExtensionStoreAction
    sealed interface ItemAction : ExtensionStoreAction
    data class Purchase(val item: ExtensionStoreItem) : ItemAction
    data class Install(val item: ExtensionStoreItem) : ItemAction
    data object PreviewSource : ExtensionStoreAction
    data class OpenDetail(val item: ExtensionStoreItem) : ExtensionStoreAction
    data object CloseDetail : ExtensionStoreAction
    data class SelectVersion(val id: Long) : ExtensionStoreAction
    data object RetryDetail : ExtensionStoreAction
    data object RetryVersions : ExtensionStoreAction
    data object LoadComments : ExtensionStoreAction
    data class EditComment(val text: String) : ExtensionStoreAction
    data object PostComment : ExtensionStoreAction
    data class Upload(val request: ExtensionStoreUploadRequest) : ExtensionStoreAction
    data object LoadDrafts : ExtensionStoreAction
    data object LoadMoreDrafts : ExtensionStoreAction
    data class OpenDraft(val item: ExtensionStoreItem) : ExtensionStoreAction
    data object ClearEditingDraft : ExtensionStoreAction
    data class DeleteDraft(val item: ExtensionStoreItem) : ExtensionStoreAction
}
