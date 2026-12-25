package dev.fishpi.mobile.feature.home

import android.content.Context
import dev.fishpi.mobile.core.ui.UiController
import dev.fishpi.mobile.data.HomeFeedAccount
import dev.fishpi.mobile.data.HomeFeedReviews
import dev.fishpi.mobile.data.HomeWorkSettings
import dev.fishpi.mobile.data.SessionStore
import dev.fishpi.mobile.data.homeFeedError
import dev.fishpi.mobile.feature.home.mapper.toHomeArticleUiModel
import dev.fishpi.mobile.feature.home.mapper.toHomeHotCommentUiModel
import dev.fishpi.mobile.feature.home.model.toDraft
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal class HomeController(
    context: Context,
    sessionHandle: Long,
    ownerName: String,
    noticeUnread: Long,
    scope: CoroutineScope = CoroutineScope(Dispatchers.Main.immediate),
) : UiController<HomeState, HomeAction> {
    private val scope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private val api = HomeFeedAccount(sessionHandle)
    private val reviews = HomeFeedReviews(context, sessionHandle)
    private val store = SessionStore(context.applicationContext)
    private val rewards = HomeRewards(api, reviews)
    private val _state = MutableStateFlow(
        HomeState(
            displayName = ownerName,
            noticeUnread = noticeUnread,
            workSettings = store.getHomeWorkSettings(),
            workSettingsDraft = store.getHomeWorkSettings().toDraft(),
        ),
    )
    override val state: StateFlow<HomeState> = _state

    private val _effects = MutableSharedFlow<HomeEffect>(extraBufferCapacity = 16)
    val effects: SharedFlow<HomeEffect> = _effects.asSharedFlow()

    private var initialized = false
    private var pollingActive = false
    private var activitySyncJob: Job? = null
    private var activitySyncRequest: Job? = null

    override fun dispatch(action: HomeAction) {
        when (action) {
            HomeAction.Initialize -> initialize()
            HomeAction.RefreshActivity -> syncHomeActivity()
            HomeAction.ClaimYesterdayLivenessReward -> claimLivenessReward()
            is HomeAction.LoadRecommended -> loadRecommendedArticles(page = 1, append = false)
            HomeAction.LoadMoreRecommended -> loadRecommendedArticles(_state.value.recommendedNextPage, append = true)
            HomeAction.LoadQuote -> loadQuote()
            is HomeAction.LoadHotComment -> loadHotComment(action.advance)
            is HomeAction.UpdateNoticeUnread -> _state.update { it.copy(noticeUnread = action.value) }
            HomeAction.OpenWorkSettings -> _state.update { it.copy(showWorkSettingsDialog = true, workSettingsDraft = it.workSettings.toDraft()) }
            HomeAction.DismissWorkSettings -> _state.update { it.copy(showWorkSettingsDialog = false, workSettingsDraft = it.workSettings.toDraft()) }
            is HomeAction.ChangeWorkStartTime -> updateDraft { it.copy(startTime = action.value) }
            is HomeAction.ChangeWorkEndTime -> updateDraft { it.copy(endTime = action.value) }
            is HomeAction.ChangeWeekendMode -> updateDraft {
                val mode = action.value.takeIf {
                    it in setOf(
                        HomeWorkSettings.WEEKEND_DOUBLE,
                        HomeWorkSettings.WEEKEND_SINGLE,
                        HomeWorkSettings.WEEKEND_CUSTOM,
                    )
                } ?: HomeWorkSettings.WEEKEND_DOUBLE
                it.copy(weekendMode = mode)
            }
            is HomeAction.ToggleCustomRestDay -> updateDraft {
                val day = action.day.coerceIn(1, 7)
                val nextDays = if (day in it.customRestDays) {
                    (it.customRestDays - day).ifEmpty { setOf(7) }
                } else {
                    it.customRestDays + day
                }
                it.copy(customRestDays = nextDays)
            }
            HomeAction.SaveWorkSettings -> saveWorkSettings()
        }
    }

    fun setActive(active: Boolean) {
        if (pollingActive == active) return
        pollingActive = active
        if (active) {
            if (initialized) {
                syncHomeActivity()
                startActivitySync()
            }
        } else {
            activitySyncJob?.cancel()
            activitySyncJob = null
            activitySyncRequest?.cancel()
            activitySyncRequest = null
        }
    }

    fun close() {
        scope.cancel()
        pollingActive = false
        activitySyncJob?.cancel()
        activitySyncJob = null
        activitySyncRequest?.cancel()
        activitySyncRequest = null
    }

    private fun initialize() {
        if (initialized) return
        initialized = true
        loadQuote()
        loadRecommendedArticles(page = 1, append = false)
        syncHomeActivity()
        startActivitySync()
    }

    private fun startActivitySync() {
        if (!pollingActive) return
        activitySyncJob?.cancel()
        activitySyncJob = scope.launch {
            while (true) {
                delay(HomeActivitySyncIntervalMs)
                syncHomeActivity()
            }
        }
    }

    private fun syncHomeActivity() {
        if (!pollingActive || activitySyncRequest?.isActive == true || _state.value.isRewarding) return
        activitySyncRequest = scope.launch {
            val checkin = try { api.checkin() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            if (checkin != null) _state.update { it.copy(activity = checkin) }
            val reward = try { api.reward() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            val pending = try { reviews.rewards().keys.toSet() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            _state.update { state -> state.copy(
                reward = reward,
                pendingRewards = pending ?: state.pendingRewards,
                rewardError = when {
                    pending == null -> "无法读取本机领取记录，请更新状态"
                    reward == null -> "奖励状态读取失败，请重试"
                    else -> null
                },
            ) }
        }
    }

    fun claimLivenessReward(reviewDate: Int? = null) {
        val snapshot = _state.value
        if (snapshot.isRewarding) return
        val reward = snapshot.reward
        val date = reviewDate ?: reward?.date ?: return
        if (reviewDate != null && date !in snapshot.pendingRewards) return
        if (reviewDate == null && (date in snapshot.pendingRewards || reward?.claimable != true || reward.claimed || snapshot.rewardError != null)) return
        activitySyncRequest?.cancel()
        _state.update { it.copy(isRewarding = true) }
        scope.launch {
            val result = rewards.submit(date, reviewDate != null)
            _state.update { state ->
                state.copy(
                    isRewarding = false,
                    pendingRewards = if (result.pendingDate == null) state.pendingRewards - date else state.pendingRewards + date,
                    reward = state.reward?.let { if (result.confirmed && it.date == date) it.copy(claimed = true, claimable = false) else it },
                    homeError = if (result.confirmed) null else result.message,
                )
            }
            if (result.confirmed) emitEffect(HomeEffect.ShowMessage(result.message))
            else emitEffect(HomeEffect.ShowError(result.message))
            syncHomeActivity()
        }
    }

    private fun loadRecommendedArticles(page: Int, append: Boolean) {
        val snapshot = _state.value
        if (snapshot.isLoadingRecommended || snapshot.isLoadingRecommendedMore || (append && !snapshot.recommendedHasMore)) return
        _state.update {
            it.copy(
                isLoadingRecommended = !append,
                isLoadingRecommendedMore = append,
                recommendedError = null,
            )
        }
        scope.launch {
            try {
                val result = api.articles(page)
                val mapped = result.rows.filterNot { it.pinned == true }.map { it.toHomeArticleUiModel() }
                _state.update {
                    it.copy(
                        recommendedArticles = if (append) {
                            (it.recommendedArticles + mapped).distinctBy { article -> article.id }
                        } else {
                            mapped
                        },
                        recommendedNextPage = result.page + 1,
                        recommendedHasMore = result.hasMore,
                        isLoadingRecommended = false,
                        isLoadingRecommendedMore = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { state ->
                    state.copy(
                        recommendedError = homeFeedError(e, "加载推荐帖子失败"),
                        isLoadingRecommended = false,
                        isLoadingRecommendedMore = false,
                    )
                }
            }
        }
    }

    private fun loadQuote() {
        scope.launch {
            val quote = fetchHomeQuote()
            _state.update { it.copy(quoteText = quote) }
        }
    }

    private fun loadHotComment(advance: Boolean) {
        val snapshot = _state.value
        if (snapshot.isLoadingHotComment) return
        if (advance && snapshot.hotComments.size > 1) {
            _state.update { it.copy(hotCommentIndex = (it.hotCommentIndex + 1) % it.hotComments.size) }
            return
        }
        if (!advance && snapshot.hotComments.isNotEmpty()) return
        _state.update { it.copy(isLoadingHotComment = true, hotCommentError = null) }
        scope.launch {
            try {
                val rows = api.hotComment().map { it.toHomeHotCommentUiModel() }
                _state.update {
                    it.copy(
                        hotComments = rows,
                        hotCommentIndex = if (rows.isEmpty()) 0 else it.hotCommentIndex.coerceIn(0, rows.lastIndex),
                        isLoadingHotComment = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        hotCommentError = homeFeedError(e, "加载社区热评失败"),
                        isLoadingHotComment = false,
                    )
                }
            }
        }
    }

    private fun saveWorkSettings() {
        val draft = _state.value.workSettingsDraft
        if (!draft.isValid) return
        val settings = draft.toSettings()
        store.saveHomeWorkSettings(settings)
        _state.update {
            it.copy(
                workSettings = settings,
                workSettingsDraft = settings.toDraft(),
                showWorkSettingsDialog = false,
            )
        }
    }

    private fun updateDraft(transform: (dev.fishpi.mobile.feature.home.model.HomeWorkSettingsDraft) -> dev.fishpi.mobile.feature.home.model.HomeWorkSettingsDraft) {
        _state.update { it.copy(workSettingsDraft = transform(it.workSettingsDraft)) }
    }

    private fun emitEffect(effect: HomeEffect) {
        _effects.tryEmit(effect)
    }

    private suspend fun fetchHomeQuote(): String = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL("https://api.mu-jie.cc/stray-birds/range?type=json").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
            }
            try {
                val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                JSONObject(text).optString("cn").trim().ifBlank { HomeQuoteFallback }
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(HomeQuoteFallback)
    }
}
