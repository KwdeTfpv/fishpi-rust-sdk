package dev.fishpi.mobile.domain.account

import dev.fishpi.mobile.data.AccountSettingsClient
import dev.fishpi.mobile.data.MfaPreparation
import dev.fishpi.mobile.data.SecurityClient
import dev.fishpi.mobile.data.SecurityDevice
import dev.fishpi.mobile.data.account.AccountFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

internal data class EmailChangeState(
    val sending: Boolean = false,
    val confirming: Boolean = false,
    val target: String? = null,
    val deadline: Long = 0L,
    val error: String? = null,
    val notice: String? = null,
    val changed: Boolean = false,
    val uncertain: Boolean = false,
)

internal data class PasswordChangeState(
    val busy: Boolean = false,
    val error: String? = null,
    val changed: Boolean = false,
    val uncertain: Boolean = false,
)

internal data class EnableMfaState(
    val key: String = UUID.randomUUID().toString(),
    val busy: Boolean = false,
    val error: String? = null,
    val preparation: MfaPreparation? = null,
    val enabled: Boolean = false,
    val uncertain: Boolean = false,
)

internal data class DisableMfaState(
    val key: String = UUID.randomUUID().toString(),
    val busy: Boolean = false,
    val error: String? = null,
    val disabled: Boolean = false,
    val uncertain: Boolean = false,
)

internal data class AccountSecurityState(
    val devices: List<SecurityDevice> = emptyList(),
    val devicesLoading: Boolean = false,
    val devicesLoaded: Boolean = false,
    val revoking: String? = null,
    val devicesError: String? = null,
    val devicesNotice: String? = null,
    val mfaEnabled: Boolean? = null,
    val mfaLoading: Boolean = false,
    val mfaError: String? = null,
    val email: EmailChangeState = EmailChangeState(),
    val password: PasswordChangeState = PasswordChangeState(),
    val enable: EnableMfaState = EnableMfaState(),
    val disable: DisableMfaState = DisableMfaState(),
)

internal class AccountSecurityController(handle: Long) {
    private val settings = AccountSettingsClient(handle)
    private val security = SecurityClient(handle)
    private val life = SupervisorJob()
    private val scope = CoroutineScope(life + Dispatchers.Main.immediate)
    private val model = MutableStateFlow(AccountSecurityState())
    val state = model.asStateFlow()

    fun close() {
        life.cancel()
    }

    fun refresh() {
        loadDevices()
        loadMfa()
    }

