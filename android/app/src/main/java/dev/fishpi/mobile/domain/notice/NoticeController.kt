package dev.fishpi.mobile.domain.notice

import dev.fishpi.mobile.data.NoticeNative
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.accountData
import dev.fishpi.mobile.data.mapObjects
import dev.fishpi.mobile.realtime.RealtimeConnectionManager
import dev.fishpi.mobile.shared.message.toPlainSummary
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal enum class NoticeGroup(val label: String, val wire: String) {
    All("全部", "all"),
    Comment("评论", "commented"),
    Reply("回复", "reply"),
    AtMe("@我", "at"),
    Following("关注", "following"),
    Points("积分", "point"),
    Broadcast("广播", "broadcast"),
    System("系统公告", "sys-announce"),
    Other("其他", "other"),
}

internal enum class NoticeStatus(val label: String, val wire: String) {
    All("全部", "all"),
    Unread("未读", "unread"),
    Read("已读", "read"),
}

internal sealed interface NoticeLink {
    data class Room(val messageId: String?) : NoticeLink
    data class Article(val id: String) : NoticeLink
    data class User(val name: String) : NoticeLink
    object Points : NoticeLink
    data class Web(val url: String) : NoticeLink
}

internal data class NoticeActor(
    val name: String = "",
    val nickname: String = "",
    val avatar: String = "",
) {
    val displayName: String get() = nickname.ifBlank { name }
}

internal data class NoticeArticle(
    val id: String = "",
    val title: String = "",
    val preview: String = "",
    val commentCount: Long = 0L,
    val viewCount: Long = 0L,
    val permalink: String = "",
    val author: NoticeActor? = null,
)

internal data class NoticeComment(
    val id: String = "",
    val articleId: String = "",
    val content: String = "",
    val contentHtml: String = "",
    val permalink: String = "",
    val author: NoticeActor? = null,
)

internal data class CommunityNotice(
    val title: String, val detail: String, val kind: String, val time: String,
    val group: NoticeGroup, val unread: Boolean, val link: NoticeLink?, val at: Long = 0L,
    val id: String = "",
    val descriptionHtml: String = "",
    val actor: NoticeActor? = null,
    val article: NoticeArticle? = null,
    val comment: NoticeComment? = null,
    val url: String = "",
    val contentAvailable: Boolean = true,
    val type: Long = 0L,
    val category: String = "",
)

internal data class NoticeState(
    val unread: Long = 0L,
    val countKnown: Boolean = false,
    val groupUnread: Map<NoticeGroup, Long> = emptyMap(),
    val rows: List<CommunityNotice> = emptyList(),
    val group: NoticeGroup = NoticeGroup.All,
    val status: NoticeStatus = NoticeStatus.All,
    val loaded: Boolean = false,
    val loading: Boolean = true,
    val clearing: Boolean = false,
    val listError: String? = null,
    val countError: String? = null,
    val actionMessage: String? = null,
    val total: Long = 0L,
    val pages: Int = 0,
    val nextPage: Int = 1,
)

internal data class NoticeDetailState(
    val summary: CommunityNotice? = null,
    val notice: CommunityNotice? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val busy: Boolean = false,
    val message: String? = null,
)

private val NOTICE_GROUP = mapOf(
    "commented" to NoticeGroup.Comment,
    "reply" to NoticeGroup.Reply,
    "at" to NoticeGroup.AtMe,
    "following" to NoticeGroup.Following,
    "point" to NoticeGroup.Points,
    "broadcast" to NoticeGroup.Broadcast,
    "sys-announce" to NoticeGroup.System,
    "other" to NoticeGroup.Other,
)

private const val NOTICE_HOST = "fishpi.cn"

