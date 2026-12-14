package dev.fishpi.mobile.data

import dev.fishpi.mobile.data.account.accountData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal object AdminNative {
    init {
        System.loadLibrary("fishpi_sdk")
    }

    external fun capabilities(owner: Long): String
    external fun dashboard(owner: Long): String
    external fun reports(owner: Long, status: String, dataType: Int, page: Int): String
    external fun reportHandle(owner: Long, key: String, id: String): String
    external fun reportIgnore(owner: Long, key: String, id: String): String
    external fun ipSummary(owner: Long): String
    external fun ipChange(owner: Long, key: String, action: String, addresses: String): String
    external fun switches(owner: Long, key: String, firewall: Int, verification: Int, captcha: Int, threshold: Long): String
    external fun task(owner: Long, id: String): String
    external fun repeaters(owner: Long, page: Int): String
    external fun addRepeater(owner: Long, key: String, kind: String, content: String): String
    external fun removeRepeater(owner: Long, key: String, id: String): String
    external fun tags(owner: Long): String
    external fun createTag(owner: Long, key: String, title: String): String
    external fun updateTag(
        owner: Long,
        key: String,
        id: String,
        title: String,
        uri: String,
        description: String,
        icon: String,
        status: Int,
    ): String
    external fun removeUnusedTags(owner: Long, key: String): String
    external fun domains(owner: Long): String
    external fun createDomain(
        owner: Long,
        key: String,
        title: String,
        uri: String,
        kind: String,
        description: String,
        icon: String,
        css: String,
        sort: Int,
        status: Int,
        nav: Int,
    ): String
    external fun updateDomain(
        owner: Long,
        key: String,
        id: String,
        title: String,
        uri: String,
        kind: String,
        description: String,
        icon: String,
        css: String,
        sort: Int,
        status: Int,
        nav: Int,
    ): String
    external fun removeDomain(owner: Long, key: String, id: String): String
    external fun reservedWords(owner: Long): String
    external fun addReservedWord(owner: Long, key: String, word: String): String
    external fun removeReservedWord(owner: Long, key: String, word: String): String
    external fun articles(owner: Long, keyword: String, status: Int, kind: Int, page: Int): String
    external fun articleDetail(owner: Long, id: String): String
    external fun articleEdit(owner: Long, key: String, id: String, payload: String): String
    external fun articleAdd(owner: Long, key: String, payload: String): String
    external fun articleReindex(owner: Long, key: String, id: String): String
    external fun articleRemove(owner: Long, key: String, id: String): String
    external fun articlePin(owner: Long, key: String, id: String, pin: Boolean): String
    external fun comments(owner: Long, keyword: String, status: Int, articleId: String, page: Int): String
    external fun commentDetail(owner: Long, id: String): String
    external fun commentEdit(
        owner: Long,
        key: String,
        id: String,
        content: String,
        status: Int,
        visible: Int,
        good: String,
        bad: String,
    ): String
    external fun commentRemove(owner: Long, key: String, id: String): String
    external fun breezemoons(owner: Long, keyword: String, status: Int, author: String, page: Int): String
    external fun breezemoonDetail(owner: Long, id: String): String
    external fun breezemoonEdit(owner: Long, key: String, id: String, content: String, status: Int): String
    external fun breezemoonRemove(owner: Long, key: String, id: String): String
    external fun milestones(owner: Long): String
    external fun milestoneEdit(
        owner: Long,
        key: String,
        id: String,
        title: String,
        content: String,
        link: String,
        date: String,
        endDate: String,
        status: Int,
    ): String
    external fun milestoneRemove(owner: Long, key: String, id: String): String
}

internal data class AdminCapabilities(
    val userId: String,
    val userName: String,
    val userNickname: String,
    val avatarUrl: String,
    val roleId: String,
    val roleName: String,
    val canAccessAdmin: Boolean,
    val canEnterConsole: Boolean,
    val isAdmin: Boolean,
    val isSecurityOperator: Boolean,
    val isIdentityReviewer: Boolean,
    val permissions: Map<String, Boolean>,
    val menus: Map<String, Boolean>,
    val actions: Map<String, Boolean>,
    val fetchedAt: Long,
) {
    fun allowed(permission: String): Boolean = permissions[permission] == true
    fun menu(key: String): Boolean = menus[key] == true
    fun action(key: String): Boolean = actions[key] == true
}

internal data class AdminCommunityStats(
    val memberCount: Long,
    val articleCount: Long,
    val commentCount: Long,
    val domainCount: Long,
    val tagCount: Long,
    val linkCount: Long,
    val maxOnlineVisitorCount: Long,
)