    fun loadDevices() {
        if (model.value.devicesLoading) return
        model.update { it.copy(devicesLoading = true) }
        scope.launch {
            try {
                val devices = security.devices()
                model.update { it.copy(devices = devices, devicesLoading = false, devicesLoaded = true, devicesError = null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: AccountFailure) {
                model.update { it.copy(devicesLoading = false, devicesLoaded = true, devicesError = describe("读取登录设备", error)) }
            } catch (_: Exception) {
                model.update { it.copy(devicesLoading = false, devicesLoaded = true, devicesError = "无法读取登录设备，请稍后重试") }
            }
        }
    }

    fun loadMfa() {
        if (model.value.mfaLoading) return
        model.update { it.copy(mfaLoading = true) }
        scope.launch {
            try {
                val enabled = security.mfaStatus()
                model.update { it.copy(mfaEnabled = enabled, mfaLoading = false, mfaError = null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: AccountFailure) {
                model.update { it.copy(mfaLoading = false, mfaError = describe("读取两步验证状态", error)) }
            } catch (_: Exception) {
                model.update { it.copy(mfaLoading = false, mfaError = "无法读取两步验证状态，请稍后重试") }
            }
        }
    }

    fun revokeDevice(id: String) {
        if (model.value.revoking != null) return
        model.update { it.copy(revoking = id, devicesError = null, devicesNotice = null) }
        scope.launch {
            var failure: String? = null
            try {
                security.revoke(id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: AccountFailure) {
                failure = describe("移除登录设备", error)
            } catch (_: Exception) {
                failure = "移除结果未确认，请核对下方设备列表"
            }
            val devices = try {
                security.devices()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            model.update {
                it.copy(
                    revoking = null,
                    devices = devices ?: it.devices,
                    devicesLoaded = true,
                    devicesError = failure,
                    devicesNotice = if (failure == null) "已移除该设备的登录" else null,
                )
            }
        }
    }

    fun sendEmailCode(email: String, password: String, totp: String, captcha: String) {
        val current = model.value.email
        if (current.sending || current.confirming || current.uncertain) return
        val validation = validateEmailEntry(email, password, totp)
        if (validation != null) {
            model.update { it.copy(email = it.email.copy(error = validation, notice = null)) }
            return
        }
        val address = email.trim()
        model.update { it.copy(email = it.email.copy(sending = true, error = null, notice = null, uncertain = false)) }
        scope.launch {
            try {
                val window = settings.requestEmailVerification(address, password, blankToNull(totp), captcha)
                model.update {
                    it.copy(email = it.email.copy(
                        sending = false,
                        target = window.target,
                        deadline = System.currentTimeMillis() + window.expiresInSeconds.coerceAtLeast(0) * 1000,
                        notice = "验证码已发送至新邮箱，请在有效期内完成确认",
                    ))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: AccountFailure) {
                model.update { it.copy(email = it.email.copy(sending = false, error = describe("发送验证码", error))) }
            } catch (_: Exception) {
                model.update { it.copy(email = it.email.copy(sending = false, error = "验证码发送结果未确认，请检查新邮箱并重新发送")) }
            }
        }
    }

    fun confirmEmail(email: String, password: String, totp: String, code: String) {
        val current = model.value.email
        if (current.sending || current.confirming || current.uncertain) return
        val validation = validateEmailEntry(email, password, totp) ?: when {
            !codePattern.matches(code.trim()) -> "请输入 6 位数字验证码"
            else -> null
        }
        if (validation != null) {
            model.update { it.copy(email = it.email.copy(error = validation, notice = null)) }
            return
        }
        val address = email.trim()
        model.update { it.copy(email = it.email.copy(confirming = true, error = null, notice = null)) }
        scope.launch {
            try {
                val target = settings.confirmEmail(address, password, blankToNull(totp), code.trim())
                model.update { it.copy(email = it.email.copy(confirming = false, changed = true, target = target, notice = "邮箱已更新，下次登录请使用新邮箱", deadline = 0L)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: AccountFailure) {
                val vague = ambiguous(error)
                model.update {
                    it.copy(email = it.email.copy(
                        confirming = false,
                        error = describe("更换邮箱", error) + if (vague) "；结果未确认，请退出并重新登录，确认登录邮箱已更新后再决定是否重试" else "",
                        uncertain = vague,
                    ))
                }
            } catch (_: Exception) {
                model.update { it.copy(email = it.email.copy(confirming = false, error = "更换邮箱结果未确认，请退出并重新登录，确认登录邮箱已更新后再决定是否重试", uncertain = true)) }
            }
        }
    }

    fun resetEmail() {
        model.update { it.copy(email = EmailChangeState()) }
    }

    fun changePassword(password: String, totp: String, newPassword: String) {
        val current = model.value.password
        if (current.busy || current.uncertain) return
        val validation = when {
            password.isEmpty() -> "请输入当前密码"
            totp.isNotEmpty() && !codePattern.matches(totp) -> "动态验证码必须是 6 位数字"
            newPassword.isEmpty() -> "请输入新密码"
            newPassword.length < 6 || newPassword.length > 128 -> "新密码需为 6 至 128 个字符"
            newPassword.any { it.code < 0x20 || it.code == 0x7f } -> "新密码不能包含控制字符"
            else -> null
        }
        if (validation != null) {
            model.update { it.copy(password = it.password.copy(error = validation)) }
            return
        }
        model.update { it.copy(password = it.password.copy(busy = true, error = null)) }
        scope.launch {
            try {
                settings.changePassword(password, blankToNull(totp), newPassword)
                model.update { it.copy(password = it.password.copy(busy = false, changed = true)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: AccountFailure) {
                val vague = ambiguous(error)
                model.update {
                    it.copy(password = it.password.copy(
                        busy = false,
                        error = describe("修改密码", error) + if (vague) "；结果未确认，请退出后用新密码尝试登录以核对" else "",
                        uncertain = vague,
                    ))
                }
            } catch (_: Exception) {
                model.update { it.copy(password = it.password.copy(busy = false, error = "修改密码结果未确认，请退出后用新密码尝试登录以核对", uncertain = true)) }
            }
        }
    }

    fun resetPassword() {
        model.update { it.copy(password = PasswordChangeState()) }
    }

    fun prepareMfa(password: String) {
        val current = model.value.enable
        if (current.busy || current.enabled) return
        if (password.isEmpty()) {
            model.update { it.copy(enable = it.enable.copy(error = "请输入当前密码")) }
            return
        }
        model.update { it.copy(enable = it.enable.copy(busy = true, error = null, uncertain = false)) }
        scope.launch {
            try {
                val preparation = security.prepareMfa(password, null)
                model.update { it.copy(enable = it.enable.copy(busy = false, preparation = preparation, error = null)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: AccountFailure) {
                model.update { it.copy(enable = it.enable.copy(busy = false, error = describe("获取验证器密钥", error))) }
            } catch (_: Exception) {
                model.update { it.copy(enable = it.enable.copy(busy = false, error = "无法获取验证器密钥，请稍后重试")) }
            }
        }
    }

    fun enableMfa(password: String, code: String) {
        val current = model.value.enable
        if (current.busy || current.enabled) return
        val preparation = current.preparation
        val validation = when {
            password.isEmpty() -> "请输入当前密码"
            preparation == null -> "请先获取验证器密钥"
            preparation.expiresAt <= System.currentTimeMillis() -> "验证器密钥已过期，请重新获取"
            !codePattern.matches(code) -> "请输入 6 位动态验证码"
            else -> null
        }
        if (validation != null) {
            model.update { it.copy(enable = it.enable.copy(error = validation)) }
            return
        }
        model.update { it.copy(enable = it.enable.copy(busy = true, error = null)) }
        scope.launch {
            try {
                security.enableMfa(current.key, code, password, null)
                model.update { it.copy(enable = EnableMfaState(enabled = true), mfaEnabled = true, mfaError = null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: AccountFailure) {
                val vague = ambiguous(error)
                model.update { it.copy(enable = it.enable.copy(busy = false, error = describe("开启两步验证", error) + if (vague) "；结果未确认，可再次确认同一验证码" else "", uncertain = vague)) }
            } catch (_: Exception) {
                model.update { it.copy(enable = it.enable.copy(busy = false, error = "开启结果未确认，可再次确认同一验证码", uncertain = true)) }
            }
        }
    }

    fun resetEnable() {
        model.update { it.copy(enable = EnableMfaState()) }
    }

    fun disableMfa(password: String, totp: String) {
        val current = model.value.disable
        if (current.busy || current.disabled) return
        val validation = when {
            password.isEmpty() -> "请输入当前密码"
            !codePattern.matches(totp) -> "请输入验证器当前显示的 6 位动态验证码"
            else -> null
        }
        if (validation != null) {
            model.update { it.copy(disable = it.disable.copy(error = validation)) }
            return
        }
        model.update { it.copy(disable = it.disable.copy(busy = true, error = null)) }
        scope.launch {
            try {
                security.disableMfa(current.key, password, totp)
                model.update { it.copy(disable = DisableMfaState(disabled = true), mfaEnabled = false, mfaError = null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: AccountFailure) {
                val vague = ambiguous(error)
                model.update { it.copy(disable = it.disable.copy(busy = false, error = describe("关闭两步验证", error) + if (vague) "；结果未确认，可再次提交同一操作" else "", uncertain = vague)) }
            } catch (_: Exception) {
                model.update { it.copy(disable = it.disable.copy(busy = false, error = "关闭结果未确认，可再次提交同一操作", uncertain = true)) }
            }
        }
    }

    fun resetDisable() {
        model.update { it.copy(disable = DisableMfaState()) }
    }

    private fun validateEmailEntry(email: String, password: String, totp: String): String? = when {
        !emailPattern.matches(email.trim()) -> "请输入有效的邮箱地址"
        password.isEmpty() -> "请输入当前密码"
        totp.isNotEmpty() && !codePattern.matches(totp) -> "动态验证码必须是 6 位数字"
        else -> null
    }

    private fun blankToNull(value: String): String? = value.takeIf { it.isNotBlank() }?.trim()

    private fun ambiguous(error: AccountFailure): Boolean = error.kind == "network" || error.kind == "protocol" || error.kind == "internal" || error.kind == "storage"

    private fun describe(action: String, error: AccountFailure): String = when {
        error.code == "insufficient_scope" -> "当前登录缺少「$action」所需的权限，请重新登录后再试"
        error.code == "mfa_required" || error.code == "invalid_mfa_code" -> "动态验证码不正确或已过期，请重新输入"
        error.code == "invalid_credentials" || error.code == "reauthentication_required" -> "当前密码不正确，请重新输入"
        error.code == "idempotency_conflict" -> "上一次请求仍在处理中，请稍后刷新确认结果"
        error.code == "confirmation_required" -> "该操作需要重新验证身份，请重新登录后再试"
        error.status == 429 -> "操作过于频繁，请稍后再试"
        error.kind == "expired" -> "会话已失效，请重新登录"
        error.kind == "storage" -> "无法安全读写本机凭据，请重新登录后再试"
        error.kind == "network" -> "网络请求未获确认，请检查网络后刷新核对"
        error.kind == "protocol" -> "服务响应异常，结果未确认，请刷新核对"
        error.kind == "invalid" -> "「$action」的参数或当前状态无效，请检查后重试"
        error.kind == "api" && error.status == 401 -> "身份验证未通过，请检查当前密码或动态验证码"
        error.kind == "api" && error.status == 403 -> "服务拒绝了「$action」"
        error.kind == "api" && error.status == 409 -> "账号当前状态不允许「$action」"
        else -> "「$action」未完成，请稍后重试"
    }

    private companion object {
        val emailPattern = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
        val codePattern = Regex("^\\d{6}$")
    }
}