internal class NoticeController(private val owner: Long) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutable = MutableStateFlow(NoticeState())
    val state = mutable.asStateFlow()
    private val detailFlow = MutableStateFlow(NoticeDetailState())
    val detail = detailFlow.asStateFlow()
    private var countJob: Job? = null
    private var listJob: Job? = null
    private var moreJob: Job? = null
    private var detailJob: Job? = null
    private val prefetched = LinkedHashMap<String, CommunityNotice>()
    private val prefetching = mutableSetOf<String>()
    private var active = false
    private var center = false

    init {
        scope.launch {
            var version: Long? = null
            RealtimeConnectionManager.noticeState(owner).collect { stream ->
                val snapshot = stream.snapshot
                if (snapshot == null) {
                    version = null
                    if (stream.error != null && !stream.refreshing && active) {
                        mutable.update { it.copy(countError = stream.error) }
                    }
                    return@collect
                }
                if (snapshot.version != version) {
                    version = snapshot.version
                    val groups = groupUnread(snapshot.categories)
                    val grew = snapshot.unread > mutable.value.unread
                    mutable.update {
                        it.copy(
                            unread = snapshot.unread,
                            countKnown = true,
                            countError = null,
                            groupUnread = groups,
                        )
                    }
                    if (grew && center && !mutable.value.loading && active) loadFirstPage()
                }
                if (stream.error != null && !stream.refreshing && active) {
                    mutable.update { it.copy(countError = stream.error) }
                }
            }
        }
    }

    fun setVisible(visible: Boolean, centerVisible: Boolean) {
        val entering = visible && !active
        val opening = visible && centerVisible && (!center || !active)
        active = visible
        center = centerVisible
        if (entering || opening) refresh()
    }

    fun refresh() {
        if (!active) return
        mutable.update { it.copy(actionMessage = null) }
        RealtimeConnectionManager.refreshNotices(owner)
        loadCounts()
        if (center) loadFirstPage()
    }

    fun selectGroup(group: NoticeGroup) {
        if (mutable.value.group == group) return
        mutable.update {
            it.copy(
                group = group,
                rows = emptyList(),
                loaded = false,
                loading = true,
                listError = null,
                pages = 0,
                nextPage = 1,
            )
        }
        if (active && center) loadFirstPage()
    }

    fun selectStatus(status: NoticeStatus) {
        if (mutable.value.status == status) return
        mutable.update {
            it.copy(
                status = status,
                rows = emptyList(),
                loaded = false,
                loading = true,
                listError = null,
                pages = 0,
                nextPage = 1,
            )
        }
        if (active && center) loadFirstPage()
    }

    fun loadMore() {
        val current = mutable.value
        if (!active || !center || current.loading || current.clearing || !current.loaded) return
        if (current.nextPage > current.pages) return
        if (moreJob?.isActive == true) return
        val page = current.nextPage
        val group = current.group
        val status = current.status
        moreJob = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    accountData(NoticeNative.page(owner, group.wire, status.wire, page))
                }
                val array = result.getJSONArray("rows")
                val appended = array.mapObjects { it.toCommunityNotice() }
                    .sortedByDescending { it.at }
                mutable.update { latest ->
                    if (latest.nextPage != page || latest.group != group || latest.status != status) latest
                    else latest.copy(
                        rows = (latest.rows + appended).distinctBy { it.id }.sortedByDescending { it.at },
                        pages = result.getInt("pageCount"),
                        total = result.optLong("total"),
                        nextPage = page + 1,
                        listError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.update { it.copy(listError = noticeError(e)) }
            }
        }
    }

    fun openDetail(summary: CommunityNotice) {
        detailJob?.cancel()
        if (summary.id.isBlank()) {
            detailFlow.value = NoticeDetailState(
                summary = summary,
                notice = summary,
                error = "通知不存在或已删除。",
            )
            return
        }
        val id = summary.id
        val cached = prefetched.remove(id)
        detailFlow.value = NoticeDetailState(summary = summary, notice = cached ?: summary, loading = cached == null)
        if (summary.unread) readQuietly(id)
        if (cached != null) {
            mutable.update { state -> state.copy(rows = state.rows.map { row -> if (row.id == id) cached else row }) }
            return
        }
        detailJob = scope.launch {
            try {
                val row = withContext(Dispatchers.IO) { accountData(NoticeNative.detail(owner, id)) }
                val notice = row.toCommunityNotice()
                detailFlow.update {
                    if (it.summary?.id != id) it
                    else it.copy(summary = notice, notice = notice, loading = false, error = null)
                }
                mutable.update { state ->
                    state.copy(rows = state.rows.map { row -> if (row.id == id) notice else row })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                detailFlow.update {
                    if (it.summary?.id != id) it
                    else it.copy(loading = false, error = noticeError(e))
                }
            }
        }
    }

    fun prefetchDetail(summary: CommunityNotice) {
        val id = summary.id
        if (id.isBlank() || id in prefetched || !prefetching.add(id)) return
        scope.launch {
            try {
                val row = withContext(Dispatchers.IO) { accountData(NoticeNative.detail(owner, id)) }
                val notice = row.toCommunityNotice()
                if (notice.id.isNotBlank()) {
                    prefetched[id] = notice
                    while (prefetched.size > 4) prefetched.remove(prefetched.keys.first())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                prefetching.remove(id)
            }
        }
    }

    private fun readQuietly(id: String) {
        scope.launch {
            try {
                val changed = withContext(Dispatchers.IO) {
                    accountData(NoticeNative.change(owner, "read-one", id, UUID.randomUUID().toString())).getLong("changed")
                }
                mutable.update { state ->
                    state.copy(
                        rows = state.rows.mapNotNull { row ->
                            when {
                                row.id != id -> row
                                state.status == NoticeStatus.Unread -> null
                                else -> row.copy(unread = false)
                            }
                        },
                        unread = (state.unread - changed).coerceAtLeast(0),
                    )
                }
                detailFlow.update { it.copy(notice = it.notice?.copy(unread = false), summary = it.summary?.copy(unread = false)) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    fun closeDetail() {
        detailJob?.cancel()
        detailFlow.value = NoticeDetailState()
    }

    fun markDetailRead() {
        val current = detailFlow.value
        val notice = current.notice ?: return
        if (notice.id.isBlank() || current.busy || !notice.unread) return
        detailFlow.update { it.copy(busy = true, message = null) }
        scope.launch {
            try {
                val changed = withContext(Dispatchers.IO) {
                    accountData(NoticeNative.change(owner, "read-one", notice.id, UUID.randomUUID().toString()))
                        .getLong("changed")
                }
                val read = notice.copy(unread = false)
                detailFlow.update {
                    if (it.notice?.id != notice.id) it
                    else it.copy(summary = it.summary?.copy(unread = false), notice = read, busy = false, message = "变更 $changed 条")
                }
                mutable.update {
                    it.copy(
                        rows = it.rows.map { row -> if (row.id == notice.id) row.copy(unread = false) else row },
                        actionMessage = "变更 $changed 条",
                    )
                }
                loadCounts()
                if (center) loadFirstPage()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                detailFlow.update {
                    if (it.notice?.id != notice.id) it
                    else it.copy(busy = false, message = "标记失败：${noticeError(e)}")
                }
            }
        }
    }

    fun deleteDetail() {
        val current = detailFlow.value
        val notice = current.notice ?: current.summary ?: return
        if (notice.id.isBlank() || current.busy) return
        detailFlow.update { it.copy(busy = true, message = null) }
        scope.launch {
            try {
                val changed = withContext(Dispatchers.IO) {
                    accountData(NoticeNative.change(owner, "delete-one", notice.id, UUID.randomUUID().toString()))
                        .getLong("changed")
                }
                mutable.update {
                    it.copy(
                        rows = it.rows.filterNot { row -> row.id == notice.id },
                        actionMessage = "变更 $changed 条",
                    )
                }
                detailFlow.update {
                    if (it.notice?.id == notice.id || it.summary?.id == notice.id) NoticeDetailState() else it
                }
                loadCounts()
                if (center) loadFirstPage()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                detailFlow.update {
                    if (it.notice?.id != notice.id) it
                    else it.copy(busy = false, message = "删除失败：${noticeError(e)}")
                }
            }
        }
    }

    fun markRead() = markRead(NoticeGroup.All)

    fun markRead(group: NoticeGroup) {
        val current = mutable.value
        if (current.clearing || !retryable(current, group)) return
        listJob?.cancel()
        moreJob?.cancel()
        mutable.update { it.copy(clearing = true, actionMessage = null) }
        scope.launch {
            try {
                val changed = withContext(Dispatchers.IO) {
                    accountData(NoticeNative.change(owner, "read-group", group.wire, UUID.randomUUID().toString()))
                        .getLong("changed")
                }
                val unread = if (group == NoticeGroup.All) 0L else (current.groupUnread[group] ?: 0L)
                mutable.update {
                    it.copy(
                        unread = (it.unread - unread).coerceAtLeast(0L),
                        countKnown = true,
                        countError = null,
                        groupUnread = if (group == NoticeGroup.All) it.groupUnread.mapValues { 0L }
                        else it.groupUnread + (group to 0L),
                        rows = if (group == NoticeGroup.All) it.rows.map { row -> row.copy(unread = false) }
                        else it.rows.map { row -> if (row.group == group) row.copy(unread = false) else row },
                        actionMessage = "变更 $changed 条",
                    )
                }
                loadCounts()
                if (center) loadFirstPage()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.update { it.copy(actionMessage = "标记失败：${noticeError(e)}") }
            } finally {
                mutable.update { it.copy(clearing = false) }
            }
        }
    }

    fun deleteGroup(group: NoticeGroup) {
        if (group == NoticeGroup.All) return
        val current = mutable.value
        if (current.clearing) return
        listJob?.cancel()
        moreJob?.cancel()
        mutable.update { it.copy(clearing = true, actionMessage = null) }
        scope.launch {
            try {
                val changed = withContext(Dispatchers.IO) {
                    accountData(NoticeNative.change(owner, "delete-group", group.wire, UUID.randomUUID().toString()))
                        .getLong("changed")
                }
                val unread = current.groupUnread[group] ?: 0L
                mutable.update {
                    it.copy(
                        unread = (it.unread - unread).coerceAtLeast(0L),
                        groupUnread = it.groupUnread + (group to 0L),
                        actionMessage = "已删除 $changed 条",
                    )
                }
                loadCounts()
                if (current.group == group) loadFirstPage()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.update { it.copy(actionMessage = "删除失败：${noticeError(e)}") }
            } finally {
                mutable.update { it.copy(clearing = false) }
            }
        }
    }

    fun close() {
        active = false
        scope.cancel()
    }

    private fun retryable(current: NoticeState, group: NoticeGroup): Boolean =
        if (group == NoticeGroup.All) current.unread > 0L || current.rows.any { it.unread }
        else (current.groupUnread[group] ?: 0L) > 0L || current.rows.any { it.group == group && it.unread }

    private fun loadCounts() {
        countJob?.cancel()
        countJob = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { accountData(NoticeNative.counts(owner)) }
                val categories = result.getJSONObject("categories")
                val values = categories.keys().asSequence().associateWith { categories.getLong(it) }
                mutable.update {
                    it.copy(
                        unread = result.getLong("unread"),
                        countKnown = true,
                        groupUnread = groupUnread(values),
                        countError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.update { it.copy(countError = noticeError(e)) }
            }
        }
    }

    private fun loadFirstPage() {
        listJob?.cancel()
        moreJob?.cancel()
        val group = mutable.value.group
        val status = mutable.value.status
        mutable.update { it.copy(loading = true, listError = null) }
        listJob = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    accountData(NoticeNative.page(owner, group.wire, status.wire, 1))
                }
                val array = result.getJSONArray("rows")
                val rows = array.mapObjects { it.toCommunityNotice() }
                    .sortedByDescending { it.at }
                mutable.update { latest ->
                    if (latest.group != group || latest.status != status) latest
                    else latest.copy(
                        rows = rows,
                        loaded = true,
                        loading = false,
                        listError = null,
                        total = result.optLong("total"),
                        pages = result.getInt("pageCount"),
                        nextPage = 2,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.update {
                    if (it.group != group || it.status != status) it
                    else it.copy(loading = false, listError = noticeError(e))
                }
            }
        }
    }
}

private fun groupUnread(categories: Map<String, Long>): Map<NoticeGroup, Long> =
    NoticeGroup.entries.associateWith { group ->
        if (group == NoticeGroup.All) 0L
        else categories.entries.sumOf { (wire, count) -> if (NOTICE_GROUP[wire] == group) count else 0L }
    }

private fun JSONObject.toCommunityNotice(): CommunityNotice {
    val category = optString("category")
    val descriptionHtml = optString("descriptionHtml")
    val contentAvailable = optBoolean("contentAvailable", optBoolean("available", true))
    val at = optLong("createdAt")
    val article = optJSONObject("article")?.toArticle()
    val comment = optJSONObject("comment")?.toComment()
    val rawUrl = optString("url")
        .ifBlank { article?.permalink.orEmpty() }
        .ifBlank { comment?.permalink.orEmpty() }
    val group = NOTICE_GROUP[category] ?: NoticeGroup.Other
    val title = optString("title").ifBlank { noticeKind(category) }
    val detail = optString("description").ifBlank { descriptionHtml.toPlainSummary(fromHtml = true) }
    val actor = optJSONObject("actorInfo")?.toActor() ?: comment?.author ?: article?.author
    val duplicated = detail.isBlank() || detail.replace(" ", "") == title.replace(" ", "")
    val shownDetail = if (group == NoticeGroup.Following && actor != null && duplicated) {
        buildString {
            append(actor.displayName)
            if (actor.name.isNotBlank() && actor.name != actor.displayName) append(" @").append(actor.name)
            article?.title?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
        }
    } else detail
    val base = CommunityNotice(
        title = title,
        detail = shownDetail,
        kind = noticeKind(category),
        time = noticeTimeLabel(at),
        group = group,
        unread = !optBoolean("read", true),
        link = null,
        at = at,
        id = optString("id"),
        descriptionHtml = descriptionHtml,
        actor = actor,
        article = article,
        comment = comment,
        url = noticeUri(rawUrl)?.toString().orEmpty(),
        contentAvailable = contentAvailable,
        type = optLong("type"),
        category = category,
    )
    return base.copy(link = noticeLink(base, optString("articleId")))
}

private fun JSONObject.toActor(): NoticeActor? {
    val actor = NoticeActor(
        name = optString("userName"),
        nickname = optString("nickname"),
        avatar = optString("avatarUrl"),
    )
    return actor.takeIf {
        it.name.isNotBlank() || it.nickname.isNotBlank() || it.avatar.isNotBlank()
    }
}

private fun JSONObject.toArticle(): NoticeArticle? {
    val id = optString("id")
    if (id.isBlank()) return null
    return NoticeArticle(
        id = id,
        title = optString("title"),
        preview = optString("preview"),
        commentCount = optLong("commentCount"),
        viewCount = optLong("viewCount"),
        permalink = optString("permalink"),
        author = optJSONObject("author")?.toActor(),
    )
}

private fun JSONObject.toComment(): NoticeComment? {
    val id = optString("id")
    val content = optString("content")
    val contentHtml = optString("contentHtml")
    if (id.isBlank() && content.isBlank() && contentHtml.isBlank()) return null
    return NoticeComment(
        id = id,
        articleId = optString("articleId"),
        content = content,
        contentHtml = contentHtml,
        permalink = optString("permalink"),
        author = optJSONObject("author")?.toActor(),
    )
}

private fun noticeKind(category: String): String = when (category) {
    "commented" -> "帖子评论"
    "reply" -> "回复"
    "at" -> "@我"
    "following" -> "关注"
    "point" -> "积分"
    "broadcast" -> "广播"
    "sys-announce" -> "系统公告"
    "other" -> "其他"
    else -> "通知"
}

private fun noticeLink(item: CommunityNotice, legacyArticleId: String): NoticeLink? {
    val uri = noticeUri(item.url)
    if (uri != null && noticeChatRoom(uri)) {
        return NoticeLink.Room(noticeRoomMessageId(uri))
    }
    val article = item.article?.id?.takeIf { it.isNotBlank() }
        ?: legacyArticleId.takeIf { it.isNotBlank() }
        ?: item.comment?.articleId?.takeIf { it.isNotBlank() }
        ?: uri?.let(::noticeArticleId)
        ?: noticeUri(item.article?.permalink)?.let(::noticeArticleId)
        ?: noticeUri(item.comment?.permalink)?.let(::noticeArticleId)
    val author = item.actor?.name?.takeIf { it.isNotBlank() } ?: uri?.let(::noticeMemberName)
    return when (item.category) {
        "commented", "reply", "at" -> article?.let(NoticeLink::Article) ?: uri?.toString()?.let(NoticeLink::Web)
        "following" -> author?.let(NoticeLink::User) ?: uri?.toString()?.let(NoticeLink::Web)
        "point" -> NoticeLink.Points
        else -> uri?.let(::noticeArticleId)?.let(NoticeLink::Article) ?: uri?.toString()?.let(NoticeLink::Web)
    }
}

private fun noticeMemberName(uri: URI): String? {
    val parts = uri.path?.split('/') ?: return null
    if (parts.size < 3 || parts[1] !in setOf("u", "member", "user")) return null
    return parts[2].takeIf { it.isNotBlank() }
}

private fun noticeUri(raw: String?): URI? {
    if (raw.isNullOrBlank()) return null
    return runCatching { URI("https://$NOTICE_HOST/").resolve(raw.trim()) }.getOrNull()?.takeIf {
        it.scheme == "https" && it.host == NOTICE_HOST && it.userInfo == null && (it.port == -1 || it.port == 443)
    }
}

private fun noticeArticleId(uri: URI): String? {
    val parts = uri.path?.split('/') ?: return null
    if (parts.size < 3 || parts[1] != "article") return null
    return parts[2].takeIf { it.isNotBlank() }
}

private fun noticeChatRoom(uri: URI): Boolean {
    val path = uri.path?.trimEnd('/') ?: return false
    return path == "/cr" || path == "/chat-room"
}

private fun noticeRoomMessageId(uri: URI): String? {
    val fragment = uri.fragment?.removePrefix("chatroom")?.takeIf(::noticeMessageId)
    if (fragment != null) return fragment
    return uri.rawQuery?.split('&')?.asSequence()
        ?.map { it.split('=', limit = 2) }
        ?.firstOrNull { it.size == 2 && it[0].equals("oId", ignoreCase = true) }
        ?.get(1)
        ?.takeIf(::noticeMessageId)
}

private fun noticeMessageId(value: String): Boolean = value.length in 1..32 && value.all(Char::isDigit)

private fun noticeTimeLabel(at: Long): String {
    if (at <= 0L) return ""
    val now = Calendar.getInstance()
    val time = Calendar.getInstance().apply { timeInMillis = at }
    val clock = SimpleDateFormat("HH:mm", Locale.getDefault())
    if (sameDay(now, time)) return "今天 ${clock.format(time.time)}"
    val yesterday = Calendar.getInstance().apply { timeInMillis = now.timeInMillis; add(Calendar.DAY_OF_YEAR, -1) }
    if (sameDay(yesterday, time)) return "昨天 ${clock.format(time.time)}"
    return SimpleDateFormat("M月d日 HH:mm", Locale.getDefault()).format(time.time)
}

private fun sameDay(left: Calendar, right: Calendar): Boolean =
    left.get(Calendar.YEAR) == right.get(Calendar.YEAR) && left.get(Calendar.DAY_OF_YEAR) == right.get(Calendar.DAY_OF_YEAR)

private fun noticeError(failure: Throwable): String {
    val e = failure as? AccountFailure ?: return "请稍后重试"
    val status = e.status
    return when {
        e.kind == "expired" -> "此会话已失效，请重新登录。"
        e.kind == "network" -> "网络连接不可用，请检查后重试。"
        status == 404 -> "通知不存在或已删除。"
        status == 403 -> "当前会话无权执行此操作。"
        status == 429 -> e.retryAfter?.let { "请求过于频繁，请在 $it 秒后重试。" } ?: "请求过于频繁，请稍后再试。"
        status != null && status in 500..599 -> "站点暂时无法完成请求，请稍后重试。"
        else -> "请稍后重试"
    }
}



