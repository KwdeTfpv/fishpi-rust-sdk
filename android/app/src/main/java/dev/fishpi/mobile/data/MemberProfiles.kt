package dev.fishpi.mobile.data

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.AccountNative
import dev.fishpi.mobile.data.account.AccountRepository
import dev.fishpi.mobile.data.account.accountData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID

internal object MemberProfileNative {
    init { System.loadLibrary("fishpi_sdk") }
    external fun profile(handle: Long, name: String): String
    external fun socialCount(handle: Long, name: String, followers: Boolean): String
    external fun relations(handle: Long, name: String, followers: Boolean, page: Int): String
    external fun articles(handle: Long, name: String, page: Int): String
    external fun medals(handle: Long, publicName: String?, page: Int): String
    external fun medalImage(handle: Long, publicName: String?, id: String): String
    external fun setMedalDisplayed(handle: Long, id: String, displayed: Boolean, key: String): String
    external fun followState(handle: Long, uid: String): String
    external fun changeFollow(handle: Long, uid: String, follow: Boolean, key: String): String
    external fun transfer(handle: Long, recipient: String, amount: Long, memo: String?, key: String): String
}

internal data class MemberIdentity(val id: String, val name: String, val nickname: String, val avatar: String, val role: String,
    val intro: String, val city: String, val number: String, val homepage: String, val points: Long?, val onlineMinutes: Long?,
    val cardBg: String = "", val latestLoginTime: Long? = null, val isAdmin: Boolean = false) {
    val displayName get() = nickname.ifBlank { name }
}
internal data class MemberPost(val id: String, val title: String, val preview: String, val createdAt: Long, val comments: Long, val tags: String,
    val viewCount: Long = 0, val stick: Boolean = false, val perfect: Boolean = false, val anonymous: Boolean = false)
internal data class MemberMedal(val id: String, val name: String, val type: String, val description: String, val expiresAt: Long, val displayed: Boolean?)
internal data class MemberPerson(val id: String, val name: String, val label: String, val avatar: String)
internal data class FollowChange(val following: Boolean, val changed: Boolean)

private fun JSONObject.text(k: String) = if (isNull(k)) "" else getString(k)
private fun JSONObject.number(k: String) = if (isNull(k)) null else getLong(k)
private fun JSONObject.memberNumber(k: String) = when { isNull(k) -> ""; get(k) is Number -> get(k).toString(); else -> getString(k) }

internal class MemberProfiles(private val handle: Long) {
    suspend fun identity(target: String?): MemberIdentity = withContext(Dispatchers.IO) {
        accountData(if (target == null) AccountNative.current(handle) else MemberProfileNative.profile(handle, target)).run {
            MemberIdentity(getString("id"), getString("userName"), text("userNickname"), text("userAvatarURL"), text("userRole"),
                text("userIntro"), text("userCity"), memberNumber("userNo"), text("userURL"), number("userPoint"), number("onlineMinute"),
                text("cardBg"), number("userLatestLoginTime"), optBoolean("isAdmin", false))
        }
    }
    suspend fun count(name: String, followers: Boolean) = withContext(Dispatchers.IO) {
        accountData(MemberProfileNative.socialCount(handle, name, followers)).getLong("total")
    }
    suspend fun relations(name: String, followers: Boolean, page: Int) = withContext(Dispatchers.IO) {
        accountData(MemberProfileNative.relations(handle, name, followers, page)).page { r -> r.run {
            MemberPerson(getString("uid"), getString("name"), text("label"), text("avatar"))
        } }
    }
    suspend fun posts(user: MemberIdentity, page: Int) = withContext(Dispatchers.IO) {
        accountData(MemberProfileNative.articles(handle, user.name, page)).page { r -> r.run {
            if (getString("authorId") != user.id) throw AccountFailure("protocol")
            MemberPost(getString("id"), getString("title"), getString("preview"), getLong("createdAt"), getLong("comments"), getString("tags"),
                optLong("viewCount", 0), optBoolean("stick", false), optBoolean("perfect", false), optBoolean("anonymous", false))
        } }
    }
    suspend fun medals(publicName: String?, page: Int) = withContext(Dispatchers.IO) {
        accountData(MemberProfileNative.medals(handle, publicName, page)).page { r -> r.run {
            MemberMedal(getString("id"), getString("name"), getString("type"), getString("description"), getLong("expiresAt"), if (isNull("displayed")) null else getBoolean("displayed"))
        } }
    }
    suspend fun setMedalDisplayed(id: String, displayed: Boolean, key: String) = withContext(Dispatchers.IO) {
        accountData(MemberProfileNative.setMedalDisplayed(handle, id, displayed, key)).run {
            getString("id") to getBoolean("displayed")
        }
    }
    suspend fun medalImage(publicName: String?, id: String): ByteArray = withContext(Dispatchers.IO) {
        Base64.decode(accountData(MemberProfileNative.medalImage(handle, publicName, id)).getString("svg"), Base64.DEFAULT)
    }
    suspend fun following(id: String) = withContext(Dispatchers.IO) { accountData(MemberProfileNative.followState(handle, id)).getBoolean("following") }
    suspend fun follow(id: String, desired: Boolean, key: String) = withContext(Dispatchers.IO) {
        accountData(MemberProfileNative.changeFollow(handle,id,desired,key)).run { FollowChange(getBoolean("following"), getBoolean("changed")) }
    }
}

