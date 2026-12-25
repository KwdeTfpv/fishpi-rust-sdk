package dev.fishpi.mobile.data.account

import android.content.Context
import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.data.FishPiUser
import java.security.KeyStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class Accounts(val current: AppSession? = null, val saved: List<StoredAccount> = emptyList(), val endedMessage: String? = null)

internal class AccountRepository private constructor(private val context: Context) {
    private val vault by lazy { AccountVault(context) }
    private val changes = Mutex()
    private val state = MutableStateFlow(Accounts())
    val accounts = state.asStateFlow()
    private var prepared = false
    private val lifetime = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val endObserver = AccountEndObserver { handle ->
        lifetime.launch {
            changes.withLock {
                val before = state.value
                val owner = before.current?.takeIf { it.handle == handle } ?: return@withLock
                AccountNative.release(handle)
                val message = try {
                    vault.forgetActive(owner.slotId)
                    "会话已结束，请重新登录。"
                } catch (_: Exception) { "会话已结束，系统未能更新本机账号选择，请检查设备存储。" }
                state.value = before.copy(current = null, endedMessage = message)
            }
        }
    }

    private fun prepare() {
        if (prepared) return
        val prefs = context.getSharedPreferences("fishpi-session", Context.MODE_PRIVATE)
        val cleanup = prefs.edit().remove("api_key").remove("accounts")
        prefs.all.keys.filter { it.startsWith("home_activity_") }.forEach { cleanup.remove(it) }
        check(cleanup.commit())
        for (legacy in listOf("fishpi_v3_session", "fishpi-account-owner-ids")) {
            check(context.getSharedPreferences(legacy, Context.MODE_PRIVATE).edit().clear().commit())
        }
        KeyStore.getInstance("AndroidKeyStore").apply { load(null); if (containsAlias("fishpi.v3.session")) deleteEntry("fishpi.v3.session") }
        state.value = Accounts(saved = vault.accounts())
        prepared = true
    }

    private suspend fun <T> transition(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        changes.withLock { guarded { prepare(); block() } }
    }

    private suspend fun <T> guarded(block: suspend () -> T): T = try {
        block()
    } catch (error: kotlinx.coroutines.CancellationException) {
        throw error
    } catch (error: AccountFailure) {
        throw error
    } catch (error: Exception) {
        throw AccountFailure("local")
    }

    suspend fun hasSavedSelection(): Boolean = transition { vault.active() != null }

    suspend fun startup() = transition {
        if (state.value.current == null) vault.active()?.let { id ->
            val entry = state.value.saved.firstOrNull { it.slotId == id } ?: throw AccountFailure("storage")
            open(entry)
        }
    }

    suspend fun choose(id: String) = transition {
        if (state.value.current?.slotId != id) open(state.value.saved.firstOrNull { it.slotId == id } ?: throw AccountFailure("invalid"))
    }

    private suspend fun open(entry: StoredAccount) {
        val slot = vault.slot(entry.slotId)
        try {
            acquire(slot, false) {
                when (entry.kind) {
                    CredentialKind.Website -> AccountNative.restore(slot, entry.userId)
                    CredentialKind.Delegated -> AccountNative.restoreDelegated(slot, entry.userId)
                }
            }
        } catch (error: AccountFailure) {
            if (error.code == "identity_mismatch") vault.forgetActive(entry.slotId)
            throw error
        }
    }

    suspend fun password(name: String, password: String, mfa: String?) = transition {
        val device = vault.deviceId
        val slot = vault.fresh(CredentialKind.Website)
        acquire(slot, true) { AccountNative.password(slot, name, password, mfa, device) }
    }

    suspend fun exchange(expectedOwner: Long?, exchange: (CredentialSlot) -> String) = transition {
        if (state.value.current?.handle != expectedOwner) throw AccountFailure("invalid", "account_changed")
        val slot = vault.fresh(CredentialKind.Delegated)
        acquire(slot, true) { exchange(slot) }
    }