internal data class AdminUsageDay(
    val date: String,
    val modern: Long,
    val classic: Long,
    val both: Long,
    val total: Long,
)

internal data class AdminOperation(
    val id: String,
    val userId: String,
    val userName: String,
    val userNickname: String,
    val code: Int,
    val codeLabel: String,
    val targetType: String,
    val dataId: String,
    val created: Long,
    val ip: String,
    val ua: String,
)

internal data class AdminDashboard(
    val capabilities: AdminCapabilities,
    val pendingReports: Long?,
    val pendingIdentityApplications: Long?,
    val communityStats: AdminCommunityStats?,
    val timezone: String,
    val since: String,
    val usageDays: List<AdminUsageDay>,
    val recentOperations: List<AdminOperation>,
    val statsNote: String,
)

internal data class AdminReportTarget(
    val id: String,
    val type: Int,
    val exists: Boolean,
    val title: String?,
    val snippet: String?,
    val url: String?,
    val status: Int?,
    val statusLabel: String?,
    val removable: Boolean?,
    val revoked: Boolean?,
)

internal data class AdminReport(
    val id: String,
    val reporterId: String,
    val reporterName: String,
    val reporterNickname: String?,
    val targetId: String,
    val targetType: Int,
    val targetTypeLabel: String,
    val reason: Int,
    val reasonLabel: String,
    val memo: String,
    val createdAt: Long,
    val handled: Int,
    val own: Boolean,
    val target: AdminReportTarget,
)

internal data class AdminReportPage(val rows: List<AdminReport>, val page: Long, val more: Boolean)

internal data class AdminReportResolution(val id: String, val handled: Int, val updatedAt: Long)

internal data class AdminIpSummary(
    val firewallEnabled: Boolean,
    val verificationEnabled: Boolean,
    val firstVisitCaptchaEnabled: Boolean,
    val threshold: Long,
    val defaultThreshold: Long,
)

internal data class AdminTaskReceipt(
    val accepted: Boolean,
    val taskId: String?,
    val triggeredAt: Long?,
    val replayed: Boolean,
)

internal data class AdminTaskItem(val ip: String, val status: String)

internal data class AdminTask(
    val taskId: String,
    val kind: String,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long,
    val processedCount: Long?,
    val skipped: Boolean?,
    val error: String?,
)

internal data class AdminRepeaterEntry(
    val id: String,
    val kind: String,
    val content: String,
    val createdTime: Long,
    val status: Int,
)

internal data class AdminRepeaterPage(val rows: List<AdminRepeaterEntry>, val page: Long, val more: Boolean)

internal data class AdminRepeaterReceipt(val id: String, val kind: String, val createdTime: Long)

internal data class AdminTag(
    val id: String,
    val title: String,
    val uri: String?,
    val icon: String?,
    val description: String?,
    val status: Int?,
    val referenceCount: Long,
    val followerCount: Long,
)

internal data class AdminTagPage(val rows: List<AdminTag>, val page: Long, val total: Long, val totalPages: Long)

internal data class AdminTagReceipt(val id: String, val title: String)

internal data class AdminBoundTag(val bindId: String, val id: String, val title: String, val uri: String?)

internal data class AdminDomain(
    val id: String,
    val title: String,
    val uri: String,
    val description: String?,
    val icon: String?,
    val css: String?,
    val type: String?,
    val sort: Long?,
    val status: Int?,
    val nav: Int?,
    val tagCount: Long,
    val tags: List<AdminBoundTag>,
)

internal data class AdminDomainPage(val rows: List<AdminDomain>, val page: Long, val total: Long, val totalPages: Long)

internal data class AdminReservedWord(val id: String, val word: String)

internal data class AdminArticle(
    val id: String,
    val title: String,
    val tags: String,
    val authorName: String,
    val authorNickname: String?,
    val statusLabel: String,
    val typeLabel: String,
    val permalink: String,
    val status: Int,
    val type: Int,
    val perfect: Int,
    val stick: Long,
    val commentCount: Long,
    val viewCount: Long,
    val goodCount: Long,
    val badCount: Long,
    val collectCount: Long,
    val watchCount: Long,
    val showInList: Int,
    val createdTime: Long,
    val updatedTime: Long,
    val content: String = "",
    val rewardContent: String? = null,
    val commentable: Boolean = false,
    val statement: Int = 0,
    val rewardPoint: Long = 0,
    val qnaOfferPoint: Long = 0,
    val columns: List<AdminColumn> = emptyList(),
    val recentOperations: List<AdminOperation> = emptyList(),
)