internal data class TransferOrder(val recipient: String, val recipientId: String, val amount: Long, val memo: String?, val key: String = UUID.randomUUID().toString()) {
    fun json(): JSONObject = JSONObject().put("recipient",recipient).put("recipientId",recipientId).put("amount",amount).put("memo",memo ?: JSONObject.NULL).put("key",key)
}
internal data class TransferReceipt(val id: String, val recipientId: String, val recipient: String, val amount: Long, val received: Long, val fee: Long, val memo: String)
internal data class TransferRecord(val order: TransferOrder, val receipt: TransferReceipt?)
private fun JSONObject.receipt() = TransferReceipt(getString("id"),getString("recipientId"),getString("recipient"),getLong("amount"),getLong("received"),getLong("fee"),getString("memo"))

internal class TransferJournal(context: Context, private val session: AppSession) {
    private val accounts = AccountRepository.get(context).accounts
    private val uid = session.user.userId
    private val file = journal(context,uid)
    private fun active() {
        val current = accounts.value.current
        if (current == null || current.handle != session.handle || current.user.userId != uid) throw AccountFailure("expired")
    }
    private fun read(): TransferRecord? {
        val json = try { file.openRead().bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) } }
            catch (e: FileNotFoundException) { if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()) throw e else return null }
        val order = json.getJSONObject("order").run { TransferOrder(getString("recipient"),getString("recipientId"),getLong("amount"),if (isNull("memo")) null else getString("memo"),getString("key")) }
        return TransferRecord(order,json.optJSONObject("receipt")?.receipt())
    }
    private fun save(order: TransferOrder, receipt: JSONObject? = null) {
        val bytes = JSONObject().put("order",order.json()).put("receipt",receipt ?: JSONObject.NULL).toString().toByteArray(Charsets.UTF_8)
        val out = file.startWrite()
        try { out.write(bytes); out.fd.sync(); file.finishWrite(out) }
        catch (e: Exception) { file.failWrite(out); throw e }
        if (read() != TransferRecord(order,receipt?.receipt())) throw IOException("转账记录未能安全写入")
    }
    suspend fun inspect() = withContext(Dispatchers.IO) { synchronized(lock) { active(); read() } }
    suspend fun send(order: TransferOrder, recovery: Boolean): TransferReceipt = withContext(Dispatchers.IO) {
        synchronized(lock) {
            active()
            if (uid in running) throw IOException("另一处正在提交或核对这笔转账")
            val before = read()
            if (recovery) {
                if (before == null || before.order != order) throw IOException("本机核对记录已变更，请重新打开")
                before.receipt?.let { return@withContext it }
            } else {
                if (before != null) throw IOException("已有转账或回执需要先核对")
                save(order)
            }
            running.add(uid)
        }
        try {
            val receipt = try {
                accountData(MemberProfileNative.transfer(session.handle,order.recipient,order.amount,order.memo,order.key))
            } catch (e: AccountFailure) {
                if (!recovery && e.definitelyRejected()) synchronized(lock) { if (read()?.order == order) erase(file) }
                throw e
            }
            synchronized(lock) {
                active()
                if (read()?.order != order) throw IOException("转账记录已变更")
                save(order,receipt)
            }
            receipt.receipt()
        } finally { synchronized(lock) { running.remove(uid) } }
    }
    suspend fun acknowledge(record: TransferRecord) = withContext(Dispatchers.IO) { synchronized(lock) {
        active()
        if (uid in running || read() != record) throw IOException("转账记录已变更，请重新打开")
        erase(file)
    } }
    companion object {
        private val lock = Any()
        private val running = mutableSetOf<String>()
        private fun journal(context: Context, uid: String): AtomicFile {
            require(uid.isNotBlank())
            val name = Base64.encodeToString(uid.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            return AtomicFile(File(context.noBackupFilesDir,"point-transfer-$name.json"))
        }
        private fun erase(file: AtomicFile) { file.delete(); if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists() || File(file.baseFile.path + ".new").exists()) throw IOException("无法移除本机转账记录") }
        fun forget(context: Context, userId: String) = synchronized(lock) {
            if (userId in running) throw IOException("转账尚未结束，请稍后再移除账号")
            erase(journal(context,userId))
        }
    }
}

private fun AccountFailure.definitelyRejected() = code !in setOf("idempotency_conflict", "confirmation_required") &&
    ((kind == "invalid" && code == null) || code == "insufficient_scope" || code == "insufficient_points" || (kind == "api" && status in setOf(400,401,403,404,410,422,429)))
