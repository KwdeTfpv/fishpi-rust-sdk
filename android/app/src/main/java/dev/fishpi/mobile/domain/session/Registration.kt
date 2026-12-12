package dev.fishpi.mobile.domain.session

import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.CaptchaGate
import dev.fishpi.mobile.data.account.EnrollmentNative
import dev.fishpi.mobile.data.account.accountData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal enum class RegistrationMode { Open, Invitation, Closed }
internal class RegistrationRole(val value: Int, val label: String)
internal class RegistrationPolicy(
    val referral: String,
    val mode: RegistrationMode,
    val enabled: Boolean,
    val needsInvite: Boolean,
    val referralAccepted: Boolean,
    val nameLength: IntRange,
    val roles: List<RegistrationRole>,
)
internal class RegistrationDetails(val name: String, val phone: String, val referral: String)
internal class RegistrationIssue(
    val notice: String, val outcomeUnknown: Boolean = false, val siteClosed: Boolean = false,
) : Exception(notice)

internal object Registration {
    private enum class Action { Options, Captcha, Sms, Complete }
    val namePattern = Regex("[A-Za-z0-9-]{1,64}")
    val phonePattern = Regex("1[0-9]{10}")
    val invitePattern = Regex("[A-Za-z0-9]{16}")
    val smsPattern = Regex("[0-9]{6}")
    val mbtiPattern = Regex("[EI][NS][FT][JP](-[AT])?")

    private fun uncertain(action: Action) = when (action) {
        Action.Sms -> RegistrationIssue("未能确认短信是否受理。请先查看手机，若收到本次验证码即可继续，不必重复申请。", outcomeUnknown = true)
        Action.Complete -> RegistrationIssue("未收到可确认的注册回执，账号可能已激活。请先用本次用户名和密码登录核对，不要重复注册。", outcomeUnknown = true)
        else -> RegistrationIssue("未能读取站点配置，请检查网络后重试。")
    }

    private fun failure(action: Action, e: AccountFailure): RegistrationIssue {
        val writing = action == Action.Sms || action == Action.Complete
        if (writing && (e.kind in setOf("network", "protocol", "internal") ||
                    e.status in setOf(500, 502, 504))) return uncertain(action)
        val text = when (e.status) {
            403 -> if (writing) "站点拒绝本次注册。请刷新注册状态，确认现在是否开放。" else "站点拒绝读取注册配置。"
            409 -> if (action == Action.Sms) "用户名、手机号或邀请码与现有记录冲突，请核对资料及邀请码预留情况。" else "用户名已占用或注册资料已变更。若此前提交过，请先尝试登录。"
            422 -> when (action) {
                Action.Options -> "邀请人用户名格式无效。"
                Action.Sms -> "站点未通过校验。请核对用户名、手机号、邀请资料，并重新完成人机验证。"
                Action.Complete -> "短信验证码无效、已过期或与本次资料不符。请核对后提交，或重新申请。"
                Action.Captcha -> "站点暂未提供可用的验证组件。"
            }
            429 -> e.retryAfter?.takeIf { it > 0 }?.let { "请求过于频繁，请在 $it 秒后再试。" } ?: "请求过于频繁，请稍后再试。"
            503 -> "服务暂不可用，请稍后再试。"
            else -> when (e.kind) {
                "invalid" -> "输入不符合站点要求，请检查资料后再试。"
                "network" -> "无法连接站点，请检查网络后重试。"
                else -> if (writing) "站点未接受本次请求，请核对资料。" else "无法读取有效的注册配置，请稍后重试。"
            }
        }
        return RegistrationIssue(text, siteClosed = writing && e.status == 403)
    }

    private suspend fun <T> call(action: Action, request: () -> String, read: (JSONObject) -> T): T = withContext(Dispatchers.IO) {
        try {
            read(accountData(request()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: RegistrationIssue) {
            throw e
        } catch (e: AccountFailure) {
            throw failure(action, e)
        } catch (_: LinkageError) {
            throw RegistrationIssue("此版本无法使用账号注册组件，请更新或重新安装客户端。")
        } catch (_: Exception) {
            throw uncertain(action)
        }
    }

    suspend fun captchaOptions(): String = call(Action.Captcha, { EnrollmentNative.captchaOptions() }) { data ->
        if (data.getString("provider") != "geetest4") throw RegistrationIssue("当前站点使用了客户端不支持的验证组件。")
        data.getString("captchaId").also {
            check(it.isNotBlank())
            CaptchaGate.rememberCaptchaId(it)
        }
    }

    suspend fun options(referral: String): RegistrationPolicy = call(Action.Options, { EnrollmentNative.options(referral) }) { data ->
        val mode = when (data.getString("mode")) {
            "open" -> RegistrationMode.Open
            "invitation" -> RegistrationMode.Invitation
            "closed" -> RegistrationMode.Closed
            else -> throw RegistrationIssue("当前站点使用了客户端不支持的注册模式。")
        }
        val enabled = mode != RegistrationMode.Closed && data.getBoolean("enabled")
        val username = data.getJSONObject("username")
        val min = username.getInt("minLength")
        val max = username.getInt("maxLength")
        check(!enabled || (min in 1..64 && max in min..64))
        val rows = data.getJSONArray("appRoles")
        val roles = (0 until rows.length()).map { i ->
            val row = rows.getJSONObject(i)
            val value = row.getInt("value")
            val label = row.getString("label")
            check(value in 0..1 && label.isNotBlank())
            RegistrationRole(value, label)
        }
        check(roles.map { it.value }.distinct().size == roles.size)
        val accepted = data.getBoolean("referralAccepted")
        RegistrationPolicy(referral, mode, enabled, data.getBoolean("inviteCodeRequired") && !accepted, accepted, min..max, roles)
    }

    suspend fun requestSms(details: RegistrationDetails, inviteCode: String, proof: String) =
        call(Action.Sms, { EnrollmentNative.requestSms(details.name, details.phone, inviteCode, details.referral, proof) }) { data ->
            if (!data.getBoolean("accepted")) throw RegistrationIssue("站点未受理短信申请，请核对资料后重试。")
        }

    suspend fun complete(details: RegistrationDetails, code: String, password: String, role: Int?, mbti: String): String =
        call(Action.Complete, { EnrollmentNative.complete(details.phone, code, password, role ?: -1, mbti, details.referral) }) { data ->
            if (!data.getBoolean("registered")) throw RegistrationIssue("站点未确认注册完成，请核对资料。")
            data.getString("userId").also { check(it.isNotBlank()) }
        }
}
