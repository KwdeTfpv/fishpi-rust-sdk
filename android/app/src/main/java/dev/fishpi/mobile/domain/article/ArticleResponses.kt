package dev.fishpi.mobile.domain.article

import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.accountData
import dev.fishpi.mobile.data.mapObjects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

internal suspend fun articleRead(call: () -> String): JSONObject = withContext(Dispatchers.IO) { accountData(call()) }

internal fun JSONObject.nullBool(k: String) = if (isNull(k)) null else getBoolean(k)

internal fun JSONObject.rows(): List<JSONObject> = getJSONArray("rows").mapObjects { it }

internal fun articleTime(ms: Long) = if (ms <= 0) "" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

internal fun Exception.uncertain(): Boolean = this !is AccountFailure || kind !in setOf("invalid", "expired", "api") ||
    (status ?: 0) >= 500 || status == 408 || status == 409 || code == "idempotency_conflict"

internal fun Exception.articleError(): String = if (this is AccountFailure) when {
    status == 429 -> retryAfter?.let { "请求过于频繁，请在 $it 秒后重试" } ?: "请求过于频繁，请稍后重试"
    code == "insufficient_points" -> "积分不足"
    status == 403 || code == "insufficient_scope" -> "当前账号没有此权限"
    kind == "expired" || status == 401 -> "当前会话已失效，请重新登录"
    status == 404 -> "内容已删除或对当前账号不可见"
    kind == "invalid" || status == 400 || status == 422 -> "请求不符合服务端要求，请检查输入和当前状态"
    kind == "protocol" -> "服务返回了无法验证的数据"
    status == 409 -> "操作与服务端记录冲突"
    kind == "network" -> "未收到网络回执"
    else -> "服务未能确认此请求"
} else "无法验证响应或完成操作"
