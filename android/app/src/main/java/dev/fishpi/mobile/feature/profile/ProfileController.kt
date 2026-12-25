package dev.fishpi.mobile.feature.profile

import dev.fishpi.mobile.AppSession
import dev.fishpi.mobile.data.*
import dev.fishpi.mobile.data.account.AccountFailure
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

internal class ProfileController(private val session: AppSession, private val target: String?) {
    private val life = SupervisorJob()
    private val scope = CoroutineScope(life + Dispatchers.Main.immediate)
    private var reads = SupervisorJob(life)
    private val member = MemberProfiles(session.handle)
    private val feed = HomeFeedAccount(session.handle)
    private val model = MutableStateFlow(ProfileState())
    val state = model.asStateFlow()

    fun dispatch(action: ProfileAction) {
        when (action) {
            ProfileAction.Refresh -> refresh()
            ProfileAction.ReadFollow -> model.value.user?.let { readFollow(it) }
            ProfileAction.ToggleFollow -> toggleFollow()
            ProfileAction.MorePosts -> page(ProfileState::posts, { copy(posts=it) }, MemberPost::id, "读取帖子") { user, p -> member.posts(user,p) }
            ProfileAction.MoreMoons -> page(ProfileState::moons, { copy(moons=it) }, MoonRow::id, "读取清风明月") { user, p ->
                feed.authorTimeline(user.name,p).also { result -> if (result.rows.any { it.authorId != user.id }) throw AccountFailure("protocol") }
            }
            ProfileAction.MoreMedals -> page(ProfileState::medals, { copy(medals=it) }, ProfileMedal::id, "读取勋章") { user,p ->
                member.medals(user.name,p).let { rows -> HomeFeedPage(rows.rows.map { it.presentation() },rows.page,rows.hasMore) }
            }
            ProfileAction.OpenTransfer -> model.update { it.copy(transferOpen=true) }
            ProfileAction.DismissTransfer -> model.update { it.copy(transferOpen=false) }
        }
    }

    fun refresh() {
        if (!life.isActive || model.value.followBusy) return
        reads.cancel()
        reads = SupervisorJob(life)
        model.value = ProfileState(transferOpen = model.value.transferOpen)
        if (target == null) readSelfDetails()
        scope.launch(reads) {
            try {
                val user = member.identity(target)
                ensureActive()
                if (target == null && user.id != session.user.userId) throw AccountFailure("protocol", "identity_mismatch")
                model.update { it.copy(user=user, loading=false) }
                count(user,true); count(user,false)
                dispatch(ProfileAction.MoreMedals)
                if (target != null && user.id != session.user.userId) readFollow(user)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                ensureActive()
                model.update { it.copy(loading = false, error = profileError(e, "读取资料")) }
            }
        }
    }

    private fun readSelfDetails() {
        read(
            load = {
                val capabilities = AdminAccount(session.handle).capabilities()
                if (capabilities.userId != session.user.userId) throw AccountFailure("protocol", "identity_mismatch")
                capabilities.canAccessAdmin
            },
            accept = { copy(canAdmin = it, adminError = null) },
            reject = { copy(canAdmin = false, adminError = it.optionalDetailError("读取管理权限")) },
        )
        read(
            load = { PreferencesAccount(session.handle).cardBackground() },
            accept = { copy(selfCardBackground = it, cardBackgroundError = null) },
            reject = { copy(selfCardBackground = "", cardBackgroundError = it.optionalDetailError("读取名片背景")) },
        )
    }

    private fun Exception.optionalDetailError(action: String): String? =
        if (this is AccountFailure && (status == 403 || code == "insufficient_scope")) null else profileError(this, action)

    private fun <T> read(load: suspend () -> T, accept: ProfileState.(T) -> ProfileState, reject: ProfileState.(Exception) -> ProfileState) {
        scope.launch(reads) {
            try {
                val value = load()
                ensureActive()
                model.update { it.accept(value) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                ensureActive()
                model.update { it.reject(e) }
            }
        }
    }
    private var countVersion = 0L
    private fun count(user: MemberIdentity, followers: Boolean) {
        val version = if (followers) ++countVersion else countVersion
        val label = if (followers) "读取粉丝数" else "读取关注数"
        fun ProfileState.withCount(total: Long?, error: String?) = when {
            !followers -> copy(followingCount = total, followingCountError = error)
            countVersion != version -> this
            else -> copy(followersCount = total, followersCountError = error)
        }
        read(
            load = { member.count(user.name, followers) },
            accept = { withCount(it, null) },
            reject = { withCount(null, if (it.contentDenied()) null else profileError(it, label, true)) },
        )
    }
    private fun <T> page(get: (ProfileState) -> MemberPage<T>, set: ProfileState.(MemberPage<T>) -> ProfileState, key: (T) -> String,
        label: String, load: suspend (MemberIdentity,Int) -> HomeFeedPage<T>) {
        val user = model.value.user ?: return
        val before = get(model.value)
        val requested = before.next ?: return
        if (before.loading) return
        model.update { it.set(before.copy(loading=true,error=null)) }
        read(
            load = {
                val result = load(user, requested)
                if (result.page != requested || result.rows.any { key(it).isBlank() }) throw AccountFailure("protocol")
                val rows = (before.rows + result.rows).distinctBy(key)
                MemberPage(rows, if (result.hasMore) requested + 1 else null)
            },
            accept = { this.set(it) },
            reject = {
                val page = if (it.contentDenied()) MemberPage<T>(next = null, denied = true) else before
                this.set(page.copy(error = profileError(it, label, true)))
            },
        )
    }

    private fun Exception.contentDenied() = this is AccountFailure &&
        (status == 403 || status == 401 || kind == "expired" || code == "insufficient_scope")

    private fun readFollow(user: MemberIdentity) {
        if (user.id == session.user.userId || model.value.followBusy) return
        model.update { it.copy(following=null,followBusy=true,followError=null) }
        read(
            load = { member.following(user.id) },
            accept = { copy(following = it, followBusy = false) },
            reject = { copy(followBusy = false, followError = profileError(it, "核对关注状态", true)) },
        )
    }
    private fun toggleFollow() {
        val before = model.value
        val user = before.user ?: return
        val desired = !(before.following ?: return)
        if (before.followBusy || user.id == session.user.userId) return
        model.update { it.copy(followBusy=true,followError=null) }
        scope.launch {
            try {
                val receipt = member.follow(user.id,desired,UUID.randomUUID().toString())
                if (receipt.following != desired) throw AccountFailure("protocol")
                model.update { it.copy(following=receipt.following,followBusy=false) }
                count(user,true)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                model.update { it.copy(following=null,followBusy=false,followError=profileError(e,"未确认关注状态，请重新读取")) }
            }
        }
    }
    fun close() { life.cancel() }
}
