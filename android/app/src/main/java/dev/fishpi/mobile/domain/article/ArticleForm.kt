package dev.fishpi.mobile.domain.article

import org.json.JSONObject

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
    fun changes(original: ArticleForm):JSONObject {
        val before=original.fields(false);val next=fields(false)
        return JSONObject().also { diff -> next.keys().forEach { k -> if(k!="anonymous" && next.get(k)!=before.get(k))diff.put(k,next.get(k)) } }
    }
}
internal fun JSONObject.articleForm(id:String,draft:Boolean)=ArticleForm(
    draftId=if(draft)id else "",title=getString("title"),content=getString("content"),tags=getString("tags"),articleType=getInt("type"),
    thoughtContent=if(draft)getString("thoughtContent") else "",columnId=getString("columnId"),columnTitle=getString("columnTitle"),chapterNo=getString("chapterNo"),columnCover=if(draft)"" else getString("columnCoverURL"),
    rewardContent=getString("rewardContent"),rewardPoint=getLong("rewardPoint").toString(),qnaOfferPoint=getLong("qnaOfferPoint"),commentable=getBoolean("commentable"),anonymous=getBoolean("anonymous"),notifyFollowers=draft && getBoolean("notifyFollowers"),showInList=getInt("showInList"),statement=getInt("statement"),
)
internal data class ArticleDraft(val id:String,val title:String,val tags:String,val summary:String,val time:String)

internal val ArticleRecommendedTags = listOf("摸鱼", "日常", "技术", "分享", "编程", "生活", "学习", "随笔")
internal fun normalizedArticleTags(raw: String): String = raw.split(',', '，').map(String::trim).filter(String::isNotBlank).distinct().joinToString(",")

internal fun ArticleForm.validationIssue(publish: Boolean, original: ArticleForm?): Pair<String, String>? {
    fun length(s: String) = if (publish) s.codePointCount(0, s.length) else s.length
    val p = rewardPoint.ifBlank { "0" }.toLongOrNull()
    return when {
        p == null || p < 0 -> "奖励积分" to "打赏价格须为非负整数"
        qnaOfferPoint < 0 -> "问答悬赏" to "悬赏积分不能为负"
        statement !in 0..3 || showInList !in 0..1 -> "声明" to "声明值须为 0–3，列表可见性须为 0 或 1"
        length(title) > 255 || publish && title.isBlank() -> "标题" to "标题不能超过 255 个字符，发布时不能为空"
        length(content) > 1_024_000 || publish && length(content) < 4 -> "正文" to "正文不能超过 1024000 个字符，发布时至少 4 个字符"
        length(tags) > 255 -> "标签" to "标签总长度不能超过 255"
        length(rewardContent) > 102_400 -> "打赏内容" to "打赏内容不能超过 102400 个字符"
        length(columnTitle) > 64 -> "专栏标题" to "专栏标题不能超过 64 个字符"
        !publish && articleType !in 0..6 -> "类型" to "草稿类型须为 0–6"
        !publish && (p > Int.MAX_VALUE || qnaOfferPoint > Int.MAX_VALUE) -> "奖励积分" to "草稿的积分值不能超过 2147483647"
        !publish && (columnId.length > 19 || columnId.any { it !in '0'..'9' }) -> "专栏编号" to "草稿专栏编号须为空或 19 位以内数字"
        !publish && (chapterNo.length > 32 || thoughtContent.length > 1_024_000) -> "章节" to "章节编号不能超过 32 个字符，想法内容不能超过 1024000 个字符"
        !publish && columnCover.isNotEmpty() -> "专栏封面" to "草稿不能保存专栏封面。请清空此字段，或直接发布。"
        !publish -> null
        articleType !in setOf(0, 1, 2, 5, 6) && !(articleType == 3 && original?.articleType == 3) -> "类型" to "此类型不能新建发布"
        thoughtContent.isNotEmpty() -> "类型" to "想法内容仅能保存在草稿。请将准备发布的内容移至正文并清空想法字段。"
        articleType == 5 && qnaOfferPoint < 20 || articleType != 5 && qnaOfferPoint != 0L -> "问答悬赏" to "仅问答可设置悬赏，且不少于 20 积分"
        original != null && qnaOfferPoint < original.qnaOfferPoint -> "问答悬赏" to "编辑不能降低已有悬赏"
        p == 0L && (rewardContent.isNotEmpty() || original != null && original.rewardPoint != "0") -> "奖励积分" to "已有打赏不能关闭；零价格时不能填写打赏内容"
        p > 0 && length(rewardContent) < 4 -> "奖励积分" to "打赏内容至少 4 个字符"
        chapterNo.isNotEmpty() && (chapterNo.toIntOrNull() ?: 0) < 1 -> "章节" to "章节编号须为 1–2147483647 的正整数"
        original != null && original.chapterNo.isNotEmpty() && chapterNo.isEmpty() -> "章节" to "已有章节只能改为另一个正整数"
        columnId.isNotEmpty() && columnTitle.isNotEmpty() && (original == null || columnTitle != original.columnTitle || columnId != original.columnId) -> "专栏" to "请选择已有专栏编号或新建专栏标题之一"
        articleType != 6 && (columnCover.isNotEmpty() || columnId.isNotEmpty() || columnTitle.isNotEmpty() || chapterNo.isNotEmpty()) -> "专栏" to "只有长篇可以设置专栏与章节"
        else -> null
    }
}
