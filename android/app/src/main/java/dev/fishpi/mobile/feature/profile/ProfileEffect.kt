package dev.fishpi.mobile.feature.profile

import dev.fishpi.mobile.data.account.AccountFailure
import java.io.IOException

internal fun profileError(e: Exception, action: String, content: Boolean = false): String {
    val detail = when {
        e is AccountFailure -> when {
            e.code == "insufficient_scope" -> "当前会话缺少授权"
            e.code == "identity_mismatch" -> "返回的账号与所选账号不符"
            e.code == "insufficient_points" -> "积分不足"
            e.code == "idempotency_conflict" -> "幂等键与历史操作冲突，请先人工对账"
            e.code == "logout_in_progress" -> "账号正在退出"
            e.kind == "expired" || e.status == 401 -> "会话已失效，请重新登录"
            content && e.status == 403 -> "内容不可见或服务拒绝访问"
            e.status == 403 -> "服务拒绝访问"
            e.status == 404 -> "未找到指定的资源"
            e.status == 429 -> e.retryAfter?.let { "请求过于频繁，请在 $it 秒后重试" } ?: "请求过于频繁，请稍后再试"
            e.status == 409 -> "与服务端状态冲突（例如余额不足或收款方积分超限）"
            e.status == 422 || e.status == 400 || e.kind == "invalid" -> "请求内容或当前状态无效"
            e.kind == "storage" -> "账号存储不可用"
            e.kind == "network" -> "未能获得网络响应"
            e.kind == "protocol" -> "服务响应不符合契约"
            e.status != null -> "服务返回 HTTP ${e.status}"
            else -> "服务不可用"
        }
        e is IOException -> e.localizedMessage ?: "设备存储不可用"
        else -> "未能读取有效结果"
    }
    return "$action：$detail"
}
