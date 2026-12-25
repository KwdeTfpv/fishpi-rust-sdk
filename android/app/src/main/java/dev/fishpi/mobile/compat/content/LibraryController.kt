package dev.fishpi.mobile.compat.content

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.data.account.AccountRepository
import dev.fishpi.mobile.ui.content.*
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.*
import org.json.JSONArray

@Composable
internal fun rememberLibraryController(handle: Long): LibraryController = key(handle) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    remember(handle, scope) { LibraryController(context, handle, scope) }
}

private class CommandKeys(context: Context, private val account: String) {
    private val prefs = context.getSharedPreferences("emoji-command-keys", Context.MODE_PRIVATE)
    private fun fingerprint(parts: List<String>) = MessageDigest.getInstance("SHA-256")
        .digest(JSONArray(listOf(account) + parts).toString().toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
    suspend fun <T> invoke(parts: List<String>, command: suspend (String) -> T): T {
        val fingerprint = fingerprint(parts)
        val key = withContext(Dispatchers.IO) { synchronized(lock) {
            prefs.getString(fingerprint, null) ?: UUID.randomUUID().toString().also {
                check(prefs.edit().putString(fingerprint, it).commit())
            }
        } }
        val result = command(key)
        withContext(Dispatchers.IO) { synchronized(lock) {
            if (prefs.getString(fingerprint, null) == key) check(prefs.edit().remove(fingerprint).commit())
        } }
        return result
    }
    private companion object { val lock = Any() }
}

internal class LibraryController(context: Context, private val handle: Long, private val scope: CoroutineScope) {
    private val accounts = AccountRepository.get(context).accounts
    private val api = MediaEmojiRepository(handle)
    private val keys = CommandKeys(context, accounts.value.current?.takeIf { it.handle == handle }?.user?.userId.orEmpty())
    private var assets = emptyList<EmojiItemView>()
    private var records = emptyList<EmojiGroupView>()
    private var job: Job? = null
    var groups by mutableStateOf(emptyList<EmojiGroupChoice>()); private set
    var items by mutableStateOf(emptyList<EmojiChoice>()); private set
    var selectedGroupId by mutableStateOf(""); private set
    val selectedGroup get() = groups.find { it.id == selectedGroupId }
    val canEditSelectedGroup get() = selectedGroup?.isDefault == false
    var loading by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var message by mutableStateOf<String?>(null); private set
    fun consumeMessage(): String? = message.also { message = null }
    private fun requireOwner() { if (handle <= 0 || accounts.value.current?.handle != handle) throw CancellationException() }
    fun refresh() = load(null)
    fun select(id: String) = load(id)
    private fun load(id: String?) {
        if (busy) return
        job?.cancel()
        loading = true; error = null
        if (id == null || selectedGroupId != id) { items = emptyList(); assets = emptyList() }
        if (id != null) selectedGroupId = id
        job = scope.launch {
            try {
                requireOwner()
                if (id == null) {
                    val snapshot = api.groups(); requireOwner()
                    records = snapshot; groups = records.map { it.choice() }
                    selectedGroupId = selectedGroupId.takeIf { s -> groups.any { it.id == s } } ?: (groups.find { it.isDefault } ?: groups.firstOrNull())?.id.orEmpty()
                }
                if (selectedGroupId.isNotEmpty()) {
                    val snapshot = api.items(selectedGroupId); requireOwner()
                    assets = snapshot; items = snapshot.sortedWith(compareByDescending<EmojiItemView> { it.sort }.thenByDescending { it.id }).map { it.choice() }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = mediaFailure(e) }
            finally { if (isActive) loading = false }
        }
    }

    private fun save(done: () -> Unit, action: suspend () -> String) {
        if (busy || loading) return
        busy = true; error = null; message = null
        scope.launch {
            try {
                requireOwner(); val hint = action(); requireOwner()
                busy = false; done(); message = hint; refresh()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { busy = false; error = mediaFailure(e) + "；可刷新核对，重试同一操作会沿用原幂等键" }
            finally { busy = false }
        }
    }

    fun apply(action: EditEmoji, choice: EmojiChoice?, value: String, destination: String, removal: EmojiGroupChoice?, done: () -> Unit) {
        val group = records.find { it.id == selectedGroupId }
        val item = assets.find { it.id == choice?.id }
        if (action == EditEmoji.Remove && (group == null || group.choice() != removal || item == null || item.groupId != group.id || item.choice() != choice)) {
            error = "分组或表情已变化，请刷新后重新确认"
            return
        }
        val id = selectedGroupId
        val name = value.trim()
        val parts = listOf(action.name) + when (action) {
            EditEmoji.Create -> listOf(name)
            EditEmoji.Label -> listOf(id,name,group?.sort.toString())
            EditEmoji.Add -> listOf(id,name)
            EditEmoji.Rename -> listOf(id,item?.id.orEmpty(),name,item?.sort.toString())
            EditEmoji.Copy -> listOf(id,item?.id.orEmpty(),destination,item?.name.orEmpty())
            EditEmoji.Remove -> listOf(id,item?.id.orEmpty(),group?.isDefault.toString())
            else -> listOf(id)
        }
        save(done) {
            keys.invoke(parts) { key ->
                when (action) {
                    EditEmoji.Create -> { api.saveGroup(null, name, 0, key); "已创建分组" }
                    EditEmoji.Label -> { require(group != null && !group.isDefault); api.saveGroup(id, name, group.sort.toInt(), key); "已更新分组" }
                    EditEmoji.DeleteGroup -> { require(group?.isDefault == false); api.deleteGroup(id, key); "已删除分组和组内成员" }
                    EditEmoji.Add -> { require(group != null || records.isEmpty()); api.addImage(group?.takeUnless { it.isDefault }?.id, name, key); "已添加图片" }
                    EditEmoji.Rename -> { requireNotNull(item); api.saveItem(item, name, item.sort.toInt(), key); "已更新名称" }
                    EditEmoji.Copy -> { require(records.any { it.id == destination && it.id != id && !it.isDefault }); api.copy(destination, requireNotNull(item), key); "已加入所选分组" }
                    EditEmoji.Remove -> { api.remove(requireNotNull(group), requireNotNull(item), key); "已移除表情" }
                }
            }
        }
    }

    fun saveItemOrder(ids: List<String>, done: () -> Unit) {
        val byId = assets.associateBy { it.id }
        if (ids.size != byId.size || ids.toSet() != byId.keys) return
        save(done) {
            ids.forEachIndexed { index, id ->
                val item = byId.getValue(id); val sort = Math.multiplyExact(byId.size - index, 10)
                if (sort.toLong() != item.sort) keys.invoke(listOf("item-order", item.groupId, id, item.name, sort.toString())) {
                    requireOwner(); api.saveItem(item, item.name, sort, it)
                }
            }; "已保存表情顺序"
        }
    }

    fun saveGroupOrder(ids: List<String>, done: () -> Unit) {
        val byId = records.filterNot { it.isDefault }.associateBy { it.id }
        if (ids.size != byId.size || ids.toSet() != byId.keys) return
        save(done) {
            ids.forEachIndexed { index, id ->
                val group = byId.getValue(id); val sort = Math.multiplyExact(index + 1, 10)
                if (sort.toLong() != group.sort) keys.invoke(listOf("group-order", id, group.name, sort.toString())) {
                    requireOwner(); api.saveGroup(id, group.name, sort, it)
                }
            }; "已保存分组顺序"
        }
    }
}
