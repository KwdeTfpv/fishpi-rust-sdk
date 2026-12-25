package dev.fishpi.mobile.feature.extensionstore

import dev.fishpi.mobile.data.ExtensionStoreClient
import dev.fishpi.mobile.data.ExtensionStoreComment
import dev.fishpi.mobile.data.ExtensionStoreHttpException
import dev.fishpi.mobile.data.ExtensionStoreItem
import dev.fishpi.mobile.data.ExtensionStoreSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class StoreDetail(
    val seed: ExtensionStoreItem,
    val selected: Long = seed.id,
    val item: ExtensionStoreItem? = null,
    val loadError: String = "",
    val versions: List<ExtensionStoreItem> = listOf(seed),
    val loadingVersions: Boolean = true,
    val versionError: String = "",
    val source: String = "",
    val result: String = "",
    val comments: List<ExtensionStoreComment> = emptyList(),
    val loadingComments: Boolean = false,
    val posting: Boolean = false,
    val commentError: String = "",
    val commentText: String = "",
)

internal class StoreDetails(
    private val state: MutableStateFlow<ExtensionStoreState>,
    private val scope: CoroutineScope,
    private val client: ExtensionStoreClient,
    private val renew: suspend (ExtensionStoreSession) -> ExtensionStoreSession?,
    private val inspect: () -> Unit,
) {
    private var versionsJob: Job? = null
    private var detailJob: Job? = null
    private var commentsJob: Job? = null

    private fun update(change: (StoreDetail) -> StoreDetail) {
        state.update { it.copy(detail = it.detail?.let(change)) }
    }

    fun close() {
        versionsJob?.cancel()
        detailJob?.cancel()
        commentsJob?.cancel()
        state.update { it.copy(detail = null) }
    }

    fun open(seed: ExtensionStoreItem) {
        close()
        state.update { it.copy(detail = StoreDetail(seed)) }
        loadVersions()
        loadDetail()
    }

    fun select(id: Long) {
        val current = state.value.detail ?: return
        if (current.selected == id || current.versions.none { it.id == id }) return
        commentsJob?.cancel()
        update { StoreDetail(it.seed, id, versions = it.versions, loadingVersions = it.loadingVersions, versionError = it.versionError) }
        loadDetail()
    }

    private suspend fun <T> read(request: (String?) -> T): T = withContext(Dispatchers.IO) {
        val session = state.value.session
        try {
            request(session?.accessToken)
        } catch (error: ExtensionStoreHttpException) {
            ensureActive()
            if (error.status != 401 || session == null) throw error
            request(renew(session)?.accessToken ?: throw error)
        }
    }

    fun loadVersions() {
        val seed = state.value.detail?.seed ?: return
        versionsJob?.cancel()
        update { it.copy(loadingVersions = true, versionError = "") }
        versionsJob = scope.launch {
            try {
                val versions = read { client.getItemVersions(seed.id, it) }
                update { it.copy(versions = (listOf(seed) + versions).distinctBy { v -> v.id }, loadingVersions = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                update { it.copy(loadingVersions = false, versionError = error.message ?: "版本获取失败") }
            }
        }
    }

    fun loadDetail() {
        val id = state.value.detail?.selected ?: return
        detailJob?.cancel()
        update { it.copy(loadError = "") }
        detailJob = scope.launch {
            try {
                val item = read { client.getItem(id, it) }
                require(item.id == id) { "项目详情与所选版本不一致" }
                update { it.copy(item = item, source = item.code) }
                inspect()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                update { it.copy(loadError = error.message ?: "加载详情失败") }
            }
        }
    }

    fun loadComments() {
        val detail = state.value.detail ?: return
        if (detail.posting || detail.loadingComments) return
        update { it.copy(loadingComments = true, commentError = "") }
        commentsJob = scope.launch {
            try {
                val rows = read { client.getItemComments(detail.selected, it) }
                update { it.copy(loadingComments = false, comments = rows) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                update { it.copy(loadingComments = false, commentError = error.message ?: "读取失败") }
            }
        }
    }

    fun editComment(text: String) = update { if (it.posting) it else it.copy(commentText = text) }

    fun postComment() {
        val detail = state.value.detail ?: return
        val session = state.value.session ?: return
        val text = detail.commentText.trim()
        if (detail.posting || detail.loadingComments || text.isEmpty()) return
        update { it.copy(posting = true, commentError = "") }
        commentsJob = scope.launch {
            try {
                val comment = withContext(Dispatchers.IO) { client.postItemComment(session.accessToken, detail.selected, text) }
                update { it.copy(posting = false, commentText = "", comments = (listOf(comment) + it.comments).distinctBy { row -> row.id }) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                if (error is ExtensionStoreHttpException && error.status == 401) renew(session)
                update { it.copy(posting = false, commentError = error.message ?: "发布失败") }
            }
        }
    }
}