internal data class AdminColumn(
    val id: String,
    val title: String,
    val coverUrl: String?,
    val articleCount: Long,
    val order: Int,
)

internal data class AdminTaskAcceptance(
    val taskId: String,
    val accepted: Boolean,
    val triggeredAt: Long?,
    val replayed: Boolean,
    val statusUrl: String?,
    val status: String?,
)

internal data class AdminArticlePage(val rows: List<AdminArticle>, val page: Long, val more: Boolean)

internal data class AdminComment(
    val id: String,
    val content: String,
    val preview: String,
    val authorId: String,
    val authorName: String,
    val authorNickname: String?,
    val articleId: String,
    val articleTitle: String,
    val articlePermalink: String,
    val statusLabel: String,
    val ip: String?,
    val status: Int,
    val visible: Int,
    val type: Int,
    val goodCount: Long,
    val badCount: Long,
    val replyCount: Long,
    val thankCount: Long,
    val createdTime: Long,
    val ua: String? = null,
    val recentOperations: List<AdminOperation> = emptyList(),
)

internal data class AdminCommentPage(val rows: List<AdminComment>, val page: Long, val more: Boolean)

internal data class AdminBreezemoon(
    val id: String,
    val content: String,
    val authorId: String,
    val authorName: String,
    val authorNickname: String?,
    val statusLabel: String,
    val city: String?,
    val ip: String?,
    val status: Int,
    val created: Long,
    val updated: Long,
    val ua: String? = null,
    val recentOperations: List<AdminOperation> = emptyList(),
)

internal data class AdminBreezemoonPage(val rows: List<AdminBreezemoon>, val page: Long, val more: Boolean)

internal data class AdminMilestone(
    val id: String,
    val title: String,
    val content: String,
    val link: String?,
    val authorName: String,
    val mediaType: String?,
    val mediaUrl: String?,
    val mediaCaption: String?,
    val date: Long,
    val endDate: Long?,
    val status: Int,
    val createdTime: Long,
    val updateTime: Long,
)

internal data class AdminMilestonePage(val rows: List<AdminMilestone>, val page: Long, val total: Long, val totalPages: Long)

private fun JSONObject.boolMap(): Map<String, Boolean> {
    val map = linkedMapOf<String, Boolean>()
    val names = keys()
    while (names.hasNext()) {
        val name = names.next()
        map[name] = optBoolean(name)
    }
    return map
}

private fun JSONObject.capabilities(): AdminCapabilities = AdminCapabilities(
    userId = optString("userId"),
    userName = optString("userName"),
    userNickname = optString("userNickname"),
    avatarUrl = optString("avatarUrl"),
    roleId = optString("roleId"),
    roleName = optString("roleName"),
    canAccessAdmin = optBoolean("canAccessAdmin"),
    canEnterConsole = optBoolean("canEnterConsole"),
    isAdmin = optBoolean("isAdmin"),
    isSecurityOperator = optBoolean("isSecurityOperator"),
    isIdentityReviewer = optBoolean("isIdentityReviewer"),
    permissions = optJSONObject("permissions")?.boolMap().orEmpty(),
    menus = optJSONObject("menus")?.boolMap().orEmpty(),
    actions = optJSONObject("actions")?.boolMap().orEmpty(),
    fetchedAt = optLong("fetchedAt"),
)

private fun JSONObject.operation(): AdminOperation = AdminOperation(
    id = optString("id"),
    userId = optString("userId"),
    userName = optString("userName"),
    userNickname = optString("userNickname"),
    code = optInt("code"),
    codeLabel = optString("codeLabel"),
    targetType = optString("targetType"),
    dataId = optString("dataId"),
    created = optLong("created"),
    ip = optString("ip"),
    ua = optString("ua"),
)

private fun JSONObject.reportTarget(): AdminReportTarget = AdminReportTarget(
    id = optString("id"),
    type = optInt("type", -1),
    exists = optBoolean("exists"),
    title = optString("title").takeIf { it.isNotEmpty() },
    snippet = optString("snippet").takeIf { it.isNotEmpty() },
    url = optString("url").takeIf { it.isNotEmpty() },
    status = if (isNull("status")) null else optInt("status"),
    statusLabel = optString("statusLabel").takeIf { it.isNotEmpty() },
    removable = if (isNull("removable")) null else optBoolean("removable"),
    revoked = if (isNull("revoked")) null else optBoolean("revoked"),
)

