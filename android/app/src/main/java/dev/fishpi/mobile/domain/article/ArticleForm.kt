package dev.fishpi.mobile.domain.article

import org.json.JSONObject

internal val ArticleTypes = mapOf(0 to "普通", 1 to "讨论", 2 to "同城广播", 5 to "问答", 6 to "长篇")
internal val ArticleStatements = mapOf(0 to "无", 1 to "AI", 2 to "剧透", 3 to "虚构")

internal data class ArticleForm(
    val draftId: String = "", val title: String = "", val content: String = "", val thoughtContent: String = "",
    val tags: String = "", val articleType: Int = 0, val columnId: String = "", val columnTitle: String = "",
    val columnCover: String = "", val chapterNo: String = "", val rewardContent: String = "", val rewardPoint: String = "0",
    val qnaOfferPoint: Long = 0, val commentable: Boolean = true, val anonymous: Boolean = false,
    val notifyFollowers: Boolean = false, val showInList: Int = 1, val statement: Int = 0,
) {
    fun fields(draft: Boolean): JSONObject = JSONObject().put("title", title).put("content",content).put("tags",tags)
        .put("type",articleType).put("columnId",columnId).put("columnTitle",columnTitle).put("chapterNo",chapterNo)
        .put("rewardContent",rewardContent).put("rewardPoint",rewardPoint.ifEmpty { "0" }.toLong()).put("qnaOfferPoint",qnaOfferPoint)
        .put("commentable",commentable).put("anonymous",anonymous).put("notifyFollowers",notifyFollowers)
        .put("showInList",showInList).put("statement",statement).also {
            if(draft) it.put("thoughtContent",thoughtContent) else it.put("columnCoverURL",columnCover)
        }
    fun publishSummary(): String = buildString {
        appendLine(title)
        appendLine("类型：${ArticleTypes[articleType] ?: "其他"} · 声明：${ArticleStatements[statement] ?: "其他"}")
        if (columnId.isNotBlank()) appendLine("专栏编号：$columnId")
        if (columnTitle.isNotBlank()) appendLine("新专栏：$columnTitle")
        if (columnCover.isNotBlank()) appendLine("封面：$columnCover")
        if (chapterNo.isNotBlank()) appendLine("章节：$chapterNo")
        appendLine("标签：${normalizedArticleTags(tags).ifEmpty { "无" }}")
        appendLine("打赏：${rewardPoint.ifEmpty { "0" }} 积分 · 悬赏：$qnaOfferPoint 积分")
        append(if (anonymous) "匿名" else "署名")
        append(if (commentable) " · 允许评论" else " · 禁止评论")
        append(if (showInList == 1) " · 列表可见" else " · 列表隐藏")
        append(if (notifyFollowers) " · 通知关注者" else " · 不通知关注者")
    }
}
internal fun JSONObject.articleForm(id:String,draft:Boolean)=ArticleForm(
    draftId = id, title = getString("title"), content = getString("content"), tags = getString("tags"), articleType = getInt("type"),
    thoughtContent = if (draft) getString("thoughtContent") else "", columnCover = if (draft) "" else getString("columnCoverURL"),
    columnId = getString("columnId"), columnTitle = getString("columnTitle"), chapterNo = getString("chapterNo"),
    rewardContent = getString("rewardContent"), rewardPoint = getLong("rewardPoint").toString(), qnaOfferPoint = getLong("qnaOfferPoint"),
    commentable = getBoolean("commentable"), anonymous = getBoolean("anonymous"), notifyFollowers = getBoolean("notifyFollowers"),
    showInList = getInt("showInList"), statement = getInt("statement"),
)
internal data class ArticleDraft(val id:String,val title:String,val tags:String,val summary:String,val time:String)

internal val ArticleRecommendedTags = listOf("摸鱼", "日常", "技术", "分享", "编程", "生活", "学习", "随笔")
internal fun articleTags(raw: String) = raw.split(',', '，').map(String::trim).filter(String::isNotBlank).distinct()
internal fun normalizedArticleTags(raw: String) = articleTags(raw).joinToString(",")

internal fun ArticleForm.validationIssue(publish: Boolean): Pair<String, String>? {
    fun length(s: String) = if (publish) s.codePointCount(0, s.length) else s.length
    val p = rewardPoint.ifBlank { "0" }.toLongOrNull()
    return when {
        p == null || p < 0 -> "奖励积分" to "打赏价格须为非负整数"
        qnaOfferPoint < 0 -> "问答悬赏" to "悬赏积分不能为负"
        statement !in ArticleStatements -> "声明" to "请选择有效的文章声明"
        showInList !in 0..1 -> "列表展示" to "请重新选择是否在列表中显示"
        length(title) > 255 || publish && title.isBlank() -> "标题" to "标题不能超过 255 个字符，发布时不能为空"
        length(content) > 1_024_000 || publish && length(content) < 4 -> "正文" to "正文不能超过 1024000 个字符，发布时至少 4 个字符"
        length(tags) > 255 -> "标签" to "标签总长度不能超过 255"
        length(rewardContent) > 102_400 -> "打赏内容" to "打赏内容不能超过 102400 个字符"
        length(columnTitle) > 64 -> "专栏标题" to "专栏标题不能超过 64 个字符"
        !publish && articleType !in 0..6 -> "类型" to "草稿类型须为 0–6"
        !publish && p > Int.MAX_VALUE -> "奖励积分" to "草稿的打赏积分不能超过 2147483647"
        !publish && qnaOfferPoint > Int.MAX_VALUE -> "问答悬赏" to "草稿的问答悬赏不能超过 2147483647"
        !publish && (columnId.length > 19 || columnId.any { it !in '0'..'9' }) -> "专栏编号" to "草稿专栏编号须为空或 19 位以内数字"
        !publish && chapterNo.length > 32 -> "章节" to "章节编号不能超过 32 个字符"
        !publish && thoughtContent.length > 1_024_000 -> "想法内容" to "想法内容不能超过 1024000 个字符"
        !publish && columnCover.isNotEmpty() -> "专栏封面" to "草稿不能保存专栏封面。请清空此字段，或直接发布。"
        !publish -> null
        articleType !in ArticleTypes -> "类型" to "此类型不能新建发布，请切换类型或保存草稿"
        thoughtContent.isNotEmpty() -> "想法内容" to "想法内容仅能保存在草稿。请将准备发布的内容移至正文并清空想法字段。"
        articleType == 5 && qnaOfferPoint < 20 || articleType != 5 && qnaOfferPoint != 0L -> "问答悬赏" to "仅问答可设置悬赏，且不少于 20 积分"
        p == 0L && rewardContent.isNotEmpty() -> "奖励积分" to "零价格时不能填写打赏内容"
        p > 0 && length(rewardContent) < 4 -> "打赏内容" to "打赏内容至少 4 个字符"
        chapterNo.isNotEmpty() && (chapterNo.toIntOrNull() ?: 0) < 1 -> "章节" to "章节编号须为 1–2147483647 的正整数"
        columnId.isNotEmpty() && columnTitle.isNotEmpty() -> "专栏" to "请选择已有专栏编号或新建专栏标题之一"
        articleType != 6 && (columnCover.isNotEmpty() || columnId.isNotEmpty() || columnTitle.isNotEmpty() || chapterNo.isNotEmpty()) -> "专栏" to "只有长篇可以设置专栏与章节"
        else -> null
    }
}