    private suspend fun acquire(slot: CredentialSlot, fresh: Boolean, operation: () -> String) {
        var handle = 0L
        var adopted = false
        try {
            val data = accountData(operation())
            handle = data.getLong("handle")
            if (handle <= 0) throw AccountFailure("protocol")
            val user = data.getJSONObject("user").profile()
            currentCoroutineContext().ensureActive()
            if (!AccountNative.watchEnd(handle, endObserver) || AccountNative.isEnded(handle)) throw AccountFailure("expired")
            val account = vault.adopt(slot.id, user)
            adopted = true
            val before = state.value
            val current = AppSession(handle, slot.id, user)
            state.value = Accounts(current, listOf(account) + before.saved.filterNot { it.slotId == slot.id || it.userId == user.userId })
            handle = 0L
            before.current?.let { AccountNative.release(it.handle) }
        } finally {
            if (handle > 0) AccountNative.release(handle)
            if (fresh && !adopted) vault.remove(slot.id)
        }
    }

    suspend fun remove(id: String) = transition {
        val before = state.value
        if (before.current?.slotId == id) throw AccountFailure("invalid")
        val account = before.saved.firstOrNull { it.slotId == id } ?: throw AccountFailure("invalid")
        dev.fishpi.mobile.data.TransferJournal.forget(context, account.userId)
        dev.fishpi.mobile.data.HomeFeedReviews.forget(context, account.userId)
        dev.fishpi.mobile.data.AppearancePurchaseJournal.forget(context, account.userId)
        vault.remove(id)
        state.value = before.copy(saved = before.saved.filterNot { it.slotId == id })
    }

    suspend fun logout(owner: AppSession) = transition {
        val before = state.value
        if (before.current?.handle != owner.handle) throw AccountFailure("expired")
        try { accountData(AccountNative.logout(owner.handle)) }
        catch (e: Exception) {
            if ((e as? AccountFailure)?.sessionRetained == false || AccountNative.isEnded(owner.handle)) {
                AccountNative.release(owner.handle)
                val detail = try {
                    vault.forgetActive(owner.slotId)
                    "本机会话已结束，远端退出未确认，请在登录设备中核对。"
                } catch (_: Exception) {
                    "本机会话已结束，远端退出未确认，且无法清除本机选择，请检查设备存储。"
                }
                state.value = before.copy(current = null, endedMessage = detail)
                throw AccountFailure("logout", sessionRetained = false, detail = detail)
            }
            throw e
        }
        retire(owner)
    }

    private fun retire(owner: AppSession) {
        val saved = state.value.saved
        AccountNative.release(owner.handle)
        try {
            vault.remove(owner.slotId)
        } catch (_: Exception) {
            val message = "已退出，但未能移除本机账号记录，请检查设备存储后手动移除。"
            state.value = Accounts(null, saved, message)
            throw AccountFailure("storage", code = "logout_cleanup", detail = message)
        }
        state.value = Accounts(null, saved.filterNot { it.slotId == owner.slotId })
        try {
            dev.fishpi.mobile.data.HomeFeedReviews.forget(context, owner.user.userId)
        } catch (_: Exception) {
            val message = "已退出并移除本机账号，但未能清理本机核对记录，请检查设备存储。"
            state.value = state.value.copy(endedMessage = message)
            throw AccountFailure("storage", code = "logout_cleanup", detail = message)
        }
    }

    companion object {
        @Volatile private var instance: AccountRepository? = null
        fun get(context: Context): AccountRepository = instance ?: synchronized(this) {
            instance ?: AccountRepository(context.applicationContext).also { instance = it }
        }
    }
}

private fun JSONObject.profile(): FishPiUser {
    fun text(key: String): String = if (isNull(key)) "" else getString(key)
    val id = text("id"); val name = text("userName")
    if (id.isBlank() || name.isBlank()) throw AccountFailure("protocol")
    return FishPiUser(
        userId = id, userName = name, userNickname = text("userNickname"),
        userAvatarUrl = text("userAvatarURL"), canRevokeOthers = getBoolean("chatRevokeOthers"),
    )
}