private fun JSONObject.report(): AdminReport = AdminReport(
    id = optString("id"),
    reporterId = optString("reporterId"),
    reporterName = optString("reporterName"),
    reporterNickname = optString("reporterNickname").takeIf { it.isNotEmpty() },
    targetId = optString("targetId"),
    targetType = optInt("targetType", -1),
    targetTypeLabel = optString("targetTypeLabel"),
    reason = optInt("reason"),
    reasonLabel = optString("reasonLabel"),
    memo = optString("memo"),
    createdAt = optLong("createdAt"),
    handled = optInt("handled"),
    own = optBoolean("own"),
    target = optJSONObject("target")?.reportTarget()
        ?: AdminReportTarget("", -1, false, null, null, null, null, null, null, null),
)

private fun JSONObject.listing(): Pair<List<JSONObject>, Long> {
    val page = optLong("page", 1)
    val rows = optJSONArray("rows")?.let { array ->
        (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }.orEmpty()
    return rows to page
}

private fun JSONObject.adminPage(): Pair<List<JSONObject>, JSONObject> {
    val rows = optJSONArray("rows")?.let { array ->
        (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }.orEmpty()
    return rows to this
}

private fun JSONObject.adminListing(): Triple<List<JSONObject>, Long, Boolean> {
    val rows = optJSONArray("rows")?.let { array ->
        (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }.orEmpty()
    return Triple(rows, optLong("page", 1), optBoolean("hasMore"))
}

private fun JSONObject.textOrNull(name: String): String? =
    if (isNull(name) || !has(name)) null else optString(name)

private fun JSONObject.operations(): List<AdminOperation> =
    optJSONArray("recentOperations")?.let { array ->
        (0 until array.length()).mapNotNull { array.optJSONObject(it)?.operation() }
    }.orEmpty()

private fun JSONObject.adminArticle(): AdminArticle = AdminArticle(
    id = optString("id"),
    title = optString("title"),
    tags = optString("tags"),
    authorName = optString("authorName"),
    authorNickname = textOrNull("authorNickname"),
    statusLabel = optString("statusLabel"),
    typeLabel = optString("typeLabel"),
    permalink = optString("permalink"),
    status = optInt("status"),
    type = optInt("type"),
    perfect = optInt("perfect"),
    stick = optLong("stick"),
    commentCount = optLong("commentCount"),
    viewCount = optLong("viewCount"),
    goodCount = optLong("goodCount"),
    badCount = optLong("badCount"),
    collectCount = optLong("collectCount"),
    watchCount = optLong("watchCount"),
    showInList = optInt("showInList"),
    createdTime = optLong("createdTime"),
    updatedTime = optLong("updatedTime"),
    content = optString("content"),
    rewardContent = textOrNull("rewardContent"),
    commentable = optBoolean("commentable"),
    statement = optInt("statement"),
    rewardPoint = optLong("rewardPoint"),
    qnaOfferPoint = optLong("qnaOfferPoint"),
    columns = optJSONArray("columns")?.let { array ->
        (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let { column ->
                AdminColumn(
                    id = column.optString("id"),
                    title = column.optString("title"),
                    coverUrl = column.textOrNull("coverUrl"),
                    articleCount = column.optLong("articleCount"),
                    order = column.optInt("order"),
                )
            }
        }
    }.orEmpty(),
    recentOperations = operations(),
)

private fun JSONObject.adminComment(): AdminComment = AdminComment(
    id = optString("id"),
    content = optString("content"),
    preview = optString("preview"),
    authorId = optString("authorId"),
    authorName = optString("authorName"),
    authorNickname = textOrNull("authorNickname"),
    articleId = optString("articleId"),
    articleTitle = optString("articleTitle"),
    articlePermalink = optString("articlePermalink"),
    statusLabel = optString("statusLabel"),
    ip = textOrNull("ip"),
    status = optInt("status"),
    visible = optInt("visible"),
    type = optInt("type"),
    goodCount = optLong("goodCount"),
    badCount = optLong("badCount"),
    replyCount = optLong("replyCount"),
    thankCount = optLong("thankCount"),
    createdTime = optLong("createdTime"),
    ua = textOrNull("ua"),
    recentOperations = operations(),
)

private fun JSONObject.adminBreezemoon(): AdminBreezemoon = AdminBreezemoon(
    id = optString("id"),
    content = optString("content"),
    authorId = optString("authorId"),
    authorName = optString("authorName"),
    authorNickname = textOrNull("authorNickname"),
    statusLabel = optString("statusLabel"),
    city = textOrNull("city"),
    ip = textOrNull("ip"),
    status = optInt("status"),
    created = optLong("created"),
    updated = optLong("updated"),
    ua = textOrNull("ua"),
    recentOperations = operations(),
)

private fun JSONObject.adminMilestone(): AdminMilestone = AdminMilestone(
    id = optString("id"),
    title = optString("title"),
    content = optString("content"),
    link = textOrNull("link"),
    authorName = optString("authorName"),
    mediaType = textOrNull("mediaType"),
    mediaUrl = textOrNull("mediaUrl"),
    mediaCaption = textOrNull("mediaCaption"),
    date = optLong("date"),
    endDate = if (isNull("endDate")) null else optLong("endDate"),
    status = optInt("status"),
    createdTime = optLong("createdTime"),
    updateTime = optLong("updateTime"),
)

internal class AdminAccount(private val handle: Long) {
    suspend fun capabilities(): AdminCapabilities = withContext(Dispatchers.IO) {
        accountData(AdminNative.capabilities(handle)).capabilities()
    }

    suspend fun dashboard(): AdminDashboard = withContext(Dispatchers.IO) {
        val data = accountData(AdminNative.dashboard(handle))
        val usage = data.optJSONObject("frontendUsage")
        val todos = data.optJSONObject("todos")
        val stats = data.optJSONObject("communityStats")
        val meta = data.optJSONObject("meta")
        AdminDashboard(
            capabilities = data.getJSONObject("capabilities").capabilities(),
            pendingReports = if (todos == null || todos.isNull("pendingReports")) null else todos.optLong("pendingReports"),
            pendingIdentityApplications =
                if (todos == null || todos.isNull("pendingIdentityApplications")) null
                else todos.optLong("pendingIdentityApplications"),
            communityStats = stats?.let {
                AdminCommunityStats(
                    memberCount = it.optLong("memberCount"),
                    articleCount = it.optLong("articleCount"),
                    commentCount = it.optLong("commentCount"),
                    domainCount = it.optLong("domainCount"),
                    tagCount = it.optLong("tagCount"),
                    linkCount = it.optLong("linkCount"),
                    maxOnlineVisitorCount = it.optLong("maxOnlineVisitorCount"),
                )
            },
            timezone = usage?.optString("timezone").orEmpty(),
            since = usage?.optString("since").orEmpty(),
            usageDays = usage?.optJSONArray("days")?.let { array ->
                (0 until array.length()).mapNotNull { index ->
                    array.optJSONObject(index)?.let { day ->
                        AdminUsageDay(
                            date = day.optString("date"),
                            modern = day.optLong("modern"),
                            classic = day.optLong("classic"),
                            both = day.optLong("both"),
                            total = day.optLong("total"),
                        )
                    }
                }
            }.orEmpty(),
            recentOperations = data.optJSONArray("recentOperations")?.let { array ->
                (0 until array.length()).mapNotNull { array.optJSONObject(it)?.operation() }
            }.orEmpty(),
            statsNote = meta?.optString("statsNote").orEmpty(),
        )
    }

    suspend fun reports(status: String, dataType: Int, page: Int): AdminReportPage =
        withContext(Dispatchers.IO) {
            val data = accountData(AdminNative.reports(handle, status, dataType, page))
            val (rows, current) = data.listing()
            AdminReportPage(rows.map { it.report() }, current, data.optBoolean("hasMore"))
        }

    suspend fun reportHandle(key: String, id: String): AdminReportResolution = withContext(Dispatchers.IO) {
        val data = accountData(AdminNative.reportHandle(handle, key, id))
        AdminReportResolution(data.optString("id"), data.optInt("handled"), data.optLong("updatedAt"))
    }

    suspend fun reportIgnore(key: String, id: String): AdminReportResolution = withContext(Dispatchers.IO) {
        val data = accountData(AdminNative.reportIgnore(handle, key, id))
        AdminReportResolution(data.optString("id"), data.optInt("handled"), data.optLong("updatedAt"))
    }

    suspend fun ipSummary(): AdminIpSummary = withContext(Dispatchers.IO) {
        val data = accountData(AdminNative.ipSummary(handle))
        AdminIpSummary(
            firewallEnabled = data.optBoolean("firewallEnabled"),
            verificationEnabled = data.optBoolean("verificationEnabled"),
            firstVisitCaptchaEnabled = data.optBoolean("firstVisitCaptchaEnabled"),
            threshold = data.optLong("threshold"),
            defaultThreshold = data.optLong("defaultThreshold"),
        )
    }

    suspend fun ipChange(key: String, action: String, addresses: String): AdminTaskReceipt =
        withContext(Dispatchers.IO) {
            val data = accountData(AdminNative.ipChange(handle, key, action, addresses))
            AdminTaskReceipt(
                accepted = data.optBoolean("accepted"),
                taskId = data.optString("taskId").takeIf { it.isNotEmpty() },
                triggeredAt = if (data.isNull("triggeredAt")) null else data.optLong("triggeredAt"),
                replayed = data.optBoolean("replayed"),
            )
        }

    suspend fun switches(
        key: String,
        firewall: Boolean,
        verification: Boolean,
        captcha: Boolean,
        threshold: Long,
    ): AdminTaskReceipt = withContext(Dispatchers.IO) {
        val data = accountData(
            AdminNative.switches(handle, key, if (firewall) 1 else 0, if (verification) 1 else 0, if (captcha) 1 else 0, threshold),
        )
        AdminTaskReceipt(
            accepted = data.optBoolean("accepted"),
            taskId = data.optString("taskId").takeIf { it.isNotEmpty() },
            triggeredAt = if (data.isNull("triggeredAt")) null else data.optLong("triggeredAt"),
            replayed = data.optBoolean("replayed"),
        )
    }

    suspend fun task(id: String): AdminTask = withContext(Dispatchers.IO) {
        val data = accountData(AdminNative.task(handle, id))
        val result = data.optJSONObject("result")
        AdminTask(
            taskId = data.optString("taskId"),
            kind = data.optString("kind"),
            status = data.optString("status"),
            createdAt = data.optLong("createdAt"),
            updatedAt = data.optLong("updatedAt"),
            processedCount = if (result == null || result.isNull("processedCount")) null else result.optLong("processedCount"),
            skipped = if (result == null || result.isNull("skipped")) null else result.optBoolean("skipped"),
            error = result?.optString("error")?.takeIf { it.isNotEmpty() },
        )
    }

    suspend fun repeaters(page: Int): AdminRepeaterPage = withContext(Dispatchers.IO) {
        val data = accountData(AdminNative.repeaters(handle, page))
        val (rows, current) = data.listing()
        AdminRepeaterPage(
            rows.map {
                AdminRepeaterEntry(
                    id = it.optString("id"),
                    kind = it.optString("kind"),
                    content = it.optString("content"),
                    createdTime = it.optLong("createdTime"),
                    status = it.optInt("status"),
                )
            },
            current,
            data.optBoolean("hasMore"),
        )
    }

    suspend fun addRepeater(key: String, kind: String, content: String): AdminRepeaterReceipt =
        withContext(Dispatchers.IO) {
            val data = accountData(AdminNative.addRepeater(handle, key, kind, content))
            AdminRepeaterReceipt(
                data.optString("id"),
                data.optString("kind"),
                data.optLong("createdTime"),
            )
        }

    suspend fun removeRepeater(key: String, id: String): Boolean = withContext(Dispatchers.IO) {
        accountData(AdminNative.removeRepeater(handle, key, id)).optLong("removedAt") > 0
    }

    suspend fun tags(): AdminTagPage = withContext(Dispatchers.IO) {
        val data = accountData(AdminNative.tags(handle))
        val (rows, page) = data.adminPage()
        AdminTagPage(
            rows.map {
                AdminTag(
                    id = it.optString("id"),
                    title = it.optString("title"),
                    uri = it.optString("uri").takeIf { value -> value.isNotEmpty() },
                    icon = it.optString("icon").takeIf { value -> value.isNotEmpty() },
                    description = it.optString("description").takeIf { value -> value.isNotEmpty() },
                    status = if (it.isNull("status")) null else it.optInt("status"),
                    referenceCount = it.optLong("referenceCount"),
                    followerCount = it.optLong("followerCount"),
                )
            },
            page.optLong("page", 1),
            page.optLong("total"),
            page.optLong("totalPages"),
        )
    }

    suspend fun createTag(key: String, title: String): AdminTagReceipt = withContext(Dispatchers.IO) {
        val data = accountData(AdminNative.createTag(handle, key, title))
        AdminTagReceipt(data.optString("id"), data.optString("title"))
    }

    suspend fun updateTag(
        key: String,
        id: String,
        title: String,
        uri: String,
        description: String,
        icon: String,
        status: Int,
    ): AdminTagReceipt = withContext(Dispatchers.IO) {
        val data = accountData(
            AdminNative.updateTag(handle, key, id, title, uri, description, icon, status),
        )
        AdminTagReceipt(data.optString("id"), data.optString("title"))
    }

    suspend fun removeUnusedTags(key: String) = withContext(Dispatchers.IO) {
        accountData(AdminNative.removeUnusedTags(handle, key))
        Unit
    }

    suspend fun domains(): AdminDomainPage = withContext(Dispatchers.IO) {
        val data = accountData(AdminNative.domains(handle))
        val (rows, page) = data.adminPage()
        AdminDomainPage(
            rows.map {
                AdminDomain(
                    id = it.optString("id"),
                    title = it.optString("title"),
                    uri = it.optString("uri"),
                    description = it.optString("description").takeIf { value -> value.isNotEmpty() },
                    icon = it.optString("icon").takeIf { value -> value.isNotEmpty() },
                    css = it.optString("css").takeIf { value -> value.isNotEmpty() },
                    type = it.optString("type").takeIf { value -> value.isNotEmpty() },
                    sort = if (it.isNull("sort")) null else it.optLong("sort"),
                    status = if (it.isNull("status")) null else it.optInt("status"),
                    nav = if (it.isNull("nav")) null else it.optInt("nav"),
                    tagCount = it.optLong("tagCount"),
                    tags = it.optJSONArray("tags")?.let { array ->
                        (0 until array.length()).mapNotNull { index ->
                            array.optJSONObject(index)?.let { tag ->
                                AdminBoundTag(
                                    bindId = tag.optString("bindId"),
                                    id = tag.optString("id"),
                                    title = tag.optString("title"),
                                    uri = tag.optString("uri").takeIf { value -> value.isNotEmpty() },
                                )
                            }
                        }
                    }.orEmpty(),
                )
            },
            page.optLong("page", 1),
            page.optLong("total"),
            page.optLong("totalPages"),
        )
    }

    suspend fun createDomain(
        key: String,
        title: String,
        uri: String,
        kind: String,
        description: String,
        icon: String,
        css: String,
        sort: Int,
        status: Int,
        nav: Int,
    ): String = withContext(Dispatchers.IO) {
        accountData(
            AdminNative.createDomain(handle, key, title, uri, kind, description, icon, css, sort, status, nav),
        ).optString("id")
    }

    suspend fun updateDomain(
        key: String,
        id: String,
        title: String,
        uri: String,
        kind: String,
        description: String,
        icon: String,
        css: String,
        sort: Int,
        status: Int,
        nav: Int,
    ) = withContext(Dispatchers.IO) {
        accountData(
            AdminNative.updateDomain(handle, key, id, title, uri, kind, description, icon, css, sort, status, nav),
        )
        Unit
    }

    suspend fun removeDomain(key: String, id: String): Boolean = withContext(Dispatchers.IO) {
        accountData(AdminNative.removeDomain(handle, key, id)).optBoolean("removed")
    }

    suspend fun reservedWords(): List<AdminReservedWord> = withContext(Dispatchers.IO) {
        val data = accountData(AdminNative.reservedWords(handle))
        val rows = data.optJSONArray("rows") ?: JSONArray()
        (0 until rows.length()).mapNotNull { index ->
            rows.optJSONObject(index)?.let { AdminReservedWord(it.optString("id"), it.optString("word")) }
        }
    }

    suspend fun addReservedWord(key: String, word: String): Boolean = withContext(Dispatchers.IO) {
        accountData(AdminNative.addReservedWord(handle, key, word)).optBoolean("added")
    }

    suspend fun removeReservedWord(key: String, word: String): Boolean = withContext(Dispatchers.IO) {
        accountData(AdminNative.removeReservedWord(handle, key, word)).optBoolean("removed")
    }

    suspend fun articles(keyword: String, status: Int, kind: Int, page: Int): AdminArticlePage =
        withContext(Dispatchers.IO) {
            val (rows, p, more) = accountData(AdminNative.articles(handle, keyword, status, kind, page)).adminListing()
            AdminArticlePage(rows.map { it.adminArticle() }, p, more)
        }

    suspend fun articleDetail(id: String): AdminArticle = withContext(Dispatchers.IO) {
        accountData(AdminNative.articleDetail(handle, id)).adminArticle()
    }

    suspend fun articleEdit(key: String, id: String, payload: String): Boolean = withContext(Dispatchers.IO) {
        accountData(AdminNative.articleEdit(handle, key, id, payload)).optLong("updatedAt") > 0
    }

    suspend fun articleAdd(key: String, payload: String): Boolean = withContext(Dispatchers.IO) {
        accountData(AdminNative.articleAdd(handle, key, payload)).optString("id").isNotBlank()
    }

    suspend fun articleReindex(key: String, id: String): AdminTaskAcceptance? = withContext(Dispatchers.IO) {
        val data = accountData(AdminNative.articleReindex(handle, key, id))
        if (!data.optBoolean("accepted")) {
            null
        } else {
            AdminTaskAcceptance(
                taskId = data.optString("taskId"),
                accepted = true,
                triggeredAt = if (data.isNull("triggeredAt")) null else data.optLong("triggeredAt"),
                replayed = data.optBoolean("replayed"),
                statusUrl = data.textOrNull("statusUrl"),
                status = data.textOrNull("status"),
            )
        }
    }

    suspend fun articleRemove(key: String, id: String): Boolean = withContext(Dispatchers.IO) {
        accountData(AdminNative.articleRemove(handle, key, id)).optBoolean("deleted")
    }

    suspend fun articlePin(key: String, id: String, pin: Boolean): Boolean = withContext(Dispatchers.IO) {
        accountData(AdminNative.articlePin(handle, key, id, pin)).let { it.has("stick") && it.optLong("updatedAt") > 0 }
    }

    suspend fun comments(keyword: String, status: Int, articleId: String, page: Int): AdminCommentPage =
        withContext(Dispatchers.IO) {
            val (rows, p, more) = accountData(AdminNative.comments(handle, keyword, status, articleId, page)).adminListing()
            AdminCommentPage(rows.map { it.adminComment() }, p, more)
        }

    suspend fun commentDetail(id: String): AdminComment = withContext(Dispatchers.IO) {
        accountData(AdminNative.commentDetail(handle, id)).adminComment()
    }

    suspend fun commentEdit(
        key: String,
        id: String,
        content: String,
        status: Int,
        visible: Int,
        good: String,
        bad: String,
    ): Boolean = withContext(Dispatchers.IO) {
        accountData(AdminNative.commentEdit(handle, key, id, content, status, visible, good, bad)).optLong("updatedAt") > 0
    }

    suspend fun commentRemove(key: String, id: String): Boolean = withContext(Dispatchers.IO) {
        accountData(AdminNative.commentRemove(handle, key, id)).optBoolean("deleted")
    }

    suspend fun breezemoons(keyword: String, status: Int, author: String, page: Int): AdminBreezemoonPage =
        withContext(Dispatchers.IO) {
            val (rows, p, more) = accountData(AdminNative.breezemoons(handle, keyword, status, author, page)).adminListing()
            AdminBreezemoonPage(rows.map { it.adminBreezemoon() }, p, more)
        }

    suspend fun breezemoonDetail(id: String): AdminBreezemoon = withContext(Dispatchers.IO) {
        accountData(AdminNative.breezemoonDetail(handle, id)).adminBreezemoon()
    }

    suspend fun breezemoonEdit(key: String, id: String, content: String, status: Int): Boolean =
        withContext(Dispatchers.IO) {
            accountData(AdminNative.breezemoonEdit(handle, key, id, content, status)).optLong("updatedAt") > 0
        }

    suspend fun breezemoonRemove(key: String, id: String): Boolean = withContext(Dispatchers.IO) {
        accountData(AdminNative.breezemoonRemove(handle, key, id)).optBoolean("deleted")
    }

    suspend fun milestones(): AdminMilestonePage = withContext(Dispatchers.IO) {
        val data = accountData(AdminNative.milestones(handle))
        val rows = data.optJSONArray("rows")?.let { array ->
            (0 until array.length()).mapNotNull { array.optJSONObject(it)?.adminMilestone() }
        }.orEmpty()
        AdminMilestonePage(rows, data.optLong("page", 1), data.optLong("total"), data.optLong("totalPages"))
    }

    suspend fun milestoneEdit(
        key: String,
        id: String,
        title: String,
        content: String,
        link: String,
        date: String,
        endDate: String,
        status: Int,
    ): Boolean = withContext(Dispatchers.IO) {
        accountData(
            AdminNative.milestoneEdit(handle, key, id, title, content, link, date, endDate, status),
        ).optString("id").isNotEmpty()
    }

    suspend fun milestoneRemove(key: String, id: String): Boolean = withContext(Dispatchers.IO) {
        accountData(AdminNative.milestoneRemove(handle, key, id)).optBoolean("removed")
    }
}
