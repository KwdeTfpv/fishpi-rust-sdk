package dev.fishpi.mobile.feature.extensionstore

import dev.fishpi.mobile.core.ui.UiController
import dev.fishpi.mobile.data.ExtensionStoreClient
import dev.fishpi.mobile.data.ExtensionStoreHttpException
import dev.fishpi.mobile.data.ExtensionStoreItem
import dev.fishpi.mobile.data.ExtensionStoreSession
import dev.fishpi.mobile.data.ExtensionStoreUploadRequest
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.extensionStoreAccessToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class ExtensionStoreController(
    private val owner: Long,
    saveTheme: (String, Long, String) -> Result<String>,
    themeInstalled: (String, Long) -> Boolean,
    private val client: ExtensionStoreClient = ExtensionStoreClient.shared,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) : UiController<ExtensionStoreState, ExtensionStoreAction> {
    private val _state = MutableStateFlow(ExtensionStoreState())
    override val state: StateFlow<ExtensionStoreState> = _state

    private val _effects = MutableSharedFlow<ExtensionStoreEffect>(extraBufferCapacity = 16)
    val effects: SharedFlow<ExtensionStoreEffect> = _effects.asSharedFlow()

    private val installer = StoreInstaller(owner, client, saveTheme, themeInstalled)
    private val details = StoreDetails(_state, scope, client, ::authenticate, ::inspectInstallations)
    private var inspectionJob: Job? = null
    private var detailDownload: Job? = null
    private var initialized = false
    private val authMutex = Mutex()
    private var searchJob: Job? = null
    private var loadRequestId = 0
    private var draftsRequestId = 0
    private var draftOpenRequestId = 0

    override fun dispatch(action: ExtensionStoreAction) {
        when (action) {
            ExtensionStoreAction.Initialize -> initialize()
            ExtensionStoreAction.Refresh -> {
                if (_state.value.session == null) initialize(force = true) else loadStore(reset = true)
            }
            ExtensionStoreAction.RetryAuth -> initialize(force = true)
            ExtensionStoreAction.LoadMore -> loadStore(reset = false)
            is ExtensionStoreAction.ChangeFilter -> {
                _state.update { it.copy(selectedFilter = action.filter) }
                if (!_state.value.isAuthenticating || _state.value.session != null) loadStore(reset = true)
            }
            is ExtensionStoreAction.ChangeQuery -> {
                _state.update { it.copy(query = action.query) }
                searchJob?.cancel()
                searchJob = scope.launch {
                    delay(280)
                    loadStore(reset = true)
                }
            }
            is ExtensionStoreAction.Purchase -> purchaseItem(action.item)
            is ExtensionStoreAction.Install -> acquire(action.item, install = true)
            ExtensionStoreAction.PreviewSource -> _state.value.detail?.item?.let { acquire(it, install = false) }
            is ExtensionStoreAction.OpenDetail -> {
                detailDownload?.cancel()
                details.open(action.item)
            }
            ExtensionStoreAction.CloseDetail -> {
                detailDownload?.cancel()
                details.close()
            }
            is ExtensionStoreAction.SelectVersion -> {
                detailDownload?.cancel()
                details.select(action.id)
            }
            ExtensionStoreAction.RetryDetail -> details.loadDetail()
            ExtensionStoreAction.RetryVersions -> details.loadVersions()
            ExtensionStoreAction.LoadComments -> details.loadComments()
            is ExtensionStoreAction.EditComment -> details.editComment(action.text)
            ExtensionStoreAction.PostComment -> details.postComment()
            is ExtensionStoreAction.Upload -> uploadItem(action.request)
            ExtensionStoreAction.LoadDrafts -> loadDrafts(reset = true)
            ExtensionStoreAction.LoadMoreDrafts -> loadDrafts(reset = false)
            is ExtensionStoreAction.OpenDraft -> openDraft(action.item)
            ExtensionStoreAction.ClearEditingDraft -> _state.update { it.copy(editingDraft = null) }
            is ExtensionStoreAction.DeleteDraft -> deleteDraft(action.item)
        }
    }

    fun close() {
        searchJob?.cancel()
        scope.cancel()
    }

    private fun initialize(force: Boolean = false) {
        if (!force && initialized) return
        initialized = true
        scope.launch {
            val session = authenticate()
            loadStore(activeSession = session, reset = true)
        }
    }

    private suspend fun authenticate(expired: ExtensionStoreSession? = null): ExtensionStoreSession? = authMutex.withLock {
        if (expired != null && _state.value.session !== expired) return@withLock _state.value.session
        _state.update { it.copy(isAuthenticating = true, authError = null) }
        val result = try {
            withContext(Dispatchers.IO) {
                runCatching {
                    val token = extensionStoreAccessToken(owner)
                    client.exchangeToken(token)
                }
            }
        } catch (cancelled: CancellationException) {
            _state.update { it.copy(isAuthenticating = false) }
            throw cancelled
        }
        result.fold(
            onSuccess = { session ->
                _state.update { it.copy(session = session, isAuthenticating = false, authError = null) }
                session
            },
            onFailure = { throwable ->
                _state.update {
                    it.copy(session = null, isAuthenticating = false, authError = authFailureMessage(throwable))
                }
                null
            },
        )
    }

    private suspend fun authenticateIfNeeded(): ExtensionStoreSession? =
        _state.value.session ?: authenticate()

    private suspend fun <T> withAuth(block: suspend (String) -> T): T {
        val session = authenticateIfNeeded()
            ?: throw IllegalStateException(_state.value.authError ?: "集市登录失败")
        return try {
            block(session.accessToken)
        } catch (error: ExtensionStoreHttpException) {
            if (error.status != 401) throw error
            val renewed = authenticate(session) ?: throw error
            block(renewed.accessToken)
        }
    }

    private fun authFailureMessage(throwable: Throwable): String = when (throwable) {
        is AccountFailure -> "集市登录失败：${throwable.message ?: "摸鱼派登录已失效"}"
        else -> "集市登录失败：${throwable.message ?: "未知错误"}"
    }

    private fun loadStore(
        activeSession: ExtensionStoreSession? = _state.value.session,
        reset: Boolean = true,
    ) {
        if (!reset && !_state.value.list.canLoadMore) return
        val requestId = ++loadRequestId
        val snapshot = _state.value
        val nextPage = if (reset) 1 else snapshot.page + 1
        scope.launch {
            _state.update {
                it.copy(
                    list = if (reset) it.list.startingLoad() else it.list.loadingMore(),
                )
            }
            runCatching {
                withContext(Dispatchers.IO) {
                    val pageTask = async {
                        client.getPublishedItems(
                            search = snapshot.query.trim(),
                            type = snapshot.selectedFilter.type,
                            page = nextPage,
                            limit = 12,
                        )
                    }
                    val purchasesTask = if (reset) {
                        async {
                            if (activeSession == null) return@async snapshot.purchasedItems
                            try {
                                withAuth { client.getMyPurchases(it) }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                emitEffect(ExtensionStoreEffect.ShowError("读取已购项目失败，请刷新重试：${error.message ?: "未知错误"}"))
                                snapshot.purchasedItems
                            }
                        }
                    } else {
                        null
                    }
                    pageTask.await() to (purchasesTask?.await() ?: snapshot.purchasedItems)
                }
            }.onSuccess { (page, purchases) ->
                if (requestId == loadRequestId) {
                    _state.update {
                        val merged = if (reset) {
                            page.items
                        } else {
                            (it.items + page.items).distinctBy { item -> item.id }
                        }
                        it.copy(
                            items = merged,
                            total = page.total,
                            page = nextPage,
                            list = it.list.loadedMore(
                                isEmpty = merged.isEmpty(),
                                hasMore = page.items.isNotEmpty() && merged.size < page.total,
                            ),
                            purchasedItems = if (snapshot.purchasedItems !== it.purchasedItems) it.purchasedItems else purchases,
                        )
                    }
                    inspectInstallations()
                }
            }.onFailure { throwable ->
                if (requestId == loadRequestId) {
                    if (!reset || snapshot.items.isNotEmpty()) {
                        emitEffect(
                            ExtensionStoreEffect.ShowError(
                                if (reset) {
                                    "刷新失败：${throwable.message ?: "未知错误"}"
                                } else {
                                    "加载更多失败：${throwable.message ?: "未知错误"}"
                                },
                            ),
                        )
                    }
                    _state.update {
                        it.copy(
                            list = if (reset) {
                                it.list.failed(throwable.message ?: "鱼排扩展集市加载失败")
                            } else {
                                it.list.copy(isLoadingMore = false)
                            },
                        )
                    }
                }
            }
        }
    }

    private fun inspectInstallations() {
        inspectionJob?.cancel()
        val snapshot = _state.value
        val items = (listOfNotNull(snapshot.detail?.item) + snapshot.items + snapshot.purchasedItems).distinctBy { it.id }
        inspectionJob = scope.launch {
            try {
                val installations = installer.inspect(items, snapshot.detail)
                _state.update { it.copy(installations = installations) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                emitEffect(ExtensionStoreEffect.ShowError("读取安装状态失败：${error.message ?: "请刷新重试"}"))
            }
        }
    }

    private fun acquire(item: ExtensionStoreItem, install: Boolean) {
        val snapshot = _state.value
        if (snapshot.busyId != null || !snapshot.owns(item)) return
        val fromDetail = snapshot.detail != null
        if (fromDetail && snapshot.detail.item != item) return
        _state.update { it.copy(acquiringId = item.id, detail = it.detail?.copy(result = "")) }
        val job = scope.launch {
            try {
                val code = installer.download(item)
                ensureActive()
                if (fromDetail) _state.update { it.copy(detail = it.detail?.copy(source = code)) }
                if (install) {
                    val message = installer.install(item, code)
                    if (fromDetail) _state.update { it.copy(detail = it.detail?.copy(result = message)) }
                    else emitEffect(ExtensionStoreEffect.InstallationFinished(message, failed = false))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                val message = "操作失败：${error.message ?: "请求失败"}"
                if (fromDetail) _state.update { it.copy(detail = it.detail?.copy(result = message)) }
                else emitEffect(ExtensionStoreEffect.InstallationFinished(message, failed = true))
            } finally {
                _state.update { it.copy(acquiringId = null) }
                inspectInstallations()
            }
        }
        if (fromDetail) detailDownload = job
    }

    private fun purchaseItem(item: ExtensionStoreItem) {
        if (_state.value.busyId != null || _state.value.owns(item)) return
        if (item.price.trim().toIntOrNull()?.let { it >= 0 } != true) {
            emitEffect(ExtensionStoreEffect.ShowError("项目标价未知，无法购买"))
            return
        }
        scope.launch {
            _state.update { it.copy(purchasingId = item.id) }
            val purchased = runCatching {
                withContext(Dispatchers.IO) {
                    val session = authenticateIfNeeded() ?: error(_state.value.authError ?: "集市登录失败")
                    val purchasedItem = try {
                        client.purchaseItem(session.accessToken, item.id)
                    } catch (error: ExtensionStoreHttpException) {
                        if (error.status == 401) authenticate(session)
                        throw error
                    }
                    val purchases = runCatching {
                        withAuth { token -> client.getMyPurchases(token) }
                    }.getOrDefault(_state.value.purchasedItems)
                    purchasedItem to purchases
                }
            }
            purchased.onFailure { throwable ->
                _state.update { it.copy(purchasingId = null) }
                emitEffect(ExtensionStoreEffect.ShowError("购买失败：${throwable.message ?: "未知错误"}"))
                return@launch
            }
            val (purchasedItem, purchases) = purchased.getOrThrow()
            _state.update {
                it.copy(
                    purchasedItems = (purchases.filterNot { current -> current.id == purchasedItem.id } + purchasedItem.copy(isPurchased = true))
                        .sortedByDescending { current -> current.id },
                    purchasingId = null,
                )
            }
            inspectInstallations()
            emitEffect(ExtensionStoreEffect.ShowMessage("${item.displayName()} 已购买"))
        }
    }

    private fun uploadItem(request: ExtensionStoreUploadRequest) {
        if (_state.value.isUploading) return
        val draftId = request.draftId
        scope.launch {
            _state.update { it.copy(isUploading = true) }
            runCatching {
                withContext(Dispatchers.IO) {
                    withAuth { token ->
                        when {
                            draftId != null && !request.isDraft -> {
                                client.updateDraft(token, draftId, request.copy(isDraft = true))
                                client.publishDraft(token, draftId)
                            }
                            draftId != null -> client.updateDraft(token, draftId, request)
                            else -> client.uploadItem(token, request)
                        }
                    }
                }
            }.onSuccess {
                _state.update {
                    it.copy(
                        isUploading = false,
                        uploadSuccessCount = it.uploadSuccessCount + 1,
                    )
                }
                emitEffect(ExtensionStoreEffect.UploadFinished)
                emitEffect(ExtensionStoreEffect.ShowMessage(uploadSuccessMessage(request)))
                loadStore()
                if (_state.value.drafts.isNotEmpty() || _state.value.draftsList.isLoading) {
                    loadDrafts(reset = true)
                }
            }.onFailure { throwable ->
                _state.update { it.copy(isUploading = false) }
                emitEffect(
                    ExtensionStoreEffect.ShowError(
                        "${uploadActionLabel(request)}失败：${throwable.message ?: "未知错误"}",
                    ),
                )
            }
        }
    }

    private fun uploadActionLabel(request: ExtensionStoreUploadRequest): String =
        if (request.isDraft) "保存草稿" else "发布"

    private fun uploadSuccessMessage(request: ExtensionStoreUploadRequest): String =
        if (request.isDraft) "草稿已保存" else "发布成功，作品已进入审核流程"

    private fun deleteDraft(item: ExtensionStoreItem) {
        if (_state.value.deletingDraftId != null) return
        scope.launch {
            _state.update { it.copy(deletingDraftId = item.id) }
            runCatching {
                withContext(Dispatchers.IO) {
                    withAuth { token -> client.deleteItem(token, item.id) }
                }
            }.onSuccess {
                _state.update {
                    val remaining = it.drafts.filterNot { draft -> draft.id == item.id }
                    it.copy(
                        deletingDraftId = null,
                        drafts = remaining,
                        draftsList = it.draftsList.copy(isEmpty = remaining.isEmpty()),
                    )
                }
                emitEffect(ExtensionStoreEffect.ShowMessage("${item.displayName()} 已删除"))
            }.onFailure { throwable ->
                _state.update { it.copy(deletingDraftId = null) }
                emitEffect(ExtensionStoreEffect.ShowError("删除草稿失败：${throwable.message ?: "未知错误"}"))
            }
        }
    }


    private fun loadDrafts(reset: Boolean) {
        if (!reset && !_state.value.draftsList.canLoadMore) return
        val requestId = ++draftsRequestId
        val snapshot = _state.value
        val nextPage = if (reset) 1 else snapshot.draftsPage + 1
        scope.launch {
            _state.update {
                it.copy(
                    draftsList = if (reset) it.draftsList.startingLoad() else it.draftsList.loadingMore(),
                )
            }
            runCatching {
                withContext(Dispatchers.IO) {
                    withAuth { token -> client.getMyDrafts(token, page = nextPage, limit = 12) }
                }
            }.onSuccess { drafts ->
                if (requestId == draftsRequestId) {
                    _state.update {
                        val merged = if (reset) {
                            drafts
                        } else {
                            (it.drafts + drafts).distinctBy { draft -> draft.id }
                        }
                        it.copy(
                            drafts = merged,
                            draftsPage = nextPage,
                            draftsList = it.draftsList.loadedMore(
                                isEmpty = merged.isEmpty(),
                                hasMore = drafts.size >= 12,
                            ),
                        )
                    }
                }
            }.onFailure { throwable ->
                if (requestId == draftsRequestId) {
                    if (!reset || snapshot.drafts.isNotEmpty()) {
                        emitEffect(
                            ExtensionStoreEffect.ShowError(
                                if (reset) {
                                    "刷新草稿失败：${throwable.message ?: "未知错误"}"
                                } else {
                                    "加载更多草稿失败：${throwable.message ?: "未知错误"}"
                                },
                            ),
                        )
                    }
                    _state.update {
                        it.copy(
                            draftsList = if (reset) {
                                it.draftsList.failed(throwable.message ?: "草稿加载失败")
                            } else {
                                it.draftsList.copy(isLoadingMore = false)
                            },
                        )
                    }
                }
            }
        }
    }

    private fun openDraft(item: ExtensionStoreItem) {
        if (_state.value.openingDraftId != null) return
        val token = _state.value.session?.accessToken
        val requestId = ++draftOpenRequestId
        scope.launch {
            _state.update { it.copy(openingDraftId = item.id) }
            runCatching {
                withContext(Dispatchers.IO) { client.getItem(item.id, token) }
            }.onSuccess { full ->
                if (requestId == draftOpenRequestId) {
                    _state.update { it.copy(openingDraftId = null, editingDraft = full) }
                }
            }.onFailure { throwable ->
                if (requestId == draftOpenRequestId) {
                    _state.update { it.copy(openingDraftId = null) }
                    emitEffect(ExtensionStoreEffect.ShowError("打开草稿失败：${throwable.message ?: "未知错误"}"))
                }
            }
        }
    }

    private fun emitEffect(effect: ExtensionStoreEffect) {
        _effects.tryEmit(effect)
    }
}
